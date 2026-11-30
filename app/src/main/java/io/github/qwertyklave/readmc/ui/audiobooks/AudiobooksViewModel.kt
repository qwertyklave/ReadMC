package io.github.qwertyklave.readmc.ui.audiobooks

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.qwertyklave.readmc.core.security.PersistableUriManager
import io.github.qwertyklave.readmc.data.db.dao.AudiobookWithTracks
import io.github.qwertyklave.readmc.data.db.dao.FolderSummaryRow
import io.github.qwertyklave.readmc.data.db.entity.AudiobookBookmarkEntity
import io.github.qwertyklave.readmc.data.db.entity.AudiobookEntity
import io.github.qwertyklave.readmc.data.db.entity.FolderEntity
import io.github.qwertyklave.readmc.data.media.LocalCoverCache
import io.github.qwertyklave.readmc.data.preferences.ImportMode
import io.github.qwertyklave.readmc.data.preferences.UserPreferences
import io.github.qwertyklave.readmc.data.preferences.UserPreferencesRepository
import io.github.qwertyklave.readmc.data.repository.AudiobookRepository
import io.github.qwertyklave.readmc.player.ReadMcPlayerController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class FolderSortOption(val label: String) {
    MANUAL("Varsayılan"),
    RECENT("Son dinlenen"),
    NAME("Ada göre")
}

data class PendingSafImport(
    val folderId: Long,
    val uris: List<Uri>,
    val fileNames: List<String>,
    val hasCloudUri: Boolean,
    val quotaStatus: PersistableUriManager.UriQuotaStatus,
    val recommendedMode: ImportMode
)

class AudiobooksViewModel(
    private val audiobookRepository: AudiobookRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val uriManager: PersistableUriManager,
    val coverCache: LocalCoverCache,
    val playerController: ReadMcPlayerController
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _sortOption = MutableStateFlow(FolderSortOption.MANUAL)
    val sortOption: StateFlow<FolderSortOption> = _sortOption.asStateFlow()

    private val _pendingImport = MutableStateFlow<PendingSafImport?>(null)
    val pendingImport: StateFlow<PendingSafImport?> = _pendingImport.asStateFlow()

    private val _importProgress = MutableStateFlow<AudiobookRepository.ImportProgress?>(null)
    val importProgress: StateFlow<AudiobookRepository.ImportProgress?> = _importProgress.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private var importJob: Job? = null

    val userPreferences: StateFlow<UserPreferences> = preferencesRepository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    val mostRecentlyPlayedBook: StateFlow<AudiobookEntity?> = audiobookRepository
        .observeMostRecentlyPlayedBook()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val folders: StateFlow<List<FolderSummaryRow>> = combine(
        audiobookRepository.observeFoldersWithSummary(),
        _searchQuery,
        _sortOption
    ) { rows, query, sort ->
        val filtered = if (query.isBlank()) {
            rows
        } else {
            val q = query.trim().lowercase()
            rows.filter {
                it.name.lowercase().contains(q) ||
                    (it.lastPlayedBookTitle?.lowercase()?.contains(q) == true)
            }
        }
        when (sort) {
            FolderSortOption.MANUAL -> filtered.sortedWith(compareBy({ it.sortOrder }, { it.createdAt }))
            FolderSortOption.RECENT -> filtered.sortedByDescending { it.lastPlayedAt ?: it.createdAt }
            FolderSortOption.NAME -> filtered.sortedBy { it.name.lowercase() }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun observeFolder(folderId: Long): Flow<FolderEntity?> =
        audiobookRepository.observeFolder(folderId)

    fun observeBooksInFolder(folderId: Long): Flow<List<AudiobookWithTracks>> =
        audiobookRepository.observeBooksInFolder(folderId)

    fun observeBookmarks(bookId: Long): Flow<List<AudiobookBookmarkEntity>> =
        audiobookRepository.observeBookmarks(bookId)

    fun setSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun setSortOption(option: FolderSortOption) {
        _sortOption.value = option
    }

    fun createFolder(name: String, onCreated: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val id = audiobookRepository.createFolder(name)
            onCreated(id)
        }
    }

    fun renameFolder(folderId: Long, newName: String) {
        viewModelScope.launch {
            audiobookRepository.renameFolder(folderId, newName)
        }
    }

    fun deleteFolder(folderId: Long, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            audiobookRepository.deleteFolder(folderId)
            onDeleted()
        }
    }

    fun prepareSafImport(folderId: Long, uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val metas = uris.map { uriManager.inspectDocument(it) }
            val quota = uriManager.getQuotaStatus()
            val hasCloud = metas.any { it.isCloudProvider }
            val defaultMode = preferencesRepository.getSnapshot().defaultImportMode
            val recommended = if (hasCloud || quota.isNearLimit || quota.activeCount + uris.size > quota.limit) {
                ImportMode.APP_COPY
            } else {
                defaultMode
            }
            _pendingImport.value = PendingSafImport(
                folderId = folderId,
                uris = uris,
                fileNames = metas.map { it.displayName },
                hasCloudUri = hasCloud,
                quotaStatus = quota,
                recommendedMode = recommended
            )
        }
    }

    fun dismissPendingImport() {
        if (importJob?.isActive == true) return
        _pendingImport.value = null
    }

    fun startImport(
        mergeAsSingleBook: Boolean,
        customMergedTitle: String?,
        importMode: ImportMode
    ) {
        val pending = _pendingImport.value ?: return
        importJob?.cancel()
        importJob = viewModelScope.launch {
            try {
                val outcome = audiobookRepository.importAudiobooksIntoFolder(
                    folderId = pending.folderId,
                    uris = pending.uris,
                    mergeAsSingleBook = mergeAsSingleBook,
                    customMergedTitle = customMergedTitle,
                    importMode = importMode
                ) { progress ->
                    _importProgress.value = progress
                }
                _importProgress.value = null
                _pendingImport.value = null

                val msg = buildString {
                    append("${outcome.importedBooksCount} kitap (${outcome.importedTracksCount} parça) eklendi.")
                    if (outcome.warnings.isNotEmpty()) {
                        append(" Uyarı: ")
                        append(outcome.warnings.joinToString(" | "))
                    }
                }
                _statusMessage.value = msg
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _importProgress.value = null
                _statusMessage.value = "İçe aktarma durduruldu: ${e.message ?: "İptal edildi"}"
            }
        }
    }

    fun cancelActiveImport() {
        importJob?.cancel()
        _importProgress.value = null
        _pendingImport.value = null
        _statusMessage.value = "Dosya kopyalama iptal edildi."
    }

    fun playFolderFromResume(folderId: Long) {
        viewModelScope.launch {
            playerController.playFolderFromResume(folderId)
        }
    }

    fun playBook(folderId: Long, bookId: Long) {
        viewModelScope.launch {
            playerController.playBook(folderId, bookId)
        }
    }

    fun jumpToBookmark(folderId: Long, bookId: Long, trackIndex: Int, positionMs: Long) {
        viewModelScope.launch {
            playerController.playBook(folderId, bookId, overrideTrackIndex = trackIndex, overridePositionMs = positionMs)
        }
    }

    fun reorderBooksInFolder(folderId: Long, orderedBookIds: List<Long>) {
        viewModelScope.launch {
            audiobookRepository.reorderBooksInFolder(folderId, orderedBookIds)
            playerController.onFolderQueueReordered(folderId)
        }
    }

    fun renameBook(bookId: Long, newTitle: String) {
        viewModelScope.launch {
            audiobookRepository.renameBook(bookId, newTitle)
        }
    }

    fun removeBookFromLibrary(bookId: Long) {
        viewModelScope.launch {
            audiobookRepository.removeBookFromLibrary(bookId)
        }
    }

    fun relinkTrack(bookId: Long, trackId: Long, newUri: Uri) {
        viewModelScope.launch {
            val mode = preferencesRepository.getSnapshot().defaultImportMode
            val res = audiobookRepository.relinkTrack(bookId, trackId, newUri, mode)
            _statusMessage.value = if (res.isSuccess) {
                "Dosya bağlantısı yenilendi."
            } else {
                res.exceptionOrNull()?.message ?: "Dosya yeniden bağlanamadı."
            }
        }
    }

    fun addBookmarkForCurrentPosition(label: String) {
        val state = playerController.uiState.value
        val bookId = state.activeBookId ?: return
        viewModelScope.launch {
            audiobookRepository.addBookmark(
                bookId = bookId,
                trackIndex = state.currentTrackIndex,
                positionMs = state.positionMs,
                label = label
            )
            _statusMessage.value = "Yer imi kaydedildi."
        }
    }

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch {
            audiobookRepository.deleteBookmark(bookmarkId)
        }
    }

    fun verifyFiles() {
        viewModelScope.launch {
            audiobookRepository.verifyAllTracksAccessibility()
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun markNotificationPromptShown() {
        viewModelScope.launch {
            preferencesRepository.markNotificationPromptShown()
        }
    }

    class Factory(
        private val audiobookRepository: AudiobookRepository,
        private val preferencesRepository: UserPreferencesRepository,
        private val uriManager: PersistableUriManager,
        private val coverCache: LocalCoverCache,
        private val playerController: ReadMcPlayerController
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AudiobooksViewModel(
                audiobookRepository = audiobookRepository,
                preferencesRepository = preferencesRepository,
                uriManager = uriManager,
                coverCache = coverCache,
                playerController = playerController
            ) as T
        }
    }
}
