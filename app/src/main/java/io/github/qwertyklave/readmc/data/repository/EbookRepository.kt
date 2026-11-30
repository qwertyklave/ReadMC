package io.github.qwertyklave.readmc.data.repository

import android.content.Context
import android.net.Uri
import io.github.qwertyklave.readmc.core.security.PersistableUriManager
import io.github.qwertyklave.readmc.core.security.SafeFileImporter
import io.github.qwertyklave.readmc.data.db.dao.EbookDao
import io.github.qwertyklave.readmc.data.db.entity.EbookBookmarkEntity
import io.github.qwertyklave.readmc.data.db.entity.EbookEntity
import io.github.qwertyklave.readmc.data.db.entity.EbookFormat
import io.github.qwertyklave.readmc.data.db.entity.FileSourceType
import io.github.qwertyklave.readmc.data.media.LocalCoverCache
import io.github.qwertyklave.readmc.data.preferences.ImportMode
import io.github.qwertyklave.readmc.reader.epub.EpubSecurityParser
import io.github.qwertyklave.readmc.reader.pdf.SafePdfReader
import io.github.qwertyklave.readmc.reader.txt.SafeTxtReader
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Repository for independent e-book library (EPUB, PDF, TXT).
 */
class EbookRepository(
    private val context: Context,
    private val ebookDao: EbookDao,
    private val uriManager: PersistableUriManager,
    private val fileImporter: SafeFileImporter,
    private val coverCache: LocalCoverCache
) {
    data class LoadedReaderDocument(
        val ebook: EbookEntity,
        val parsedEpub: EpubSecurityParser.ParsedEbook? = null,
        val pdfReader: SafePdfReader? = null,
        val txtPages: List<String> = emptyList(),
        val resolvedTitle: String,
        val resolvedTotalUnits: Int
    )
    fun observeAllEbooks(): Flow<List<EbookEntity>> = ebookDao.observeAllEbooks()

    fun observeEbook(ebookId: Long): Flow<EbookEntity?> = ebookDao.observeEbookById(ebookId)

    fun observeBookmarks(ebookId: Long): Flow<List<EbookBookmarkEntity>> =
        ebookDao.observeBookmarks(ebookId)

    suspend fun getEbookById(ebookId: Long): EbookEntity? =
        withContext(Dispatchers.IO) { ebookDao.getEbookById(ebookId) }

    suspend fun importEbooks(
        uris: List<Uri>,
        importMode: ImportMode
    ): Pair<Int, List<String>> = withContext(Dispatchers.IO) {
        var added = 0
        val warnings = mutableListOf<String>()

        for (uri in uris) {
            val meta = uriManager.inspectDocument(uri)
            val safeName = SafeFileImporter.sanitizeDisplayName(meta.displayName)
            val format = detectFormat(safeName, meta.mimeType)
            if (format == null) {
                warnings.add("$safeName desteklenmeyen bir format (yalnızca EPUB, PDF, TXT desteklenir).")
                continue
            }

            val resolvedUri: String
            val sourceType: String
            val fileSize: Long

            if (importMode == ImportMode.APP_COPY) {
                try {
                    val copy = fileImporter.copyFromSaf(
                        sourceUri = uri,
                        rawDisplayName = safeName,
                        expectedSizeBytes = meta.sizeBytes,
                        category = SafeFileImporter.TargetCategory.EBOOK
                    )
                    resolvedUri = copy.fileUri
                    sourceType = FileSourceType.APP_COPY
                    fileSize = copy.bytesCopied
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        warnings.add("$safeName kopyalanamadı: ${e.message ?: "Hata"}")
                        continue
                    }
            } else {
                val quota = uriManager.getQuotaStatus()
                if (quota.isAtLimit) {
                    warnings.add("Kalıcı URI sınırı doldu. $safeName için kopya modunu seçin.")
                    continue
                }
                if (uriManager.takeReadPermission(uri).isFailure) {
                    warnings.add("$safeName için kalıcı okuma izni alınamadı.")
                    continue
                }
                resolvedUri = uri.toString()
                sourceType = FileSourceType.SAF_LINK
                fileSize = meta.sizeBytes.coerceAtLeast(0L)
            }

            var title = stripExtension(safeName).take(160)
            var author: String? = null
            var totalUnits = 1
            var coverKey: String? = null

            when (format) {
                EbookFormat.EPUB -> {
                    try {
                        val parsed = EpubSecurityParser.parseFromUri(context, resolvedUri)
                        parsed.title?.takeIf { it.isNotBlank() }?.let { title = it.take(160) }
                        author = parsed.author?.takeIf { it.isNotBlank() }?.take(120)
                        totalUnits = parsed.spinePaths.size.coerceAtLeast(1)
                        coverKey = coverCache.saveDownsampledCover(parsed.coverBytes)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Exception) {
                        // Reader will report exact parse error if corrupted
                    }
                }
                EbookFormat.PDF -> {
                    try {
                        val pdf = SafePdfReader.open(context, resolvedUri)
                        try {
                            totalUnits = pdf.pageCount.coerceAtLeast(1)
                            val firstPage = pdf.renderPage(0, 420)
                            if (firstPage != null) {
                                coverKey = coverCache.saveDownsampledBitmap(firstPage)
                            }
                        } finally {
                            pdf.closeSafely()
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Exception) {
                    }
                }
            }

            ebookDao.insertEbook(
                EbookEntity(
                    uuid = UUID.randomUUID().toString(),
                    title = title,
                    author = author,
                    format = format,
                    sourceType = sourceType,
                    sourceUri = resolvedUri,
                    displayFileName = safeName,
                    fileSizeBytes = fileSize,
                    totalPagesOrChapters = totalUnits,
                    coverCacheKey = coverKey,
                    addedAt = System.currentTimeMillis()
                )
            )
            added++
        }

        added to warnings
    }

    suspend fun openReaderDocument(ebookId: Long): LoadedReaderDocument = withContext(Dispatchers.IO) {
        val book = ebookDao.getEbookById(ebookId)
            ?: throw IOException("E-kitap kaydı bulunamadı.")
        when (book.format) {
            EbookFormat.EPUB -> {
                val parsed = EpubSecurityParser.parseFromUri(context, book.sourceUri)
                val units = parsed.spinePaths.size.coerceAtLeast(1)
                updateMetadataAndCover(
                    ebookId = book.id,
                    title = parsed.title,
                    author = parsed.author,
                    totalUnits = units,
                    coverBytes = parsed.coverBytes
                )
                LoadedReaderDocument(
                    ebook = book,
                    parsedEpub = parsed,
                    resolvedTitle = parsed.title?.takeIf { it.isNotBlank() } ?: book.title,
                    resolvedTotalUnits = units
                )
            }
            EbookFormat.PDF -> {
                val reader = SafePdfReader.open(context, book.sourceUri)
                val units = reader.pageCount.coerceAtLeast(1)
                try {
                    val coverBytes = if (book.coverCacheKey == null) {
                        val bmp = reader.renderPage(0, 420)
                        if (bmp != null) coverCache.saveDownsampledBitmap(bmp) else null
                    } else {
                        null
                    }
                    if (coverBytes != null && book.coverCacheKey == null) {
                        val latest = ebookDao.getEbookById(book.id) ?: book
                        ebookDao.updateEbook(
                            latest.copy(
                                totalPagesOrChapters = units,
                                coverCacheKey = coverBytes
                            )
                        )
                    } else {
                        updateMetadataAndCover(book.id, null, null, units, null)
                    }
                } catch (ce: CancellationException) {
                    reader.closeSafely()
                    throw ce
                }
                LoadedReaderDocument(
                    ebook = book,
                    pdfReader = reader,
                    resolvedTitle = book.title,
                    resolvedTotalUnits = units
                )
            }
            EbookFormat.TXT -> {
                val pages = SafeTxtReader.loadPages(context, book.sourceUri)
                val units = pages.size.coerceAtLeast(1)
                updateMetadataAndCover(book.id, null, null, units, null)
                LoadedReaderDocument(
                    ebook = book,
                    txtPages = pages,
                    resolvedTitle = book.title,
                    resolvedTotalUnits = units
                )
            }
            else -> throw IOException("Desteklenmeyen e-kitap formatı.")
        }
    }

    /**
     * Backfills missing covers/metadata for already-imported e-books (e.g., upgraded from v1.0.0)
     * without disturbing any reading progress or user data.
     */
    suspend fun backfillMissingCovers() = withContext(Dispatchers.IO) {
        val books = ebookDao.getAllEbooks()
        for (book in books) {
            if (book.coverCacheKey != null || book.isMissingFile) continue
            if (!uriManager.isUriAccessible(book.sourceUri)) continue
            when (book.format) {
                EbookFormat.EPUB -> {
                    try {
                        val parsed = EpubSecurityParser.parseFromUri(context, book.sourceUri)
                        val key = coverCache.saveDownsampledCover(parsed.coverBytes)
                        if (key != null || parsed.spinePaths.size != book.totalPagesOrChapters) {
                            val latest = ebookDao.getEbookById(book.id) ?: continue
                            ebookDao.updateEbook(
                                latest.copy(
                                    title = parsed.title?.takeIf { it.isNotBlank() }?.take(160) ?: latest.title,
                                    author = parsed.author?.takeIf { it.isNotBlank() }?.take(120) ?: latest.author,
                                    totalPagesOrChapters = parsed.spinePaths.size.coerceAtLeast(latest.totalPagesOrChapters),
                                    coverCacheKey = key ?: latest.coverCacheKey
                                )
                            )
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Exception) {
                    }
                }
                EbookFormat.PDF -> {
                    try {
                        val pdf = SafePdfReader.open(context, book.sourceUri)
                        try {
                            val firstPage = pdf.renderPage(0, 420)
                            val key = firstPage?.let { coverCache.saveDownsampledBitmap(it) }
                            if (key != null || pdf.pageCount != book.totalPagesOrChapters) {
                                val latest = ebookDao.getEbookById(book.id) ?: continue
                                ebookDao.updateEbook(
                                    latest.copy(
                                        totalPagesOrChapters = pdf.pageCount.coerceAtLeast(latest.totalPagesOrChapters),
                                        coverCacheKey = key ?: latest.coverCacheKey
                                    )
                                )
                            }
                        } finally {
                            pdf.closeSafely()
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    suspend fun saveReadingProgress(
        ebookId: Long,
        pageOrChapter: Int,
        scrollOffset: Int,
        totalPagesOrChapters: Int
    ) = withContext(Dispatchers.IO) {
        val current = ebookDao.getEbookById(ebookId) ?: return@withContext
        val safeTotal = totalPagesOrChapters.coerceAtLeast(1)
        val clampedPage = pageOrChapter.coerceIn(0, safeTotal - 1)
        val percent = (((clampedPage + 1).toFloat() / safeTotal.toFloat()) * 100f).coerceIn(0f, 100f)
        if (current.totalPagesOrChapters != safeTotal) {
            ebookDao.updateEbook(
                current.copy(
                    totalPagesOrChapters = safeTotal,
                    currentPageOrChapter = clampedPage,
                    currentScrollOffset = scrollOffset.coerceAtLeast(0),
                    progressPercent = percent,
                    lastReadAt = System.currentTimeMillis()
                )
            )
        } else {
            ebookDao.saveReadingProgress(
                ebookId = ebookId,
                pageOrChapter = clampedPage,
                scrollOffset = scrollOffset.coerceAtLeast(0),
                progressPercent = percent,
                lastReadAt = System.currentTimeMillis()
            )
        }
    }

    suspend fun updateMetadataAndCover(
        ebookId: Long,
        title: String?,
        author: String?,
        totalUnits: Int?,
        coverBytes: ByteArray?
    ) = withContext(Dispatchers.IO) {
        val current = ebookDao.getEbookById(ebookId) ?: return@withContext
        val newCoverKey = if (current.coverCacheKey == null && coverBytes != null) {
            coverCache.saveDownsampledCover(coverBytes)
        } else {
            current.coverCacheKey
        }
        ebookDao.updateEbook(
            current.copy(
                title = title?.takeIf { it.isNotBlank() }?.take(160) ?: current.title,
                author = author?.takeIf { it.isNotBlank() }?.take(120) ?: current.author,
                totalPagesOrChapters = totalUnits?.coerceAtLeast(1) ?: current.totalPagesOrChapters,
                coverCacheKey = newCoverKey
            )
        )
    }

    suspend fun removeEbook(ebookId: Long) = withContext(Dispatchers.IO) {
        val book = ebookDao.getEbookById(ebookId) ?: return@withContext
        coverCache.deleteCover(book.coverCacheKey)
        if (book.sourceType == FileSourceType.APP_COPY) {
            fileImporter.deleteInternalCopyIfOwned(book.sourceUri)
        }
        ebookDao.deleteEbookById(ebookId)
        if (book.sourceType == FileSourceType.SAF_LINK) {
            if (ebookDao.countSafEbooksWithUri(book.sourceUri) == 0) {
                uriManager.releaseReadPermission(Uri.parse(book.sourceUri))
            }
        }
    }

    suspend fun addBookmark(
        ebookId: Long,
        chapterOrPage: Int,
        scrollOffset: Int,
        label: String
    ): Long = withContext(Dispatchers.IO) {
        ebookDao.insertBookmark(
            EbookBookmarkEntity(
                ebookId = ebookId,
                chapterOrPage = chapterOrPage.coerceAtLeast(0),
                scrollOffset = scrollOffset.coerceAtLeast(0),
                label = label.trim().ifEmpty { "Yer İmi" }.take(120),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteBookmark(bookmarkId: Long) = withContext(Dispatchers.IO) {
        ebookDao.deleteBookmarkById(bookmarkId)
    }

    suspend fun verifyAccessibility(): Int = withContext(Dispatchers.IO) {
        var missing = 0
        ebookDao.getAllEbooks().forEach { book ->
            val ok = uriManager.isUriAccessible(book.sourceUri)
            if (book.isMissingFile != !ok) {
                ebookDao.setMissingFlag(book.id, !ok)
            }
            if (!ok) missing++
        }
        missing
    }

    suspend fun relinkEbook(ebookId: Long, newUri: Uri, importMode: ImportMode): Result<Unit> =
        withContext(Dispatchers.IO) {
            val meta = uriManager.inspectDocument(newUri)
            val safeName = SafeFileImporter.sanitizeDisplayName(meta.displayName)
            if (importMode == ImportMode.APP_COPY) {
                return@withContext try {
                    val copied = fileImporter.copyFromSaf(
                        sourceUri = newUri,
                        rawDisplayName = safeName,
                        expectedSizeBytes = meta.sizeBytes,
                        category = SafeFileImporter.TargetCategory.EBOOK
                    )
                    ebookDao.relinkEbook(
                        ebookId = ebookId,
                        newUri = copied.fileUri,
                        newSourceType = FileSourceType.APP_COPY,
                        displayName = copied.sanitizedDisplayName,
                        fileSize = copied.bytesCopied
                    )
                    return@withContext Result.success(Unit)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Result.failure(e)
                }
            } else {
                val grant = uriManager.takeReadPermission(newUri)
                if (grant.isFailure) {
                    return@withContext Result.failure(grant.exceptionOrNull() ?: IllegalStateException("İzin alınamadı"))
                }
                ebookDao.relinkEbook(
                    ebookId = ebookId,
                    newUri = newUri.toString(),
                    newSourceType = FileSourceType.SAF_LINK,
                    displayName = safeName,
                    fileSize = meta.sizeBytes.coerceAtLeast(0L)
                )
                Result.success(Unit)
            }
        }

    suspend fun revokeAccessForEbook(ebookId: Long) = withContext(Dispatchers.IO) {
        val book = ebookDao.getEbookById(ebookId) ?: return@withContext
        if (book.sourceType == FileSourceType.SAF_LINK) {
            ebookDao.setMissingFlag(book.id, true)
            uriManager.releaseReadPermission(Uri.parse(book.sourceUri))
        }
    }

    private fun detectFormat(fileName: String, mimeType: String?): String? {
        val lower = fileName.lowercase()
        val mime = mimeType?.lowercase().orEmpty()
        return when {
            lower.endsWith(".epub") || mime.contains("epub") -> EbookFormat.EPUB
            lower.endsWith(".pdf") || mime == "application/pdf" -> EbookFormat.PDF
            lower.endsWith(".txt") || mime == "text/plain" -> EbookFormat.TXT
            else -> null
        }
    }

    private fun stripExtension(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) else name
    }
}
