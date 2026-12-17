package com.auralis.app.tts

import com.auralis.app.model.TtsEngineType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * Production REST client for Google Gemini 3.8 TTS models (`gemini-3.8-flash-tts` and
 * `gemini-3.8-flash-lite-tts`) using the official `v1beta/interactions` API.
 *
 * Unary requests return complete 24 kHz mono 16-bit WAV audio (`audio/wav`) with a RIFF header,
 * ready to write straight to disk and play via Media3 ExoPlayer.
 */
class GeminiTtsEngine(
    override val engineType: TtsEngineType,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val httpClient: OkHttpClient = defaultHttpClient()
) : TtsEngine {

    init {
        require(
            engineType == TtsEngineType.GEMINI_FLASH_TTS ||
                engineType == TtsEngineType.GEMINI_FLASH_LITE_TTS
        ) { "GeminiTtsEngine supports GEMINI_FLASH_TTS or GEMINI_FLASH_LITE_TTS" }
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    override fun isConfigured(apiKey: String): Boolean = apiKey.trim().isNotEmpty()

    override suspend fun synthesizeToFile(
        request: SynthesisRequest,
        destinationFile: File
    ): SynthesisResult = withContext(Dispatchers.IO) {
        val apiKey = request.apiKey.trim()
        if (apiKey.isEmpty()) {
            return@withContext SynthesisResult.Error(
                message = "Add your Gemini API key in Voice Studio to use ${engineType.displayName}.",
                recoverableWithOfflineFallback = true
            )
        }

        try {
            val payload = buildInteractionPayload(
                model = engineType.modelId,
                text = request.text,
                voice = request.voiceId,
                style = request.stylePrompt
            )
            val bodyJson = json.encodeToString(payload)
            val httpRequest = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/v1beta/interactions")
                .addHeader("x-goog-api-key", apiKey)
                .addHeader("Content-Type", "application/json")
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            httpClient.newCall(httpRequest).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val hint = when (response.code) {
                        401, 403 -> "Invalid or unauthorized Gemini API key (HTTP ${response.code})."
                        429 -> "Gemini TTS rate limit reached (HTTP 429). Try Flash-Lite or wait briefly."
                        else -> "Gemini TTS request failed (HTTP ${response.code})."
                    }
                    return@withContext SynthesisResult.Error(
                        message = hint,
                        recoverableWithOfflineFallback = true
                    )
                }

                val parsed = json.decodeFromString<GeminiInteractionResponse>(rawBody)
                val audioContent = parsed.steps
                    .asReversed()
                    .filter { it.type == "model_output" }
                    .flatMap { it.content.asReversed() }
                    .firstOrNull { it.type == "audio" && !it.data.isNullOrBlank() }
                    ?: return@withContext SynthesisResult.Error(
                        message = "Gemini TTS returned no audio payload for this passage.",
                        recoverableWithOfflineFallback = true
                    )

                val decodedBytes = Base64.getDecoder().decode(audioContent.data)
                destinationFile.parentFile?.mkdirs()
                destinationFile.writeBytes(decodedBytes)

                SynthesisResult.AudioFileReady(
                    file = destinationFile,
                    fromCache = false,
                    engineUsed = engineType,
                    mimeType = audioContent.mimeType ?: "audio/wav"
                )
            }
        } catch (e: Exception) {
            SynthesisResult.Error(
                message = "Network error calling ${engineType.displayName}: ${e.localizedMessage ?: "Unknown error"}",
                recoverableWithOfflineFallback = true
            )
        }
    }

    /**
     * Queries the Gemini Extended Voice Library (`GET /v1beta/voices?context=Audiobook`)
     * for additional regional accents and narrator personas.
     */
    suspend fun fetchExtendedAudiobookVoices(
        apiKey: String,
        languageCode: String? = null
    ): Result<List<ExtendedVoiceDescriptor>> = withContext(Dispatchers.IO) {
        runCatching {
            val queryParams = buildList {
                add("context=Audiobook")
                add("page_size=50")
                if (!languageCode.isNullOrBlank()) add("language_code=$languageCode")
            }.joinToString("&")

            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/v1beta/voices?$queryParams")
                .addHeader("x-goog-api-key", apiKey.trim())
                .get()
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("Failed to list voices (HTTP ${resp.code})")
                }
                val parsed = json.decodeFromString<ExtendedVoicesResponse>(resp.body?.string().orEmpty())
                parsed.voices
            }
        }
    }

    internal fun buildInteractionPayload(
        model: String,
        text: String,
        voice: String,
        style: String
    ): GeminiTtsRequest {
        val annotations = if (style.isNotBlank()) {
            listOf(SpeechMetadataAnnotation(type = "speech_metadata", style = style.trim()))
        } else {
            null
        }
        return GeminiTtsRequest(
            model = model,
            input = listOf(
                InteractionInputStep(
                    type = "user_input",
                    content = listOf(
                        InteractionTextContent(
                            type = "text",
                            text = text,
                            annotations = annotations
                        )
                    )
                )
            ),
            responseFormat = ResponseFormatAudio(
                type = "audio",
                mimeType = "audio/wav"
            ),
            generationConfig = GenerationConfigSpeech(
                speechConfig = listOf(SpeechVoiceConfig(voice = voice))
            )
        )
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}

@Serializable
data class GeminiTtsRequest(
    val model: String,
    val input: List<InteractionInputStep>,
    @SerialName("response_format") val responseFormat: ResponseFormatAudio,
    @SerialName("generation_config") val generationConfig: GenerationConfigSpeech
)

@Serializable
data class InteractionInputStep(
    val type: String,
    val content: List<InteractionTextContent>
)

@Serializable
data class InteractionTextContent(
    val type: String,
    val text: String,
    val annotations: List<SpeechMetadataAnnotation>? = null
)

@Serializable
data class SpeechMetadataAnnotation(
    val type: String,
    val style: String? = null,
    val speaker: String? = null
)

@Serializable
data class ResponseFormatAudio(
    val type: String,
    @SerialName("mime_type") val mimeType: String = "audio/wav"
)

@Serializable
data class GenerationConfigSpeech(
    @SerialName("speech_config") val speechConfig: List<SpeechVoiceConfig>
)

@Serializable
data class SpeechVoiceConfig(
    val voice: String
)

@Serializable
data class GeminiInteractionResponse(
    val id: String? = null,
    val status: String? = null,
    val steps: List<InteractionResponseStep> = emptyList()
)

@Serializable
data class InteractionResponseStep(
    val type: String = "",
    val content: List<InteractionResponseContent> = emptyList()
)

@Serializable
data class InteractionResponseContent(
    val type: String = "",
    val data: String? = null,
    @SerialName("mime_type") val mimeType: String? = null
)

@Serializable
data class ExtendedVoicesResponse(
    val voices: List<ExtendedVoiceDescriptor> = emptyList()
)

@Serializable
data class ExtendedVoiceDescriptor(
    val id: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("language_code") val languageCode: String = "",
    val accent: String = "",
    val gender: String = "",
    val description: String = ""
)
