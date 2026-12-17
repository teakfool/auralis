package com.auralis.app.tts

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Official Kokoro-82M speaker definitions matching `kokoro-int8-en-v0_19` / `kokoro-en-v0_19`
 * speaker IDs (0..10) in Sherpa-ONNX.
 */
data class KokoroVoice(
    val id: String,
    val speakerId: Int,
    val displayName: String,
    val accent: String,
    val toneTag: String,
    val idealFor: String
)

object KokoroVoiceCatalog {
    val all: List<KokoroVoice> = listOf(
        KokoroVoice("af_bella", 1, "Bella", "US English", "Warm Expressive", "Novels, memoirs, immersive storytelling"),
        KokoroVoice("af_sarah", 3, "Sarah", "US English", "Clear Natural", "Non-fiction, essays, everyday PDFs"),
        KokoroVoice("af_nicole", 2, "Nicole", "US English", "Soft Whisper", "Bedtime listening, poetry, calm focus"),
        KokoroVoice("af_sky", 4, "Sky", "US English", "Bright Fresh", "Self-growth, articles, morning reads"),
        KokoroVoice("am_adam", 5, "Adam", "US English", "Deep Resonant", "Thrillers, history, epic sci-fi"),
        KokoroVoice("am_michael", 6, "Michael", "US English", "Friendly Warm", "Biographies, business, podcasts"),
        KokoroVoice("bf_emma", 7, "Emma", "UK English", "Classic Crisp", "Literary fiction, British classics"),
        KokoroVoice("bf_isabella", 8, "Isabella", "UK English", "Gentle Poised", "Essays, reflections, evening stories"),
        KokoroVoice("bm_george", 9, "George", "UK English", "Distinguished", "Documentaries, history, philosophy"),
        KokoroVoice("bm_lewis", 10, "Lewis", "UK English", "Smooth Narrative", "Fantasy, adventure, long-form fiction"),
        KokoroVoice("af", 0, "Heart (Default)", "US English", "Balanced", "All-around neutral audiobook narration")
    )

    fun findById(id: String): KokoroVoice =
        all.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: all.first()

    /**
     * Maps either a Kokoro voice ID (`af_bella`, `bm_george`, etc.) OR a Gemini studio voice ID
     * (`Sulafat`, `Charon`, etc.) to a matching Kokoro integer speaker ID (0..10).
     */
    fun resolveSpeakerId(voiceId: String): Int {
        all.firstOrNull { it.id.equals(voiceId, ignoreCase = true) }?.let { return it.speakerId }
        return when (voiceId.lowercase()) {
            "sulafat" -> 1      // af_bella (Warm)
            "gacrux" -> 9       // bm_george (Mature)
            "despina" -> 3      // af_sarah (Smooth)
            "vindemiatrix" -> 2 // af_nicole (Gentle)
            "charon" -> 5       // am_adam (Informative)
            "kore" -> 7         // bf_emma (Firm)
            "puck" -> 6         // am_michael (Upbeat)
            "zephyr" -> 4       // af_sky (Bright)
            "achird" -> 10      // bm_lewis (Friendly)
            "sadaltager" -> 8   // bf_isabella (Knowledgeable)
            else -> 1           // Default to af_bella
        }
    }
}

data class LocalNeuralVoicePack(
    val id: String,
    val displayName: String,
    val architecture: String,
    val language: String,
    val downloadSizeMb: Int,
    val speakerCount: Int,
    val downloadUrl: String,
    val qualityNote: String,
    val recommended: Boolean = false
)

object LocalNeuralVoiceCatalog {
    val recommendedPacks: List<LocalNeuralVoicePack> = listOf(
        LocalNeuralVoicePack(
            id = "kokoro-int8-en-v0_19",
            displayName = "Kokoro-82M INT8 (English)",
            architecture = "Kokoro-82M int8 ONNX",
            language = "US & UK English",
            downloadSizeMb = 98,
            speakerCount = 11,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-int8-en-v0_19.tar.bz2",
            qualityNote = "Best balance for phones: studio-grade prosody, 11 US/UK voices, fast on-device CPU synthesis.",
            recommended = true
        ),
        LocalNeuralVoicePack(
            id = "kokoro-int8-multi-lang-v1_0",
            displayName = "Kokoro-82M INT8 (Multilingual)",
            architecture = "Kokoro-82M v1.0 int8 ONNX",
            language = "English + Multilingual",
            downloadSizeMb = 126,
            speakerCount = 53,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-int8-multi-lang-v1_0.tar.bz2",
            qualityNote = "53 neural speakers across English and multilingual books in a compact quantized package."
        ),
        LocalNeuralVoicePack(
            id = "kokoro-en-v0_19",
            displayName = "Kokoro-82M FP32 (Studio Uncompressed)",
            architecture = "Kokoro-82M fp32 ONNX",
            language = "US & UK English",
            downloadSizeMb = 305,
            speakerCount = 11,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-en-v0_19.tar.bz2",
            qualityNote = "Full 32-bit floating-point Kokoro-82M weights for flagship devices with ample RAM."
        )
    )

    fun findById(id: String): LocalNeuralVoicePack =
        recommendedPacks.firstOrNull { it.id == id } ?: recommendedPacks.first()
}

data class KokoroModelFiles(
    val packId: String,
    val modelFile: File,
    val voicesFile: File,
    val tokensFile: File,
    val espeakDataDir: File,
    val lexiconPaths: String = ""
)

data class KokoroDownloadState(
    val activePackId: String? = null,
    val isDownloading: Boolean = false,
    val isExtracting: Boolean = false,
    val progress: Float = 0f,
    val statusText: String = "",
    val errorMessage: String? = null
)

/**
 * Downloads, verifies, unpacks (.tar.bz2), and manages on-device Kokoro-82M ONNX voice packs
 * directly inside app storage with zero external tools or Python required.
 */
class KokoroModelManager(
    private val modelsRootDir: File,
    private val httpClient: OkHttpClient = defaultClient()
) {
    private val _installedPacks = MutableStateFlow<Set<String>>(emptySet())
    val installedPacks: StateFlow<Set<String>> = _installedPacks.asStateFlow()

    private val _downloadState = MutableStateFlow(KokoroDownloadState())
    val downloadState: StateFlow<KokoroDownloadState> = _downloadState.asStateFlow()

    init {
        if (!modelsRootDir.exists()) modelsRootDir.mkdirs()
        refreshInstalledPacks()
    }

    fun refreshInstalledPacks(): Set<String> {
        val found = LocalNeuralVoiceCatalog.recommendedPacks
            .filter { resolveInstalledModelFiles(it.id) != null }
            .map { it.id }
            .toSet()
        _installedPacks.value = found
        return found
    }

    fun isPackInstalled(packId: String): Boolean = resolveInstalledModelFiles(packId) != null

    /**
     * Locates the required Kokoro ONNX artifacts inside [modelsRootDir]/[packId].
     * Works seamlessly for both INT8 (`model.int8.onnx`) and FP32 (`model.onnx`) releases.
     */
    fun resolveInstalledModelFiles(packId: String): KokoroModelFiles? {
        val packDir = File(modelsRootDir, packId)
        if (!packDir.exists() || !packDir.isDirectory) return null

        // Tarballs may unpack either directly into packDir or into a nested subdirectory
        val candidateRoots = listOf(packDir) + (packDir.listFiles()?.filter { it.isDirectory } ?: emptyList())

        for (root in candidateRoots) {
            val modelFile = listOf("model.int8.onnx", "model.onnx")
                .map { File(root, it) }
                .firstOrNull { it.isFile && it.length() > 1024L }
                ?: continue
            val voicesFile = File(root, "voices.bin").takeIf { it.isFile && it.length() > 100L } ?: continue
            val tokensFile = File(root, "tokens.txt").takeIf { it.isFile && it.length() > 10L } ?: continue
            val espeakDir = File(root, "espeak-ng-data").takeIf { dir ->
                dir.isDirectory && listOf("phontab", "phonindex", "phondata").any { File(dir, it).isFile }
            } ?: continue

            val lexicons = root.listFiles()
                ?.filter { it.isFile && it.name.startsWith("lexicon") && it.name.endsWith(".txt") }
                ?.sortedBy { it.name }
                ?.joinToString(",") { it.absolutePath }
                .orEmpty()

            return KokoroModelFiles(
                packId = packId,
                modelFile = modelFile,
                voicesFile = voicesFile,
                tokensFile = tokensFile,
                espeakDataDir = espeakDir,
                lexiconPaths = lexicons
            )
        }
        return null
    }

    fun resolveAnyInstalledPack(preferredPackId: String): KokoroModelFiles? {
        resolveInstalledModelFiles(preferredPackId)?.let { return it }
        for (pack in LocalNeuralVoiceCatalog.recommendedPacks) {
            resolveInstalledModelFiles(pack.id)?.let { return it }
        }
        return null
    }

    suspend fun downloadAndInstallPack(pack: LocalNeuralVoicePack): Result<KokoroModelFiles> =
        withContext(Dispatchers.IO) {
            val archiveFile = File(modelsRootDir, "${pack.id}.tar.bz2.tmp")
            val targetDir = File(modelsRootDir, pack.id)

            try {
                _downloadState.value = KokoroDownloadState(
                    activePackId = pack.id,
                    isDownloading = true,
                    progress = 0.02f,
                    statusText = "Connecting to Kokoro-82M release..."
                )

                val request = Request.Builder().url(pack.downloadUrl).get().build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("Download failed (HTTP ${response.code})")
                    }
                    val body = response.body ?: error("Empty download response")
                    val totalBytes = body.contentLength().takeIf { it > 0L }
                        ?: (pack.downloadSizeMb.toLong() * 1024L * 1024L)

                    archiveFile.parentFile?.mkdirs()
                    FileOutputStream(archiveFile).use { out ->
                        body.byteStream().use { input ->
                            val buf = ByteArray(64 * 1024)
                            var downloaded = 0L
                            var lastEmit = 0L
                            while (true) {
                                val read = input.read(buf)
                                if (read < 0) break
                                out.write(buf, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmit > 150L) {
                                    lastEmit = now
                                    val frac = (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                    val dlMb = downloaded / (1024 * 1024)
                                    val totMb = (totalBytes / (1024 * 1024)).coerceAtLeast(1L)
                                    _downloadState.value = KokoroDownloadState(
                                        activePackId = pack.id,
                                        isDownloading = true,
                                        progress = frac * 0.8f,
                                        statusText = "Downloading ${pack.displayName} ($dlMb / $totMb MB)..."
                                    )
                                }
                            }
                        }
                    }
                }

                _downloadState.value = KokoroDownloadState(
                    activePackId = pack.id,
                    isDownloading = false,
                    isExtracting = true,
                    progress = 0.85f,
                    statusText = "Unpacking Kokoro-82M ONNX weights & phonemizer..."
                )

                if (targetDir.exists()) targetDir.deleteRecursively()
                targetDir.mkdirs()

                extractTarBz2(archiveFile, targetDir)
                archiveFile.delete()

                val resolved = resolveInstalledModelFiles(pack.id)
                    ?: error("Downloaded archive did not contain valid Kokoro ONNX model files.")

                refreshInstalledPacks()
                _downloadState.value = KokoroDownloadState(
                    activePackId = null,
                    isDownloading = false,
                    isExtracting = false,
                    progress = 1f,
                    statusText = "${pack.displayName} installed & ready offline!"
                )
                Result.success(resolved)
            } catch (e: Exception) {
                archiveFile.delete()
                _downloadState.value = KokoroDownloadState(
                    activePackId = null,
                    isDownloading = false,
                    isExtracting = false,
                    progress = 0f,
                    errorMessage = "Could not install ${pack.displayName}: ${e.localizedMessage ?: "Unknown error"}"
                )
                Result.failure(e)
            }
        }

    fun deletePack(packId: String) {
        File(modelsRootDir, packId).deleteRecursively()
        refreshInstalledPacks()
    }

    fun clearError() {
        _downloadState.value = _downloadState.value.copy(errorMessage = null)
    }

    internal fun extractTarBz2(archiveFile: File, destinationDir: File) {
        val canonicalDest = destinationDir.canonicalPath + File.separator
        FileInputStream(archiveFile).use { fis ->
            BufferedInputStream(fis).use { bis ->
                BZip2CompressorInputStream(bis).use { bzis ->
                    TarArchiveInputStream(bzis).use { tis ->
                        var entry = tis.nextEntry
                        val buffer = ByteArray(32 * 1024)
                        while (entry != null) {
                            val outFile = File(destinationDir, entry.name)
                            val canonicalOut = outFile.canonicalPath
                            // Zip-slip safety guard
                            if (!canonicalOut.startsWith(canonicalDest) && canonicalOut != destinationDir.canonicalPath) {
                                throw SecurityException("Blocked unsafe archive entry: ${entry.name}")
                            }
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos ->
                                    var len = tis.read(buffer)
                                    while (len != -1) {
                                        fos.write(buffer, 0, len)
                                        len = tis.read(buffer)
                                    }
                                }
                            }
                            entry = tis.nextEntry
                        }
                    }
                }
            }
        }
    }

    companion object {
        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
