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
import java.io.StringReader
import java.net.URLDecoder
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.EntityResolver
import org.xml.sax.InputSource

/**
 * Security-hardened EPUB (ZIP) parser compatible with both Android ART Harmony XML
 * and desktop JVM XML parsers.
 * Protects against:
 * - Zip-slip (rejects `..`, `\`, leading `/`, null bytes, canonical escapes)
 * - Zip-bomb (counts ACTUAL decompressed bytes; enforces entry count, single entry, and total caps)
 * - XXE / DTD entity expansion (rejects `<!ENTITY`, blocks external DTD loading)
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

        val containerBytes = findEntryBytes(entries, "META-INF/container.xml")
            ?: throw EpubSecurityException("EPUB container.xml bulunamadı.")
        val opfPath = parseContainerOpfPath(containerBytes)
        val opfBytes = findEntryBytes(entries, opfPath)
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

    /**
     * Resolves an internal relative EPUB href safely within the EPUB root,
     * allowing valid `../` traversal inside the archive while blocking escapes above root.
     */
    fun resolveRelativePath(baseDir: String, relativeHref: String): String {
        val withoutFragment = relativeHref.substringBefore('#').substringBefore('?')
        val decoded = try {
            URLDecoder.decode(withoutFragment, "UTF-8")
        } catch (_: Exception) {
            withoutFragment
        }
        if (decoded.contains('\u0000') || decoded.contains('\\') || decoded.startsWith("/")) {
            throw EpubSecurityException("Güvenlik ihlali: geçersiz göreceli arşiv yolu.")
        }
        val stack = ArrayDeque<String>()
        if (baseDir.isNotBlank()) {
            baseDir.split('/').filter { it.isNotEmpty() && it != "." }.forEach { stack.addLast(it) }
        }
        for (seg in decoded.split('/')) {
            when {
                seg.isEmpty() || seg == "." -> Unit
                seg == ".." -> {
                    if (stack.isEmpty()) {
                        throw EpubSecurityException("Güvenlik ihlali: arşiv kökü dışına çıkış engellendi.")
                    }
                    stack.removeLast()
                }
                else -> stack.addLast(seg)
            }
        }
        if (stack.isEmpty()) {
            throw EpubSecurityException("Boş göreceli arşiv yolu.")
        }
        return stack.joinToString("/")
    }

    fun findEntryBytes(entries: Map<String, ByteArray>, path: String): ByteArray? {
        entries[path]?.let { return it }
        val decoded = try {
            URLDecoder.decode(path, "UTF-8")
        } catch (_: Exception) {
            path
        }
        entries[decoded]?.let { return it }
        return entries.entries.firstOrNull { it.key.equals(decoded, ignoreCase = true) }?.value
    }

    private fun resolveEntryKey(entries: Map<String, ByteArray>, path: String): String? {
        if (entries.containsKey(path)) return path
        val decoded = try {
            URLDecoder.decode(path, "UTF-8")
        } catch (_: Exception) {
            path
        }
        if (entries.containsKey(decoded)) return decoded
        return entries.keys.firstOrNull { it.equals(decoded, ignoreCase = true) }
    }

    fun parseXmlSecurely(bytes: ByteArray): Document {
        val rawText = String(bytes, Charsets.UTF_8)
        // Reject any entity declarations (XXE / Billion Laughs) on raw text across all XML engines.
        if (ENTITY_DECL_REGEX.containsMatchIn(rawText)) {
            throw EpubSecurityException("XML güvenlik ihlali: harici/dahili ENTITY bildirimi engellendi.")
        }
        // Strip benign EPUB 2 DOCTYPE (e.g. <!DOCTYPE ncx PUBLIC ...>) so Android/Xerces never fetches external DTDs.
        val sanitizedText = DOCTYPE_REGEX.replace(rawText, "")

        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            try { isXIncludeAware = false } catch (_: Throwable) {}
            try { isExpandEntityReferences = false } catch (_: Throwable) {}
            trySetFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            trySetFeature("http://xml.org/sax/features/external-general-entities", false)
            trySetFeature("http://xml.org/sax/features/external-parameter-entities", false)
            trySetFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        }
        return try {
            val builder = factory.newDocumentBuilder()
            builder.setEntityResolver(EntityResolver { _, _ -> InputSource(StringReader("")) })
            builder.parse(ByteArrayInputStream(sanitizedText.toByteArray(Charsets.UTF_8)))
        } catch (e: EpubSecurityException) {
            throw e
        } catch (e: Exception) {
            throw EpubSecurityException("XML ayrıştırma güvenlik/biçim hatası.", e)
        }
    }

    private fun DocumentBuilderFactory.trySetFeature(name: String, value: Boolean) {
        try {
            setFeature(name, value)
        } catch (_: Throwable) {
            // Android's Harmony parser throws UnsupportedOperationException / ParserConfigurationException
        }
    }

    private fun parseContainerOpfPath(containerBytes: ByteArray): String {
        val doc = parseXmlSecurely(containerBytes)
        val rootfiles = doc.getElementsByTagName("*")
        for (i in 0 until rootfiles.length) {
            val el = rootfiles.item(i) as? Element ?: continue
            if ((el.localName ?: el.tagName) == "rootfile") {
                val fullPath = el.getAttribute("full-path")
                if (fullPath.isNotBlank()) {
                    return resolveRelativePath("", fullPath)
                }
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
        var coverMetaContent: String? = null
        var navHref: String? = null
        var ncxHref: String? = null

        val allNodes = doc.getElementsByTagName("*")
        for (i in 0 until allNodes.length) {
            val el = allNodes.item(i) as? Element ?: continue
            val local = el.localName ?: el.tagName
            if (local == "meta" && el.getAttribute("name").equals("cover", ignoreCase = true)) {
                coverMetaContent = el.getAttribute("content").trim().takeIf { it.isNotEmpty() }
            }
        }

        var coverHref: String? = null
        val imageItems = mutableListOf<ManifestItem>()

        for (i in 0 until allNodes.length) {
            val el = allNodes.item(i) as? Element ?: continue
            val local = el.localName ?: el.tagName
            if (local == "item") {
                val id = el.getAttribute("id")
                val href = el.getAttribute("href")
                val mediaType = el.getAttribute("media-type")
                val props = el.getAttribute("properties")
                if (id.isNotBlank() && href.isNotBlank()) {
                    val resolvedHref = try {
                        resolveRelativePath(opfDir, href)
                    } catch (_: EpubSecurityException) {
                        continue
                    }
                    val canonicalEntry = resolveEntryKey(entries, resolvedHref) ?: resolvedHref
                    val item = ManifestItem(id, canonicalEntry, mediaType, props)
                    manifestById[id] = item
                    if (mediaType.startsWith("image/", ignoreCase = true)) {
                        imageItems.add(item)
                    }
                    if (props.split(' ').any { it.equals("cover-image", ignoreCase = true) }) {
                        coverHref = canonicalEntry
                    }
                    if (coverHref == null && coverMetaContent != null &&
                        (id == coverMetaContent || canonicalEntry.equals(coverMetaContent, ignoreCase = true)) &&
                        mediaType.startsWith("image/", ignoreCase = true)
                    ) {
                        coverHref = canonicalEntry
                    }
                    if (props.split(' ').any { it.equals("nav", ignoreCase = true) }) {
                        navHref = canonicalEntry
                    }
                    if (mediaType.equals("application/x-dtbncx+xml", ignoreCase = true)) {
                        ncxHref = canonicalEntry
                    }
                }
            }
        }

        val spinePaths = mutableListOf<String>()
        for (i in 0 until allNodes.length) {
            val el = allNodes.item(i) as? Element ?: continue
            val local = el.localName ?: el.tagName
            if (local == "itemref") {
                val idref = el.getAttribute("idref")
                val item = manifestById[idref]
                if (item != null && findEntryBytes(entries, item.path) != null) {
                    spinePaths.add(item.path)
                }
            }
        }

        if (spinePaths.isEmpty()) {
            spinePaths.addAll(
                entries.keys.filter { it.endsWith(".xhtml", true) || it.endsWith(".html", true) }.sorted()
            )
        }

        if (spinePaths.isEmpty()) {
            throw EpubSecurityException("EPUB içinde okunabilir bölüm bulunamadı.")
        }

        // Cover fallback 3: image item whose id or path contains "cover"
        if (coverHref == null) {
            coverHref = imageItems.firstOrNull {
                it.id.contains("cover", ignoreCase = true) ||
                    it.path.substringAfterLast('/').contains("cover", ignoreCase = true)
            }?.path
        }

        // Cover fallback 4: first <img> or <image> inside the first spine chapter
        if (coverHref == null && spinePaths.isNotEmpty()) {
            coverHref = extractFirstImageHrefFromChapter(spinePaths.first(), entries)
        }

        val toc = extractToc(
            spinePaths = spinePaths,
            navHref = navHref,
            ncxHref = ncxHref,
            entries = entries
        )

        val coverBytes = coverHref?.let { findEntryBytes(entries, it) }

        return ParsedEbook(
            title = title,
            author = author,
            coverBytes = coverBytes,
            spinePaths = spinePaths,
            toc = toc,
            entries = entries
        )
    }

    private fun extractFirstImageHrefFromChapter(
        chapterPath: String,
        entries: Map<String, ByteArray>
    ): String? {
        val raw = findEntryBytes(entries, chapterPath)?.let { String(it, Charsets.UTF_8) } ?: return null
        val chapterDir = chapterPath.substringBeforeLast('/', "")
        val matches = IMAGE_ATTR_REGEX.findAll(raw)
        for (m in matches) {
            val href = m.groupValues[1].trim()
            if (href.isEmpty() || href.startsWith("data:", ignoreCase = true) || href.startsWith("http", ignoreCase = true)) {
                continue
            }
            val resolved = try {
                resolveRelativePath(chapterDir, href)
            } catch (_: Exception) {
                continue
            }
            val matchedKey = resolveEntryKey(entries, resolved)
            if (matchedKey != null) return matchedKey
        }
        return null
    }

    private fun extractToc(
        spinePaths: List<String>,
        navHref: String?,
        ncxHref: String?,
        entries: Map<String, ByteArray>
    ): List<TocItem> {
        val result = mutableListOf<TocItem>()
        if (ncxHref != null) {
            val ncxBytes = findEntryBytes(entries, ncxHref)
            if (ncxBytes != null) {
                val ncxDir = ncxHref.substringBeforeLast('/', "")
                try {
                    val doc = parseXmlSecurely(ncxBytes)
                    val navPoints = doc.getElementsByTagName("*")
                    for (i in 0 until navPoints.length) {
                        val el = navPoints.item(i) as? Element ?: continue
                        if ((el.localName ?: el.tagName) == "navPoint") {
                            val label = findFirstChildText(el, "text")
                            val src = findFirstChildAttr(el, "content", "src")
                            if (!label.isNullOrBlank() && !src.isNullOrBlank()) {
                                val resolved = resolveRelativePath(ncxDir, src)
                                val chIdx = spinePaths.indexOfFirst { it.equals(resolved, ignoreCase = true) }
                                if (chIdx >= 0) {
                                    result.add(TocItem(label.trim(), chIdx))
                                }
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }
        if (result.isEmpty() && navHref != null) {
            val navBytes = findEntryBytes(entries, navHref)
            if (navBytes != null) {
                val navDir = navHref.substringBeforeLast('/', "")
                try {
                    val doc = parseXmlSecurely(navBytes)
                    val links = doc.getElementsByTagName("*")
                    for (i in 0 until links.length) {
                        val el = links.item(i) as? Element ?: continue
                        if ((el.localName ?: el.tagName) == "a") {
                            val href = el.getAttribute("href")
                            val label = el.textContent?.trim()
                            if (href.isNotBlank() && !label.isNullOrBlank()) {
                                val resolved = resolveRelativePath(navDir, href)
                                val chIdx = spinePaths.indexOfFirst { it.equals(resolved, ignoreCase = true) }
                                if (chIdx >= 0) {
                                    result.add(TocItem(label, chIdx))
                                }
                            }
                        }
                    }
                } catch (_: Exception) {
                }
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
        val rawHtml = String(findEntryBytes(parsed.entries, path) ?: ByteArray(0), Charsets.UTF_8)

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
              <meta name="viewport" content="width=device-width, initial-scale=1.0, minimum-scale=1.0, maximum-scale=5.0, user-scalable=yes" />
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
                img, svg, image {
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

    private val ENTITY_DECL_REGEX = Regex("<!ENTITY\\b", RegexOption.IGNORE_CASE)
    private val DOCTYPE_REGEX = Regex("<!DOCTYPE[^>]*?(?:\\[[^]]*])?>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val IMAGE_ATTR_REGEX = Regex("(?:src|xlink:href|href)\\s*=\\s*[\"']([^\"']+\\.(?:jpe?g|png|webp|gif))[\"']", RegexOption.IGNORE_CASE)
}
