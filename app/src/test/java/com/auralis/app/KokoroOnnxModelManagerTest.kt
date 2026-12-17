package com.auralis.app

import com.auralis.app.model.TtsEngineType
import com.auralis.app.tts.KokoroModelManager
import com.auralis.app.tts.KokoroVoiceCatalog
import com.auralis.app.tts.LocalNeuralTtsEngine
import com.auralis.app.tts.LocalNeuralVoicePack
import com.auralis.app.tts.SynthesisRequest
import com.auralis.app.tts.SynthesisResult
import com.auralis.app.tts.TtsEngine
import com.auralis.app.tts.WavFileWriter
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File

class KokoroOnnxModelManagerTest {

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
    fun `maps all 11 Kokoro English speaker IDs and Gemini fallback voices accurately`() {
        assertEquals(11, KokoroVoiceCatalog.all.size)
        assertEquals(0, KokoroVoiceCatalog.resolveSpeakerId("af"))
        assertEquals(1, KokoroVoiceCatalog.resolveSpeakerId("af_bella"))
        assertEquals(2, KokoroVoiceCatalog.resolveSpeakerId("af_nicole"))
        assertEquals(3, KokoroVoiceCatalog.resolveSpeakerId("af_sarah"))
        assertEquals(5, KokoroVoiceCatalog.resolveSpeakerId("am_adam"))
        assertEquals(7, KokoroVoiceCatalog.resolveSpeakerId("bf_emma"))
        assertEquals(9, KokoroVoiceCatalog.resolveSpeakerId("bm_george"))
        assertEquals(10, KokoroVoiceCatalog.resolveSpeakerId("bm_lewis"))
        // Graceful mapping from Gemini studio voice IDs
        assertEquals(1, KokoroVoiceCatalog.resolveSpeakerId("Sulafat"))
        assertEquals(9, KokoroVoiceCatalog.resolveSpeakerId("Gacrux"))
    }

    @Test
    fun `downloads and extracts tar bz2 Kokoro-82M pack and resolves ONNX artifacts`() = runTest {
        val archiveBytes = createSyntheticKokoroTarBz2(
            rootDirName = "kokoro-int8-en-v0_19",
            files = mapOf(
                "model.int8.onnx" to ByteArray(2048) { 0x42 },
                "voices.bin" to ByteArray(512) { 0x24 },
                "tokens.txt" to "a 1\nb 2\nc 3\n".toByteArray(),
                "espeak-ng-data/phontab" to ByteArray(64) { 0x11 }
            )
        )

        mockServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(Buffer().write(archiveBytes))
        )

        val manager = KokoroModelManager(File(tempFolder.root, "models"))
        val pack = LocalNeuralVoicePack(
            id = "kokoro-int8-en-v0_19",
            displayName = "Kokoro-82M INT8 (English)",
            architecture = "Kokoro-82M int8 ONNX",
            language = "en",
            downloadSizeMb = 98,
            speakerCount = 11,
            downloadUrl = mockServer.url("/kokoro-int8-en-v0_19.tar.bz2").toString(),
            qualityNote = "Test pack"
        )

        assertFalse(manager.isPackInstalled(pack.id))
        val installResult = manager.downloadAndInstallPack(pack)
        assertTrue("Expected install success, got $installResult", installResult.isSuccess)
        assertTrue(manager.isPackInstalled(pack.id))

        val resolved = manager.resolveInstalledModelFiles(pack.id)
        assertNotNull(resolved)
        assertEquals("model.int8.onnx", resolved!!.modelFile.name)
        assertEquals("voices.bin", resolved.voicesFile.name)
        assertEquals("tokens.txt", resolved.tokensFile.name)
        assertTrue(resolved.espeakDataDir.isDirectory)

        manager.deletePack(pack.id)
        assertFalse(manager.isPackInstalled(pack.id))
        assertNull(manager.resolveInstalledModelFiles(pack.id))
    }

    @Test
    fun `WavFileWriter creates valid 16-bit PCM RIFF WAVE file`() {
        val outFile = File(tempFolder.root, "kokoro_sample.wav")
        val samples = FloatArray(2400) { i -> kotlin.math.sin(i * 0.1).toFloat() * 0.5f }
        WavFileWriter.writeFloatSamplesToWav(samples, sampleRate = 24000, destinationFile = outFile)

        assertTrue(outFile.exists())
        assertEquals(44 + samples.size * 2, outFile.length().toInt())
        val bytes = outFile.readBytes()
        assertEquals("RIFF", String(bytes.sliceArray(0..3), Charsets.US_ASCII))
        assertEquals("WAVE", String(bytes.sliceArray(8..11), Charsets.US_ASCII))
    }

    @Test
    fun `LocalNeuralTtsEngine falls back smoothly when Kokoro model pack is not yet downloaded`() = runTest {
        val manager = KokoroModelManager(File(tempFolder.root, "empty_models"))
        var fallbackUsed = false
        val fallback = object : TtsEngine {
            override val engineType = TtsEngineType.ANDROID_SYSTEM_TTS
            override fun isConfigured(apiKey: String) = true
            override suspend fun synthesizeToFile(request: SynthesisRequest, destinationFile: File): SynthesisResult {
                fallbackUsed = true
                destinationFile.writeBytes(ByteArray(128) { 1 })
                return SynthesisResult.AudioFileReady(destinationFile, false, engineType)
            }
        }

        val engine = LocalNeuralTtsEngine(
            modelManager = manager,
            preferredPackIdProvider = { "kokoro-int8-en-v0_19" },
            fallbackEngine = fallback
        )

        val dest = File(tempFolder.root, "out.wav")
        val res = engine.synthesizeToFile(
            SynthesisRequest("b1", "c1", "Hello from Auralis.", "af_bella", ""),
            dest
        )
        assertTrue(fallbackUsed)
        assertTrue(res is SynthesisResult.AudioFileReady)
    }

    private fun createSyntheticKokoroTarBz2(
        rootDirName: String,
        files: Map<String, ByteArray>
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        BZip2CompressorOutputStream(baos).use { bzOut ->
            TarArchiveOutputStream(bzOut).use { tarOut ->
                tarOut.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                files.forEach { (relPath, data) ->
                    val entry = TarArchiveEntry("$rootDirName/$relPath")
                    entry.size = data.size.toLong()
                    tarOut.putArchiveEntry(entry)
                    tarOut.write(data)
                    tarOut.closeArchiveEntry()
                }
            }
        }
        return baos.toByteArray()
    }
}
