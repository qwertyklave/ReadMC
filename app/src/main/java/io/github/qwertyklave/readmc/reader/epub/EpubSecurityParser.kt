package io.github.qwertyklave.readmc.reader.epub

import android.content.Context
import android.net.Uri
import io.github.qwertyklave.readmc.data.preferences.ReaderFontType
import io.github.qwertyklave.readmc.data.preferences.ReaderThemeMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Document
import org.w3c.dom.Element

/**
 * Security-hardened EPUB (ZIP) parser.
 * Protects against:
 * - Zip-slip (rejects `..`, `\`, leading `/`, null bytes, canonical escapes)
 * - Zip-bomb (counts ACTUAL decompressed bytes; enforces entry count, single entry, and total caps)
 * - XXE / DTD entity expansion (disables DOCTYPE and external entities in XML parser)
 * - Corrupted/oversized archives (typed [EpubSecurityException] without crashing)
 */
object EpubSecurityParser {

    const val MAX_ENTRIES = 2000
    const val MAX_SINGLE_ENTRY_BYTES = 15 * 1024 * 1024 // 15 MB
    const val MAX_TOTAL_UNCOMPRESSED_BYTES = 100L * 1024L * 1024L // 100 MB
    const val VIRTUAL_HOST = "readmc.local"
    const val VIRTUAL_ORIGIN = "https://$VIRTUAL_HOST"

    class EpubSecurityException(message: String, cause: Throwable? = null) : IOException(message, cause)

    data class TocItem(
        val title: String,
        val chapterIndex: Int
    )

    data class ParsedEbook(
        val title: String?,
        val author: String?,
        val coverBytes: ByteArray?,
        val spinePaths: List<String>,
        val toc: List<TocItem>,
        val entries: Map<String, ByteArray>
    )

    fun parseFromUri(context: Context, uriString: String): ParsedEbook {
        val uri = Uri.parse(uriString)
        val inputStream = if (uri.scheme == "file") {
            val path = uri.path ?: throw EpubSecurityException("Geçersiz dosya yolu.")
            File(path).inputStream()
        } else {
            context.contentResolver.openInputStream(uri)
                ?: throw EpubSecurityException("EPUB dosyası açılamadı.")
        }
        return inputStream.use { parse(it) }
    }

    fun parse(rawStream: InputStream): ParsedEbook {
        val entries = LinkedHashMap<String, ByteArray>()
        var totalBytes = 0L
        var entryCount = 0

        try {
            ZipInputStream(rawStream).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (entry.isDirectory) {
                        zis.closeEntry()
                        continue
                    }

                    entryCount++
                    if (entryCount > MAX_ENTRIES) {
                        throw EpubSecurityException("EPUB arşivinde izin verilenden fazla dosya var (>$MAX_ENTRIES).")
                    }

                    val normalizedPath = normalizeAndValidateZipPath(entry.name)
                    val baos = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var entryBytes = 0

                    while (true) {
                        val read = zis.read(buffer)
                        if (read == -1) break
                        entryBytes += read
                        totalBytes += read
                        if (entryBytes > MAX_SINGLE_ENTRY_BYTES) {
                            throw EpubSecurityException("EPUB içindeki bir bileşen güvenlik boyut sınırını aşıyor.")
                        }
                        if (totalBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                            throw EpubSecurityException("EPUB açılmış toplam boyutu güvenlik sınırını aşıyor.")
                        }
                        baos.write(buffer, 0, read)
                    }

                    entries[normalizedPath] = baos.toByteArray()
                    zis.closeEntry()
                }
            }
        } catch (e: EpubSecurityException) {
            throw e
        } catch (e: Exception) {
            throw EpubSecurityException("Bu EPUB dosyası okunamadı veya bozuk.", e)
        }

        if (entries.isEmpty()) {
            throw EpubSecurityException("EPUB arşivi boş veya geçerli bir ZIP değil.")
        }

        val containerBytes = entries["META-INF/container.xml"]
            ?: throw EpubSecurityException("EPUB container.xml bulunamadı.")
        val opfPath = parseContainerOpfPath(containerBytes)
        val opfBytes = entries[opfPath]
            ?: throw EpubSecurityException("EPUB OPF paketi bulunamadı.")

        return parseOpfPackage(opfPath, opfBytes, entries)
    }

    fun normalizeAndValidateZipPath(rawName: String): String {
        if (rawName.isBlank() ||
            rawName.contains('\u0000') ||
            rawName.contains('\\') ||
            rawName.startsWith("/")
        ) {
            throw EpubSecurityException("Güvenlik ihlali: geçersiz arşiv yolu.")
        }
        val segments = rawName.split('/')
        val cleanSegments = mutableListOf<String>()
        for (seg in segments) {
            when {
                seg.isEmpty() || seg == "." -> Unit
                seg == ".." -> throw EpubSecurityException("Güvenlik ihlali: path traversal (zip-slip) engellendi.")
                else -> cleanSegments.add(seg)
            }
        }
        if (cleanSegments.isEmpty()) {
            throw EpubSecurityException("Boş arşiv yolu.")
        }
        val joined = cleanSegments.joinToString("/")
        val virtualRoot = File("/virtual_epub_root")
        val resolved = File(virtualRoot, joined)
        if (!resolved.canonicalPath.startsWith(virtualRoot.canonicalPath)) {
            throw EpubSecurityException("Güvenlik ihlali: arşiv yolu kök dışına çıkıyor.")
        }
        return joined
    }

    fun parseXmlSecurely(bytes: ByteArray): Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isXIncludeAware = false
            isExpandEntityReferences = false
            trySetFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            trySetFeature("http://xml.org/sax/features/external-general-entities", false)
            trySetFeature("http://xml.org/sax/features/external-parameter-entities", false)
            trySetFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        }
        return try {
            factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
        } catch (e: Exception) {
            throw EpubSecurityException("XML ayrıştırma güvenlik/biçim hatası.", e)
        }
    }

    private fun DocumentBuilderFactory.trySetFeature(name: String, value: Boolean) {
        try {
            setFeature(name, value)
        } catch (_: Exception) {
            // Android's Expat/DOM parser supports disallow-doctype-decl; ignore unsupported optional flags
        }
    }

    private fun parseContainerOpfPath(containerBytes: ByteArray): String {
        val doc = parseXmlSecurely(containerBytes)
        val rootfiles = doc.getElementsByTagName("rootfile")
        for (i in 0 until rootfiles.length) {
            val el = rootfiles.item(i) as? Element ?: continue
            val fullPath = el.getAttribute("full-path")
            if (fullPath.isNotBlank()) {
                return normalizeAndValidateZipPath(fullPath)
            }
        }
        throw EpubSecurityException("OPF full-path tanımı bulunamadı.")
    }

    private fun parseOpfPackage(
        opfPath: String,
        opfBytes: ByteArray,
        entries: Map<String, ByteArray>
    ): ParsedEbook {
        val doc = parseXmlSecurely(opfBytes)
        val opfDir = opfPath.substringBeforeLast('/', "")

        val title = findFirstTextByLocalName(doc, "title")
        val author = findFirstTextByLocalName(doc, "creator")

        val manifestById = HashMap<String, ManifestItem>()
        var coverIdFromMeta: String? = null
        var navHref: String? = null
        var ncxHref: String? = null

        val metaNodes = doc.getElementsByTagName("*")
        for (i in 0 until metaNodes.length) {
            val el = metaNodes.item(i) as? Element ?: continue
            val local = el.localName ?: el.tagName
            if (local == "meta" && el.getAttribute("name") == "cover") {
                coverIdFromMeta = el.getAttribute("content").takeIf { it.isNotBlank() }
            }
        }

        val itemNodes = doc.getElementsByTagName("*")
        var coverHref: String? = null
        for (i in 0 until itemNodes.length) {
            val el = itemNodes.item(i) as? Element ?: continue
            val local = el.localName ?: el.tagName
            if (local == "item") {
                val id = el.getAttribute("id")
                val href = el.getAttribute("href")
                val mediaType = el.getAttribute("media-type")
                val props = el.getAttribute("properties")
                if (id.isNotBlank() && href.isNotBlank()) {
                    val resolvedHref = resolveRelativePath(opfDir, href)
                    manifestById[id] = ManifestItem(id, resolvedHref, mediaType, props)
                    if (props.split(' ').contains("cover-image") || id == coverIdFromMeta) {
                        coverHref = resolvedHref
                    }
                    if (props.split(' ').contains("nav")) {
                        navHref = resolvedHref
                    }
                    if (mediaType == "application/x-dtbncx+xml") {
                        ncxHref = resolvedHref
                    }
                }
            }
        }

        val spinePaths = mutableListOf<String>()
        for (i in 0 until itemNodes.length) {
            val el = itemNodes.item(i) as? Element ?: continue
            val local = el.localName ?: el.tagName
            if (local == "itemref") {
                val idref = el.getAttribute("idref")
                val item = manifestById[idref]
                if (item != null && entries.containsKey(item.path)) {
                    spinePaths.add(item.path)
                }
            }
        }

        if (spinePaths.isEmpty()) {
            // Fallback to sorted XHTML/HTML entries
            spinePaths.addAll(
                entries.keys.filter { it.endsWith(".xhtml", true) || it.endsWith(".html", true) }.sorted()
            )
        }

        if (spinePaths.isEmpty()) {
            throw EpubSecurityException("EPUB içinde okunabilir bölüm bulunamadı.")
        }

        val toc = extractToc(
            spinePaths = spinePaths,
            navHref = navHref,
            ncxHref = ncxHref,
            entries = entries
        )

        val coverBytes = coverHref?.let { entries[it] }

        return ParsedEbook(
            title = title,
            author = author,
            coverBytes = coverBytes,
            spinePaths = spinePaths,
            toc = toc,
            entries = entries
        )
    }

    private fun extractToc(
        spinePaths: List<String>,
        navHref: String?,
        ncxHref: String?,
        entries: Map<String, ByteArray>
    ): List<TocItem> {
        val result = mutableListOf<TocItem>()
        if (ncxHref != null && entries.containsKey(ncxHref)) {
            val ncxDir = ncxHref.substringBeforeLast('/', "")
            try {
                val doc = parseXmlSecurely(entries[ncxHref]!!)
                val navPoints = doc.getElementsByTagName("*")
                for (i in 0 until navPoints.length) {
                    val el = navPoints.item(i) as? Element ?: continue
                    if ((el.localName ?: el.tagName) == "navPoint") {
                        val label = findFirstChildText(el, "text")
                        val src = findFirstChildAttr(el, "content", "src")
                        if (!label.isNullOrBlank() && !src.isNullOrBlank()) {
                            val cleanSrc = src.substringBefore('#')
                            val resolved = resolveRelativePath(ncxDir, cleanSrc)
                            val chIdx = spinePaths.indexOf(resolved)
                            if (chIdx >= 0) {
                                result.add(TocItem(label.trim(), chIdx))
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        if (result.isEmpty() && navHref != null && entries.containsKey(navHref)) {
            val navDir = navHref.substringBeforeLast('/', "")
            try {
                val doc = parseXmlSecurely(entries[navHref]!!)
                val links = doc.getElementsByTagName("*")
                for (i in 0 until links.length) {
                    val el = links.item(i) as? Element ?: continue
                    if ((el.localName ?: el.tagName) == "a") {
                        val href = el.getAttribute("href").substringBefore('#')
                        val label = el.textContent?.trim()
                        if (href.isNotBlank() && !label.isNullOrBlank()) {
                            val resolved = resolveRelativePath(navDir, href)
                            val chIdx = spinePaths.indexOf(resolved)
                            if (chIdx >= 0) {
                                result.add(TocItem(label, chIdx))
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        if (result.isEmpty()) {
            spinePaths.forEachIndexed { idx, _ ->
                result.add(TocItem("Bölüm ${idx + 1}", idx))
            }
        }
        return result.distinctBy { "${it.chapterIndex}:${it.title}" }
    }

    fun buildStyledChapterHtml(
        parsed: ParsedEbook,
        chapterIndex: Int,
        theme: ReaderThemeMode,
        fontType: ReaderFontType,
        fontSizeSp: Int,
        lineHeight: Float,
        marginDp: Int
    ): String {
        val safeIdx = chapterIndex.coerceIn(0, parsed.spinePaths.lastIndex)
        val path = parsed.spinePaths[safeIdx]
        val rawHtml = String(parsed.entries[path] ?: ByteArray(0), Charsets.UTF_8)

        val (bgHex, fgHex) = when (theme) {
            ReaderThemeMode.WHITE -> "#FFFFFF" to "#1A1C1E"
            ReaderThemeMode.SEPIA -> "#F4ECD8" to "#3E3022"
            ReaderThemeMode.BLACK -> "#000000" to "#FFFFFF"
            ReaderThemeMode.NIGHT_GREEN -> "#092328" to "#EAF4EE"
        }

        val fontFamilyCss = when (fontType) {
            ReaderFontType.SANS -> "'ReadMCInter', sans-serif"
            ReaderFontType.SERIF -> "'ReadMCMerriweather', serif"
        }

        val bodyContent = extractBodyInnerHtml(rawHtml)
        val csp = "default-src 'none'; style-src 'unsafe-inline' $VIRTUAL_ORIGIN; " +
            "img-src $VIRTUAL_ORIGIN data:; font-src $VIRTUAL_ORIGIN;"

        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8" />
              <meta http-equiv="Content-Security-Policy" content="$csp" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <style>
                @font-face {
                  font-family: 'ReadMCInter';
                  src: url('$VIRTUAL_ORIGIN/__fonts/inter.ttf');
                }
                @font-face {
                  font-family: 'ReadMCMerriweather';
                  src: url('$VIRTUAL_ORIGIN/__fonts/merriweather.ttf');
                }
                html, body {
                  margin: 0;
                  padding: ${marginDp}px;
                  background-color: $bgHex !important;
                  color: $fgHex !important;
                  font-family: $fontFamilyCss !important;
                  font-size: ${fontSizeSp}px !important;
                  line-height: $lineHeight !important;
                  word-wrap: break-word;
                  overflow-wrap: break-word;
                }
                p, div, span, li, blockquote, h1, h2, h3, h4 {
                  color: $fgHex !important;
                  font-family: $fontFamilyCss !important;
                }
                img {
                  max-width: 100% !important;
                  height: auto !important;
                }
                a {
                  color: #8BBB92;
                  text-decoration: none;
                  pointer-events: none;
                }
              </style>
            </head>
            <body>
              $bodyContent
            </body>
            </html>
        """.trimIndent()
    }

    private fun extractBodyInnerHtml(rawHtml: String): String {
        val cleaned = rawHtml
            .replace(Regex("(?is)<script[^>]*>.*?</script>"), "")
            .replace(Regex("(?is)<iframe[^>]*>.*?</iframe>"), "")
            .replace(Regex("(?is)<object[^>]*>.*?</object>"), "")
            .replace(Regex("(?is)on\\w+\\s*=\\s*\"[^\"]*\""), "")
            .replace(Regex("(?is)on\\w+\\s*=\\s*'[^']*'"), "")

        val bodyStart = cleaned.indexOf("<body", ignoreCase = true)
        if (bodyStart >= 0) {
            val openEnd = cleaned.indexOf('>', bodyStart)
            val bodyEnd = cleaned.lastIndexOf("</body>", ignoreCase = true)
            if (openEnd > bodyStart && bodyEnd > openEnd) {
                return cleaned.substring(openEnd + 1, bodyEnd)
            }
        }
        return cleaned
    }

    fun resolveRelativePath(baseDir: String, relativeHref: String): String {
        val decodedHref = try {
            URI(relativeHref.substringBefore('#')).path ?: relativeHref
        } catch (_: Exception) {
            relativeHref.substringBefore('#')
        }
        val combined = if (baseDir.isBlank()) decodedHref else "$baseDir/$decodedHref"
        return normalizeAndValidateZipPath(combined)
    }

    fun guessMimeType(path: String): String {
        val lower = path.lowercase()
        return when {
            lower.endsWith(".xhtml") || lower.endsWith(".html") -> "text/html"
            lower.endsWith(".css") -> "text/css"
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".gif") -> "image/gif"
            lower.endsWith(".svg") -> "image/svg+xml"
            lower.endsWith(".webp") -> "image/webp"
            lower.endsWith(".ttf") -> "font/ttf"
            else -> "application/octet-stream"
        }
    }

    private fun findFirstTextByLocalName(doc: Document, localName: String): String? {
        val all = doc.getElementsByTagName("*")
        for (i in 0 until all.length) {
            val el = all.item(i) as? Element ?: continue
            if ((el.localName ?: el.tagName) == localName) {
                val txt = el.textContent?.trim()
                if (!txt.isNullOrEmpty()) return txt
            }
        }
        return null
    }

    private fun findFirstChildText(parent: Element, targetLocal: String): String? {
        val all = parent.getElementsByTagName("*")
        for (i in 0 until all.length) {
            val el = all.item(i) as? Element ?: continue
            if ((el.localName ?: el.tagName) == targetLocal) {
                val txt = el.textContent?.trim()
                if (!txt.isNullOrEmpty()) return txt
            }
        }
        return null
    }

    private fun findFirstChildAttr(parent: Element, targetLocal: String, attr: String): String? {
        val all = parent.getElementsByTagName("*")
        for (i in 0 until all.length) {
            val el = all.item(i) as? Element ?: continue
            if ((el.localName ?: el.tagName) == targetLocal) {
                val v = el.getAttribute(attr)
                if (v.isNotBlank()) return v
            }
        }
        return null
    }

    private data class ManifestItem(
        val id: String,
        val path: String,
        val mediaType: String,
        val properties: String
    )
}
