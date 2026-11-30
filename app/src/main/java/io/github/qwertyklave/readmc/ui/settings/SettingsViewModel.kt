package io.github.qwertyklave.readmc.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.qwertyklave.readmc.core.security.PersistableUriManager
import io.github.qwertyklave.readmc.core.security.SafeFileImporter
import io.github.qwertyklave.readmc.data.backup.LibraryBackupManager
import io.github.qwertyklave.readmc.data.backup.RelinkCandidate
import io.github.qwertyklave.readmc.data.db.ReadMcDatabase
import io.github.qwertyklave.readmc.data.db.entity.FileSourceType
import io.github.qwertyklave.readmc.data.media.LocalCoverCache
import io.github.qwertyklave.readmc.data.preferences.ImportMode
import io.github.qwertyklave.readmc.data.preferences.ReaderFontType
import io.github.qwertyklave.readmc.data.preferences.ReaderThemeMode
import io.github.qwertyklave.readmc.data.preferences.UserPreferences
import io.github.qwertyklave.readmc.data.preferences.UserPreferencesRepository
import io.github.qwertyklave.readmc.data.repository.AudiobookRepository
import io.github.qwertyklave.readmc.data.repository.EbookRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class GrantedFileItem(
    val id: String,
    val isEbook: Boolean,
    val trackOrEbookId: Long,
    val title: String,
    val displayFileName: String,
    val sourceType: String,
    val fileSizeBytes: Long,
    val isAccessible: Boolean
)

data class StorageUsageSummary(
    val importedFilesBytes: Long = 0L,
    val coverCacheBytes: Long = 0L,
    val databaseBytes: Long = 0L,
    val availableBytes: Long = 0L
) {
    val totalAppBytes: Long get() = importedFilesBytes + coverCacheBytes + databaseBytes
}

class SettingsViewModel(
    private val database: ReadMcDatabase,
    private val preferencesRepository: UserPreferencesRepository,
    private val audiobookRepository: AudiobookRepository,
    private val ebookRepository: EbookRepository,
    private val backupManager: LibraryBackupManager,
    private val uriManager: PersistableUriManager,
    private val fileImporter: SafeFileImporter,
    private val coverCache: LocalCoverCache
) : ViewModel() {

    val userPreferences: StateFlow<UserPreferences> = preferencesRepository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    private val _quotaStatus = MutableStateFlow(uriManager.getQuotaStatus())
    val quotaStatus: StateFlow<PersistableUriManager.UriQuotaStatus> = _quotaStatus.asStateFlow()

    private val _storageSummary = MutableStateFlow(StorageUsageSummary())
    val storageSummary: StateFlow<StorageUsageSummary> = _storageSummary.asStateFlow()

    private val _pendingRelinkCandidates = MutableStateFlow<List<RelinkCandidate>>(emptyList())
    val pendingRelinkCandidates: StateFlow<List<RelinkCandidate>> = _pendingRelinkCandidates.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    val grantedFiles: StateFlow<List<GrantedFileItem>> = combine(
        database.audiobookDao().observeAllTracks(),
        database.ebookDao().observeAllEbooks()
    ) { tracks, ebooks ->
        val bookTitles = withContext(Dispatchers.IO) {
            database.audiobookDao().getAllBooks().associate { it.id to it.title }
        }
        val trackItems = tracks.map { tr ->
            GrantedFileItem(
                id = "track_${tr.id}",
                isEbook = false,
                trackOrEbookId = tr.id,
                title = bookTitles[tr.audiobookId] ?: tr.title,
                displayFileName = tr.displayFileName,
                sourceType = tr.sourceType,
                fileSizeBytes = tr.fileSizeBytes,
                isAccessible = tr.isAccessible
            )
        }
        val ebookItems = ebooks.map { eb ->
            GrantedFileItem(
                id = "ebook_${eb.id}",
                isEbook = true,
                trackOrEbookId = eb.id,
                title = eb.title,
                displayFileName = eb.displayFileName,
                sourceType = eb.sourceType,
                fileSizeBytes = eb.fileSizeBytes,
                isAccessible = !eb.isMissingFile
            )
        }
        trackItems + ebookItems
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        refreshDiagnostics()
    }

    fun refreshDiagnostics() {
        viewModelScope.launch(Dispatchers.IO) {
            _quotaStatus.value = uriManager.getQuotaStatus()
            val dbSize = database.openHelper.readableDatabase.path?.let {
                java.io.File(it).length()
            } ?: 0L
            _storageSummary.value = StorageUsageSummary(
                importedFilesBytes = fileImporter.calculateInternalImportUsageBytes(),
                coverCacheBytes = coverCache.calculateTotalDiskUsageBytes(),
                databaseBytes = dbSize,
                availableBytes = fileImporter.getAvailableBytes()
            )
        }
    }

    fun setRewindSeconds(seconds: Int) = viewModelScope.launch { preferencesRepository.setRewindSeconds(seconds) }
    fun setForwardSeconds(seconds: Int) = viewModelScope.launch { preferencesRepository.setForwardSeconds(seconds) }
    fun setDefaultSpeed(speed: Float) = viewModelScope.launch { preferencesRepository.setDefaultSpeed(speed) }
    fun setAutoPlayNextBook(enabled: Boolean) = viewModelScope.launch { preferencesRepository.setAutoPlayNextBook(enabled) }
    fun setSmartRewindSeconds(seconds: Int) = viewModelScope.launch { preferencesRepository.setSmartRewindSeconds(seconds) }
    fun setContinueOnTaskRemoved(cont: Boolean) = viewModelScope.launch { preferencesRepository.setContinueOnTaskRemoved(cont) }
    fun setDefaultImportMode(mode: ImportMode) = viewModelScope.launch { preferencesRepository.setDefaultImportMode(mode) }
    fun setReaderTheme(theme: ReaderThemeMode) = viewModelScope.launch { preferencesRepository.setReaderTheme(theme) }
    fun setReaderFontType(font: ReaderFontType) = viewModelScope.launch { preferencesRepository.setReaderFontType(font) }

    fun exportBackup(destUri: Uri) {
        viewModelScope.launch {
            try {
                backupManager.exportBackupToUri(destUri)
                _statusMessage.value = "Kitaplık yedeği başarıyla kaydedildi."
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _statusMessage.value = "Yedekleme hatası: ${e.message ?: "Bilinmeyen hata"}"
            }
        }
    }

    fun importBackup(sourceUri: Uri) {
        viewModelScope.launch {
            try {
                val summary = backupManager.importBackupFromUri(sourceUri)
                refreshDiagnostics()
                _statusMessage.value = buildString {
                    append("${summary.foldersRestored} klasör, ${summary.booksRestored} sesli kitap ve ${summary.ebooksRestored} e-kitap geri yüklendi.")
                    if (summary.missingFilesToRelink > 0) {
                        append(" ${summary.missingFilesToRelink} eksik dosya için 'Eksik Dosyaları Yeniden Bağla' aracını kullanabilirsiniz.")
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _statusMessage.value = e.message ?: "Yedek dosyası okunamadı."
            }
        }
    }

    fun scanForRelinkMatches(selectedUris: List<Uri>) {
        if (selectedUris.isEmpty()) return
        viewModelScope.launch {
            audiobookRepository.verifyAllTracksAccessibility()
            ebookRepository.verifyAccessibility()
            val candidates = backupManager.findRelinkCandidates(selectedUris)
            if (candidates.isEmpty()) {
                _statusMessage.value = "Seçilen dosyalar eksik kayıtlarla eşleşmedi."
            } else {
                val exactOnes = candidates.filter { it.isExactMatch }
                val ambiguousOnes = candidates.filter { !it.isExactMatch }
                if (exactOnes.isNotEmpty()) {
                    applyRelinkList(exactOnes)
                }
                if (ambiguousOnes.isNotEmpty()) {
                    _pendingRelinkCandidates.value = ambiguousOnes
                } else {
                    _statusMessage.value = "${exactOnes.size} eksik dosya otomatik eşleştirilip bağlandı."
                }
            }
        }
    }

    fun confirmAmbiguousRelinks(approvedCandidates: List<RelinkCandidate>) {
        viewModelScope.launch {
            applyRelinkList(approvedCandidates)
            _pendingRelinkCandidates.value = emptyList()
            _statusMessage.value = "${approvedCandidates.size} dosya onayınızla yeniden bağlandı."
        }
    }

    fun dismissAmbiguousRelinks() {
        _pendingRelinkCandidates.value = emptyList()
    }

    private suspend fun applyRelinkList(candidates: List<RelinkCandidate>) {
        val mode = preferencesRepository.getSnapshot().defaultImportMode
        for (c in candidates) {
            if (c.isEbook) {
                ebookRepository.relinkEbook(c.targetBookId, c.candidateUri, mode)
            } else if (c.targetTrackId != null) {
                audiobookRepository.relinkTrack(c.targetBookId, c.targetTrackId, c.candidateUri, mode)
            }
        }
        refreshDiagnostics()
    }

    fun revokeSingleFileAccess(item: GrantedFileItem) {
        viewModelScope.launch {
            if (item.isEbook) {
                if (item.sourceType == FileSourceType.APP_COPY) {
                    ebookRepository.removeEbook(item.trackOrEbookId)
                } else {
                    ebookRepository.revokeAccessForEbook(item.trackOrEbookId)
                }
            } else {
                audiobookRepository.revokeAccessForTrack(item.trackOrEbookId)
            }
            refreshDiagnostics()
            _statusMessage.value = "'${item.displayFileName}' erişimi kaldırıldı. Orijinal dosyanız silinmedi."
        }
    }

    fun revokeAllSafAccess() {
        viewModelScope.launch {
            audiobookRepository.revokeAllGrantedFilesAccess()
            database.ebookDao().getAllEbooks().forEach { eb ->
                if (eb.sourceType == FileSourceType.SAF_LINK) {
                    ebookRepository.revokeAccessForEbook(eb.id)
                }
            }
            uriManager.releaseAllPersistedPermissions()
            refreshDiagnostics()
            _statusMessage.value = "Tüm kalıcı SAF dosya erişimleri kaldırıldı. Orijinal dosyalarınıza dokunulmadı."
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    class Factory(
        private val database: ReadMcDatabase,
        private val preferencesRepository: UserPreferencesRepository,
        private val audiobookRepository: AudiobookRepository,
        private val ebookRepository: EbookRepository,
        private val backupManager: LibraryBackupManager,
        private val uriManager: PersistableUriManager,
        private val fileImporter: SafeFileImporter,
        private val coverCache: LocalCoverCache
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(
                database = database,
                preferencesRepository = preferencesRepository,
                audiobookRepository = audiobookRepository,
                ebookRepository = ebookRepository,
                backupManager = backupManager,
                uriManager = uriManager,
                fileImporter = fileImporter,
                coverCache = coverCache
            ) as T
        }
    }
}
