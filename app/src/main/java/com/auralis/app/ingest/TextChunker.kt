package com.auralis.app.ingest

import com.auralis.app.model.BookChapter
import com.auralis.app.model.NarrationChunk
import com.auralis.app.model.ParsedChapter
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Cleans extracted document text, detects chapters in raw books/PDFs, and splits prose into
 * natural sentence-bounded chunks sized for responsive AI TTS streaming and caching.
 */
object TextChunker {
    const val DEFAULT_TARGET_CHUNK_CHARS = 1400
    const val HARD_MAX_CHUNK_CHARS = 2200
    const val AVERAGE_WORDS_PER_MINUTE = 155.0

    private val chapterHeadingRegex = Regex(
        pattern = """^(?:#{1,3}\s+)?(?:(?:chapter|chap\.|part|book|section|act|scene)\s+(?:[0-9]+|[ivxlcdm]+|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)\b.*|prologue\b.*|epilogue\b.*|introduction\b.*|preface\b.*|foreword\b.*|appendix\s+[a-z0-9]+.*)$""",
        option = RegexOption.IGNORE_CASE
    )

    private val sentenceSplitRegex = Regex("""(?<=[.!?]["”’)\]]?)\s+(?=[A-Z0-9“"‘'(\[])""")

    /**
     * Normalizes common PDF/DOCX extraction artifacts so AI narrators read smoothly.
     */
    fun normalizeForNarration(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            // Re-join words hyphenated across PDF line breaks (e.g., "extra-\nordinary")
            .replace(Regex("""([A-Za-z])-\n([a-z])"""), "$1$2")
            // Common PDF ligatures
            .replace("\uFB01", "fi")
            .replace("\uFB02", "fl")
            .replace("\uFB00", "ff")
            .replace("\uFB03", "ffi")
            .replace("\uFB04", "ffl")
            // Remove stray soft hyphens & control characters except newline/tab
            .replace("\u00AD", "")
            .replace(Regex("""[\u0000-\u0008\u000B\u000C\u000E-\u001F]"""), " ")
            // Collapse excessive inline spaces while keeping paragraph breaks
            .replace(Regex("""[ \t]{2,}"""), " ")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    /**
     * Groups raw paragraphs into logical chapters when the source file (e.g., TXT or flat PDF)
     * doesn't already provide an explicit chapter table of contents.
     */
    fun detectChaptersFromParagraphs(
        paragraphs: List<String>,
        fallbackTitle: String = "Chapter 1"
    ): List<ParsedChapter> {
        val cleaned = paragraphs.map { normalizeForNarration(it) }.filter { it.isNotBlank() }
        if (cleaned.isEmpty()) return emptyList()

        val chapters = mutableListOf<ParsedChapter>()
        var currentTitle = fallbackTitle
        val currentParagraphs = mutableListOf<String>()

        for (para in cleaned) {
            val singleLine = para.lines().firstOrNull()?.trim().orEmpty()
            val isHeading = para.length <= 120 &&
                para.lines().size <= 2 &&
                chapterHeadingRegex.matches(singleLine)

            if (isHeading) {
                if (currentParagraphs.isNotEmpty()) {
                    chapters.add(
                        ParsedChapter(
                            index = chapters.size,
                            title = currentTitle,
                            paragraphs = currentParagraphs.toList()
                        )
                    )
                    currentParagraphs.clear()
                }
                currentTitle = singleLine.removePrefix("###").removePrefix("##").removePrefix("#").trim()
            } else {
                currentParagraphs.add(para)
            }
        }

        if (currentParagraphs.isNotEmpty()) {
            chapters.add(
                ParsedChapter(
                    index = chapters.size,
                    title = currentTitle,
                    paragraphs = currentParagraphs.toList()
                )
            )
        }

        // If a massive flat book had no detectable chapter headings, subdivide into pleasant ~2,500-word sections
        if (chapters.size == 1 && countWords(chapters[0].paragraphs.joinToString(" ")) > 3200) {
            return subdivideLongChapter(chapters[0].paragraphs, targetWordsPerSection = 2200)
        }

        return chapters
    }

    private fun subdivideLongChapter(
        paragraphs: List<String>,
        targetWordsPerSection: Int
    ): List<ParsedChapter> {
        val result = mutableListOf<ParsedChapter>()
        val bucket = mutableListOf<String>()
        var wordsInBucket = 0

        for (p in paragraphs) {
            val w = countWords(p)
            if (bucket.isNotEmpty() && wordsInBucket + w > targetWordsPerSection) {
                result.add(
                    ParsedChapter(
                        index = result.size,
                        title = "Section ${result.size + 1}",
                        paragraphs = bucket.toList()
                    )
                )
                bucket.clear()
                wordsInBucket = 0
            }
            bucket.add(p)
            wordsInBucket += w
        }

        if (bucket.isNotEmpty()) {
            result.add(
                ParsedChapter(
                    index = result.size,
                    title = "Section ${result.size + 1}",
                    paragraphs = bucket.toList()
                )
            )
        }
        return result
    }

    /**
     * Converts parsed chapters into Room-ready [BookChapter] and [NarrationChunk] lists.
     */
    fun buildChaptersAndChunks(
        bookId: String,
        parsedChapters: List<ParsedChapter>,
        targetChunkChars: Int = DEFAULT_TARGET_CHUNK_CHARS
    ): Pair<List<BookChapter>, List<NarrationChunk>> {
        val effectiveTarget = targetChunkChars.coerceIn(400, HARD_MAX_CHUNK_CHARS)
        val bookChapters = mutableListOf<BookChapter>()
        val allChunks = mutableListOf<NarrationChunk>()

        for ((chapterIdx, parsed) in parsedChapters.withIndex()) {
            val startChunkIndex = allChunks.size
            val chunkTexts = chunkParagraphs(parsed.paragraphs, effectiveTarget)
            var chapterWordCount = 0
            var chapterDurationSec = 0

            for (chunkText in chunkTexts) {
                val words = countWords(chunkText)
                val durationSec = estimateDurationSeconds(words)
                chapterWordCount += words
                chapterDurationSec += durationSec

                val globalIdx = allChunks.size
                allChunks.add(
                    NarrationChunk(
                        id = "${bookId}_c${chapterIdx}_k${globalIdx}",
                        bookId = bookId,
                        chapterIndex = chapterIdx,
                        chunkIndex = globalIdx,
                        text = chunkText,
                        wordCount = words,
                        estimatedDurationSec = durationSec
                    )
                )
            }

            if (allChunks.size > startChunkIndex) {
                bookChapters.add(
                    BookChapter(
                        id = "${bookId}_ch_${chapterIdx}",
                        bookId = bookId,
                        index = chapterIdx,
                        title = parsed.title.ifBlank { "Chapter ${chapterIdx + 1}" },
                        wordCount = chapterWordCount,
                        startChunkIndex = startChunkIndex,
                        endChunkIndex = allChunks.size - 1,
                        estimatedDurationSec = chapterDurationSec
                    )
                )
            }
        }

        return bookChapters to allChunks
    }

    fun chunkParagraphs(
        paragraphs: List<String>,
        targetChars: Int = DEFAULT_TARGET_CHUNK_CHARS
    ): List<String> {
        val chunks = mutableListOf<String>()
        val current = StringBuilder()

        fun flush() {
            val text = current.toString().trim()
            if (text.isNotEmpty()) {
                chunks.add(text)
            }
            current.clear()
        }

        for (rawPara in paragraphs) {
            val para = normalizeForNarration(rawPara)
            if (para.isEmpty()) continue

            if (para.length > HARD_MAX_CHUNK_CHARS) {
                // Split very long paragraph along sentence boundaries
                val sentences = splitIntoSentences(para)
                for (sentence in sentences) {
                    appendUnit(sentence, current, targetChars, chunks)
                }
            } else {
                appendUnit(para, current, targetChars, chunks, separator = "\n\n")
            }
        }
        flush()
        return chunks
    }

    private fun appendUnit(
        unit: String,
        current: StringBuilder,
        targetChars: Int,
        chunks: MutableList<String>,
        separator: String = " "
    ) {
        if (unit.length > HARD_MAX_CHUNK_CHARS) {
            if (current.isNotEmpty()) {
                chunks.add(current.toString().trim())
                current.clear()
            }
            // Fallback word-level split for extremely long unpunctuated blocks
            var start = 0
            while (start < unit.length) {
                var end = (start + targetChars).coerceAtMost(unit.length)
                if (end < unit.length) {
                    val lastSpace = unit.lastIndexOf(' ', end)
                    if (lastSpace > start + 200) {
                        end = lastSpace
                    }
                }
                val slice = unit.substring(start, end).trim()
                if (slice.isNotEmpty()) chunks.add(slice)
                start = end
            }
            return
        }

        if (current.isNotEmpty() && current.length + separator.length + unit.length > targetChars) {
            chunks.add(current.toString().trim())
            current.clear()
        }

        if (current.isNotEmpty()) {
            current.append(separator)
        }
        current.append(unit)
    }

    fun splitIntoSentences(text: String): List<String> {
        return text.split(sentenceSplitRegex)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    fun countWords(text: String): Int {
        if (text.isBlank()) return 0
        return text.trim().split(Regex("""\s+""")).count { it.isNotBlank() }
    }

    fun estimateDurationSeconds(wordCount: Int): Int {
        if (wordCount <= 0) return 0
        return max(1, ((wordCount / AVERAGE_WORDS_PER_MINUTE) * 60.0).roundToInt())
    }
}
