package io.github.qwertyklave.readmc.core.security

import android.content.Context
import android.net.Uri
import android.os.StatFs
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Handles secure streaming copy of SAF documents into app-private storage (`filesDir`).
 * Security invariants:
 * - Destination filenames are strictly UUID-based; user-controlled display names are NEVER
 *   concatenated into filesystem paths.
 * - Free disk space is checked via [StatFs] before copying.
 * - Copy supports cancellation and cleans up partial files on failure/cancel.
 * - Deleting an app-copied file checks canonical containment inside the app directory.
 */
class SafeFileImporter(
    private val context: Context,
    private val availableBytesProvider: () -> Long = {
        StatFs(context.filesDir.absolutePath).availableBytes
    }
) {

    enum class TargetCategory(val dirName: String) {
        AUDIO("imported_audio"),
        EBOOK("imported_ebooks")
    }

    data class CopyResult(
        val fileUri: String,
        val absolutePath: String,
        val bytesCopied: Long,
        val sanitizedDisplayName: String
    )

    class InsufficientStorageException(
        val requiredBytes: Long,
        val availableBytes: Long
    ) : IOException("Yetersiz depolama alanı.")

    fun getCategoryDir(category: TargetCategory): File {
        return File(context.filesDir, category.dirName).apply {
            if (!exists()) mkdirs()
        }
    }

    fun getAvailableBytes(): Long = availableBytesProvider()

    fun calculateInternalImportUsageBytes(): Long {
        return TargetCategory.entries.sumOf { cat ->
            val dir = getCategoryDir(cat)
            dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }
    }

    suspend fun copyFromSaf(
        sourceUri: Uri,
        rawDisplayName: String,
        expectedSizeBytes: Long,
        category: TargetCategory,
        onProgress: (bytesCopied: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): CopyResult = withContext(Dispatchers.IO) {
        val safeDisplayName = sanitizeDisplayName(rawDisplayName)
        val safeExtension = extractSafeExtension(safeDisplayName)

        if (expectedSizeBytes > 0) {
            val available = getAvailableBytes()
            val requiredWithBuffer = expectedSizeBytes + MIN_FREE_BUFFER_BYTES
            if (available < requiredWithBuffer) {
                throw InsufficientStorageException(requiredWithBuffer, available)
            }
        }

        val targetDir = getCategoryDir(category)
        val internalFileName = if (safeExtension.isNotEmpty()) {
            "${UUID.randomUUID()}.$safeExtension"
        } else {
            UUID.randomUUID().toString()
        }
        val destFile = File(targetDir, internalFileName)
        verifyContainment(targetDir, destFile)

        var totalCopied = 0L
        try {
            val inputStream = context.contentResolver.openInputStream(sourceUri)
                ?: throw IOException("Dosya akışı açılamadı.")

            inputStream.use { input ->
                FileOutputStream(destFile).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        if (totalCopied + read > MAX_SINGLE_IMPORT_BYTES) {
                            throw IOException("Dosya boyutu güvenlik sınırını aşıyor.")
                        }
                        output.write(buffer, 0, read)
                        totalCopied += read
                        onProgress(totalCopied, expectedSizeBytes)
                    }
                    output.fd.sync()
                }
            }

            CopyResult(
                fileUri = Uri.fromFile(destFile).toString(),
                absolutePath = destFile.absolutePath,
                bytesCopied = totalCopied,
                sanitizedDisplayName = safeDisplayName
            )
        } catch (ce: CancellationException) {
            destFile.delete()
            throw ce
        } catch (t: Throwable) {
            destFile.delete()
            throw t
        }
    }

    fun deleteInternalCopyIfOwned(sourceUriString: String): Boolean {
        return try {
            val uri = Uri.parse(sourceUriString)
            if (uri.scheme != "file") return false
            val rawPath = uri.path ?: return false
            val targetFile = File(rawPath)
            val canonicalTarget = targetFile.canonicalFile
            val isInsideAllowedDir = TargetCategory.entries.any { cat ->
                val base = getCategoryDir(cat).canonicalFile
                canonicalTarget.path.startsWith(base.path + File.separator)
            }
            if (isInsideAllowedDir && canonicalTarget.exists() && canonicalTarget.isFile) {
                canonicalTarget.delete()
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private const val MIN_FREE_BUFFER_BYTES = 32L * 1024L * 1024L // 32 MB safety cushion
        private const val MAX_SINGLE_IMPORT_BYTES = 4L * 1024L * 1024L * 1024L // 4 GB

        fun sanitizeDisplayName(rawName: String): String {
            val trimmed = rawName
                .replace('\\', '_')
                .replace('/', '_')
                .replace("\u0000", "")
                .replace("..", "_")
                .trim()
            return trimmed.ifEmpty { "Adsız Kitap" }.take(180)
        }

        fun extractSafeExtension(displayName: String): String {
            val dotIdx = displayName.lastIndexOf('.')
            if (dotIdx <= 0 || dotIdx == displayName.length - 1) return ""
            val ext = displayName.substring(dotIdx + 1).lowercase()
            return ext.filter { it in 'a'..'z' || it in '0'..'9' }.take(8)
        }

        private fun verifyContainment(parentDir: File, childFile: File) {
            val parentCanonical = parentDir.canonicalPath
            val childCanonical = childFile.canonicalPath
            if (!childCanonical.startsWith(parentCanonical + File.separator)) {
                throw SecurityException("Path traversal blocked.")
            }
        }
    }
}
