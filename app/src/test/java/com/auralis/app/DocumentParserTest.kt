package com.auralis.app

import com.auralis.app.ingest.DocumentParser
import com.auralis.app.model.DocumentFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocumentParserTest {

    @Test
    fun `parses EPUB archive with OPF metadata and ordered XHTML spine chapters`() {
        val epubBytes = createSyntheticZip(
            mapOf(
                "OEBPS/content.opf" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>Starlight Voyages</dc:title>
                        <dc:creator>Nora Lindholm</dc:creator>
                      </metadata>
                      <manifest>
                        <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
                        <item id="ch2" href="ch2.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine>
                        <itemref idref="ch1"/>
                        <itemref idref="ch2"/>
                      </spine>
                    </package>
                """.trimIndent(),
                "OEBPS/ch1.xhtml" to """
                    <html><body>
                      <h1>Chapter 1: Launching</h1>
                      <p>The sails caught the morning wind cleanly.</p>
                    </body></html>
                """.trimIndent(),
                "OEBPS/ch2.xhtml" to """
                    <html><body>
                      <h1>Chapter 2: Horizon</h1>
                      <p>Far beyond the reef, dolphins leapt through golden spray.</p>
                    </body></html>
                """.trimIndent()
            )
        )

        val parsed = DocumentParser.parseStream(
            inputStream = ByteArrayInputStream(epubBytes),
            filename = "starlight.epub",
            format = DocumentFormat.EPUB,
            fileSizeBytes = epubBytes.size.toLong()
        )

        assertEquals("Starlight Voyages", parsed.title)
        assertEquals("Nora Lindholm", parsed.author)
        assertEquals(2, parsed.chapters.size)
        assertEquals("Chapter 1: Launching", parsed.chapters[0].title)
        assertEquals("Chapter 2: Horizon", parsed.chapters[1].title)
        assertTrue(parsed.totalWords >= 14)
    }

    @Test
    fun `parses DOCX archive with core metadata and Word paragraphs`() {
        val docxBytes = createSyntheticZip(
            mapOf(
                "docProps/core.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties"
                                       xmlns:dc="http://purl.org/dc/elements/1.1/">
                      <dc:title>Quarterly Strategy Memo</dc:title>
                      <dc:creator>Alex Rivera</dc:creator>
                    </cp:coreProperties>
                """.trimIndent(),
                "word/document.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:body>
                        <w:p><w:r><w:t>Chapter 1: Vision</w:t></w:r></w:p>
                        <w:p><w:r><w:t>Listening to internal reports during a morning walk turns dense prose into clear action.</w:t></w:r></w:p>
                      </w:body>
                    </w:document>
                """.trimIndent()
            )
        )

        val parsed = DocumentParser.parseStream(
            inputStream = ByteArrayInputStream(docxBytes),
            filename = "memo.docx",
            format = DocumentFormat.DOCX,
            fileSizeBytes = docxBytes.size.toLong()
        )

        assertEquals("Quarterly Strategy Memo", parsed.title)
        assertEquals("Alex Rivera", parsed.author)
        assertEquals(1, parsed.chapters.size)
        assertEquals("Chapter 1: Vision", parsed.chapters[0].title)
        assertTrue(parsed.chapters[0].paragraphs.first().contains("morning walk"))
    }

    @Test
    fun `parses Markdown document stripping formatting links and preserving chapters`() {
        val md = """
            # Chapter 1: Calm Mornings

            Welcome to **Auralis**, your [personal audio studio](https://example.com).

            # Chapter 2: Deep Listening

            Enjoy *distraction-free* narration anywhere.
        """.trimIndent()

        val parsed = DocumentParser.parseStream(
            inputStream = ByteArrayInputStream(md.toByteArray()),
            filename = "calm_guide.md",
            format = DocumentFormat.MARKDOWN,
            fileSizeBytes = md.length.toLong()
        )

        assertEquals("calm guide", parsed.title)
        assertEquals(2, parsed.chapters.size)
        assertEquals("Chapter 1: Calm Mornings", parsed.chapters[0].title)
        assertEquals("Welcome to Auralis, your personal audio studio.", parsed.chapters[0].paragraphs.first())
    }

    private fun createSyntheticZip(entries: Map<String, String>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (path, content) ->
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }
}
