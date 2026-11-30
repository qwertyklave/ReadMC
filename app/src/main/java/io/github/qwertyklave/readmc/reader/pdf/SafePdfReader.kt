package io.github.qwertyklave.readmc.reader.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import java.io.Closeable
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * OOM-safe wrapper around Android platform [PdfRenderer].
 * Caps page dimensions and keeps an in-memory LRU cache of max 3 rendered pages.
 */
class SafePdfReader private constructor(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer
) : Closeable {

    val pageCount: Int get() = renderer.pageCount
    private val mutex = Mutex()

    private val pageCache = object : LruCache<Int, Bitmap>(3) {
        override fun sizeOf(key: Int, value: Bitmap): Int = 1
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (pageIndex < 0 || pageIndex >= pageCount) return@withContext null
        pageCache.get(pageIndex)?.let { if (!it.isRecycled) return@withContext it }

        mutex.withLock {
            pageCache.get(pageIndex)?.let { if (!it.isRecycled) return@withLock it }
            try {
                renderer.openPage(pageIndex).use { page ->
                    val safeWidth = targetWidthPx.coerceIn(320, MAX_RENDER_WIDTH_PX)
                    val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                    val safeHeight = (safeWidth * aspect).toInt().coerceIn(320, MAX_RENDER_HEIGHT_PX)

                    val bitmap = Bitmap.createBitmap(safeWidth, safeHeight, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    canvas.drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    pageCache.put(pageIndex, bitmap)
                    bitmap
                }
            } catch (_: OutOfMemoryError) {
                pageCache.evictAll()
                null
            } catch (_: Exception) {
                null
            }
        }
    }

    override fun close() {
        pageCache.evictAll()
        try {
            renderer.close()
        } catch (_: Exception) {
        }
        try {
            pfd.close()
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val MAX_RENDER_WIDTH_PX = 1440
        private const val MAX_RENDER_HEIGHT_PX = 2560

        fun open(context: Context, uriString: String): SafePdfReader {
            val uri = Uri.parse(uriString)
            val pfd = if (uri.scheme == "file") {
                val path = uri.path ?: throw IOException("Geçersiz PDF yolu.")
                ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
            } else {
                context.contentResolver.openFileDescriptor(uri, "r")
                    ?: throw IOException("PDF dosyası açılamadı.")
            }

            return try {
                val renderer = PdfRenderer(pfd)
                if (renderer.pageCount <= 0) {
                    renderer.close()
                    pfd.close()
                    throw IOException("PDF boş veya okunamadı.")
                }
                SafePdfReader(pfd, renderer)
            } catch (t: Throwable) {
                try {
                    pfd.close()
                } catch (_: Exception) {
                }
                throw IOException("Bu PDF dosyası okunamadı (bozuk veya şifreli olabilir).", t)
            }
        }
    }
}
