package com.auralis.app.tts

import com.auralis.app.ingest.TextChunker
import com.auralis.app.model.TtsEngineType
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Kotlin 16-bit PCM RIFF WAV encoder used both for multi-segment Kokoro stitching and
 * as a deterministic WAV writer verified directly in JVM unit tests.
 */
object WavFileWriter {
    fun writeFloatSamplesToWav(
        samples: FloatArray,
        sampleRate: Int,
        destinationFile: File
    ) {
        val numChannels = 1
        val bitsPerSample = 16
        val byteRate = sampleRate * numChannels * (bitsPerSample / 8)
        val blockAlign = numChannels * (bitsPerSample / 8)
        val dataSize = samples.size * 2
        val chunkSize = 36 + dataSize

        destinationFile.parentFile?.mkdirs()
        FileOutputStream(destinationFile).use { fos ->
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray(Charsets.US_ASCII))
                putInt(chunkSize)
                put("WAVE".toByteArray(Charsets.US_ASCII))
                put("fmt ".toByteArray(Charsets.US_ASCII))
                putInt(16) // PCM subchunk size
                putShort(1) // AudioFormat = PCM
                putShort(numChannels.toShort())
                putInt(sampleRate)
                putInt(byteRate)
                putShort(blockAlign.toShort())
                putShort(bitsPerSample.toShort())
                put("data".toByteArray(Charsets.US_ASCII))
                putInt(dataSize)
            }
            fos.write(header.array())

            val pcmBuf = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
            for (sample in samples) {
                val clamped = sample.coerceIn(-1.0f, 1.0f)
                pcmBuf.putShort((clamped * 32767.0f).toInt().toShort())
            }
            fos.write(pcmBuf.array())
        }
    }

    /**
     * Concatenates multiple PCM sample arrays with a brief natural silence gap between them.
     */
    fun concatenateWithSilence(
        segments: List<FloatArray>,
        sampleRate: Int,
        silenceGapMs: Int = 180
    ): FloatArray {
        if (segments.isEmpty()) return FloatArray(0)
        if (segments.size == 1) return segments.first()

        val gapSamples = ((sampleRate * silenceGapMs) / 1000).coerceAtLeast(0)
        val totalLen = segments.sumOf { it.size } + gapSamples * (segments.size - 1)
        val out = FloatArray(totalLen)
        var offset = 0
        segments.forEachIndexed { idx, seg ->
            seg.copyInto(out, destinationOffset = offset)
            offset += seg.size
            if (idx < segments.lastIndex) {
                offset += gapSamples // FloatArray is already zero-initialized (silence)
            }
        }
        return out
    }
}

/**
 * Native On-Device Kokoro-82M ONNX Neural TTS Engine powered by Sherpa-ONNX (C++ JNI + ONNX Runtime
 * + bundled local `espeak-ng` G2P phonemizer).
 *
 * Enforces Kokoro-82M's 510-phoneme-token limit at runtime via [TextChunker.splitForKokoroTokenLimit]:
 * any passage exceeding ~240 words is transparently split into safe sub-segments, synthesized,
 * and stitched into a single seamless WAV file so no word is ever clipped.
 */
class LocalNeuralTtsEngine(
    private val modelManager: KokoroModelManager,
    private val preferredPackIdProvider: () -> String,
    private val fallbackEngine: TtsEngine
) : TtsEngine {

    override val engineType: TtsEngineType = TtsEngineType.LOCAL_NEURAL_KOKORO

    private val mutex = Mutex()
    private var activePackId: String? = null
    private var offlineTts: OfflineTts? = null

    override fun isConfigured(apiKey: String): Boolean = true

    fun hasInstalledModel(): Boolean =
        modelManager.resolveAnyInstalledPack(preferredPackIdProvider()) != null

    override suspend fun synthesizeToFile(
        request: SynthesisRequest,
        destinationFile: File
    ): SynthesisResult = withContext(Dispatchers.IO) {
        val modelFiles = modelManager.resolveAnyInstalledPack(preferredPackIdProvider())
            ?: return@withContext fallbackEngine.synthesizeToFile(request, destinationFile)

        mutex.withLock {
            try {
                val tts = getOrCreateTts(modelFiles)
                val maxSid = (tts.numSpeakers() - 1).coerceAtLeast(0)
                val requestedSid = KokoroVoiceCatalog.resolveSpeakerId(request.voiceId)
                    .coerceIn(0, maxSid)

                // Ironclad runtime guard: never feed more than ~240 words (<510 phoneme tokens) per call
                val safeSegments = TextChunker.splitForKokoroTokenLimit(request.text)
                if (safeSegments.isEmpty()) {
                    return@withLock SynthesisResult.Error(
                        message = "Passage contained no speakable text.",
                        recoverableWithOfflineFallback = true
                    )
                }

                if (safeSegments.size == 1) {
                    val generated = tts.generate(
                        text = safeSegments.first(),
                        sid = requestedSid,
                        speed = 1.0f // Playback speed adjusted live by Media3 ExoPlayer
                    )
                    if (generated.samples.isEmpty()) {
                        return@withLock SynthesisResult.Error(
                            message = "Kokoro-82M produced empty audio for this passage.",
                            recoverableWithOfflineFallback = true
                        )
                    }
                    destinationFile.parentFile?.mkdirs()
                    val saved = runCatching { generated.save(destinationFile.absolutePath) }.getOrDefault(false)
                    if (!saved || !destinationFile.exists() || destinationFile.length() <= 44L) {
                        WavFileWriter.writeFloatSamplesToWav(
                            samples = generated.samples,
                            sampleRate = generated.sampleRate,
                            destinationFile = destinationFile
                        )
                    }
                } else {
                    val pcmSegments = mutableListOf<FloatArray>()
                    var sampleRate = 24000
                    for (segText in safeSegments) {
                        val generated = tts.generate(
                            text = segText,
                            sid = requestedSid,
                            speed = 1.0f
                        )
                        if (generated.samples.isNotEmpty()) {
                            sampleRate = generated.sampleRate
                            pcmSegments.add(generated.samples)
                        }
                    }
                    if (pcmSegments.isEmpty()) {
                        return@withLock SynthesisResult.Error(
                            message = "Kokoro-82M produced empty audio across split segments.",
                            recoverableWithOfflineFallback = true
                        )
                    }
                    val stitched = WavFileWriter.concatenateWithSilence(pcmSegments, sampleRate)
                    WavFileWriter.writeFloatSamplesToWav(stitched, sampleRate, destinationFile)
                }

                SynthesisResult.AudioFileReady(
                    file = destinationFile,
                    fromCache = false,
                    engineUsed = TtsEngineType.LOCAL_NEURAL_KOKORO,
                    mimeType = "audio/wav"
                )
            } catch (t: Throwable) {
                SynthesisResult.Error(
                    message = "Kokoro-82M ONNX error: ${t.localizedMessage ?: t.javaClass.simpleName}",
                    recoverableWithOfflineFallback = true
                )
            }
        }
    }

    private fun getOrCreateTts(files: KokoroModelFiles): OfflineTts {
        if (offlineTts != null && activePackId == files.packId) {
            return offlineTts!!
        }
        releaseNativeLocked()

        val numThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        val kokoroConfig = OfflineTtsKokoroModelConfig(
            model = files.modelFile.absolutePath,
            voices = files.voicesFile.absolutePath,
            tokens = files.tokensFile.absolutePath,
            dataDir = files.espeakDataDir.absolutePath,
            lexicon = files.lexiconPaths
        )
        val modelConfig = OfflineTtsModelConfig(
            kokoro = kokoroConfig,
            numThreads = numThreads,
            debug = false,
            provider = "cpu"
        )
        val ttsConfig = OfflineTtsConfig(model = modelConfig)
        val instance = OfflineTts(assetManager = null, config = ttsConfig)
        offlineTts = instance
        activePackId = files.packId
        return instance
    }

    fun release() {
        runCatching { releaseNativeLocked() }
    }

    private fun releaseNativeLocked() {
        runCatching { offlineTts?.release() }
        offlineTts = null
        activePackId = null
    }
}
