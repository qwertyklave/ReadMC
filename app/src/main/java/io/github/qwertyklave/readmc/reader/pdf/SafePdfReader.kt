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
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Thread-safe, OOM-safe wrapper around Android platform [PdfRenderer].
 * Serializes all native libpdfium calls onto a single dispatcher thread so concurrent
 * renders and closes can never trigger native use-after-free crashes.
 */
class SafePdfReader private constructor(
    val pageCount: Int,
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
    private val stagedTempFile: File?
) : Closeable {

    @Volatile
    private var closeRequested = false
    private var closedOnPdfThread = false

    private val pageCache = object : LruCache<String, Bitmap>(MAX_CACHED_PAGES) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap? {
        if (closeRequested || pageIndex !in 0 until pageCount) return null
        val safeWidth = targetWidthPx.coerceIn(320, MAX_RENDER_WIDTH_PX)
        val cacheKey = "$pageIndex@$safeWidth"

        synchronized(pageCache) {
            pageCache.get(cacheKey)?.let { cached ->
                if (!cached.isRecycled) return cached
            }
        }

        return withContext(pdfSerialDispatcher) {
            if (closeRequested || closedOnPdfThread || pageIndex !in 0 until pageCount) {
                return@withContext null
            }
            synchronized(pageCache) {
                pageCache.get(cacheKey)?.let { cached ->
                    if (!cached.isRecycled) return@withContext cached
                }
            }
            try {
                renderer.openPage(pageIndex).use { page ->
                    val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                    val safeHeight = (safeWidth * aspect).toInt().coerceIn(320, MAX_RENDER_HEIGHT_PX)

                    val bitmap = Bitmap.createBitmap(safeWidth, safeHeight, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    canvas.drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    synchronized(pageCache) {
                        pageCache.put(cacheKey, bitmap)
                    }
                    bitmap
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: OutOfMemoryError) {
                synchronized(pageCache) {
                    pageCache.evictAll()
                }
                null
            } catch (_: Throwable) {
                null
            }
        }
    }

    suspend fun closeSafely() {
        closeRequested = true
        withContext(NonCancellable + pdfSerialDispatcher) {
            closeInternal()
        }
    }

    override fun close() {
        closeRequested = true
        pdfCleanupScope.launch {
            closeInternal()
        }
    }

    private fun closeInternal() {
        if (closedOnPdfThread) return
        closedOnPdfThread = true
        synchronized(pageCache) {
            // Do NOT call bitmap.recycle(): Compose Image may still draw a released frame.
            pageCache.evictAll()
        }
        try {
            renderer.close()
        } catch (_: Throwable) {
        }
        try {
            pfd.close()
        } catch (_: Throwable) {
        }
        try {
            stagedTempFile?.delete()
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val MAX_RENDER_WIDTH_PX = 1600
        private const val MAX_RENDER_HEIGHT_PX = 2880
        private const val MAX_CACHED_PAGES = 4
        private const val MAX_PDF_BYTES = 250L * 1024L * 1024L
        private const val STALE_TEMP_AGE_MS = 60L * 60L * 1000L

        @OptIn(ExperimentalCoroutinesApi::class)
        private val pdfSerialDispatcher = Dispatchers.IO.limitedParallelism(1)
        private val pdfCleanupScope = CoroutineScope(SupervisorJob() + pdfSerialDispatcher)

        suspend fun open(context: Context, uriString: String): SafePdfReader = withContext(pdfSerialDispatcher) {
            val uri = Uri.parse(uriString)
            var directPfd: ParcelFileDescriptor? = null
            var stagedFile: File? = null
            var renderer: PdfRenderer? = null
            var permissionDenied = false

            try {
                directPfd = if (uri.scheme == "file") {
                    val path = uri.path ?: throw IOException("Geçersiz PDF yolu.")
                    ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
                } else {
                    try {
                        context.contentResolver.openFileDescriptor(uri, "r")
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: SecurityException) {
                        permissionDenied = true
                        null
                    } catch (_: Throwable) {
                        null
                    }
                }

                if (permissionDenied) {
                    throw IOException("Dosya erişim izni sona ermiş veya dosya taşınmış. Kitap menüsünden yeniden bağlayın.")
                }

                if (directPfd != null) {
                    try {
                        renderer = PdfRenderer(directPfd)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        try {
                            directPfd.close()
                        } catch (_: Throwable) {
                        }
                        directPfd = null
                        if (uri.scheme != "content") {
                            throw t
                        }
                    }
                }

                if (renderer == null && uri.scheme == "content") {
                    stagedFile = stageContentPdfToTemp(context, uri)
                    directPfd = ParcelFileDescriptor.open(stagedFile, ParcelFileDescriptor.MODE_READ_ONLY)
                    renderer = PdfRenderer(directPfd)
                }

                val activeRenderer = renderer ?: throw IOException("PDF dosyası açılamadı.")
                val activePfd = directPfd ?: throw IOException("PDF tanımlayıcısı açılamadı.")
                val count = activeRenderer.pageCount
                if (count <= 0) {
                    try {
                        activeRenderer.close()
                    } catch (_: Throwable) {
                    }
                    try {
                        activePfd.close()
                    } catch (_: Throwable) {
                    }
                    stagedFile?.delete()
                    throw IOException("PDF boş veya okunamadı.")
                }

                SafePdfReader(
                    pageCount = count,
                    pfd = activePfd,
                    renderer = activeRenderer,
                    stagedTempFile = stagedFile
                )
            } catch (ce: CancellationException) {
                try {
                    renderer?.close()
                } catch (_: Throwable) {
                }
                try {
                    directPfd?.close()
                } catch (_: Throwable) {
                }
                stagedFile?.delete()
                throw ce
            } catch (t: Throwable) {
                try {
                    renderer?.close()
                } catch (_: Throwable) {
                }
                try {
                    directPfd?.close()
                } catch (_: Throwable) {
                }
                stagedFile?.delete()
                if (t is SecurityException) {
                    throw IOException("Dosya erişim izni sona ermiş veya dosya taşınmış. Kitap menüsünden yeniden bağlayın.", t)
                }
                if (t is FileNotFoundException) {
                    throw IOException("PDF dosyası cihazda bulunamadı veya taşınmış.", t)
                }
                if (t is IOException) throw t
                throw IOException("Bu PDF dosyası okunamadı (bozuk veya şifreli olabilir).", t)
            }
        }

        private fun stageContentPdfToTemp(context: Context, uri: Uri): File {
            val stageDir = File(context.cacheDir, "pdf_stage").apply {
                if (!exists()) mkdirs()
            }
            cleanupStaleStagedFiles(stageDir)

            val tempFile = File(stageDir, "${UUID.randomUUID()}.pdf")
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IOException("PDF akışı açılamadı.")

            return try {
                input.use { stream ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var totalBytes = 0L
                        while (true) {
                            val read = stream.read(buffer)
                            if (read == -1) break
                            totalBytes += read
                            if (totalBytes > MAX_PDF_BYTES) {
                                throw IOException("PDF dosyası boyut sınırını (250 MB) aşıyor.")
                            }
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }
                tempFile
            } catch (ce: CancellationException) {
                tempFile.delete()
                throw ce
            } catch (t: Throwable) {
                tempFile.delete()
                throw t
            }
        }

        private fun cleanupStaleStagedFiles(stageDir: File) {
            val now = System.currentTimeMillis()
            stageDir.listFiles()?.forEach { file ->
                if (now - file.lastModified() > STALE_TEMP_AGE_MS) {
                    file.delete()
                }
            }
        }
    }
}
