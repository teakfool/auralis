package com.auralis.app

import com.auralis.app.ingest.PdfMarginCropper
import com.auralis.app.ingest.TextChunker
import com.auralis.app.model.NarrationChunk
import com.auralis.app.model.ParsedChapter
import com.auralis.app.model.TtsEngineType
import com.auralis.app.model.UserPreferences
import com.auralis.app.tts.AudioChunkCache
import com.auralis.app.tts.SynthesisRequest
import com.auralis.app.tts.SynthesisResult
import com.auralis.app.tts.TtsEngine
import com.auralis.app.tts.TtsOrchestrator
import com.auralis.app.tts.WavFileWriter
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AudiblePipelineUpgradesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `PdfMarginCropper excludes top and bottom 8 percent margins cleanly`() {
        // Standard US Letter PDF page (612 x 792 pt)
        val bounds = PdfMarginCropper.computeBodyRegion(pageWidth = 612f, pageHeight = 792f)
        assertEquals(792f * 0.08f, bounds.top, 0.01f)
        assertEquals(792f * 0.92f, bounds.bottom, 0.01f)
        assertEquals(792f * 0.84f, bounds.height, 0.01f)
        assertTrue(bounds.left > 0f && bounds.right < 612f)
    }

    @Test
    fun `strips PDF page numbers and repeating running headers before G2P phonemization`() {
        val rawPages = listOf(
            "THE LIGHTHOUSE CHRONICLES\nMara opened the cedar shutter to greet the harbor dawn.\nPage 14 of 320",
            "THE LIGHTHOUSE CHRONICLES\nThe barometer rose steadily as silver terns crossed the bay.\n- 15 -",
            "THE LIGHTHOUSE CHRONICLES\nA distant bell echoed over the breakwater in the mist.\n16"
        )
        val repeated = TextChunker.detectRepeatedRunningHeaders(rawPages)
        assertTrue("Expected repeating running header to be detected", "the lighthouse chronicles" in repeated)

        val cleanedPage1 = TextChunker.stripNoiseLines(rawPages[0], repeated)
        assertFalse(cleanedPage1.contains("THE LIGHTHOUSE CHRONICLES"))
        assertFalse(cleanedPage1.contains("Page 14"))
        assertTrue(cleanedPage1.contains("Mara opened the cedar shutter"))
    }

    @Test
    fun `enforces fast-start opening chunk and Kokoro 510-token safe ceiling across long chapter`() {
        val sentences = (1..36).map { i ->
            "Sentence number $i describes the sunlit granite coastline where warm ocean breezes carry quiet stories across the cove."
        }
        val chapter = ParsedChapter(
            index = 0,
            title = "Chapter 1: Coastline",
            paragraphs = listOf(sentences.joinToString(" ")),
            paragraphPages = listOf(4)
        )

        val (_, chunks) = TextChunker.buildChaptersAndChunks(
            bookId = "book_coastal",
            parsedChapters = listOf(chapter),
            fastStartFirstChunk = true
        )

        assertTrue("Expected multiple chunks for 600+ word chapter", chunks.size >= 4)
        // Fast-start opening chunk is 1-2 crisp sentences so Kokoro begins speaking almost immediately!
        assertTrue(
            "Fast-start chunk should be concise (<= 60 words), was ${chunks.first().wordCount}",
            chunks.first().wordCount <= 60
        )
        assertEquals(4, chunks.first().pageIndex)
        // Every single chunk stays strictly under Kokoro's 510-phoneme-token ceiling (<= 240 words)
        assertTrue(
            "Every chunk must respect Kokoro's hard word cap (${TextChunker.KOKORO_HARD_MAX_WORDS})",
            chunks.all { it.wordCount <= TextChunker.KOKORO_HARD_MAX_WORDS }
        )
    }

    @Test
    fun `splitForKokoroTokenLimit and WavFileWriter stitch oversized passages safely`() {
        val giant = "Sunlight drifted slowly through the tall cedar pines near the quiet northern shoreline. ".repeat(55)
        val parts = TextChunker.splitForKokoroTokenLimit(giant)
        assertTrue("Expected >= 3 safe sub-segments", parts.size >= 3)
        assertTrue(parts.all { TextChunker.countWords(it) <= TextChunker.KOKORO_HARD_MAX_WORDS })

        val seg1 = FloatArray(100) { 0.25f }
        val seg2 = FloatArray(100) { -0.25f }
        val stitched = WavFileWriter.concatenateWithSilence(listOf(seg1, seg2), sampleRate = 24000, silenceGapMs = 100)
        // 100 + 2400 silence samples + 100
        assertEquals(2600, stitched.size)
        assertEquals(0.0f, stitched[500], 0.0001f)
    }

    @Test
    fun `per-book audiobooks cache stores deterministic WAV paths and multi-chunk bufferAhead pre-generates next 3 chunks`() = runTest {
        val cacheRoot = File(tempFolder.root, "audiobooks")
        val cache = AudioChunkCache(cacheRoot)
        val synthesizedIds = mutableListOf<String>()

        val fakeEngine = object : TtsEngine {
            override val engineType = TtsEngineType.ANDROID_SYSTEM_TTS
            override fun isConfigured(apiKey: String) = true
            override suspend fun synthesizeToFile(request: SynthesisRequest, destinationFile: File): SynthesisResult {
                synthesizedIds.add(request.chunkId)
                destinationFile.parentFile?.mkdirs()
                destinationFile.writeBytes(ByteArray(128) { 0x33 })
                return SynthesisResult.AudioFileReady(destinationFile, false, engineType)
            }
        }

        val orchestrator = TtsOrchestrator(
            engines = mapOf(TtsEngineType.ANDROID_SYSTEM_TTS to fakeEngine),
            cache = cache
        )

        val chunks = (0..4).map { idx ->
            NarrationChunk(
                id = "bk1_c0_k$idx",
                bookId = "bk1",
                chapterIndex = 0,
                chunkIndex = idx,
                pageIndex = idx + 1,
                text = "Passage $idx of the coastal almanac.",
                wordCount = 6,
                estimatedDurationSec = 3
            )
        }
        val prefs = UserPreferences(
            engineType = TtsEngineType.ANDROID_SYSTEM_TTS,
            autoPrefetchNextChunk = true
        )

        // Play chunk 0 -> verify deterministic path under audiobooks/bk1/bk1_ch0_k0_*.wav
        val res0 = orchestrator.getOrSynthesizeChunk(chunks[0], prefs) as SynthesisResult.AudioFileReady
        assertEquals("bk1", res0.file.parentFile?.name)
        assertTrue(res0.file.name.startsWith("bk1_ch0_k0_"))

        // Trigger Audible-style lookahead background queue for chunks 1, 2, 3
        orchestrator.bufferAhead(this, chunks, currentIndex = 0, prefs = prefs, lookAheadCount = 3)
        // Wait briefly for IO coroutine to finish generating the 3 buffered chunks
        var attempts = 0
        while (orchestrator.bufferState.value.bufferedChunkIndices.size < 4 && attempts < 40) {
            delay(50)
            attempts++
        }

        val buffered = orchestrator.bufferState.value.bufferedChunkIndices
        assertTrue("Chunk 1 should be buffered ahead", 1 in buffered)
        assertTrue("Chunk 2 should be buffered ahead", 2 in buffered)
        assertTrue("Chunk 3 should be buffered ahead", 3 in buffered)
        assertEquals(4, cache.cachedFileCountForBook("bk1"))

        // Deleting book cache cleans its directory cleanly
        cache.deleteBookCache("bk1")
        assertEquals(0, cache.cachedFileCountForBook("bk1"))
    }
}
