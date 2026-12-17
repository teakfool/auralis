package com.auralis.app.tts

import com.auralis.app.model.TtsEngineType
import java.io.File

data class SynthesisRequest(
    val bookId: String,
    val chunkId: String,
    val text: String,
    val voiceId: String,
    val stylePrompt: String,
    val speechRate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val apiKey: String = ""
)

sealed interface SynthesisResult {
    data class AudioFileReady(
        val file: File,
        val fromCache: Boolean,
        val engineUsed: TtsEngineType,
        val mimeType: String = "audio/wav"
    ) : SynthesisResult

    data class Error(
        val message: String,
        val recoverableWithOfflineFallback: Boolean = true
    ) : SynthesisResult
}

/**
 * Common interface for all Auralis voiceover backends (Gemini 3.8 Flash TTS, Flash-Lite TTS,
 * Local ONNX Neural packs, and Android System TTS).
 */
interface TtsEngine {
    val engineType: TtsEngineType
    fun isConfigured(apiKey: String): Boolean
    suspend fun synthesizeToFile(request: SynthesisRequest, destinationFile: File): SynthesisResult
}
