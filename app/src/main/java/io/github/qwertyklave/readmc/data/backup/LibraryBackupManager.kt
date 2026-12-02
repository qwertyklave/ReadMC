package io.github.qwertyklave.readmc.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import io.github.qwertyklave.readmc.BuildConfig
import io.github.qwertyklave.readmc.core.security.PersistableUriManager
import io.github.qwertyklave.readmc.core.security.SafeFileImporter
import io.github.qwertyklave.readmc.data.db.ReadMcDatabase
import io.github.qwertyklave.readmc.data.db.entity.AudiobookBookmarkEntity
import io.github.qwertyklave.readmc.data.db.entity.AudiobookEntity
import io.github.qwertyklave.readmc.data.db.entity.AudiobookTrackEntity
import io.github.qwertyklave.readmc.data.db.entity.EbookBookmarkEntity
import io.github.qwertyklave.readmc.data.db.entity.EbookEntity
import io.github.qwertyklave.readmc.data.db.entity.FileSourceType
import io.github.qwertyklave.readmc.data.db.entity.FolderEntity
import io.github.qwertyklave.readmc.data.preferences.ImportMode
import io.github.qwertyklave.readmc.data.preferences.ReaderFontType
import io.github.qwertyklave.readmc.data.preferences.ReaderThemeMode
import io.github.qwertyklave.readmc.data.preferences.UserPreferences
import io.github.qwertyklave.readmc.data.preferences.UserPreferencesRepository
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class BackupPayload(
    val schemaVersion: Int,
    val exportedAtEpochMs: Long,
    val appVersionName: String,
    val preferences: BackupPreferences,
    val folders: List<BackupFolder>,
    val ebooks: List<BackupEbook>
)

@Serializable
data class BackupPreferences(
    val rewindSeconds: Int = 15,
    val forwardSeconds: Int = 30,
    val defaultPlaybackSpeed: Float = 1.0f,
    val volumeBoostPercent: Int = 0,
    val autoPlayNextBook: Boolean = true,
    val smartRewindOnResumeSeconds: Int = 3,
    val continueOnTaskRemoved: Boolean = false,
    val defaultImportMode: String = ImportMode.SAF_LINK.wireValue,
    val readerTheme: String = ReaderThemeMode.NIGHT_GREEN.wireValue,
    val readerFontType: String = ReaderFontType.SERIF.wireValue,
    val readerFontSizeSp: Int = 18,
    val readerLineHeightMultiplier: Float = 1.6f,
    val readerMarginDp: Int = 20,
    val readerContinuousScroll: Boolean = false
)

@Serializable
data class BackupFolder(
    val uuid: String,
    val name: String,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val lastPlayedBookUuid: String? = null,
    val lastPlayedTrackIndex: Int = 0,
    val lastPositionMs: Long = 0L,
    val lastPlayedAt: Long? = null,
    val description: String? = null,
    val books: List<BackupAudiobook> = emptyList()
)

@Serializable
data class BackupAudiobook(
    val uuid: String,
    val title: String,
    val author: String? = null,
    val sortOrder: Int,
    val totalDurationMs: Long = 0L,
    val currentTrackIndex: Int = 0,
    val currentPositionMs: Long = 0L,
    val isCompleted: Boolean = false,
    val addedAt: Long,
    val lastPlayedAt: Long? = null,
    val tracks: List<BackupTrack> = emptyList(),
    val bookmarks: List<BackupAudiobookBookmark> = emptyList()
)

@Serializable
data class BackupTrack(
    val title: String,
    val trackOrder: Int,
    val sourceType: String,
    val sourceUri: String,
    val displayFileName: String,
    val fileSizeBytes: Long,
    val durationMs: Long,
    val mimeType: String? = null
)

@Serializable
data class BackupAudiobookBookmark(
    val trackIndex: Int,
    val positionMs: Long,
    val label: String,
    val createdAt: Long
)

@Serializable
data class BackupEbook(
    val uuid: String,
    val title: String,
    val author: String? = null,
    val format: String,
    val sourceType: String,
    val sourceUri: String,
    val displayFileName: String,
    val fileSizeBytes: Long,
    val totalPagesOrChapters: Int,
    val currentPageOrChapter: Int = 0,
    val currentScrollOffset: Int = 0,
    val progressPercent: Float = 0f,
    val addedAt: Long,
    val lastReadAt: Long? = null,
    val bookmarks: List<BackupEbookBookmark> = emptyList()
)

@Serializable
data class BackupEbookBookmark(
    val chapterOrPage: Int,
    val scrollOffset: Int,
    val label: String,
    val createdAt: Long
)

data class RelinkCandidate(
    val id: String,
    val isEbook: Boolean,
    val targetBookId: Long,
    val targetTrackId: Long?,
    val itemTitle: String,
    val expectedFileName: String,
    val expectedSizeBytes: Long,
    val candidateUri: Uri,
    val candidateFileName: String,
    val candidateSizeBytes: Long,
    val isExactMatch: Boolean
)

/**
 * User-controlled JSON library backup, validated restore, and fingerprint-based missing file relinking.
 */
class LibraryBackupManager(
    private val context: Context,
    private val database: ReadMcDatabase,
    private val preferencesRepository: UserPreferencesRepository,
    private val uriManager: PersistableUriManager,
    private val fileImporter: SafeFileImporter
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    class BackupValidationException(message: String, cause: Throwable? = null) : IOException(message, cause)

    suspend fun exportToJsonString(): String = withContext(Dispatchers.IO) {
        val prefs = preferencesRepository.getSnapshot()
        val folders = database.folderDao().getAllFolders()
        val allBooks = database.audiobookDao().getAllBooks()
        val allTracks = database.audiobookDao().getAllTracks()
        val allAudioBookmarks = database.audiobookDao().getAllBookmarks()
        val ebooks = database.ebookDao().getAllEbooks()
        val allEbookBookmarks = database.ebookDao().getAllBookmarks()

        val tracksByBook = allTracks.groupBy { it.audiobookId }
        val bookmarksByBook = allAudioBookmarks.groupBy { it.audiobookId }
        val booksByFolder = allBooks.groupBy { it.folderId }
        val bookUuidById = allBooks.associate { it.id to it.uuid }
        val ebookBookmarksByBook = allEbookBookmarks.groupBy { it.ebookId }

        val payload = BackupPayload(
            schemaVersion = CURRENT_BACKUP_SCHEMA_VERSION,
            exportedAtEpochMs = System.currentTimeMillis(),
            appVersionName = BuildConfig.VERSION_NAME,
            preferences = BackupPreferences(
                rewindSeconds = prefs.rewindSeconds,
                forwardSeconds = prefs.forwardSeconds,
                defaultPlaybackSpeed = prefs.defaultPlaybackSpeed,
                volumeBoostPercent = prefs.volumeBoostPercent,
                autoPlayNextBook = prefs.autoPlayNextBook,
                smartRewindOnResumeSeconds = prefs.smartRewindOnResumeSeconds,
                continueOnTaskRemoved = prefs.continueOnTaskRemoved,
                defaultImportMode = prefs.defaultImportMode.wireValue,
                readerTheme = prefs.readerTheme.wireValue,
                readerFontType = prefs.readerFontType.wireValue,
                readerFontSizeSp = prefs.readerFontSizeSp,
                readerLineHeightMultiplier = prefs.readerLineHeightMultiplier,
                readerMarginDp = prefs.readerMarginDp,
                readerContinuousScroll = prefs.readerContinuousScroll
            ),
            folders = folders.map { folder ->
                val folderBooks = booksByFolder[folder.id].orEmpty().sortedBy { it.sortOrder }
                BackupFolder(
                    uuid = folder.uuid,
                    name = folder.name,
                    sortOrder = folder.sortOrder,
                    createdAt = folder.createdAt,
                    updatedAt = folder.updatedAt,
                    lastPlayedBookUuid = folder.lastPlayedBookId?.let { bookUuidById[it] },
                    lastPlayedTrackIndex = folder.lastPlayedTrackIndex,
                    lastPositionMs = folder.lastPositionMs,
                    lastPlayedAt = folder.lastPlayedAt,
                    description = folder.description,
                    books = folderBooks.map { book ->
                        BackupAudiobook(
                            uuid = book.uuid,
                            title = book.title,
                            author = book.author,
                            sortOrder = book.sortOrder,
                            totalDurationMs = book.totalDurationMs,
                            currentTrackIndex = book.currentTrackIndex,
                            currentPositionMs = book.currentPositionMs,
                            isCompleted = book.isCompleted,
                            addedAt = book.addedAt,
                            lastPlayedAt = book.lastPlayedAt,
                            tracks = tracksByBook[book.id].orEmpty().sortedBy { it.trackOrder }.map { tr ->
                                BackupTrack(
                                    title = tr.title,
                                    trackOrder = tr.trackOrder,
                                    sourceType = tr.sourceType,
                                    sourceUri = tr.sourceUri,
                                    displayFileName = tr.displayFileName,
                                    fileSizeBytes = tr.fileSizeBytes,
                                    durationMs = tr.durationMs,
                                    mimeType = tr.mimeType
                                )
                            },
                            bookmarks = bookmarksByBook[book.id].orEmpty().map { bm ->
                                BackupAudiobookBookmark(
                                    trackIndex = bm.trackIndex,
                                    positionMs = bm.positionMs,
                                    label = bm.label,
                                    createdAt = bm.createdAt
                                )
                            }
                        )
                    }
                )
            },
            ebooks = ebooks.map { eb ->
                BackupEbook(
                    uuid = eb.uuid,
                    title = eb.title,
                    author = eb.author,
                    format = eb.format,
                    sourceType = eb.sourceType,
                    sourceUri = eb.sourceUri,
                    displayFileName = eb.displayFileName,
                    fileSizeBytes = eb.fileSizeBytes,
                    totalPagesOrChapters = eb.totalPagesOrChapters,
                    currentPageOrChapter = eb.currentPageOrChapter,
                    currentScrollOffset = eb.currentScrollOffset,
                    progressPercent = eb.progressPercent,
                    addedAt = eb.addedAt,
                    lastReadAt = eb.lastReadAt,
                    bookmarks = ebookBookmarksByBook[eb.id].orEmpty().map { bm ->
                        BackupEbookBookmark(
                            chapterOrPage = bm.chapterOrPage,
                            scrollOffset = bm.scrollOffset,
                            label = bm.label,
                            createdAt = bm.createdAt
                        )
                    }
                )
            }
        )

        json.encodeToString(payload)
    }

    suspend fun exportBackupToUri(destUri: Uri) = withContext(Dispatchers.IO) {
        val text = exportToJsonString()
        val output = context.contentResolver.openOutputStream(destUri)
            ?: throw IOException("Yedek dosyası yazılmak üzere açılamadı.")
        output.use { stream ->
            stream.write(text.toByteArray(Charsets.UTF_8))
            stream.flush()
        }
    }

    fun parseAndValidateBackupJson(rawJson: String): BackupPayload {
        if (rawJson.toByteArray(Charsets.UTF_8).size > MAX_BACKUP_JSON_BYTES) {
            throw BackupValidationException("Yedek dosyası güvenlik boyut sınırını (10 MB) aşıyor.")
        }
        val payload = try {
            json.decodeFromString<BackupPayload>(rawJson)
        } catch (e: Exception) {
            throw BackupValidationException("Yedek JSON biçimi geçersiz veya bozuk.", e)
        }

        if (payload.schemaVersion != CURRENT_BACKUP_SCHEMA_VERSION) {
            throw BackupValidationException("Desteklenmeyen yedek şema sürümü: ${payload.schemaVersion}")
        }
        if (payload.folders.size > MAX_FOLDERS_IN_BACKUP || payload.ebooks.size > MAX_EBOOKS_IN_BACKUP) {
            throw BackupValidationException("Yedek dosyası izin verilen kayıt sınırını aşıyor.")
        }

        payload.folders.forEach { folder ->
            if (folder.name.isBlank()) throw BackupValidationException("Klasör adı boş olamaz.")
            if (folder.lastPositionMs < 0L || folder.lastPlayedTrackIndex < 0) {
                throw BackupValidationException("Geçersiz klasör oynatma konumu.")
            }
            folder.books.forEach { book ->
                if (book.title.isBlank()) throw BackupValidationException("Kitap adı boş olamaz.")
                if (book.currentPositionMs < 0L || book.totalDurationMs < 0L) {
                    throw BackupValidationException("Geçersiz kitap süre/konum değeri.")
                }
                book.tracks.forEach { tr ->
                    if (tr.fileSizeBytes < 0L || tr.durationMs < 0L) {
                        throw BackupValidationException("Geçersiz parça meta verisi.")
                    }
                }
            }
        }

        payload.ebooks.forEach { eb ->
            if (eb.title.isBlank()) throw BackupValidationException("E-kitap adı boş olamaz.")
            if (eb.format !in setOf("EPUB", "PDF", "TXT")) {
                throw BackupValidationException("Desteklenmeyen e-kitap formatı: ${eb.format}")
            }
            if (eb.totalPagesOrChapters < 1 || eb.currentPageOrChapter < 0) {
                throw BackupValidationException("Geçersiz e-kitap sayfa verisi.")
            }
        }

        return payload
    }

    data class RestoreSummary(
        val foldersRestored: Int,
        val booksRestored: Int,
        val ebooksRestored: Int,
        val missingFilesToRelink: Int
    )

    suspend fun importBackupFromUri(sourceUri: Uri): RestoreSummary = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openInputStream(sourceUri)
            ?: throw BackupValidationException("Yedek dosyası okunamadı.")
        val rawText = stream.use { input ->
            val baos = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val r = input.read(buf)
                if (r == -1) break
                total += r
                if (total > MAX_BACKUP_JSON_BYTES) {
                    throw BackupValidationException("Yedek dosyası 10 MB sınırını aşıyor.")
                }
                baos.write(buf, 0, r)
            }
            baos.toString(Charsets.UTF_8.name())
        }
        importBackupJson(rawText)
    }

    suspend fun importBackupJson(rawJson: String): RestoreSummary = withContext(Dispatchers.IO) {
        val payload = parseAndValidateBackupJson(rawJson)

        var foldersRestored = 0
        var booksRestored = 0
        var ebooksRestored = 0
        var missingCount = 0

        database.withTransaction {
            val folderDao = database.folderDao()
            val bookDao = database.audiobookDao()
            val ebookDao = database.ebookDao()

            val existingFoldersByUuid = folderDao.getAllFolders().associateBy { it.uuid }
            val existingBooksByUuid = bookDao.getAllBooks().associateBy { it.uuid }
            val existingEbooksByUuid = ebookDao.getAllEbooks().associateBy { it.uuid }

            for (bFolder in payload.folders) {
                val safeUuid = bFolder.uuid.ifBlank { UUID.randomUUID().toString() }
                val existingFolder = existingFoldersByUuid[safeUuid]
                val folderId = if (existingFolder != null) {
                    existingFolder.id
                } else {
                    foldersRestored++
                    folderDao.insertFolder(
                        FolderEntity(
                            uuid = safeUuid,
                            name = bFolder.name.take(120),
                            sortOrder = bFolder.sortOrder,
                            createdAt = bFolder.createdAt,
                            updatedAt = bFolder.updatedAt,
                            lastPlayedTrackIndex = bFolder.lastPlayedTrackIndex,
                            lastPositionMs = bFolder.lastPositionMs,
                            lastPlayedAt = bFolder.lastPlayedAt,
                            description = bFolder.description
                        )
                    )
                }

                val insertedBookIdsByUuid = HashMap<String, Long>()
                for (bBook in bFolder.books) {
                    val safeBookUuid = bBook.uuid.ifBlank { UUID.randomUUID().toString() }
                    val existingBook = existingBooksByUuid[safeBookUuid]
                    if (existingBook != null) {
                        insertedBookIdsByUuid[safeBookUuid] = existingBook.id
                        continue
                    }

                    var anyMissing = false
                    val trackAccessibility = bBook.tracks.map { tr ->
                        val ok = uriManager.isUriAccessible(tr.sourceUri)
                        if (!ok) anyMissing = true
                        ok
                    }
                    if (anyMissing) missingCount++

                    val newBookId = bookDao.insertBook(
                        AudiobookEntity(
                            uuid = safeBookUuid,
                            folderId = folderId,
                            title = bBook.title.take(160),
                            author = bBook.author?.take(120),
                            sortOrder = bBook.sortOrder,
                            totalDurationMs = bBook.totalDurationMs,
                            currentTrackIndex = bBook.currentTrackIndex,
                            currentPositionMs = bBook.currentPositionMs,
                            isCompleted = bBook.isCompleted,
                            coverCacheKey = null,
                            addedAt = bBook.addedAt,
                            lastPlayedAt = bBook.lastPlayedAt,
                            isMissingFile = anyMissing
                        )
                    )
                    insertedBookIdsByUuid[safeBookUuid] = newBookId
                    booksRestored++

                    if (bBook.tracks.isNotEmpty()) {
                        val tracks = bBook.tracks.mapIndexed { idx, tr ->
                            AudiobookTrackEntity(
                                audiobookId = newBookId,
                                title = tr.title.take(160),
                                trackOrder = tr.trackOrder,
                                sourceType = tr.sourceType,
                                sourceUri = tr.sourceUri,
                                displayFileName = SafeFileImporter.sanitizeDisplayName(tr.displayFileName),
                                fileSizeBytes = tr.fileSizeBytes,
                                durationMs = tr.durationMs,
                                mimeType = tr.mimeType,
                                isAccessible = trackAccessibility[idx]
                            )
                        }
                        bookDao.insertTracks(tracks)
                    }

                    bBook.bookmarks.forEach { bm ->
                        bookDao.insertBookmark(
                            AudiobookBookmarkEntity(
                                audiobookId = newBookId,
                                trackIndex = bm.trackIndex,
                                positionMs = bm.positionMs,
                                label = bm.label.take(120),
                                createdAt = bm.createdAt
                            )
                        )
                    }
                }

                val targetLastBookId = bFolder.lastPlayedBookUuid?.let { insertedBookIdsByUuid[it] }
                if (targetLastBookId != null) {
                    folderDao.updateFolderPlaybackState(
                        folderId = folderId,
                        bookId = targetLastBookId,
                        trackIndex = bFolder.lastPlayedTrackIndex,
                        positionMs = bFolder.lastPositionMs,
                        playedAt = bFolder.lastPlayedAt ?: bFolder.updatedAt
                    )
                }
            }

            for (bEbook in payload.ebooks) {
                val safeUuid = bEbook.uuid.ifBlank { UUID.randomUUID().toString() }
                if (existingEbooksByUuid.containsKey(safeUuid)) continue
                val ok = uriManager.isUriAccessible(bEbook.sourceUri)
                if (!ok) missingCount++
                val newId = ebookDao.insertEbook(
                    EbookEntity(
                        uuid = safeUuid,
                        title = bEbook.title.take(160),
                        author = bEbook.author?.take(120),
                        format = bEbook.format,
                        sourceType = bEbook.sourceType,
                        sourceUri = bEbook.sourceUri,
                        displayFileName = SafeFileImporter.sanitizeDisplayName(bEbook.displayFileName),
                        fileSizeBytes = bEbook.fileSizeBytes,
                        totalPagesOrChapters = bEbook.totalPagesOrChapters,
                        currentPageOrChapter = bEbook.currentPageOrChapter,
                        currentScrollOffset = bEbook.currentScrollOffset,
                        progressPercent = bEbook.progressPercent,
                        coverCacheKey = null,
                        addedAt = bEbook.addedAt,
                        lastReadAt = bEbook.lastReadAt,
                        isMissingFile = !ok
                    )
                )
                ebooksRestored++
                bEbook.bookmarks.forEach { bm ->
                    ebookDao.insertBookmark(
                        EbookBookmarkEntity(
                            ebookId = newId,
                            chapterOrPage = bm.chapterOrPage,
                            scrollOffset = bm.scrollOffset,
                            label = bm.label.take(120),
                            createdAt = bm.createdAt
                        )
                    )
                }
            }
        }

        val p = payload.preferences
        preferencesRepository.applyFromBackup(
            UserPreferences(
                rewindSeconds = p.rewindSeconds,
                forwardSeconds = p.forwardSeconds,
                defaultPlaybackSpeed = p.defaultPlaybackSpeed,
                volumeBoostPercent = p.volumeBoostPercent,
                autoPlayNextBook = p.autoPlayNextBook,
                smartRewindOnResumeSeconds = p.smartRewindOnResumeSeconds,
                continueOnTaskRemoved = p.continueOnTaskRemoved,
                defaultImportMode = ImportMode.fromWire(p.defaultImportMode),
                readerTheme = ReaderThemeMode.fromWire(p.readerTheme),
                readerFontType = ReaderFontType.fromWire(p.readerFontType),
                readerFontSizeSp = p.readerFontSizeSp,
                readerLineHeightMultiplier = p.readerLineHeightMultiplier,
                readerMarginDp = p.readerMarginDp,
                readerContinuousScroll = p.readerContinuousScroll
            )
        )

        RestoreSummary(
            foldersRestored = foldersRestored,
            booksRestored = booksRestored,
            ebooksRestored = ebooksRestored,
            missingFilesToRelink = missingCount
        )
    }

    /**
     * Matches user-selected SAF files against missing tracks and e-books using fingerprint
     * (displayFileName + fileSizeBytes). Exact matches are marked [isExactMatch = true];
     * partial matches require explicit user confirmation.
     */
    suspend fun findRelinkCandidates(selectedUris: List<Uri>): List<RelinkCandidate> =
        withContext(Dispatchers.IO) {
            val selectedMetas = selectedUris.map { uriManager.inspectDocument(it) }
            val candidates = mutableListOf<RelinkCandidate>()

            val booksById = database.audiobookDao().getAllBooks().associateBy { it.id }
            val missingTracks = database.audiobookDao().getAllTracks().filter { !it.isAccessible }
            for (tr in missingTracks) {
                val match = pickBestMatch(tr.displayFileName, tr.fileSizeBytes, selectedMetas)
                if (match != null) {
                    val (meta, exact) = match
                    val bookTitle = booksById[tr.audiobookId]?.title ?: tr.title
                    candidates.add(
                        RelinkCandidate(
                            id = "track_${tr.id}",
                            isEbook = false,
                            targetBookId = tr.audiobookId,
                            targetTrackId = tr.id,
                            itemTitle = "$bookTitle (${tr.title})",
                            expectedFileName = tr.displayFileName,
                            expectedSizeBytes = tr.fileSizeBytes,
                            candidateUri = meta.uri,
                            candidateFileName = meta.displayName,
                            candidateSizeBytes = meta.sizeBytes,
                            isExactMatch = exact
                        )
                    )
                }
            }

            val missingEbooks = database.ebookDao().getAllEbooks().filter { it.isMissingFile }
            for (eb in missingEbooks) {
                val match = pickBestMatch(eb.displayFileName, eb.fileSizeBytes, selectedMetas)
                if (match != null) {
                    val (meta, exact) = match
                    candidates.add(
                        RelinkCandidate(
                            id = "ebook_${eb.id}",
                            isEbook = true,
                            targetBookId = eb.id,
                            targetTrackId = null,
                            itemTitle = eb.title,
                            expectedFileName = eb.displayFileName,
                            expectedSizeBytes = eb.fileSizeBytes,
                            candidateUri = meta.uri,
                            candidateFileName = meta.displayName,
                            candidateSizeBytes = meta.sizeBytes,
                            isExactMatch = exact
                        )
                    )
                }
            }

            candidates
        }

    companion object {
        const val CURRENT_BACKUP_SCHEMA_VERSION = 1
        const val MAX_BACKUP_JSON_BYTES = 10 * 1024 * 1024 // 10 MB
        const val MAX_FOLDERS_IN_BACKUP = 1000
        const val MAX_EBOOKS_IN_BACKUP = 5000

        internal fun pickBestMatch(
            expectedName: String,
            expectedSize: Long,
            selected: List<PersistableUriManager.SafDocumentMeta>
        ): Pair<PersistableUriManager.SafDocumentMeta, Boolean>? {
            // 1. Exact name + exact size
            selected.firstOrNull {
                it.displayName.equals(expectedName, ignoreCase = true) &&
                    expectedSize > 0L &&
                    it.sizeBytes == expectedSize
            }?.let { return it to true }

            // 2. Exact name only (needs user confirmation)
            selected.firstOrNull {
                it.displayName.equals(expectedName, ignoreCase = true)
            }?.let { return it to false }

            // 3. Unique size match (needs user confirmation)
            if (expectedSize > 0L) {
                val sizeMatches = selected.filter { it.sizeBytes == expectedSize }
                if (sizeMatches.size == 1) {
                    return sizeMatches.first() to false
                }
            }
            return null
        }
    }
}
