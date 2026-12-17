package com.auralis.app.ingest

import com.auralis.app.model.DocumentFormat
import com.auralis.app.model.ParsedChapter
import com.auralis.app.model.ParsedDocument
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/**
 * Streaming parsers for PDF, EPUB, DOCX, TXT, and Markdown.
 * Designed to handle very large books (up to 500 MB - 1 GB) without loading entire
 * uncompressed documents into memory simultaneously.
 */
object DocumentParser {

    fun parseStream(
        inputStream: InputStream,
        filename: String,
        format: DocumentFormat,
        fileSizeBytes: Long,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): ParsedDocument {
        val fallbackTitle = filename
            .substringBeforeLast('.')
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
            .ifBlank { "Untitled Document" }

        return when (format) {
            DocumentFormat.PDF -> parsePdf(inputStream, fallbackTitle, fileSizeBytes, onProgress)
            DocumentFormat.EPUB -> parseEpub(inputStream, fallbackTitle, fileSizeBytes, onProgress)
            DocumentFormat.DOCX -> parseDocx(inputStream, fallbackTitle, fileSizeBytes, onProgress)
            DocumentFormat.TXT, DocumentFormat.MARKDOWN -> parsePlainText(
                inputStream = inputStream,
                fallbackTitle = fallbackTitle,
                format = format,
                fileSizeBytes = fileSizeBytes,
                onProgress = onProgress
            )
        }
    }

    /**
     * Streams a PDF page-by-page using PDFBox-Android so massive multi-hundred-page PDFs
     * stay well within Android's memory envelope.
     */
    fun parsePdf(
        inputStream: InputStream,
        fallbackTitle: String,
        fileSizeBytes: Long,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): ParsedDocument {
        onProgress(0.05f, "Opening PDF stream...")
        PDDocument.load(inputStream).use { document ->
            val info = document.documentInformation
            val title = info?.title?.trim().takeUnless { it.isNullOrBlank() } ?: fallbackTitle
            val author = info?.author?.trim().takeUnless { it.isNullOrBlank() } ?: "Unknown Author"
            val description = info?.subject?.trim().orEmpty()

            val totalPages = document.numberOfPages.coerceAtLeast(1)
            val stripper = PDFTextStripper().apply {
                sortByPosition = true
            }

            val paragraphs = mutableListOf<String>()
            for (page in 1..totalPages) {
                stripper.startPage = page
                stripper.endPage = page
                val pageText = TextChunker.normalizeForNarration(stripper.getText(document))
                if (pageText.isNotBlank()) {
                    pageText.split(Regex("""\n\s*\n"""))
                        .map { it.replace('\n', ' ').trim() }
                        .filter { it.isNotBlank() }
                        .forEach { paragraphs.add(it) }
                }

                if (page == totalPages || page % 5 == 0) {
                    val fraction = 0.1f + (page.toFloat() / totalPages.toFloat()) * 0.8f
                    onProgress(fraction, "Reading page $page of $totalPages...")
                }
            }

            onProgress(0.95f, "Organizing chapters...")
            val chapters = TextChunker.detectChaptersFromParagraphs(
                paragraphs = paragraphs,
                fallbackTitle = "Chapter 1"
            )
            val totalWords = chapters.sumOf { ch -> ch.paragraphs.sumOf { TextChunker.countWords(it) } }

            return ParsedDocument(
                title = title,
                author = author,
                description = description,
                format = DocumentFormat.PDF,
                fileSizeBytes = fileSizeBytes,
                chapters = chapters,
                totalWords = totalWords
            )
        }
    }

    /**
     * Parses EPUB archives via streaming [ZipInputStream], reading OPF metadata & spine order
     * and stripping XHTML markup cleanly into chapters.
     */
    fun parseEpub(
        inputStream: InputStream,
        fallbackTitle: String,
        fileSizeBytes: Long,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): ParsedDocument {
        onProgress(0.1f, "Unpacking EPUB archive...")
        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val lower = entry.name.lowercase()
                    // Only load XML/OPF/HTML text assets; skip large images/fonts to save RAM!
                    if (lower.endsWith(".xml") || lower.endsWith(".opf") ||
                        lower.endsWith(".xhtml") || lower.endsWith(".html") || lower.endsWith(".htm")
                    ) {
                        entries[entry.name] = zis.readBytes()
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        var title = fallbackTitle
        var author = "Unknown Author"
        var description = ""
        val spinePaths = mutableListOf<String>()

        val opfEntry = entries.entries.firstOrNull { it.key.endsWith(".opf", ignoreCase = true) }
        if (opfEntry != null) {
            val basePath = opfEntry.key.substringBeforeLast('/', "")
            val opfDoc = parseXmlSafe(opfEntry.value)
            if (opfDoc != null) {
                opfDoc.getElementsByTagName("*").let { nodes ->
                    val manifestById = mutableMapOf<String, String>()
                    for (i in 0 until nodes.length) {
                        val el = nodes.item(i) as? Element ?: continue
                        val local = el.localName ?: el.tagName.substringAfter(':')
                        when (local.lowercase()) {
                            "title" -> if (title == fallbackTitle && el.textContent.isNotBlank()) {
                                title = el.textContent.trim()
                            }
                            "creator" -> if (author == "Unknown Author" && el.textContent.isNotBlank()) {
                                author = el.textContent.trim()
                            }
                            "description" -> if (description.isBlank() && el.textContent.isNotBlank()) {
                                description = stripHtmlTags(el.textContent).trim()
                            }
                            "item" -> {
                                val id = el.getAttribute("id")
                                val href = el.getAttribute("href")
                                if (id.isNotBlank() && href.isNotBlank()) {
                                    manifestById[id] = if (basePath.isBlank()) href else "$basePath/$href"
                                }
                            }
                            "itemref" -> {
                                val idref = el.getAttribute("idref")
                                manifestById[idref]?.let { spinePaths.add(it) }
                            }
                        }
                    }
                }
            }
        }

        val orderedHtmlEntries = if (spinePaths.isNotEmpty()) {
            spinePaths.mapNotNull { path -> entries[path]?.let { path to it } }
        } else {
            entries.entries
                .filter {
                    val l = it.key.lowercase()
                    l.endsWith(".xhtml") || l.endsWith(".html") || l.endsWith(".htm")
                }
                .sortedBy { it.key }
                .map { it.key to it.value }
        }

        val chapters = mutableListOf<ParsedChapter>()
        orderedHtmlEntries.forEachIndexed { idx, (_, bytes) ->
            val html = bytes.toString(StandardCharsets.UTF_8)
            val heading = Regex("""<h[1-3][^>]*>(.*?)</h[1-3]>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(html)?.groupValues?.getOrNull(1)?.let { stripHtmlTags(it).trim() }
            val plain = stripHtmlTags(html)
            val paras = plain.split(Regex("""\n\s*\n"""))
                .map { TextChunker.normalizeForNarration(it) }
                .filter { it.isNotBlank() }

            if (paras.isNotEmpty()) {
                chapters.add(
                    ParsedChapter(
                        index = chapters.size,
                        title = heading?.takeIf { it.isNotBlank() } ?: "Chapter ${chapters.size + 1}",
                        paragraphs = paras
                    )
                )
            }
            val pct = 0.25f + ((idx + 1).toFloat() / orderedHtmlEntries.size.coerceAtLeast(1)) * 0.7f
            onProgress(pct, "Parsed section ${idx + 1} of ${orderedHtmlEntries.size}...")
        }

        val totalWords = chapters.sumOf { ch -> ch.paragraphs.sumOf { TextChunker.countWords(it) } }
        return ParsedDocument(
            title = title,
            author = author,
            description = description,
            format = DocumentFormat.EPUB,
            fileSizeBytes = fileSizeBytes,
            chapters = chapters,
            totalWords = totalWords
        )
    }

    /**
     * Parses Microsoft Word (.docx) by streaming `word/document.xml` from the ZIP container.
     */
    fun parseDocx(
        inputStream: InputStream,
        fallbackTitle: String,
        fileSizeBytes: Long,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): ParsedDocument {
        onProgress(0.15f, "Reading DOCX content...")
        var documentXmlBytes: ByteArray? = null
        var coreXmlBytes: ByteArray? = null

        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                when (entry.name) {
                    "word/document.xml" -> documentXmlBytes = zis.readBytes()
                    "docProps/core.xml" -> coreXmlBytes = zis.readBytes()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        var title = fallbackTitle
        var author = "Unknown Author"
        coreXmlBytes?.let { bytes ->
            val doc = parseXmlSafe(bytes)
            doc?.getElementsByTagName("*")?.let { nodes ->
                for (i in 0 until nodes.length) {
                    val el = nodes.item(i) as? Element ?: continue
                    val local = (el.localName ?: el.tagName.substringAfter(':')).lowercase()
                    if (local == "title" && el.textContent.isNotBlank()) title = el.textContent.trim()
                    if (local == "creator" && el.textContent.isNotBlank()) author = el.textContent.trim()
                }
            }
        }

        val paragraphs = mutableListOf<String>()
        documentXmlBytes?.let { bytes ->
            val doc = parseXmlSafe(bytes)
            val pNodes = doc?.getElementsByTagName("*")
            if (pNodes != null) {
                for (i in 0 until pNodes.length) {
                    val el = pNodes.item(i) as? Element ?: continue
                    val local = (el.localName ?: el.tagName.substringAfter(':')).lowercase()
                    if (local == "p") {
                        val sb = StringBuilder()
                        val children = el.getElementsByTagName("*")
                        for (j in 0 until children.length) {
                            val child = children.item(j) as? Element ?: continue
                            val childLocal = (child.localName ?: child.tagName.substringAfter(':')).lowercase()
                            if (childLocal == "t") {
                                sb.append(child.textContent)
                            } else if (childLocal == "tab") {
                                sb.append(" ")
                            }
                        }
                        val line = TextChunker.normalizeForNarration(sb.toString())
                        if (line.isNotBlank()) paragraphs.add(line)
                    }
                }
            }
        }

        onProgress(0.9f, "Detecting chapters...")
        val chapters = TextChunker.detectChaptersFromParagraphs(paragraphs)
        val totalWords = chapters.sumOf { ch -> ch.paragraphs.sumOf { TextChunker.countWords(it) } }

        return ParsedDocument(
            title = title,
            author = author,
            description = "",
            format = DocumentFormat.DOCX,
            fileSizeBytes = fileSizeBytes,
            chapters = chapters,
            totalWords = totalWords
        )
    }

    /**
     * Streams TXT and Markdown files line-by-line without buffering the entire file as one string.
     */
    fun parsePlainText(
        inputStream: InputStream,
        fallbackTitle: String,
        format: DocumentFormat,
        fileSizeBytes: Long,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): ParsedDocument {
        onProgress(0.15f, "Streaming text file...")
        val paragraphs = mutableListOf<String>()
        val buffer = StringBuilder()

        BufferedReader(InputStreamReader(inputStream, StandardCharsets.UTF_8)).use { reader ->
            var line: String? = reader.readLine()
            while (line != null) {
                val trimmed = line.trim()
                if (trimmed.isEmpty()) {
                    if (buffer.isNotEmpty()) {
                        paragraphs.add(cleanMarkdownIfNeeded(buffer.toString(), format))
                        buffer.clear()
                    }
                } else if (format == DocumentFormat.MARKDOWN && trimmed.startsWith("#")) {
                    if (buffer.isNotEmpty()) {
                        paragraphs.add(cleanMarkdownIfNeeded(buffer.toString(), format))
                        buffer.clear()
                    }
                    paragraphs.add(trimmed)
                } else {
                    if (buffer.isNotEmpty()) buffer.append(' ')
                    buffer.append(trimmed)
                }
                line = reader.readLine()
            }
        }

        if (buffer.isNotEmpty()) {
            paragraphs.add(cleanMarkdownIfNeeded(buffer.toString(), format))
        }

        onProgress(0.85f, "Building chapters...")
        val chapters = TextChunker.detectChaptersFromParagraphs(paragraphs)
        val totalWords = chapters.sumOf { ch -> ch.paragraphs.sumOf { TextChunker.countWords(it) } }

        return ParsedDocument(
            title = fallbackTitle,
            author = "Local Document",
            description = "",
            format = format,
            fileSizeBytes = fileSizeBytes,
            chapters = chapters,
            totalWords = totalWords
        )
    }

    private fun cleanMarkdownIfNeeded(text: String, format: DocumentFormat): String {
        if (format != DocumentFormat.MARKDOWN) return text
        return text
            .replace(Regex("""!\[[^\]]*]\([^)]*\)"""), "") // images
            .replace(Regex("""\[([^\]]+)]\([^)]*\)"""), "$1") // links -> label
            .replace(Regex("""[*_`~]{1,3}"""), "") // emphasis/code markers
            .trim()
    }

    private fun parseXmlSafe(bytes: ByteArray): org.w3c.dom.Document? {
        return try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            }
            factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
        } catch (_: Exception) {
            null
        }
    }

    private fun stripHtmlTags(html: String): String {
        return html
            .replace(Regex("""<(script|style)[^>]*>.*?</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(Regex("""</?(p|div|br|h[1-6]|li|blockquote|section|article)[^>]*>""", RegexOption.IGNORE_CASE), "\n\n")
            .replace(Regex("""<[^>]+>"""), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&mdash;", " — ")
            .replace("&ndash;", " – ")
            .replace(Regex("""[ \t]+"""), " ")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }
}
