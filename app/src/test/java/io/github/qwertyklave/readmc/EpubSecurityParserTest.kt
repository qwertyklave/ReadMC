package io.github.qwertyklave.readmc

import io.github.qwertyklave.readmc.reader.epub.EpubSecurityParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubSecurityParserTest {

    @Test(expected = EpubSecurityParser.EpubSecurityException::class)
    fun parse_rejectsZipSlipTraversalEntry() {
        val bytes = buildZip(mapOf("../../evil.txt" to "pwn".toByteArray()))
        EpubSecurityParser.parse(ByteArrayInputStream(bytes))
    }

    @Test(expected = EpubSecurityParser.EpubSecurityException::class)
    fun parse_rejectsZipBombExceedingUncompressedSingleEntryCap() {
        val oversizedPayload = ByteArray(EpubSecurityParser.MAX_SINGLE_ENTRY_BYTES + 4096) { 'A'.code.toByte() }
        val bytes = buildZip(mapOf("META-INF/container.xml" to oversizedPayload))
        EpubSecurityParser.parse(ByteArrayInputStream(bytes))
    }

    @Test(expected = EpubSecurityParser.EpubSecurityException::class)
    fun parseXmlSecurely_rejectsXxeDoctypeDeclaration() {
        val maliciousXml = """
            <?xml version="1.0"?>
            <!DOCTYPE foo [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
            <container><rootfiles><rootfile full-path="&xxe;"/></rootfiles></container>
        """.trimIndent().toByteArray()
        EpubSecurityParser.parseXmlSecurely(maliciousXml)
    }

    @Test(expected = EpubSecurityParser.EpubSecurityException::class)
    fun parse_handlesCorruptedNonZipWithoutCrashing() {
        EpubSecurityParser.parse(ByteArrayInputStream("NOT A VALID EPUB ARCHIVE".toByteArray()))
    }

    @Test
    fun parse_parsesValidMinimalEpub() {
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
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:title>Dune</dc:title>
                <dc:creator>Frank Herbert</dc:creator>
              </metadata>
              <manifest>
                <item id="ch1" href="text/ch1.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine>
                <itemref idref="ch1"/>
              </spine>
            </package>
        """.trimIndent()
        val ch1 = "<html><body><h1>Bölüm 1</h1><p>Çöl gezegeni Arrakis.</p></body></html>"

        val bytes = buildZip(
            mapOf(
                "META-INF/container.xml" to container.toByteArray(),
                "OEBPS/content.opf" to opf.toByteArray(),
                "OEBPS/text/ch1.xhtml" to ch1.toByteArray()
            )
        )
        val parsed = EpubSecurityParser.parse(ByteArrayInputStream(bytes))
        assertEquals("Dune", parsed.title)
        assertEquals("Frank Herbert", parsed.author)
        assertEquals(1, parsed.spinePaths.size)
        assertTrue(parsed.entries.containsKey("OEBPS/text/ch1.xhtml"))
    }

    @Test
    fun parse_supportsEpub2DoctypeAndExtractsCoverAndRelativeImage() {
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
                <dc:title>Kayıp Öyküler</dc:title>
                <meta name="cover" content="cover-img"/>
              </metadata>
              <manifest>
                <item id="cover-img" href="Images/my%20cover.jpg" media-type="image/jpeg"/>
                <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                <item id="ch1" href="Text/ch1.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine toc="ncx">
                <itemref idref="ch1"/>
              </spine>
            </package>
        """.trimIndent()
        val ncx = """
            <?xml version="1.0"?>
            <!DOCTYPE ncx PUBLIC "-//NISO//DTD ncx 2005-1//EN" "http://www.daisy.org/z3986/2005/ncx-2005-1.dtd">
            <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
              <navMap>
                <navPoint id="np1"><navLabel><text>Giriş</text></navLabel><content src="Text/ch1.xhtml#top"/></navPoint>
              </navMap>
            </ncx>
        """.trimIndent()
        val fakeCoverBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        val ch1 = "<html><body><img src=\"../Images/my%20cover.jpg\"/></body></html>"

        val bytes = buildZip(
            mapOf(
                "META-INF/container.xml" to container.toByteArray(),
                "OEBPS/content.opf" to opf.toByteArray(),
                "OEBPS/toc.ncx" to ncx.toByteArray(),
                "OEBPS/Images/my cover.jpg" to fakeCoverBytes,
                "OEBPS/Text/ch1.xhtml" to ch1.toByteArray()
            )
        )

        val parsed = EpubSecurityParser.parse(ByteArrayInputStream(bytes))
        assertEquals("Kayıp Öyküler", parsed.title)
        assertEquals(fakeCoverBytes.toList(), parsed.coverBytes?.toList())
        assertEquals("Giriş", parsed.toc.first().title)
        assertEquals("OEBPS/Images/my cover.jpg", EpubSecurityParser.resolveRelativePath("OEBPS/Text", "../Images/my%20cover.jpg"))
    }

    private fun buildZip(files: Map<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            files.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }
}
