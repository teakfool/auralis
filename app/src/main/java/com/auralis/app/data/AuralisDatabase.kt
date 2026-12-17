package com.auralis.app.data

import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.RoomDatabase
import com.auralis.app.model.BookChapter
import com.auralis.app.model.BookItem
import com.auralis.app.model.BookmarkItem
import com.auralis.app.model.CoverPalette
import com.auralis.app.model.DocumentFormat
import com.auralis.app.model.NarrationChunk

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val author: String,
    val description: String,
    val formatName: String,
    val fileSizeBytes: Long,
    val sourceUri: String,
    val coverPaletteName: String,
    val coverImagePath: String?,
    val totalWords: Int,
    val totalChapters: Int,
    val totalChunks: Int,
    val estimatedDurationSec: Int,
    val currentPageIndex: Int,
    val currentChapterIndex: Int,
    val currentChunkIndex: Int,
    val currentPositionMs: Long,
    val progressFraction: Float,
    val isFavorite: Boolean,
    val collectionTag: String,
    val preferredVoiceId: String?,
    val preferredSpeed: Float?,
    val addedAtEpochMs: Long,
    val lastOpenedEpochMs: Long
) {
    fun toModel(): BookItem = BookItem(
        id = id,
        title = title,
        author = author,
        description = description,
        format = runCatching { DocumentFormat.valueOf(formatName) }.getOrDefault(DocumentFormat.PDF),
        fileSizeBytes = fileSizeBytes,
        sourceUri = sourceUri,
        coverPalette = runCatching { CoverPalette.valueOf(coverPaletteName) }.getOrDefault(CoverPalette.SUNLIT_SAGE),
        coverImagePath = coverImagePath,
        totalWords = totalWords,
        totalChapters = totalChapters,
        totalChunks = totalChunks,
        estimatedDurationSec = estimatedDurationSec,
        currentPageIndex = currentPageIndex,
        currentChapterIndex = currentChapterIndex,
        currentChunkIndex = currentChunkIndex,
        currentPositionMs = currentPositionMs,
        progressFraction = progressFraction,
        isFavorite = isFavorite,
        collectionTag = collectionTag,
        preferredVoiceId = preferredVoiceId,
        preferredSpeed = preferredSpeed,
        addedAtEpochMs = addedAtEpochMs,
        lastOpenedEpochMs = lastOpenedEpochMs
    )

    companion object {
        fun fromModel(book: BookItem): BookEntity = BookEntity(
            id = book.id,
            title = book.title,
            author = book.author,
            description = book.description,
            formatName = book.format.name,
            fileSizeBytes = book.fileSizeBytes,
            sourceUri = book.sourceUri,
            coverPaletteName = book.coverPalette.name,
            coverImagePath = book.coverImagePath,
            totalWords = book.totalWords,
            totalChapters = book.totalChapters,
            totalChunks = book.totalChunks,
            estimatedDurationSec = book.estimatedDurationSec,
            currentPageIndex = book.currentPageIndex,
            currentChapterIndex = book.currentChapterIndex,
            currentChunkIndex = book.currentChunkIndex,
            currentPositionMs = book.currentPositionMs,
            progressFraction = book.progressFraction,
            isFavorite = book.isFavorite,
            collectionTag = book.collectionTag,
            preferredVoiceId = book.preferredVoiceId,
            preferredSpeed = book.preferredSpeed,
            addedAtEpochMs = book.addedAtEpochMs,
            lastOpenedEpochMs = book.lastOpenedEpochMs
        )
    }
}

@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("bookId")]
)
data class ChapterEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val chapterIndex: Int,
    val title: String,
    val wordCount: Int,
    val startChunkIndex: Int,
    val endChunkIndex: Int,
    val estimatedDurationSec: Int
) {
    fun toModel(): BookChapter = BookChapter(
        id = id,
        bookId = bookId,
        index = chapterIndex,
        title = title,
        wordCount = wordCount,
        startChunkIndex = startChunkIndex,
        endChunkIndex = endChunkIndex,
        estimatedDurationSec = estimatedDurationSec
    )

    companion object {
        fun fromModel(ch: BookChapter): ChapterEntity = ChapterEntity(
            id = ch.id,
            bookId = ch.bookId,
            chapterIndex = ch.index,
            title = ch.title,
            wordCount = ch.wordCount,
            startChunkIndex = ch.startChunkIndex,
            endChunkIndex = ch.endChunkIndex,
            estimatedDurationSec = ch.estimatedDurationSec
        )
    }
}

@Entity(
    tableName = "chunks",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("bookId"), Index(value = ["bookId", "chunkIndex"])]
)
data class ChunkEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val chapterIndex: Int,
    val chunkIndex: Int,
    val pageIndex: Int,
    val text: String,
    val wordCount: Int,
    val estimatedDurationSec: Int
) {
    fun toModel(): NarrationChunk = NarrationChunk(
        id = id,
        bookId = bookId,
        chapterIndex = chapterIndex,
        chunkIndex = chunkIndex,
        pageIndex = pageIndex,
        text = text,
        wordCount = wordCount,
        estimatedDurationSec = estimatedDurationSec
    )

    companion object {
        fun fromModel(chunk: NarrationChunk): ChunkEntity = ChunkEntity(
            id = chunk.id,
            bookId = chunk.bookId,
            chapterIndex = chunk.chapterIndex,
            chunkIndex = chunk.chunkIndex,
            pageIndex = chunk.pageIndex,
            text = chunk.text,
            wordCount = chunk.wordCount,
            estimatedDurationSec = chunk.estimatedDurationSec
        )
    }
}

@Entity(
    tableName = "bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("bookId")]
)
data class BookmarkEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val chapterIndex: Int,
    val chunkIndex: Int,
    val positionMs: Long,
    val note: String,
    val snippet: String,
    val createdAtEpochMs: Long
) {
    fun toModel(): BookmarkItem = BookmarkItem(
        id = id,
        bookId = bookId,
        chapterIndex = chapterIndex,
        chunkIndex = chunkIndex,
        positionMs = positionMs,
        note = note,
        snippet = snippet,
        createdAtEpochMs = createdAtEpochMs
    )

    companion object {
        fun fromModel(item: BookmarkItem): BookmarkEntity = BookmarkEntity(
            id = item.id,
            bookId = item.bookId,
            chapterIndex = item.chapterIndex,
            chunkIndex = item.chunkIndex,
            positionMs = item.positionMs,
            note = item.note,
            snippet = item.snippet,
            createdAtEpochMs = item.createdAtEpochMs
        )
    }
}

@Database(
    entities = [
        BookEntity::class,
        ChapterEntity::class,
        ChunkEntity::class,
        BookmarkEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AuralisDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun bookmarkDao(): BookmarkDao
}
