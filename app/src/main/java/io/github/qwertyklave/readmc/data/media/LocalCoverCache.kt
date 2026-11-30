package io.github.qwertyklave.readmc.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Offline-only, OOM-safe cover artwork cache and audio metadata extractor.
 * Never touches the network and enforces downsampled decoding (`max 512px`).
 */
class LocalCoverCache(private val context: Context) {

    data class AudioMetadata(
        val title: String?,
        val artist: String?,
        val album: String?,
        val durationMs: Long,
        val embeddedCoverBytes: ByteArray?
    )

    private val memoryCache = object : LruCache<String, Bitmap>(MAX_MEMORY_CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    private fun coversDir(): File {
        return File(context.filesDir, "covers").apply {
            if (!exists()) mkdirs()
        }
    }

    fun calculateTotalDiskUsageBytes(): Long {
        return coversDir().listFiles()?.sumOf { it.length() } ?: 0L
    }

    suspend fun extractAudioMetadata(uri: Uri): AudioMetadata = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            if (uri.scheme == "file") {
                val path = uri.path
                if (path != null) retriever.setDataSource(path)
                else retriever.setDataSource(context, uri)
            } else {
                retriever.setDataSource(context, uri)
            }
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.trim()?.takeIf { it.isNotEmpty() }
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.trim()?.takeIf { it.isNotEmpty() }
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                    ?.trim()?.takeIf { it.isNotEmpty() }
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.trim()?.takeIf { it.isNotEmpty() }
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val art = retriever.embeddedPicture
            AudioMetadata(
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs,
                embeddedCoverBytes = art
            )
        } catch (_: Exception) {
            AudioMetadata(null, null, null, 0L, null)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    suspend fun saveDownsampledCover(rawBytes: ByteArray?): String? = withContext(Dispatchers.IO) {
        if (rawBytes == null || rawBytes.isEmpty()) return@withContext null
        val bitmap = decodeDownsampled(rawBytes, MAX_COVER_DIMENSION_PX) ?: return@withContext null
        val key = UUID.randomUUID().toString()
        val file = File(coversDir(), "$key.png")
        try {
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 90, out)
            }
            memoryCache.put(key, bitmap)
            key
        } catch (_: Exception) {
            file.delete()
            null
        }
    }

    suspend fun saveDownsampledBitmap(source: Bitmap): String? = withContext(Dispatchers.IO) {
        val stream = ByteArrayOutputStream()
        source.compress(Bitmap.CompressFormat.PNG, 90, stream)
        saveDownsampledCover(stream.toByteArray())
    }

    suspend fun loadCoverBitmap(cacheKey: String?): Bitmap? {
        if (cacheKey.isNullOrBlank()) return null
        memoryCache.get(cacheKey)?.let { return it }
        return withContext(Dispatchers.IO) {
            val safeKey = cacheKey.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
            if (safeKey.isEmpty()) return@withContext null
            val file = File(coversDir(), "$safeKey.png")
            if (!file.exists()) return@withContext null
            val bytes = try {
                file.readBytes()
            } catch (_: Exception) {
                return@withContext null
            }
            decodeDownsampled(bytes, MAX_COVER_DIMENSION_PX)?.also { bmp ->
                memoryCache.put(cacheKey, bmp)
            }
        }
    }

    fun loadCoverBytesSync(cacheKey: String?): ByteArray? {
        if (cacheKey.isNullOrBlank()) return null
        val safeKey = cacheKey.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
        if (safeKey.isEmpty()) return null
        val file = File(coversDir(), "$safeKey.png")
        return if (file.exists() && file.length() <= 512 * 1024) {
            try {
                file.readBytes()
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
    }

    fun deleteCover(cacheKey: String?) {
        if (cacheKey.isNullOrBlank()) return
        memoryCache.remove(cacheKey)
        val safeKey = cacheKey.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
        if (safeKey.isNotEmpty()) {
            File(coversDir(), "$safeKey.png").delete()
        }
    }

    private fun decodeDownsampled(bytes: ByteArray, maxDim: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        val width = boundsOpts.outWidth
        val height = boundsOpts.outHeight
        if (width <= 0 || height <= 0) return null

        var inSampleSize = 1
        while (width / inSampleSize > maxDim || height / inSampleSize > maxDim) {
            inSampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            this.inPreferredConfig = Bitmap.Config.RGB_565
        }
        return try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    companion object {
        private const val MAX_MEMORY_CACHE_KB = 8 * 1024 // 8 MB max cover cache
        private const val MAX_COVER_DIMENSION_PX = 512
    }
}
