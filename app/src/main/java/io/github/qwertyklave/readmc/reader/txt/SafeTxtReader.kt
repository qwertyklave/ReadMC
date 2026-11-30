package io.github.qwertyklave.readmc.reader.txt

import android.content.Context
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Size-guarded plain-text reader with UTF-8 + Turkish Windows-1254 fallback
 * and deterministic page chunking.
 */
object SafeTxtReader {

    private const val MAX_TXT_SIZE_BYTES = 25 * 1024 * 1024 // 25 MB
    private const val CHARS_PER_PAGE = 2200

    fun loadPages(context: Context, uriString: String): List<String> {
        val uri = Uri.parse(uriString)
        val input = if (uri.scheme == "file") {
            val path = uri.path ?: throw IOException("Geçersiz metin dosyası yolu.")
            File(path).inputStream()
        } else {
            context.contentResolver.openInputStream(uri)
                ?: throw IOException("Metin dosyası açılamadı.")
        }

        val bytes = input.use { stream ->
            val baos = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val read = stream.read(buf)
                if (read == -1) break
                total += read
                if (total > MAX_TXT_SIZE_BYTES) {
                    throw IOException("Metin dosyası güvenlik boyut sınırını (25 MB) aşıyor.")
                }
                baos.write(buf, 0, read)
            }
            baos.toByteArray()
        }

        val text = decodeTextSafely(bytes)
        if (text.isBlank()) return listOf("")
        return paginateText(text)
    }

    private fun decodeTextSafely(bytes: ByteArray): String {
        val utf8Decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            utf8Decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: Exception) {
            try {
                String(bytes, Charset.forName("windows-1254"))
            } catch (_: Exception) {
                String(bytes, Charsets.UTF_8)
            }
        }
    }

    private fun paginateText(text: String): List<String> {
        val pages = mutableListOf<String>()
        var cursor = 0
        while (cursor < text.length) {
            val tentativeEnd = (cursor + CHARS_PER_PAGE).coerceAtMost(text.length)
            var splitAt = tentativeEnd
            if (tentativeEnd < text.length) {
                val newlineBreak = text.lastIndexOf('\n', tentativeEnd)
                if (newlineBreak > cursor + (CHARS_PER_PAGE / 2)) {
                    splitAt = newlineBreak + 1
                } else {
                    val spaceBreak = text.lastIndexOf(' ', tentativeEnd)
                    if (spaceBreak > cursor + (CHARS_PER_PAGE / 2)) {
                        splitAt = spaceBreak + 1
                    }
                }
            }
            pages.add(text.substring(cursor, splitAt))
            cursor = splitAt
        }
        return pages
    }
}
