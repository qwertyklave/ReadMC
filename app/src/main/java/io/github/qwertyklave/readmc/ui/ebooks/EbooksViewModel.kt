package io.github.qwertyklave.readmc.ui.ebooks

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.qwertyklave.readmc.data.db.entity.EbookBookmarkEntity
import io.github.qwertyklave.readmc.data.db.entity.EbookEntity
import io.github.qwertyklave.readmc.data.media.LocalCoverCache
import io.github.qwertyklave.readmc.data.preferences.ReaderFontType
import io.github.qwertyklave.readmc.data.preferences.ReaderThemeMode
import io.github.qwertyklave.readmc.data.preferences.UserPreferences
import io.github.qwertyklave.readmc.data.preferences.UserPreferencesRepository
import io.github.qwertyklave.readmc.data.repository.EbookRepository
import io.github.qwertyklave.readmc.reader.epub.EpubSecurityParser
import io.github.qwertyklave.readmc.reader.pdf.SafePdfReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class EbookSortOption(val label: String) {
    RECENT("Son okunan"),
    TITLE("Ad"),
    ADDED("Eklenme tarihi")
}

data class ActiveReaderSession(
    val ebookId: Long,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val format: String? = null,
    val title: String = "Okuyucu",
    val parsedEpub: EpubSecurityParser.ParsedEbook? = null,
    val pdfReader: SafePdfReader? = null,
    val txtPages: List<String> = emptyList(),
    val currentUnit: Int = 0,
    val totalUnits: Int = 1
)

class EbooksViewModel(
    private val ebookRepository: EbookRepository,
    private val preferencesRepository: UserPreferencesRepository,
    val coverCache: LocalCoverCache
) : ViewModel() {

    private val _sortOption = MutableStateFlow(EbookSortOption.RECENT)
    val sortOption: StateFlow<EbookSortOption> = _sortOption.asStateFlow()

    private val _isGridView = MutableStateFlow(true)
    val isGridView: StateFlow<Boolean> = _isGridView.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _readerSession = MutableStateFlow<ActiveReaderSession?>(null)
    val readerSession: StateFlow<ActiveReaderSession?> = _readerSession.asStateFlow()

    private var readerLoadJob: Job? = null

    init {
        viewModelScope.launch {
            ebookRepository.backfillMissingCovers()
        }
    }

    val userPreferences: StateFlow<UserPreferences> = preferencesRepository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    val ebooks: StateFlow<List<EbookEntity>> = combine(
        ebookRepository.observeAllEbooks(),
        _sortOption
    ) { list, sort ->
        when (sort) {
            EbookSortOption.RECENT -> list.sortedByDescending { it.lastReadAt ?: it.addedAt }
            EbookSortOption.TITLE -> list.sortedBy { it.title.lowercase() }
            EbookSortOption.ADDED -> list.sortedByDescending { it.addedAt }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun observeEbook(ebookId: Long): Flow<EbookEntity?> = ebookRepository.observeEbook(ebookId)

    fun observeBookmarks(ebookId: Long): Flow<List<EbookBookmarkEntity>> =
        ebookRepository.observeBookmarks(ebookId)

    fun setSortOption(option: EbookSortOption) {
        _sortOption.value = option
    }

    fun toggleGridView() {
        _isGridView.value = !_isGridView.value
    }

    fun importEbooks(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val mode = preferencesRepository.getSnapshot().defaultImportMode
            val (added, warnings) = ebookRepository.importEbooks(uris, mode)
            _statusMessage.value = buildString {
                append("$added e-kitap eklendi.")
                if (warnings.isNotEmpty()) {
                    append(" Uyarı: ")
                    append(warnings.joinToString(" | "))
                }
            }
        }
    }

    fun saveReadingProgress(
        ebookId: Long,
        pageOrChapter: Int,
        scrollOffset: Int,
        totalPagesOrChapters: Int
    ) {
        viewModelScope.launch {
            ebookRepository.saveReadingProgress(
                ebookId = ebookId,
                pageOrChapter = pageOrChapter,
                scrollOffset = scrollOffset,
                totalPagesOrChapters = totalPagesOrChapters
            )
        }
    }

    fun updateBookMetadata(
        ebookId: Long,
        title: String?,
        author: String?,
        totalUnits: Int?,
        coverBytes: ByteArray?
    ) {
        viewModelScope.launch {
            ebookRepository.updateMetadataAndCover(ebookId, title, author, totalUnits, coverBytes)
        }
    }

    fun removeEbook(ebookId: Long) {
        viewModelScope.launch {
            ebookRepository.removeEbook(ebookId)
        }
    }

    fun relinkEbook(ebookId: Long, uri: Uri) {
        viewModelScope.launch {
            val mode = preferencesRepository.getSnapshot().defaultImportMode
            val res = ebookRepository.relinkEbook(ebookId, uri, mode)
            _statusMessage.value = if (res.isSuccess) {
                "E-kitap dosyası yeniden bağlandı."
            } else {
                res.exceptionOrNull()?.message ?: "Dosya yeniden bağlanamadı."
            }
        }
    }

    fun addBookmark(ebookId: Long, chapterOrPage: Int, scrollOffset: Int, label: String) {
        viewModelScope.launch {
            ebookRepository.addBookmark(ebookId, chapterOrPage, scrollOffset, label)
            _statusMessage.value = "Sayfa yer imi eklendi."
        }
    }

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch {
            ebookRepository.deleteBookmark(bookmarkId)
        }
    }

    fun setReaderTheme(theme: ReaderThemeMode) {
        viewModelScope.launch { preferencesRepository.setReaderTheme(theme) }
    }

    fun setReaderFontType(fontType: ReaderFontType) {
        viewModelScope.launch { preferencesRepository.setReaderFontType(fontType) }
    }

    fun setReaderFontSize(sizeSp: Int) {
        viewModelScope.launch { preferencesRepository.setReaderFontSizeSp(sizeSp) }
    }

    fun setReaderLineHeight(multiplier: Float) {
        viewModelScope.launch { preferencesRepository.setReaderLineHeight(multiplier) }
    }

    fun setReaderMargin(marginDp: Int) {
        viewModelScope.launch { preferencesRepository.setReaderMarginDp(marginDp) }
    }

    fun setReaderContinuousScroll(continuous: Boolean) {
        viewModelScope.launch { preferencesRepository.setReaderContinuousScroll(continuous) }
    }

    fun setReaderBrightness(brightness: Float) {
        viewModelScope.launch { preferencesRepository.setReaderBrightness(brightness) }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun openReaderSession(ebookId: Long) {
        val existing = _readerSession.value
        if (existing != null &&
            existing.ebookId == ebookId &&
            !existing.isLoading &&
            existing.errorMessage == null
        ) {
            return
        }

        readerLoadJob?.cancel()
        val previousPdf = existing?.pdfReader
        _readerSession.value = ActiveReaderSession(ebookId = ebookId, isLoading = true)

        readerLoadJob = viewModelScope.launch {
            previousPdf?.closeSafely()
            try {
                val loaded = ebookRepository.openReaderDocument(ebookId)
                val safeTotal = loaded.resolvedTotalUnits.coerceAtLeast(1)
                val safeUnit = loaded.ebook.currentPageOrChapter.coerceIn(0, safeTotal - 1)
                _readerSession.value = ActiveReaderSession(
                    ebookId = ebookId,
                    isLoading = false,
                    errorMessage = null,
                    format = loaded.ebook.format,
                    title = loaded.resolvedTitle,
                    parsedEpub = loaded.parsedEpub,
                    pdfReader = loaded.pdfReader,
                    txtPages = loaded.txtPages,
                    currentUnit = safeUnit,
                    totalUnits = safeTotal
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _readerSession.value = ActiveReaderSession(
                    ebookId = ebookId,
                    isLoading = false,
                    errorMessage = t.message?.takeIf { it.isNotBlank() } ?: "Bu dosya okunamadı."
                )
            }
        }
    }

    fun setReaderUnit(ebookId: Long, targetUnit: Int) {
        val current = _readerSession.value ?: return
        if (current.ebookId != ebookId) return
        val clamped = targetUnit.coerceIn(0, (current.totalUnits - 1).coerceAtLeast(0))
        if (current.currentUnit != clamped) {
            _readerSession.value = current.copy(currentUnit = clamped)
        }
        saveReadingProgress(ebookId, clamped, 0, current.totalUnits)
    }

    fun closeReaderSession() {
        readerLoadJob?.cancel()
        readerLoadJob = null
        val current = _readerSession.value
        _readerSession.value = null
        if (current != null) {
            if (!current.isLoading && current.errorMessage == null) {
                saveReadingProgress(
                    ebookId = current.ebookId,
                    pageOrChapter = current.currentUnit,
                    scrollOffset = 0,
                    totalPagesOrChapters = current.totalUnits
                )
            }
            val pdfToClose = current.pdfReader
            if (pdfToClose != null) {
                viewModelScope.launch {
                    pdfToClose.closeSafely()
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        _readerSession.value?.pdfReader?.close()
        _readerSession.value = null
    }

    class Factory(
        private val ebookRepository: EbookRepository,
        private val preferencesRepository: UserPreferencesRepository,
        private val coverCache: LocalCoverCache
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return EbooksViewModel(ebookRepository, preferencesRepository, coverCache) as T
        }
    }
}
