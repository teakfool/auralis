package com.auralis.app.model

import kotlinx.serialization.Serializable

/**
 * Supported local document formats that Auralis can stream and narrate.
 */
enum class DocumentFormat(
    val extension: String,
    val displayLabel: String,
    val mimeTypes: List<String>
) {
    PDF("pdf", "PDF", listOf("application/pdf")),
    EPUB("epub", "EPUB", listOf("application/epub+zip")),
    DOCX(
        "docx",
        "DOCX",
        listOf("application/vnd.openxmlformats-officedocument.wordprocessingml.document")
    ),
    TXT("txt", "TXT", listOf("text/plain")),
    MARKDOWN("md", "MD", listOf("text/markdown", "text/x-markdown"));

    companion object {
        fun fromFilenameOrMime(filename: String, mimeType: String? = null): DocumentFormat? {
            val ext = filename.substringAfterLast('.', "").lowercase()
            entries.firstOrNull { it.extension == ext }?.let { return it }
            if (mimeType != null) {
                entries.firstOrNull { format ->
                    format.mimeTypes.any { it.equals(mimeType, ignoreCase = true) }
                }?.let { return it }
            }
            return null
        }

        val supportedMimeTypes: Array<String>
            get() = (entries.flatMap { it.mimeTypes } + listOf("application/octet-stream")).distinct().toTypedArray()
    }
}

/**
 * Curated vibrant color palettes for generative typographic book covers when a document
 * does not embed its own cover art.
 */
enum class CoverPalette(
    val primaryHex: Long,
    val secondaryHex: Long,
    val accentHex: Long,
    val displayName: String
) {
    SUNLIT_SAGE(0xFF1B4D3E, 0xFF2D6A4F, 0xFFF4A261, "Sunlit Sage"),
    WARM_TERRACOTTA(0xFF7F3D2D, 0xFFB55D44, 0xFFF2CC8F, "Terracotta"),
    TWILIGHT_INDIGO(0xFF1D2D50, 0xFF324A7D, 0xFF81B29A, "Twilight"),
    OCEAN_TEAL(0xFF0F4C5C, 0xFF1F7A8C, 0xFFE9C46A, "Ocean Teal"),
    PLUM_VELVET(0xFF4A2545, 0xFF7A3B69, 0xFFF6BD60, "Plum Velvet"),
    FOREST_MOSS(0xFF2B4141, 0xFF4F772D, 0xFFECF39E, "Forest Moss"),
    AMBER_DUSK(0xFF6B3E26, 0xFFA45C40, 0xFFFFCB77, "Amber Dusk");

    companion object {
        fun forSeed(seed: String): CoverPalette {
            val idx = (seed.hashCode().toLong() and 0x7FFFFFFFL) % entries.size
            return entries[idx.toInt()]
        }
    }
}

@Serializable
data class BookItem(
    val id: String,
    val title: String,
    val author: String,
    val description: String = "",
    val format: DocumentFormat,
    val fileSizeBytes: Long,
    val sourceUri: String,
    val coverPalette: CoverPalette = CoverPalette.SUNLIT_SAGE,
    val coverImagePath: String? = null,
    val totalWords: Int,
    val totalChapters: Int,
    val totalChunks: Int,
    val estimatedDurationSec: Int,
    val currentPageIndex: Int = 0,
    val currentChapterIndex: Int = 0,
    val currentChunkIndex: Int = 0,
    val currentPositionMs: Long = 0L,
    val progressFraction: Float = 0f,
    val isFavorite: Boolean = false,
    val collectionTag: String = "Personal Library",
    val preferredVoiceId: String? = null,
    val preferredSpeed: Float? = null,
    val addedAtEpochMs: Long = System.currentTimeMillis(),
    val lastOpenedEpochMs: Long = 0L
) {
    val formattedFileSize: String
        get() = formatByteSize(fileSizeBytes)

    val formattedRemainingDuration: String
        get() {
            val remainingSec = ((1f - progressFraction.coerceIn(0f, 1f)) * estimatedDurationSec).toInt()
            val hours = remainingSec / 3600
            val minutes = (remainingSec % 3600) / 60
            return when {
                hours > 0 -> "${hours}h ${minutes}m left"
                minutes > 0 -> "${minutes}m left"
                else -> "<1m left"
            }
        }
}

@Serializable
data class BookChapter(
    val id: String,
    val bookId: String,
    val index: Int,
    val title: String,
    val wordCount: Int,
    val startChunkIndex: Int,
    val endChunkIndex: Int,
    val estimatedDurationSec: Int
)

@Serializable
data class NarrationChunk(
    val id: String,
    val bookId: String,
    val chapterIndex: Int,
    val chunkIndex: Int,
    val pageIndex: Int = 0,
    val text: String,
    val wordCount: Int,
    val estimatedDurationSec: Int
)

@Serializable
data class BookmarkItem(
    val id: String,
    val bookId: String,
    val chapterIndex: Int,
    val chunkIndex: Int,
    val positionMs: Long,
    val note: String,
    val snippet: String,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

data class ParsedDocument(
    val title: String,
    val author: String,
    val description: String,
    val format: DocumentFormat,
    val fileSizeBytes: Long,
    val chapters: List<ParsedChapter>,
    val totalWords: Int
)

data class ParsedChapter(
    val index: Int,
    val title: String,
    val paragraphs: List<String>,
    val paragraphPages: List<Int> = emptyList()
)

fun formatByteSize(bytes: Long): String {
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format("%.2f GB", bytes / gb)
        bytes >= mb -> String.format("%.1f MB", bytes / mb)
        bytes >= kb -> String.format("%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}
