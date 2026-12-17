package com.auralis.app

import com.auralis.app.ingest.FileSizePolicy
import com.auralis.app.ingest.TextChunker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileSizePolicyAndChunkerTest {

    @Test
    fun `accepts sizable 450MB book under default 500MB limit and activates low-memory streaming`() {
        val sizeBytes = 450L * 1024L * 1024L
        val result = FileSizePolicy.validate(
            fileSizeBytes = sizeBytes,
            configuredMaxMb = FileSizePolicy.DEFAULT_MAX_FILE_SIZE_MB,
            availableStorageBytes = 2L * 1024L * 1024L * 1024L
        )
        assertTrue(result is FileSizePolicy.ValidationResult.Accepted)
        val accepted = result as FileSizePolicy.ValidationResult.Accepted
        assertTrue(accepted.useLowMemoryStreaming)
    }

    @Test
    fun `accepts 950MB omnibus when user raises limit to 1GB`() {
        val sizeBytes = 950L * 1024L * 1024L
        val result = FileSizePolicy.validate(
            fileSizeBytes = sizeBytes,
            configuredMaxMb = FileSizePolicy.MAX_CONFIGURABLE_LIMIT_MB,
            availableStorageBytes = 4L * 1024L * 1024L * 1024L
        )
        assertTrue(result is FileSizePolicy.ValidationResult.Accepted)
    }

    @Test
    fun `rejects oversized document with actionable guidance`() {
        val sizeBytes = 600L * 1024L * 1024L
        val result = FileSizePolicy.validate(
            fileSizeBytes = sizeBytes,
            configuredMaxMb = 500,
            availableStorageBytes = 4L * 1024L * 1024L * 1024L
        )
        assertTrue(result is FileSizePolicy.ValidationResult.Rejected)
        val rejected = result as FileSizePolicy.ValidationResult.Rejected
        assertTrue(rejected.reason.contains("500 MB"))
        assertTrue(rejected.reason.contains("1 GB"))
    }

    @Test
    fun `rejects import when device free storage is too low`() {
        val sizeBytes = 200L * 1024L * 1024L
        val result = FileSizePolicy.validate(
            fileSizeBytes = sizeBytes,
            configuredMaxMb = 500,
            availableStorageBytes = 20L * 1024L * 1024L
        )
        assertTrue(result is FileSizePolicy.ValidationResult.Rejected)
    }

    @Test
    fun `normalizes PDF hyphenated line breaks and ligatures`() {
        val raw = "This is an extra-\nordinary \uFB01nding about \uFB02owering trees."
        val cleaned = TextChunker.normalizeForNarration(raw)
        assertEquals("This is an extraordinary finding about flowering trees.", cleaned)
    }

    @Test
    fun `detects chapter headings and generates bounded narration chunks`() {
        val paragraphs = listOf(
            "Prologue",
            "Snow drifted quietly over the northern harbor as the bell struck midnight.",
            "Chapter 1: The Departure",
            "Elena packed three compasses and a worn journal into her leather satchel. She checked the tide chart one last time.",
            "Chapter 2: Open Water",
            "By noon, the headland had melted into a silver ribbon behind the stern."
        )
        val parsedChapters = TextChunker.detectChaptersFromParagraphs(paragraphs)
        assertEquals(3, parsedChapters.size)
        assertEquals("Prologue", parsedChapters[0].title)
        assertEquals("Chapter 1: The Departure", parsedChapters[1].title)
        assertEquals("Chapter 2: Open Water", parsedChapters[2].title)

        val (bookChapters, chunks) = TextChunker.buildChaptersAndChunks("book_1", parsedChapters)
        assertEquals(3, bookChapters.size)
        assertEquals(3, chunks.size)
        assertTrue(chunks.all { it.text.length <= TextChunker.HARD_MAX_CHUNK_CHARS })
        assertTrue(chunks.all { it.estimatedDurationSec >= 1 })
    }

    @Test
    fun `splits very long chapter text cleanly without exceeding hard chunk limit`() {
        val longSentence = "The gentle ocean breeze carried warm stories across the quiet harbor promenade. "
        val giantParagraph = longSentence.repeat(80) // ~6,400 chars
        val chunks = TextChunker.chunkParagraphs(listOf(giantParagraph), targetChars = 1200)

        assertTrue("Expected multiple chunks, got ${chunks.size}", chunks.size >= 4)
        assertTrue(chunks.all { it.length <= TextChunker.HARD_MAX_CHUNK_CHARS })
        assertFalse(chunks.any { it.isBlank() })
    }
}
