package com.auralis.app.tts

import java.io.File
import java.security.MessageDigest

/**
 * Persistent per-book LRU disk cache stored under `context.filesDir/audiobooks/{bookId}/`.
 *
 * Files are named deterministically as `{bookId}_ch{chapter}_k{chunk}_{voiceHash}.wav` so
 * rewinding 15 seconds, jumping to a bookmark, or reopening a book resumes instantaneously
 * with zero re-synthesis CPU or API cost.
 */
class AudioChunkCache(
    private val cacheRootDir: File
) {
    init {
        if (!cacheRootDir.exists()) {
            cacheRootDir.mkdirs()
        }
    }

    fun bookDir(bookId: String): File {
        val safeBook = sanitizeSegment(bookId)
        val dir = File(cacheRootDir, safeBook)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun profileHash(
        engineId: String,
        voiceId: String,
        stylePrompt: String,
        text: String
    ): String {
        val raw = "$engineId|$voiceId|${stylePrompt.trim()}|${text.hashCode()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    /**
     * Resolves the canonical per-book WAV path:
     * `audiobooks/{bookId}/{bookId}_ch{chapterIndex}_k{chunkIndex}_{profileHash}.wav`
     */
    fun resolveChunkFile(
        bookId: String,
        chapterIndex: Int,
        chunkIndex: Int,
        engineId: String,
        voiceId: String,
        stylePrompt: String,
        text: String
    ): File {
        val safeBook = sanitizeSegment(bookId)
        val hash = profileHash(engineId, voiceId, stylePrompt, text)
        val filename = "${safeBook}_ch${chapterIndex}_k${chunkIndex}_${hash}.wav"
        return File(bookDir(safeBook), filename)
    }

    fun getCachedChunkIfValid(
        bookId: String,
        chapterIndex: Int,
        chunkIndex: Int,
        engineId: String,
        voiceId: String,
        stylePrompt: String,
        text: String
    ): File? {
        val file = resolveChunkFile(
            bookId = bookId,
            chapterIndex = chapterIndex,
            chunkIndex = chunkIndex,
            engineId = engineId,
            voiceId = voiceId,
            stylePrompt = stylePrompt,
            text = text
        )
        return validateAndTouch(file)
    }

    // Legacy key helpers preserved for direct test compatibility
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

    fun resolveFile(key: String): File = File(cacheRootDir, "$key.wav")

    fun getIfValid(key: String): File? = validateAndTouch(resolveFile(key))

    private fun validateAndTouch(file: File): File? {
        return if (file.exists() && file.length() > 44L) { // > 44-byte RIFF WAV header
            file.setLastModified(System.currentTimeMillis())
            file
        } else {
            null
        }
    }

    private fun allWavFiles(): List<File> {
        if (!cacheRootDir.exists()) return emptyList()
        return cacheRootDir.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".wav") }
            .toList()
    }

    fun totalCacheBytes(): Long = allWavFiles().sumOf { it.length() }

    fun cachedFileCount(): Int = allWavFiles().size

    fun cachedFileCountForBook(bookId: String): Int {
        val dir = File(cacheRootDir, sanitizeSegment(bookId))
        if (!dir.exists()) return 0
        return dir.listFiles()?.count { it.isFile && it.name.endsWith(".wav") && it.length() > 44L } ?: 0
    }

    fun deleteBookCache(bookId: String) {
        File(cacheRootDir, sanitizeSegment(bookId)).deleteRecursively()
    }

    /**
     * Evicts oldest-accessed WAV files across all books when total disk usage exceeds [maxBytes].
     */
    fun enforceLimit(maxBytes: Long) {
        if (maxBytes <= 0L) return
        val files = allWavFiles().sortedBy { it.lastModified() }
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
        cacheRootDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun sanitizeSegment(raw: String): String =
        raw.replace(Regex("""[^A-Za-z0-9._-]"""), "_").take(64).ifBlank { "book" }
}
