package com.auralis.app.tts

import java.io.File
import java.security.MessageDigest

/**
 * Persistent LRU disk cache for synthesized WAV narration chunks.
 * Ensures rewinding, re-listening, and offline commutes never pay for the same passage twice.
 */
class AudioChunkCache(
    private val cacheDir: File
) {
    init {
        if (!cacheDir.exists()) {
            cacheDir.mkdirs()
        }
    }

    fun cacheKey(
        engineId: String,
        voiceId: String,
        stylePrompt: String,
        chunkId: String,
        text: String
    ): String {
        val raw = "$engineId|$voiceId|${stylePrompt.trim()}|$chunkId|${text.hashCode()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }

    fun resolveFile(key: String): File = File(cacheDir, "$key.wav")

    fun getIfValid(key: String): File? {
        val file = resolveFile(key)
        return if (file.exists() && file.length() > 44L) { // 44 bytes = minimal WAV RIFF header
            file.setLastModified(System.currentTimeMillis())
            file
        } else {
            null
        }
    }

    fun totalCacheBytes(): Long {
        return cacheDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
    }

    fun cachedFileCount(): Int {
        return cacheDir.listFiles()?.count { it.isFile && it.name.endsWith(".wav") } ?: 0
    }

    /**
     * Evicts oldest-accessed WAV files when total disk usage exceeds [maxBytes].
     */
    fun enforceLimit(maxBytes: Long) {
        if (maxBytes <= 0L) return
        val files = cacheDir.listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() } ?: return
        var currentSize = files.sumOf { it.length() }
        for (file in files) {
            if (currentSize <= maxBytes) break
            val size = file.length()
            if (file.delete()) {
                currentSize -= size
            }
        }
    }

    fun clearAll() {
        cacheDir.listFiles()?.forEach { if (it.isFile) it.delete() }
    }
}
