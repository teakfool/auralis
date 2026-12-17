package com.auralis.app

import com.auralis.app.model.NarrationChunk
import com.auralis.app.model.TtsEngineType
import com.auralis.app.model.UserPreferences
import com.auralis.app.tts.AudioChunkCache
import com.auralis.app.tts.GeminiTtsEngine
import com.auralis.app.tts.SynthesisRequest
import com.auralis.app.tts.SynthesisResult
import com.auralis.app.tts.TtsEngine
import com.auralis.app.tts.TtsOrchestrator
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64

class GeminiTtsEngineAndCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var mockServer: MockWebServer

    @Before
    fun setUp() {
        mockServer = MockWebServer()
        mockServer.start()
    }

    @After
    fun tearDown() {
        mockServer.shutdown()
    }

    @Test
    fun `GeminiTtsEngine sends valid v1beta interactions request and decodes WAV audio`() = runTest {
        val fakeWavBytes = ByteArray(128) { idx -> if (idx < 4) "RIFF"[idx].code.toByte() else idx.toByte() }
        val encodedWav = Base64.getEncoder().encodeToString(fakeWavBytes)

        mockServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "id": "int_12345",
                      "status": "completed",
                      "steps": [
                        {
                          "type": "model_output",
                          "content": [
                            {
                              "type": "audio",
                              "mime_type": "audio/wav",
                              "data": "$encodedWav"
                            }
                          ]
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )

        val engine = GeminiTtsEngine(
            engineType = TtsEngineType.GEMINI_FLASH_TTS,
            baseUrl = mockServer.url("/").toString()
        )
        val destFile = File(tempFolder.root, "chapter1.wav")
        val result = engine.synthesizeToFile(
            request = SynthesisRequest(
                bookId = "b1",
                chunkId = "c1",
                text = "Welcome aboard the lantern skiff.",
                voiceId = "Sulafat",
                stylePrompt = "warm storytelling cadence",
                apiKey = "test-api-key-123"
            ),
            destinationFile = destFile
        )

        assertTrue(result is SynthesisResult.AudioFileReady)
        val ready = result as SynthesisResult.AudioFileReady
        assertEquals(TtsEngineType.GEMINI_FLASH_TTS, ready.engineUsed)
        assertArrayEquals(fakeWavBytes, ready.file.readBytes())

        val recorded = mockServer.takeRequest()
        assertEquals("/v1beta/interactions", recorded.path)
        assertEquals("test-api-key-123", recorded.getHeader("x-goog-api-key"))
        val requestBody = recorded.body.readUtf8()
        assertTrue(requestBody.contains("\"model\":\"gemini-3.8-flash-tts\""))
        assertTrue(requestBody.contains("\"voice\":\"Sulafat\""))
        assertTrue(requestBody.contains("\"type\":\"speech_metadata\""))
        assertTrue(requestBody.contains("\"style\":\"warm storytelling cadence\""))
        assertTrue(requestBody.contains("\"mime_type\":\"audio/wav\""))
    }

    @Test
    fun `TtsOrchestrator caches synthesized WAV and falls back seamlessly when API key is missing`() = runTest {
        val cache = AudioChunkCache(File(tempFolder.root, "cache"))
        var offlineCalls = 0
        val fakeOfflineEngine = object : TtsEngine {
            override val engineType = TtsEngineType.ANDROID_SYSTEM_TTS
            override fun isConfigured(apiKey: String) = true
            override suspend fun synthesizeToFile(request: SynthesisRequest, destinationFile: File): SynthesisResult {
                offlineCalls++
                destinationFile.writeBytes(ByteArray(96) { 0x55 })
                return SynthesisResult.AudioFileReady(destinationFile, false, engineType)
            }
        }
        val geminiEngine = GeminiTtsEngine(
            engineType = TtsEngineType.GEMINI_FLASH_LITE_TTS,
            baseUrl = mockServer.url("/").toString()
        )

        val orchestrator = TtsOrchestrator(
            engines = mapOf(
                TtsEngineType.GEMINI_FLASH_LITE_TTS to geminiEngine,
                TtsEngineType.ANDROID_SYSTEM_TTS to fakeOfflineEngine
            ),
            cache = cache
        )

        val chunk = NarrationChunk(
            id = "k1",
            bookId = "b1",
            chapterIndex = 0,
            chunkIndex = 0,
            pageIndex = 1,
            text = "A crisp autumn morning.",
            wordCount = 4,
            estimatedDurationSec = 2
        )
        val prefsWithoutKey = UserPreferences(
            engineType = TtsEngineType.GEMINI_FLASH_LITE_TTS,
            geminiApiKey = "" // Not configured -> should cleanly use offline fallback
        )

        val first = orchestrator.getOrSynthesizeChunk(chunk, prefsWithoutKey)
        assertTrue(first is SynthesisResult.AudioFileReady)
        assertEquals(TtsEngineType.ANDROID_SYSTEM_TTS, (first as SynthesisResult.AudioFileReady).engineUsed)
        assertFalse(first.fromCache)
        assertEquals(1, offlineCalls)

        // Second request for the same passage must serve straight from disk cache!
        val second = orchestrator.getOrSynthesizeChunk(chunk, prefsWithoutKey)
        assertTrue(second is SynthesisResult.AudioFileReady)
        assertTrue((second as SynthesisResult.AudioFileReady).fromCache)
        assertEquals(1, offlineCalls)
    }

    @Test
    fun `AudioChunkCache enforces LRU disk cap by evicting oldest WAV files`() {
        val cache = AudioChunkCache(File(tempFolder.root, "lru_cache"))
        val oldFile = cache.resolveFile("old_chunk").apply {
            writeBytes(ByteArray(600) { 1 })
            setLastModified(1_000L)
        }
        val newFile = cache.resolveFile("new_chunk").apply {
            writeBytes(ByteArray(600) { 2 })
            setLastModified(9_000L)
        }

        cache.enforceLimit(maxBytes = 700L)

        assertFalse("Oldest file should be evicted", oldFile.exists())
        assertTrue("Newest file should remain cached", newFile.exists())
        assertEquals(1, cache.cachedFileCount())
    }
}
