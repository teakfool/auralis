package com.auralis.app.data

import com.auralis.app.ingest.ImportedBookBundle
import com.auralis.app.ingest.TextChunker
import com.auralis.app.model.BookItem
import com.auralis.app.model.CoverPalette
import com.auralis.app.model.DocumentFormat
import com.auralis.app.model.ParsedChapter

/**
 * Provides two welcoming starter books on first launch so listeners can experience Auralis
 * immediately before importing their first PDF, EPUB, or Word document.
 */
object SampleLibrarySeeder {

    fun createStarterBundles(): List<ImportedBookBundle> {
        return listOf(
            buildBundle(
                id = "sample_lighthouse_almanac",
                title = "The Lighthouse Keeper's Almanac",
                author = "Clara M. Wren",
                description = "A warm coastal chronicle of tides, cedar lanterns, and quiet morning rituals — crafted to showcase Auralis's expressive storytelling narration.",
                format = DocumentFormat.EPUB,
                fileSizeBytes = 1_840_000L,
                palette = CoverPalette.SUNLIT_SAGE,
                collectionTag = "Featured Stories",
                isFavorite = true,
                chapters = listOf(
                    ParsedChapter(
                        index = 0,
                        title = "Chapter 1: First Light Over Cedar Point",
                        paragraphs = listOf(
                            "Before the harbor gulls stirred from the basalt ledges, Mara climbed the spiral iron stairs with a tin of roasted barley tea in one hand and her brass logbook in the other. The glass lantern room smelled faintly of salt mist and warm cedar oil.",
                            "From forty meters above the surf, the Atlantic looked less like an ocean and more like hammered pewter waiting for the sun to wake it. She unlocked the eastern shutter and listened to the steady, unhurried breath of the incoming tide.",
                            "Every lighthouse keeps two calendars: the one printed in ink on the wall, and the true one written in wind shifts, kelp ribbons, and the migration of silver terns. Today, the barometer leaned upward, promising a crisp, sunlit afternoon."
                        )
                    ),
                    ParsedChapter(
                        index = 1,
                        title = "Chapter 2: The Mapmaker's Parcel",
                        paragraphs = listOf(
                            "At half past nine, the mail skiff nudged the timber pier with a familiar hollow thump. Old Thomas tossed up a canvas satchel tied with red fisherman's twine, grinning beneath his wool cap.",
                            "Inside rested a thick leather-bound notebook filled with hand-drawn soundings of hidden coves and penciled stories from sailors who had sheltered along the peninsula since 1912. Each margin carried notes about which anchorages stayed calm when the autumn gales arrived.",
                            "Mara brewed a fresh kettle, set the parcel beside the sunlit window, and began reading aloud to the empty room — discovering that stories kept on paper feel twice as alive the moment a voice carries them into the air."
                        )
                    ),
                    ParsedChapter(
                        index = 2,
                        title = "Chapter 3: Evening Lanterns",
                        paragraphs = listOf(
                            "As dusk brushed apricot and indigo across the horizon, the Fresnel lens began its measured rotation. Twin beams swept gently over the breakwater, greeting distant fishing boats making their way home.",
                            "Down in the kitchen, rain tapped a reassuring rhythm against the panes. Mara closed her almanac, rested her teacup on the sill, and felt the quiet satisfaction of a day well lived and a story ready for tomorrow."
                        )
                    )
                )
            ),
            buildBundle(
                id = "sample_calm_focus_guide",
                title = "Deep Reading in a Noisy World",
                author = "Dr. Julian Alvarez",
                description = "A concise field guide on turning dense PDFs, research articles, and personal notes into refreshing daily audio rituals.",
                format = DocumentFormat.PDF,
                fileSizeBytes = 4_620_000L,
                palette = CoverPalette.OCEAN_TEAL,
                collectionTag = "Study & Focus",
                isFavorite = false,
                chapters = listOf(
                    ParsedChapter(
                        index = 0,
                        title = "Chapter 1: Why Listening Restores Attention",
                        paragraphs = listOf(
                            "Modern knowledge workers spend hours scanning glowing rectangles, often finishing the day with tired eyes and half-read reports still waiting in a downloads folder. Switching a long PDF from visual scanning to warm spoken narration engages a completely different rhythm of attention.",
                            "When you walk outdoors or relax on the sofa while listening to a clearly paced voice, your brain integrates ideas with less friction. Complex arguments become memorable narratives rather than walls of dense typography."
                        )
                    ),
                    ParsedChapter(
                        index = 1,
                        title = "Chapter 2: Designing Your Personal Soundscape",
                        paragraphs = listOf(
                            "Not every document belongs at the same tempo. Technical papers shine at 1.15x speed with a crisp, articulate narrator like Charon or Sadaltager, while evening memoirs invite a gentler pace around 0.95x paired with soft rainfall ambience.",
                            "Try using bookmarks whenever a sentence sparks an insight, and organize your local files into Plex-style collections so your library always greets you with clarity instead of clutter."
                        )
                    )
                )
            )
        )
    }

    private fun buildBundle(
        id: String,
        title: String,
        author: String,
        description: String,
        format: DocumentFormat,
        fileSizeBytes: Long,
        palette: CoverPalette,
        collectionTag: String,
        isFavorite: Boolean,
        chapters: List<ParsedChapter>
    ): ImportedBookBundle {
        val (bookChapters, chunks) = TextChunker.buildChaptersAndChunks(id, chapters)
        val totalWords = chunks.sumOf { it.wordCount }
        val totalDuration = chunks.sumOf { it.estimatedDurationSec }

        val book = BookItem(
            id = id,
            title = title,
            author = author,
            description = description,
            format = format,
            fileSizeBytes = fileSizeBytes,
            sourceUri = "auralis://sample/$id",
            coverPalette = palette,
            totalWords = totalWords,
            totalChapters = bookChapters.size,
            totalChunks = chunks.size,
            estimatedDurationSec = totalDuration,
            isFavorite = isFavorite,
            collectionTag = collectionTag
        )
        return ImportedBookBundle(book, bookChapters, chunks)
    }
}
