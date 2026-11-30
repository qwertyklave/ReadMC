package io.github.qwertyklave.readmc.reader.epub

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Pure Kotlin + Jetpack Compose XHTML/HTML EPUB chapter parser.
 * Completely eliminates any embedded browser engine from ReadMC while supporting:
 * - Headings (h1-h6), paragraphs, centered titles/covers, blockquotes, ul/ol list items, hr dividers
 * - Bold, italic, underline, sup/sub, monospace inline spans, and br line breaks
 * - Archive-local embedded images (<img> and SVG <image xlink:href=...>) resolved safely inside the EPUB zip
 * - Turkish and standard HTML entities (both named & numeric)
 */
object EpubComposeParser {

    sealed interface EpubRenderBlock {
        data class Heading(val text: AnnotatedString, val level: Int) : EpubRenderBlock
        data class Paragraph(val text: AnnotatedString, val isCentered: Boolean = false) : EpubRenderBlock
        data class Quote(val text: AnnotatedString) : EpubRenderBlock
        data class ListItem(val marker: String, val text: AnnotatedString) : EpubRenderBlock
        data class Image(val entryPath: String, val altText: String?) : EpubRenderBlock
        data object Divider : EpubRenderBlock
    }

    fun parseChapterBlocks(
        parsed: EpubSecurityParser.ParsedEbook,
        chapterIndex: Int
    ): List<EpubRenderBlock> {
        if (parsed.spinePaths.isEmpty()) return emptyList()
        val safeIdx = chapterIndex.coerceIn(0, parsed.spinePaths.lastIndex)
        val chapterPath = parsed.spinePaths[safeIdx]
        val chapterDir = chapterPath.substringBeforeLast('/', "")
        val rawBytes = EpubSecurityParser.findEntryBytes(parsed.entries, chapterPath) ?: return emptyList()
        val rawHtml = String(rawBytes, Charsets.UTF_8)
        return parseHtmlToBlocks(
            rawHtml = rawHtml,
            chapterDir = chapterDir,
            entries = parsed.entries
        )
    }

    fun parseHtmlToBlocks(
        rawHtml: String,
        chapterDir: String,
        entries: Map<String, ByteArray>
    ): List<EpubRenderBlock> {
        val body = extractSafeBodyContent(rawHtml)
        val blocks = mutableListOf<EpubRenderBlock>()

        val inlineTags = mutableListOf<String>()
        var headingLevel = 0
        var blockquoteDepth = 0
        var preDepth = 0
        var centeredBlockDepth = 0
        var activeListMarker: String? = null
        val listCounters = ArrayDeque<Pair<String, Int>>()

        var currentBuilder = AnnotatedString.Builder()
        var currentTextLen = 0
        var lastWasSpace = true

        fun flushBlock() {
            val built = currentBuilder.toAnnotatedString()
            currentBuilder = AnnotatedString.Builder()
            currentTextLen = 0
            lastWasSpace = true

            val rawStr = built.text
            val trimmed = trimAnnotatedString(built)
            if (trimmed.text.isBlank()) {
                activeListMarker = null
                return
            }

            when {
                headingLevel > 0 -> blocks.add(EpubRenderBlock.Heading(trimmed, headingLevel.coerceIn(1, 6)))
                activeListMarker != null -> {
                    blocks.add(EpubRenderBlock.ListItem(activeListMarker!!, trimmed))
                    activeListMarker = null
                }
                blockquoteDepth > 0 -> blocks.add(EpubRenderBlock.Quote(trimmed))
                else -> {
                    val isCentered = centeredBlockDepth > 0 || rawStr.isEmpty()
                    blocks.add(EpubRenderBlock.Paragraph(trimmed, isCentered = isCentered))
                }
            }
        }

        fun appendStyledText(decoded: String) {
            if (decoded.isEmpty()) return
            val formatted = if (preDepth > 0) {
                decoded
            } else {
                collapseWhitespace(decoded, leadingSpaceAllowed = !lastWasSpace && currentTextLen > 0)
            }
            if (formatted.isEmpty()) return

            lastWasSpace = formatted.last().isWhitespace()
            currentTextLen += formatted.length

            val span = buildMergedSpanStyle(inlineTags)
            if (span != null) {
                currentBuilder.pushStyle(span)
                currentBuilder.append(formatted)
                currentBuilder.pop()
            } else {
                currentBuilder.append(formatted)
            }
        }

        var cursor = 0
        val len = body.length
        while (cursor < len) {
            val tagStart = body.indexOf('<', cursor)
            if (tagStart == -1) {
                appendStyledText(decodeHtmlEntities(body.substring(cursor)))
                break
            }
            if (tagStart > cursor) {
                appendStyledText(decodeHtmlEntities(body.substring(cursor, tagStart)))
            }

            val tagEnd = findTagClose(body, tagStart + 1)
            if (tagEnd == -1) {
                appendStyledText(decodeHtmlEntities(body.substring(tagStart)))
                break
            }

            val rawTag = body.substring(tagStart + 1, tagEnd).trim()
            cursor = tagEnd + 1
            if (rawTag.isEmpty() || rawTag.startsWith("!") || rawTag.startsWith("?")) continue

            val isClosing = rawTag.startsWith("/")
            val isSelfClosing = rawTag.endsWith("/")
            val cleanInside = rawTag.removePrefix("/").removeSuffix("/").trim()
            val tagName = cleanInside
                .takeWhile { !it.isWhitespace() && it != '>' }
                .substringAfter(':')
                .lowercase()

            when {
                isClosing -> {
                    when (tagName) {
                        "h1", "h2", "h3", "h4", "h5", "h6" -> {
                            flushBlock()
                            headingLevel = 0
                        }
                        "p", "div", "section", "article", "header", "footer", "figcaption", "caption" -> {
                            flushBlock()
                            if (centeredBlockDepth > 0) centeredBlockDepth--
                        }
                        "li" -> flushBlock()
                        "blockquote" -> {
                            flushBlock()
                            if (blockquoteDepth > 0) blockquoteDepth--
                        }
                        "pre" -> {
                            flushBlock()
                            if (preDepth > 0) preDepth--
                        }
                        "ul", "ol" -> {
                            flushBlock()
                            if (listCounters.isNotEmpty()) listCounters.removeLast()
                        }
                        "b", "strong", "i", "em", "cite", "u", "sup", "sub", "code", "tt" -> {
                            val idx = inlineTags.lastIndexOf(normalizeInlineTag(tagName))
                            if (idx >= 0) inlineTags.removeAt(idx)
                        }
                    }
                }
                else -> {
                    val attrPart = cleanInside.dropWhile { !it.isWhitespace() }.trim()
                    when (tagName) {
                        "br" -> {
                            if (currentTextLen > 0) {
                                currentBuilder.append("\n")
                                currentTextLen += 1
                                lastWasSpace = true
                            }
                        }
                        "hr" -> {
                            flushBlock()
                            blocks.add(EpubRenderBlock.Divider)
                        }
                        "img", "image" -> {
                            val href = extractAttr(attrPart, "src")
                                ?: extractAttr(attrPart, "xlink:href")
                                ?: extractAttr(attrPart, "href")
                            val alt = extractAttr(attrPart, "alt")?.let { decodeHtmlEntities(it).trim() }
                            val resolved = resolveSafeImageEntry(href, chapterDir, entries)
                            if (resolved != null) {
                                flushBlock()
                                blocks.add(EpubRenderBlock.Image(resolved, alt?.takeIf { it.isNotEmpty() }))
                            } else if (!alt.isNullOrBlank()) {
                                appendStyledText(alt)
                            }
                        }
                        "h1", "h2", "h3", "h4", "h5", "h6" -> {
                            flushBlock()
                            headingLevel = tagName.drop(1).toIntOrNull() ?: 2
                        }
                        "p", "div", "section", "article", "header", "footer", "figcaption", "caption" -> {
                            flushBlock()
                            val align = extractAttr(attrPart, "align")?.lowercase()
                            val cls = extractAttr(attrPart, "class")?.lowercase().orEmpty()
                            val style = extractAttr(attrPart, "style")?.lowercase().orEmpty()
                            if (align == "center" ||
                                style.contains("text-align:center") ||
                                style.contains("text-align: center") ||
                                cls.contains("center") ||
                                cls.contains("title")
                            ) {
                                centeredBlockDepth++
                            }
                        }
                        "blockquote" -> {
                            flushBlock()
                            blockquoteDepth++
                        }
                        "pre" -> {
                            flushBlock()
                            preDepth++
                        }
                        "ul" -> {
                            flushBlock()
                            listCounters.addLast("ul" to 0)
                        }
                        "ol" -> {
                            flushBlock()
                            listCounters.addLast("ol" to 0)
                        }
                        "li" -> {
                            flushBlock()
                            activeListMarker = if (listCounters.isNotEmpty() && listCounters.last().first == "ol") {
                                val nextNum = listCounters.last().second + 1
                                listCounters[listCounters.lastIndex] = "ol" to nextNum
                                "$nextNum."
                            } else {
                                "•"
                            }
                        }
                        "b", "strong", "i", "em", "cite", "u", "sup", "sub", "code", "tt" -> {
                            if (!isSelfClosing) {
                                inlineTags.add(normalizeInlineTag(tagName))
                            }
                        }
                    }
                }
            }
        }

        flushBlock()
        return blocks
    }

    suspend fun decodeArchiveImage(
        entries: Map<String, ByteArray>,
        entryPath: String,
        maxDimensionPx: Int = 1440
    ): Bitmap? = withContext(Dispatchers.IO) {
        val bytes = EpubSecurityParser.findEntryBytes(entries, entryPath) ?: return@withContext null
        if (bytes.isEmpty()) return@withContext null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            return@withContext null
        }

        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return@withContext null

        var inSampleSize = 1
        while (w / inSampleSize > maxDimensionPx || h / inSampleSize > maxDimensionPx) {
            inSampleSize *= 2
        }

        val opts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            this.inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: OutOfMemoryError) {
            try {
                val fallbackOpts = BitmapFactory.Options().apply {
                    this.inSampleSize = inSampleSize * 2
                    this.inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, fallbackOpts)
            } catch (_: Throwable) {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun extractSafeBodyContent(rawHtml: String): String {
        val withoutNonText = rawHtml
            .replace(COMMENT_REGEX, "")
            .replace(HEAD_REGEX, "")
            .replace(SCRIPT_REGEX, "")
            .replace(STYLE_REGEX, "")
            .replace(NOSCRIPT_REGEX, "")

        val bodyStart = withoutNonText.indexOf("<body", ignoreCase = true)
        if (bodyStart >= 0) {
            val openEnd = withoutNonText.indexOf('>', bodyStart)
            val bodyEnd = withoutNonText.lastIndexOf("</body>", ignoreCase = true)
            if (openEnd > bodyStart && bodyEnd > openEnd) {
                return withoutNonText.substring(openEnd + 1, bodyEnd)
            } else if (openEnd > bodyStart) {
                return withoutNonText.substring(openEnd + 1)
            }
        }
        return withoutNonText
    }

    private fun findTagClose(text: String, startIndex: Int): Int {
        var inSingleQuote = false
        var inDoubleQuote = false
        var idx = startIndex
        while (idx < text.length) {
            when (val ch = text[idx]) {
                '\'' -> if (!inDoubleQuote) inSingleQuote = !inSingleQuote
                '"' -> if (!inSingleQuote) inDoubleQuote = !inDoubleQuote
                '>' -> if (!inSingleQuote && !inDoubleQuote) return idx
            }
            idx++
        }
        return -1
    }

    private fun extractAttr(attrText: String, attrName: String): String? {
        if (attrText.isBlank()) return null
        val escaped = Regex.escape(attrName)
        val doubleQuoted = Regex("(?:^|\\s)$escaped\\s*=\\s*\"([^\"]*)\"", RegexOption.IGNORE_CASE)
            .find(attrText)?.groupValues?.get(1)
        if (doubleQuoted != null) return doubleQuoted
        val singleQuoted = Regex("(?:^|\\s)$escaped\\s*=\\s*'([^']*)'", RegexOption.IGNORE_CASE)
            .find(attrText)?.groupValues?.get(1)
        return singleQuoted
    }

    private fun resolveSafeImageEntry(
        rawHref: String?,
        chapterDir: String,
        entries: Map<String, ByteArray>
    ): String? {
        val href = rawHref?.trim() ?: return null
        if (href.isEmpty()) return null
        val lower = href.lowercase()
        if (lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("javascript:") ||
            lower.startsWith("file:") ||
            lower.startsWith("data:")
        ) {
            return null
        }
        val resolved = try {
            EpubSecurityParser.resolveRelativePath(chapterDir, href)
        } catch (_: Exception) {
            return null
        }
        return EpubSecurityParser.resolveEntryKey(entries, resolved)
            ?.takeIf { EpubSecurityParser.findEntryBytes(entries, it) != null }
    }

    private fun normalizeInlineTag(tagName: String): String = when (tagName) {
        "strong" -> "b"
        "em", "cite" -> "i"
        "tt" -> "code"
        else -> tagName
    }

    private fun buildMergedSpanStyle(inlineTags: List<String>): SpanStyle? {
        if (inlineTags.isEmpty()) return null
        var weight: FontWeight? = null
        var style: FontStyle? = null
        var decoration: TextDecoration? = null
        var baseline: BaselineShift? = null
        var fontSizeEm = 1f
        var family: FontFamily? = null

        for (tag in inlineTags) {
            when (tag) {
                "b" -> weight = FontWeight.Bold
                "i" -> style = FontStyle.Italic
                "u" -> decoration = TextDecoration.Underline
                "sup" -> {
                    baseline = BaselineShift.Superscript
                    fontSizeEm = 0.78f
                }
                "sub" -> {
                    baseline = BaselineShift.Subscript
                    fontSizeEm = 0.78f
                }
                "code" -> family = FontFamily.Monospace
            }
        }
        return SpanStyle(
            fontWeight = weight,
            fontStyle = style,
            textDecoration = decoration,
            baselineShift = baseline,
            fontSize = if (fontSizeEm != 1f) fontSizeEm.em else androidx.compose.ui.unit.TextUnit.Unspecified,
            fontFamily = family
        )
    }

    private fun collapseWhitespace(text: String, leadingSpaceAllowed: Boolean): String {
        val sb = StringBuilder(text.length)
        var inSpace = !leadingSpaceAllowed
        for (ch in text) {
            val isWs = ch == ' ' || ch == '\t' || ch == '\r' || ch == '\n'
            if (isWs) {
                if (!inSpace) {
                    sb.append(' ')
                    inSpace = true
                }
            } else {
                sb.append(ch)
                inSpace = false
            }
        }
        return sb.toString()
    }

    private fun trimAnnotatedString(source: AnnotatedString): AnnotatedString {
        val text = source.text
        var start = 0
        var end = text.length
        while (start < end && (text[start].isWhitespace() || text[start] == '\u00A0')) start++
        while (end > start && (text[end - 1].isWhitespace() || text[end - 1] == '\u00A0')) end--
        if (start == 0 && end == text.length) return source
        return source.subSequence(start, end)
    }

    fun decodeHtmlEntities(input: String): String {
        if (!input.contains('&')) return input
        return ENTITY_REGEX.replace(input) { match ->
            val token = match.groupValues[1]
            when {
                token.startsWith("#x", ignoreCase = true) -> {
                    val cp = token.substring(2).toIntOrNull(16)
                    if (cp != null && Character.isValidCodePoint(cp)) String(Character.toChars(cp)) else match.value
                }
                token.startsWith("#") -> {
                    val cp = token.substring(1).toIntOrNull(10)
                    if (cp != null && Character.isValidCodePoint(cp)) String(Character.toChars(cp)) else match.value
                }
                else -> NAMED_ENTITIES[token] ?: NAMED_ENTITIES[token.lowercase()] ?: match.value
            }
        }
    }

    private val COMMENT_REGEX = Regex("(?s)<!--.*?-->")
    private val HEAD_REGEX = Regex("(?is)<head\\b[^>]*>.*?</head>")
    private val SCRIPT_REGEX = Regex("(?is)<script\\b[^>]*>.*?</script>")
    private val STYLE_REGEX = Regex("(?is)<style\\b[^>]*>.*?</style>")
    private val NOSCRIPT_REGEX = Regex("(?is)<noscript\\b[^>]*>.*?</noscript>")
    private val ENTITY_REGEX = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);")

    private val NAMED_ENTITIES = mapOf(
        "nbsp" to " ",
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "mdash" to "—",
        "ndash" to "–",
        "hellip" to "…",
        "ldquo" to "“",
        "rdquo" to "”",
        "lsquo" to "‘",
        "rsquo" to "’",
        "laquo" to "«",
        "raquo" to "»",
        "copy" to "©",
        "reg" to "®",
        "trade" to "™",
        "bull" to "•",
        "middot" to "·",
        "sect" to "§",
        "para" to "¶",
        "deg" to "°",
        "times" to "×",
        "divide" to "÷",
        "uuml" to "ü",
        "Uuml" to "Ü",
        "ouml" to "ö",
        "Ouml" to "Ö",
        "ccedil" to "ç",
        "Ccedil" to "Ç",
        "scedil" to "ş",
        "Scedil" to "Ş",
        "gbreve" to "ğ",
        "Gbreve" to "Ğ",
        "acirc" to "â",
        "Acirc" to "Â",
        "ecirc" to "ê",
        "Ecirc" to "Ê",
        "icirc" to "î",
        "Icirc" to "Î",
        "ocirc" to "ô",
        "Ocirc" to "Ô",
        "ucirc" to "û",
        "Ucirc" to "Û",
        "agrave" to "à",
        "aacute" to "á",
        "eacute" to "é",
        "egrave" to "è",
        "iacute" to "í",
        "oacute" to "ó",
        "uacute" to "ú",
        "ntilde" to "ñ",
        "szlig" to "ß"
    )
}
