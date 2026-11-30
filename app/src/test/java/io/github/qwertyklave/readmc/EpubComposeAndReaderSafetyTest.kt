package io.github.qwertyklave.readmc

import io.github.qwertyklave.readmc.reader.epub.EpubComposeParser
import io.github.qwertyklave.readmc.reader.epub.EpubSecurityParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubComposeAndReaderSafetyTest {

    @Test
    fun parseHtmlToBlocks_parsesHeadingsQuotesListsEntitiesAndArchiveImagesSafely() {
        val fakePng = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
        )
        val entries = mapOf(
            "OEBPS/Images/map illustration.png" to fakePng,
            "OEBPS/Images/cover.jpg" to fakePng
        )
        val html = """
            <html>
              <head><title>Ignored Title</title><style>body { color: red; }</style></head>
              <body>
                <script>alert('xss')</script>
                <h1>Bölüm&nbsp;1 &mdash; Başlangıç</h1>
                <p>Birinci paragraf <b>kalın</b> ve <i>italik</i> &ldquo;Türkçe&rdquo; metin.</p>
                <blockquote>Unutulmaz bir alıntı.</blockquote>
                <ol>
                  <li>İlk madde</li>
                  <li>İkinci madde</li>
                </ol>
                <img src="../Images/map%20illustration.png" alt="Orta Dünya Haritası" />
                <img src="https://evil.example.com/tracker.png" alt="Dış Görsel" />
                <svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink">
                  <image xlink:href="../Images/cover.jpg" width="600" height="800"/>
                </svg>
                <hr/>
                <p align="center">Son</p>
              </body>
            </html>
        """.trimIndent()

        val blocks = EpubComposeParser.parseHtmlToBlocks(
            rawHtml = html,
            chapterDir = "OEBPS/Text",
            entries = entries
        )

        val heading = blocks.filterIsInstance<EpubComposeParser.EpubRenderBlock.Heading>().first()
        assertEquals(1, heading.level)
        assertTrue(heading.text.text.contains("Bölüm 1 — Başlangıç"))

        val paragraphs = blocks.filterIsInstance<EpubComposeParser.EpubRenderBlock.Paragraph>()
        assertTrue(paragraphs.any { it.text.text.contains("“Türkçe”") })
        assertTrue(paragraphs.last().isCentered && paragraphs.last().text.text == "Son")

        val quotes = blocks.filterIsInstance<EpubComposeParser.EpubRenderBlock.Quote>()
        assertEquals(1, quotes.size)
        assertEquals("Unutulmaz bir alıntı.", quotes.first().text.text)

        val listItems = blocks.filterIsInstance<EpubComposeParser.EpubRenderBlock.ListItem>()
        assertEquals(2, listItems.size)
        assertEquals("1.", listItems[0].marker)
        assertEquals("2.", listItems[1].marker)

        val images = blocks.filterIsInstance<EpubComposeParser.EpubRenderBlock.Image>()
        assertEquals(2, images.size)
        assertEquals("OEBPS/Images/map illustration.png", images[0].entryPath)
        assertEquals("Orta Dünya Haritası", images[0].altText)
        assertEquals("OEBPS/Images/cover.jpg", images[1].entryPath)
        assertFalse(images.any { it.entryPath.contains("evil.example.com") })

        assertTrue(blocks.any { it is EpubComposeParser.EpubRenderBlock.Divider })
    }

    @Test
    fun parse_handlesEpub2NamedEntitiesAfterDoctypeRemoval() {
        val container = """
            <?xml version="1.0"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
        """.trimIndent()
        val opf = """
            <?xml version="1.0"?>
            <!DOCTYPE package PUBLIC "+//ISBN 0-9673008-1-9//DTD OEBPS 1.2 Package//EN" "http://openebook.org/dtds/oebps-1.2/oebpspkg12.dtd">
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:title>Deneme&nbsp;&mdash;&nbsp;Kitap</dc:title>
                <dc:creator>Yazar</dc:creator>
              </metadata>
              <manifest>
                <item id="ch1" href="Text/ch1.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine><itemref idref="ch1"/></spine>
            </package>
        """.trimIndent()
        val ch1 = "<html><body><p>Merhaba Dünya</p></body></html>"

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            listOf(
                "META-INF/container.xml" to container.toByteArray(),
                "OEBPS/content.opf" to opf.toByteArray(),
                "OEBPS/Text/ch1.xhtml" to ch1.toByteArray()
            ).forEach { (name, data) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }

        val parsed = EpubSecurityParser.parse(ByteArrayInputStream(baos.toByteArray()))
        assertTrue(parsed.title?.contains("—") == true)
        assertEquals(1, parsed.spinePaths.size)
    }
}
