package com.auralis.app.ingest

import com.auralis.app.model.BookChapter
import com.auralis.app.model.NarrationChunk
import com.auralis.app.model.ParsedChapter
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Cleans extracted document text, strips PDF header/footer/page-number noise, detects chapters,
 * and splits prose into Kokoro-82M-safe chunks (~150-240 words, safely below the 510-phoneme-token
 * inference ceiling) with a fast-start 1-2 sentence opening chunk per chapter for instant Audible-like
 * time-to-first-audio.
 */
object TextChunker {
    // Kokoro-82M ONNX enforces a 510-token ceiling per inference call.
    // Targeting 150-200 words (hard cap 240 words / 1,450 chars) keeps every chunk safely below 510 tokens.
    const val KOKORO_SAFE_TARGET_WORDS = 185
    const val KOKORO_HARD_MAX_WORDS = 240
    const val FAST_START_LEAD_WORDS = 48
    const val FAST_START_LEAD_CHARS = 340
    const val DEFAULT_TARGET_CHUNK_CHARS = 1150
    const val HARD_MAX_CHUNK_CHARS = 1450
    const val AVERAGE_WORDS_PER_MINUTE = 155.0

    private val chapterHeadingRegex = Regex(
        pattern = """^(?:#{1,3}\s+)?(?:(?:chapter|chap\.|part|book|section|act|scene)\s+(?:[0-9]+|[ivxlcdm]+|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)\b.*|prologue\b.*|epilogue\b.*|introduction\b.*|preface\b.*|foreword\b.*|appendix\s+[a-z0-9]+.*)$""",
        option = RegexOption.IGNORE_CASE
    )

    private val sentenceSplitRegex = Regex("""(?<=[.!?]["”’)\]]?)\s+(?=[A-Z0-9“"‘'(\[])""")

    // Matches isolated PDF page-number & running-footer artifacts so TTS never reads "Page 14" mid-sentence
    private val pageNumberLineRegex = Regex(
        pattern = """^(?:[-–—•|·\s]*\d{1,4}[-–—•|·\s]*|page\s+\d{1,4}(?:\s*(?:of|/)\s*\d{1,4})?|p\.\s*\d{1,4}|\d{1,4}\s*/\s*\d{1,4}|[ivxlcdm]{1,6})$""",
        option = RegexOption.IGNORE_CASE
    )

    /**
     * Normalizes common PDF/DOCX extraction artifacts so AI narrators and G2P phonemizers read smoothly.
     */
    fun normalizeForNarration(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            // Re-join words hyphenated across PDF line breaks (e.g., "extra-\nordinary" -> "extraordinary")
            .replace(Regex("""([A-Za-z])-\s*\n\s*([a-z])"""), "$1$2")
            // Common PDF ligatures
            .replace("\uFB01", "fi")
            .replace("\uFB02", "fl")
            .replace("\uFB00", "ff")
            .replace("\uFB03", "ffi")
            .replace("\uFB04", "ffl")
            // Remove stray soft hyphens & non-printable control characters
            .replace("\u00AD", "")
            .replace(Regex("""[\u0000-\u0008\u000B\u000C\u000E-\u001F]"""), " ")
            // Collapse excessive inline spaces while keeping paragraph breaks
            .replace(Regex("""[ \t]{2,}"""), " ")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    /**
     * Strips stray standalone page numbers and optional repeating running header/footer lines
     * from a PDF page before it enters chapter detection and G2P phonemization.
     */
    fun stripNoiseLines(
        pageText: String,
        repeatedHeadersOrFooters: Set<String> = emptySet()
    ): String {
        if (pageText.isBlank()) return ""
        val cleanedLines = pageText.lines().filter { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return@filter true
            if (pageNumberLineRegex.matches(trimmed)) return@filter false
            if (trimmed.lowercase() in repeatedHeadersOrFooters) return@filter false
            true
        }
        return normalizeForNarration(cleanedLines.joinToString("\n"))
    }

    /**
     * Detects short header/footer lines that repeat across 3+ pages in a PDF so they can be
     * removed even if they fall slightly inside the 8% page margin crop.
     */
    fun detectRepeatedRunningHeaders(rawPages: List<String>): Set<String> {
        if (rawPages.size < 3) return emptySet()
        val counts = mutableMapOf<String, Int>()
        for (page in rawPages) {
            val nonBlank = page.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val edgeCandidates = (nonBlank.take(2) + nonBlank.takeLast(2)).distinct()
            for (line in edgeCandidates) {
                if (line.length in 3..80 && !chapterHeadingRegex.matches(line)) {
                    val key = line.lowercase()
                    counts[key] = (counts[key] ?: 0) + 1
                }
            }
        }
        val threshold = max(3, (rawPages.size * 0.35).roundToInt())
        return counts.filterValues { it >= threshold }.keys
    }

    /**
     * Groups raw paragraphs (optionally tagged with PDF page numbers) into logical chapters.
     */
    fun detectChaptersFromParagraphs(
        paragraphs: List<String>,
        fallbackTitle: String = "Chapter 1",
        paragraphPages: List<Int> = emptyList()
    ): List<ParsedChapter> {
        val pairs = paragraphs.mapIndexedNotNull { idx, raw ->
            val norm = normalizeForNarration(raw)
            if (norm.isBlank()) null else norm to (paragraphPages.getOrElse(idx) { 0 })
        }
        if (pairs.isEmpty()) return emptyList()

        val chapters = mutableListOf<ParsedChapter>()
        var currentTitle = fallbackTitle
        val currentParagraphs = mutableListOf<String>()
        val currentPages = mutableListOf<Int>()

        for ((para, page) in pairs) {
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
                            paragraphs = currentParagraphs.toList(),
                            paragraphPages = currentPages.toList()
                        )
                    )
                    currentParagraphs.clear()
                    currentPages.clear()
                }
                currentTitle = singleLine.removePrefix("###").removePrefix("##").removePrefix("#").trim()
            } else {
                currentParagraphs.add(para)
                currentPages.add(page)
            }
        }

        if (currentParagraphs.isNotEmpty()) {
            chapters.add(
                ParsedChapter(
                    index = chapters.size,
                    title = currentTitle,
                    paragraphs = currentParagraphs.toList(),
                    paragraphPages = currentPages.toList()
                )
            )
        }

        if (chapters.size == 1 && countWords(chapters[0].paragraphs.joinToString(" ")) > 3200) {
            return subdivideLongChapter(
                paragraphs = chapters[0].paragraphs,
                paragraphPages = chapters[0].paragraphPages,
                targetWordsPerSection = 2200
            )
        }

        return chapters
    }

    private fun subdivideLongChapter(
        paragraphs: List<String>,
        paragraphPages: List<Int>,
        targetWordsPerSection: Int
    ): List<ParsedChapter> {
        val result = mutableListOf<ParsedChapter>()
        val bucket = mutableListOf<String>()
        val pageBucket = mutableListOf<Int>()
        var wordsInBucket = 0

        for ((idx, p) in paragraphs.withIndex()) {
            val w = countWords(p)
            val page = paragraphPages.getOrElse(idx) { 0 }
            if (bucket.isNotEmpty() && wordsInBucket + w > targetWordsPerSection) {
                result.add(
                    ParsedChapter(
                        index = result.size,
                        title = "Section ${result.size + 1}",
                        paragraphs = bucket.toList(),
                        paragraphPages = pageBucket.toList()
                    )
                )
                bucket.clear()
                pageBucket.clear()
                wordsInBucket = 0
            }
            bucket.add(p)
            pageBucket.add(page)
            wordsInBucket += w
        }

        if (bucket.isNotEmpty()) {
            result.add(
                ParsedChapter(
                    index = result.size,
                    title = "Section ${result.size + 1}",
                    paragraphs = bucket.toList(),
                    paragraphPages = pageBucket.toList()
                )
            )
        }
        return result
    }

    /**
     * Converts parsed chapters into Room-ready [BookChapter] and Kokoro-safe [NarrationChunk] lists.
     * The opening chunk of each chapter uses a 1-2 sentence fast-start budget so playback begins
     * almost instantaneously while subsequent chunks buffer ahead at 150-240 words each.
     */
    fun buildChaptersAndChunks(
        bookId: String,
        parsedChapters: List<ParsedChapter>,
        targetChunkChars: Int = DEFAULT_TARGET_CHUNK_CHARS,
        fastStartFirstChunk: Boolean = true
    ): Pair<List<BookChapter>, List<NarrationChunk>> {
        val effectiveTargetChars = targetChunkChars.coerceIn(400, HARD_MAX_CHUNK_CHARS)
        val bookChapters = mutableListOf<BookChapter>()
        val allChunks = mutableListOf<NarrationChunk>()

        for ((chapterIdx, parsed) in parsedChapters.withIndex()) {
            val startChunkIndex = allChunks.size
            val chunkItems = chunkParagraphsWithPages(
                paragraphs = parsed.paragraphs,
                paragraphPages = parsed.paragraphPages,
                targetChars = effectiveTargetChars,
                targetWords = KOKORO_SAFE_TARGET_WORDS,
                hardMaxWords = KOKORO_HARD_MAX_WORDS,
                fastStartFirstChunk = fastStartFirstChunk
            )
            var chapterWordCount = 0
            var chapterDurationSec = 0

            for ((chunkText, pageIdx) in chunkItems) {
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
                        pageIndex = pageIdx,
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
        targetChars: Int = DEFAULT_TARGET_CHUNK_CHARS,
        fastStartFirstChunk: Boolean = false
    ): List<String> = chunkParagraphsWithPages(
        paragraphs = paragraphs,
        paragraphPages = emptyList(),
        targetChars = targetChars,
        targetWords = KOKORO_SAFE_TARGET_WORDS,
        hardMaxWords = KOKORO_HARD_MAX_WORDS,
        fastStartFirstChunk = fastStartFirstChunk
    ).map { it.first }

    /**
     * Runtime safety splitter guaranteeing no single Kokoro-82M inference call ever exceeds
     * [maxWords] (~240 words, strictly below Kokoro's 510-phoneme-token limit).
     */
    fun splitForKokoroTokenLimit(
        text: String,
        maxWords: Int = KOKORO_HARD_MAX_WORDS
    ): List<String> {
        val norm = normalizeForNarration(text)
        if (norm.isEmpty()) return emptyList()
        if (countWords(norm) <= maxWords && norm.length <= HARD_MAX_CHUNK_CHARS) {
            return listOf(norm)
        }
        return chunkParagraphsWithPages(
            paragraphs = norm.split(Regex("""\n\s*\n""")),
            paragraphPages = emptyList(),
            targetChars = HARD_MAX_CHUNK_CHARS,
            targetWords = maxWords,
            hardMaxWords = maxWords,
            fastStartFirstChunk = false
        ).map { it.first }
    }

    private fun chunkParagraphsWithPages(
        paragraphs: List<String>,
        paragraphPages: List<Int>,
        targetChars: Int,
        targetWords: Int,
        hardMaxWords: Int,
        fastStartFirstChunk: Boolean
    ): List<Pair<String, Int>> {
        val chunks = mutableListOf<Pair<String, Int>>()
        val current = StringBuilder()
        var currentWords = 0
        var currentPage = 0
        var needFastStart = fastStartFirstChunk

        fun activeCharLimit(): Int =
            if (needFastStart && chunks.isEmpty()) FAST_START_LEAD_CHARS else targetChars

        fun activeWordLimit(): Int =
            if (needFastStart && chunks.isEmpty()) FAST_START_LEAD_WORDS else targetWords

        fun flush() {
            val text = current.toString().trim()
            if (text.isNotEmpty()) {
                chunks.add(text to currentPage)
                needFastStart = false
            }
            current.clear()
            currentWords = 0
        }

        fun appendSentenceOrUnit(unit: String, page: Int, separator: String = " ") {
            val unitWords = countWords(unit)
            if (unitWords == 0) return

            // If a single unpunctuated block is huge, split cleanly on word boundaries
            if (unitWords > hardMaxWords || unit.length > HARD_MAX_CHUNK_CHARS) {
                flush()
                val words = unit.split(Regex("""\s+""")).filter { it.isNotBlank() }
                var start = 0
                while (start < words.size) {
                    val step = if (needFastStart && chunks.isEmpty()) {
                        FAST_START_LEAD_WORDS
                    } else {
                        targetWords.coerceAtMost(hardMaxWords)
                    }
                    val end = (start + step).coerceAtMost(words.size)
                    val slice = words.subList(start, end).joinToString(" ")
                    chunks.add(slice to page)
                    needFastStart = false
                    start = end
                }
                return
            }

            val wouldExceedChars = current.isNotEmpty() &&
                (current.length + separator.length + unit.length > activeCharLimit())
            val wouldExceedWords = current.isNotEmpty() &&
                (currentWords + unitWords > activeWordLimit())

            if (wouldExceedChars || wouldExceedWords) {
                flush()
            }

            if (current.isEmpty()) {
                currentPage = page
            } else {
                current.append(separator)
            }
            current.append(unit)
            currentWords += unitWords

            // Flush immediately once we have 1-2 crisp sentences for the fast-start opening chunk
            if (needFastStart && chunks.isEmpty() &&
                (currentWords >= 22 || current.length >= 160)
            ) {
                flush()
            }
        }

        for ((idx, rawPara) in paragraphs.withIndex()) {
            val para = normalizeForNarration(rawPara)
            if (para.isEmpty()) continue
            val page = paragraphPages.getOrElse(idx) { 0 }
            val paraWords = countWords(para)

            val shouldSplitBySentence = (needFastStart && chunks.isEmpty()) ||
                paraWords > targetWords ||
                para.length > targetChars

            if (shouldSplitBySentence) {
                val sentences = splitIntoSentences(para)
                for (sentence in sentences) {
                    appendSentenceOrUnit(sentence, page, separator = " ")
                }
            } else {
                appendSentenceOrUnit(para, page, separator = "\n\n")
            }
        }

        flush()
        return chunks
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
