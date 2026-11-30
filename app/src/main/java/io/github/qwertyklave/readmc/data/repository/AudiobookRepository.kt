package io.github.qwertyklave.readmc.data.repository

import android.net.Uri
import io.github.qwertyklave.readmc.core.security.PersistableUriManager
import io.github.qwertyklave.readmc.core.security.SafeFileImporter
import io.github.qwertyklave.readmc.data.db.dao.AudiobookDao
import io.github.qwertyklave.readmc.data.db.dao.AudiobookWithTracks
import io.github.qwertyklave.readmc.data.db.dao.FolderDao
import io.github.qwertyklave.readmc.data.db.dao.FolderSummaryRow
import io.github.qwertyklave.readmc.data.db.entity.AudiobookBookmarkEntity
import io.github.qwertyklave.readmc.data.db.entity.AudiobookEntity
import io.github.qwertyklave.readmc.data.db.entity.AudiobookTrackEntity
import io.github.qwertyklave.readmc.data.db.entity.FileSourceType
import io.github.qwertyklave.readmc.data.db.entity.FolderEntity
import io.github.qwertyklave.readmc.data.media.LocalCoverCache
import io.github.qwertyklave.readmc.data.preferences.ImportMode
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Single source of truth for the audiobook library.
 * Strictly enforces: `Sesli Kitap Kütüphanesi -> Klasörler -> Klasör İçindeki Kitaplar -> Kitabın Ses Parçaları`.
 * Every folder preserves its own independent playback state.
 */
class AudiobookRepository(
    private val folderDao: FolderDao,
    private val audiobookDao: AudiobookDao,
    private val uriManager: PersistableUriManager,
    private val fileImporter: SafeFileImporter,
    private val coverCache: LocalCoverCache
) {
    data class ImportProgress(
        val currentFileIndex: Int,
        val totalFiles: Int,
        val currentFileName: String,
        val bytesCopied: Long,
        val totalBytes: Long
    )

    data class ImportOutcome(
        val importedBooksCount: Int,
        val importedTracksCount: Int,
        val warnings: List<String>
    )

    fun observeFoldersWithSummary(): Flow<List<FolderSummaryRow>> =
        folderDao.observeFoldersWithSummary()

    fun observeFolder(folderId: Long): Flow<FolderEntity?> =
        folderDao.observeFolderById(folderId)

    fun observeBooksInFolder(folderId: Long): Flow<List<AudiobookWithTracks>> =
        audiobookDao.observeBooksInFolder(folderId)

    fun observeBookWithTracks(bookId: Long): Flow<AudiobookWithTracks?> =
        audiobookDao.observeBookWithTracks(bookId)

    fun observeMostRecentlyPlayedBook(): Flow<AudiobookEntity?> =
        audiobookDao.observeMostRecentlyPlayedBook()

    fun observeBookmarks(bookId: Long): Flow<List<AudiobookBookmarkEntity>> =
        audiobookDao.observeBookmarks(bookId)

    suspend fun getFolderById(folderId: Long): FolderEntity? =
        withContext(Dispatchers.IO) { folderDao.getFolderById(folderId) }

    suspend fun getBooksInFolder(folderId: Long): List<AudiobookWithTracks> =
        withContext(Dispatchers.IO) { audiobookDao.getBooksInFolder(folderId) }

    suspend fun getBookWithTracks(bookId: Long): AudiobookWithTracks? =
        withContext(Dispatchers.IO) { audiobookDao.getBookWithTracks(bookId) }

    suspend fun createFolder(name: String): Long = withContext(Dispatchers.IO) {
        val cleanName = name.trim().ifEmpty { "Yeni Klasör" }.take(120)
        val now = System.currentTimeMillis()
        val maxSort = folderDao.getMaxSortOrder()
        folderDao.insertFolder(
            FolderEntity(
                uuid = UUID.randomUUID().toString(),
                name = cleanName,
                sortOrder = maxSort + 1,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun renameFolder(folderId: Long, newName: String) = withContext(Dispatchers.IO) {
        val clean = newName.trim()
        if (clean.isNotEmpty()) {
            folderDao.renameFolder(folderId, clean.take(120), System.currentTimeMillis())
        }
    }

    /**
     * Deletes the folder and its library records ONLY (never deletes original user files).
     * Cleans up any app-copied internal audio files, covers, and releases unused SAF URI grants.
     */
    suspend fun deleteFolder(folderId: Long) = withContext(Dispatchers.IO) {
        val books = audiobookDao.getBooksInFolder(folderId)
        val safUrisToCheck = mutableListOf<String>()
        books.forEach { bookWithTracks ->
            coverCache.deleteCover(bookWithTracks.book.coverCacheKey)
            bookWithTracks.tracks.forEach { track ->
                if (track.sourceType == FileSourceType.APP_COPY) {
                    fileImporter.deleteInternalCopyIfOwned(track.sourceUri)
                } else {
                    safUrisToCheck.add(track.sourceUri)
                }
            }
        }
        folderDao.deleteFolderById(folderId)
        safUrisToCheck.distinct().forEach { releaseSafUriIfNoLongerReferenced(it) }
    }

    suspend fun renameBook(bookId: Long, newTitle: String) = withContext(Dispatchers.IO) {
        val clean = newTitle.trim()
        if (clean.isNotEmpty()) {
            audiobookDao.renameBook(bookId, clean.take(160))
        }
    }

    suspend fun reorderBooksInFolder(folderId: Long, orderedBookIds: List<Long>) =
        withContext(Dispatchers.IO) {
            audiobookDao.reorderBooksInFolder(folderId, orderedBookIds)
        }

    /**
     * Removes the audiobook from ReadMC library only (never deletes the user's original file).
     */
    suspend fun removeBookFromLibrary(bookId: Long) = withContext(Dispatchers.IO) {
        val bookWithTracks = audiobookDao.getBookWithTracks(bookId) ?: return@withContext
        val folderId = bookWithTracks.book.folderId
        val safUris = mutableListOf<String>()
        coverCache.deleteCover(bookWithTracks.book.coverCacheKey)
        bookWithTracks.tracks.forEach { track ->
            if (track.sourceType == FileSourceType.APP_COPY) {
                fileImporter.deleteInternalCopyIfOwned(track.sourceUri)
            } else {
                safUris.add(track.sourceUri)
            }
        }
        folderDao.clearFolderLastBookIfMatches(folderId, bookId)
        audiobookDao.deleteBookById(bookId)
        safUris.distinct().forEach { releaseSafUriIfNoLongerReferenced(it) }
    }

    /**
     * Imports one or more selected audio URIs into [folderId].
     * When [mergeAsSingleBook] is true, all selected files become ordered tracks of a single book.
     * When false, each selected audio file becomes its own book inside [folderId].
     */
    suspend fun importAudiobooksIntoFolder(
        folderId: Long,
        uris: List<Uri>,
        mergeAsSingleBook: Boolean,
        customMergedTitle: String?,
        importMode: ImportMode,
        onProgress: (ImportProgress) -> Unit = {}
    ): ImportOutcome = withContext(Dispatchers.IO) {
        require(uris.isNotEmpty()) { "İçe aktarılacak ses dosyası seçilmedi." }
        val folder = folderDao.getFolderById(folderId)
            ?: throw IllegalStateException("Hedef klasör bulunamadı.")

        val warnings = mutableListOf<String>()
        var importedBooks = 0
        var importedTracks = 0
        var nextSortOrder = audiobookDao.getMaxSortOrderInFolder(folder.id) + 1

        if (mergeAsSingleBook) {
            val preparedTracks = mutableListOf<PreparedTrack>()
            var coverKey: String? = null
            var detectedAuthor: String? = null

            uris.forEachIndexed { index, uri ->
                val meta = uriManager.inspectDocument(uri)
                onProgress(
                    ImportProgress(
                        currentFileIndex = index + 1,
                        totalFiles = uris.size,
                        currentFileName = meta.displayName,
                        bytesCopied = 0L,
                        totalBytes = meta.sizeBytes
                    )
                )

                val resolved = resolveTrackSource(
                    uri = uri,
                    displayName = meta.displayName,
                    sizeBytes = meta.sizeBytes,
                    importMode = importMode,
                    warnings = warnings
                ) { copied, total ->
                    onProgress(
                        ImportProgress(
                            currentFileIndex = index + 1,
                            totalFiles = uris.size,
                            currentFileName = meta.displayName,
                            bytesCopied = copied,
                            totalBytes = total
                        )
                    )
                } ?: return@forEachIndexed

                val audioMeta = coverCache.extractAudioMetadata(Uri.parse(resolved.sourceUri))
                if (coverKey == null && audioMeta.embeddedCoverBytes != null) {
                    coverKey = coverCache.saveDownsampledCover(audioMeta.embeddedCoverBytes)
                }
                if (detectedAuthor == null && !audioMeta.artist.isNullOrBlank()) {
                    detectedAuthor = audioMeta.artist
                }

                val trackTitle = audioMeta.title ?: stripExtension(resolved.displayName)
                preparedTracks.add(
                    PreparedTrack(
                        title = trackTitle,
                        sourceType = resolved.sourceType,
                        sourceUri = resolved.sourceUri,
                        displayFileName = resolved.displayName,
                        fileSizeBytes = resolved.fileSizeBytes,
                        durationMs = audioMeta.durationMs,
                        mimeType = meta.mimeType
                    )
                )
            }

            if (preparedTracks.isNotEmpty()) {
                val bookTitle = customMergedTitle?.trim()?.takeIf { it.isNotEmpty() }
                    ?: stripExtension(preparedTracks.first().displayFileName)
                val totalDuration = preparedTracks.sumOf { it.durationMs }
                val bookId = audiobookDao.insertBook(
                    AudiobookEntity(
                        uuid = UUID.randomUUID().toString(),
                        folderId = folder.id,
                        title = bookTitle.take(160),
                        author = detectedAuthor,
                        sortOrder = nextSortOrder,
                        totalDurationMs = totalDuration,
                        coverCacheKey = coverKey,
                        addedAt = System.currentTimeMillis()
                    )
                )
                val trackEntities = preparedTracks.mapIndexed { idx, tr ->
                    AudiobookTrackEntity(
                        audiobookId = bookId,
                        title = tr.title,
                        trackOrder = idx,
                        sourceType = tr.sourceType,
                        sourceUri = tr.sourceUri,
                        displayFileName = tr.displayFileName,
                        fileSizeBytes = tr.fileSizeBytes,
                        durationMs = tr.durationMs,
                        mimeType = tr.mimeType,
                        isAccessible = true
                    )
                }
                audiobookDao.insertTracks(trackEntities)
                importedBooks = 1
                importedTracks = trackEntities.size
            }
        } else {
            uris.forEachIndexed { index, uri ->
                val meta = uriManager.inspectDocument(uri)
                onProgress(
                    ImportProgress(
                        currentFileIndex = index + 1,
                        totalFiles = uris.size,
                        currentFileName = meta.displayName,
                        bytesCopied = 0L,
                        totalBytes = meta.sizeBytes
                    )
                )

                val resolved = resolveTrackSource(
                    uri = uri,
                    displayName = meta.displayName,
                    sizeBytes = meta.sizeBytes,
                    importMode = importMode,
                    warnings = warnings
                ) { copied, total ->
                    onProgress(
                        ImportProgress(
                            currentFileIndex = index + 1,
                            totalFiles = uris.size,
                            currentFileName = meta.displayName,
                            bytesCopied = copied,
                            totalBytes = total
                        )
                    )
                } ?: return@forEachIndexed

                val audioMeta = coverCache.extractAudioMetadata(Uri.parse(resolved.sourceUri))
                val coverKey = coverCache.saveDownsampledCover(audioMeta.embeddedCoverBytes)
                val bookTitle = audioMeta.title ?: stripExtension(resolved.displayName)
                val bookId = audiobookDao.insertBook(
                    AudiobookEntity(
                        uuid = UUID.randomUUID().toString(),
                        folderId = folder.id,
                        title = bookTitle.take(160),
                        author = audioMeta.artist,
                        sortOrder = nextSortOrder++,
                        totalDurationMs = audioMeta.durationMs,
                        coverCacheKey = coverKey,
                        addedAt = System.currentTimeMillis()
                    )
                )
                audiobookDao.insertTracks(
                    listOf(
                        AudiobookTrackEntity(
                            audiobookId = bookId,
                            title = bookTitle,
                            trackOrder = 0,
                            sourceType = resolved.sourceType,
                            sourceUri = resolved.sourceUri,
                            displayFileName = resolved.displayName,
                            fileSizeBytes = resolved.fileSizeBytes,
                            durationMs = audioMeta.durationMs,
                            mimeType = meta.mimeType,
                            isAccessible = true
                        )
                    )
                )
                importedBooks++
                importedTracks++
            }
        }

        ImportOutcome(
            importedBooksCount = importedBooks,
            importedTracksCount = importedTracks,
            warnings = warnings
        )
    }

    suspend fun savePlaybackPosition(
        folderId: Long,
        bookId: Long,
        trackIndex: Int,
        positionMs: Long,
        isCompleted: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        return@withContext try {
            audiobookDao.savePlaybackPosition(
                folderId = folderId,
                bookId = bookId,
                trackIndex = trackIndex.coerceAtLeast(0),
                positionMs = positionMs.coerceAtLeast(0L),
                isCompleted = isCompleted,
                playedAt = System.currentTimeMillis()
            )
            true
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            false
        }
    }

    suspend fun addBookmark(
        bookId: Long,
        trackIndex: Int,
        positionMs: Long,
        label: String
    ): Long = withContext(Dispatchers.IO) {
        audiobookDao.insertBookmark(
            AudiobookBookmarkEntity(
                audiobookId = bookId,
                trackIndex = trackIndex,
                positionMs = positionMs.coerceAtLeast(0L),
                label = label.trim().ifEmpty { "Yer İmi" }.take(120),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteBookmark(bookmarkId: Long) = withContext(Dispatchers.IO) {
        audiobookDao.deleteBookmarkById(bookmarkId)
    }

    suspend fun verifyAllTracksAccessibility(): Int = withContext(Dispatchers.IO) {
        var missingBooks = 0
        val books = audiobookDao.getAllBooks()
        for (book in books) {
            val tracks = audiobookDao.getTracksForBook(book.id)
            var bookMissing = false
            for (track in tracks) {
                val ok = uriManager.isUriAccessible(track.sourceUri)
                if (track.isAccessible != ok) {
                    audiobookDao.setTrackAccessible(track.id, ok)
                }
                if (!ok) bookMissing = true
            }
            if (book.isMissingFile != bookMissing) {
                audiobookDao.updateBookMissingFlag(book.id, bookMissing)
            }
            if (bookMissing) missingBooks++
        }
        missingBooks
    }

    suspend fun relinkTrack(
        bookId: Long,
        trackId: Long,
        newUri: Uri,
        importMode: ImportMode
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val meta = uriManager.inspectDocument(newUri)
        val warnings = mutableListOf<String>()
        val resolved = resolveTrackSource(
            uri = newUri,
            displayName = meta.displayName,
            sizeBytes = meta.sizeBytes,
            importMode = importMode,
            warnings = warnings
        ) ?: return@withContext Result.failure(
            IllegalStateException(warnings.firstOrNull() ?: "Dosyaya erişim izni alınamadı.")
        )

        audiobookDao.relinkTrack(
            trackId = trackId,
            newUri = resolved.sourceUri,
            newSourceType = resolved.sourceType,
            displayName = resolved.displayName,
            fileSize = resolved.fileSizeBytes,
            accessible = true
        )
        val remainingMissing = audiobookDao.getTracksForBook(bookId).any { !it.isAccessible }
        audiobookDao.updateBookMissingFlag(bookId, remainingMissing)
        Result.success(Unit)
    }

    suspend fun revokeAccessForTrack(trackId: Long) = withContext(Dispatchers.IO) {
        val allTracks = audiobookDao.getAllTracks()
        val track = allTracks.firstOrNull { it.id == trackId } ?: return@withContext
        if (track.sourceType == FileSourceType.APP_COPY) {
            fileImporter.deleteInternalCopyIfOwned(track.sourceUri)
        } else {
            val uri = track.sourceUri
            audiobookDao.setTrackAccessible(track.id, false)
            audiobookDao.updateBookMissingFlag(track.audiobookId, true)
            releaseSafUriIfNoLongerReferenced(uri)
        }
    }

    suspend fun revokeAllGrantedFilesAccess() = withContext(Dispatchers.IO) {
        val tracks = audiobookDao.getAllTracks()
        tracks.forEach { track ->
            if (track.sourceType == FileSourceType.SAF_LINK) {
                audiobookDao.setTrackAccessible(track.id, false)
                audiobookDao.updateBookMissingFlag(track.audiobookId, true)
            }
        }
        uriManager.releaseAllPersistedPermissions()
    }

    private suspend fun releaseSafUriIfNoLongerReferenced(uriString: String) {
        val count = audiobookDao.countSafTracksWithUri(uriString)
        if (count == 0) {
            uriManager.releaseReadPermission(Uri.parse(uriString))
        }
    }

    private suspend fun resolveTrackSource(
        uri: Uri,
        displayName: String,
        sizeBytes: Long,
        importMode: ImportMode,
        warnings: MutableList<String>,
        onCopyProgress: (Long, Long) -> Unit = { _, _ -> }
    ): ResolvedSource? {
        val safeName = SafeFileImporter.sanitizeDisplayName(displayName)
        return when (importMode) {
            ImportMode.APP_COPY -> {
                try {
                    val copied = fileImporter.copyFromSaf(
                        sourceUri = uri,
                        rawDisplayName = safeName,
                        expectedSizeBytes = sizeBytes,
                        category = SafeFileImporter.TargetCategory.AUDIO,
                        onProgress = onCopyProgress
                    )
                    ResolvedSource(
                        sourceType = FileSourceType.APP_COPY,
                        sourceUri = copied.fileUri,
                        displayName = copied.sanitizedDisplayName,
                        fileSizeBytes = copied.bytesCopied
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    warnings.add("$safeName kopyalanamadı: ${e.message ?: "Bilinmeyen hata"}")
                    null
                }
            }
            ImportMode.SAF_LINK -> {
                val quota = uriManager.getQuotaStatus()
                if (quota.isAtLimit) {
                    warnings.add("Kalıcı URI sınırı doldu (${quota.limit}). $safeName için 'Uygulamaya Kopyala' modunu kullanın.")
                    return null
                }
                val grantResult = uriManager.takeReadPermission(uri)
                if (grantResult.isFailure) {
                    warnings.add("$safeName için kalıcı okuma izni alınamadı.")
                    return null
                }
                ResolvedSource(
                    sourceType = FileSourceType.SAF_LINK,
                    sourceUri = uri.toString(),
                    displayName = safeName,
                    fileSizeBytes = sizeBytes.coerceAtLeast(0L)
                )
            }
        }
    }

    private data class ResolvedSource(
        val sourceType: String,
        val sourceUri: String,
        val displayName: String,
        val fileSizeBytes: Long
    )

    private data class PreparedTrack(
        val title: String,
        val sourceType: String,
        val sourceUri: String,
        val displayFileName: String,
        val fileSizeBytes: Long,
        val durationMs: Long,
        val mimeType: String?
    )

    private fun stripExtension(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) else name
    }
}
