package com.auralis.app.data

import com.auralis.app.ingest.ImportedBookBundle
import com.auralis.app.model.BookChapter
import com.auralis.app.model.BookItem
import com.auralis.app.model.BookmarkItem
import com.auralis.app.model.NarrationChunk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * Central repository powering Plex-style library shelves, search, collections, resume state,
 * and bookmarking across Room.
 */
class LibraryRepository(
    private val bookDao: BookDao,
    private val bookmarkDao: BookmarkDao
) {
    val allBooks: Flow<List<BookItem>> = bookDao.observeAllBooks().map { list ->
        list.map { it.toModel() }
    }

    suspend fun seedStarterBooksIfEmpty() {
        if (bookDao.countBooks() == 0) {
            SampleLibrarySeeder.createStarterBundles().forEach { saveImportedBook(it) }
        }
    }

    suspend fun saveImportedBook(bundle: ImportedBookBundle) {
        bookDao.insertBookWithContents(
            book = BookEntity.fromModel(bundle.book),
            chapters = bundle.chapters.map { ChapterEntity.fromModel(it) },
            chunks = bundle.chunks.map { ChunkEntity.fromModel(it) }
        )
    }

    suspend fun getBook(bookId: String): BookItem? = bookDao.getBookById(bookId)?.toModel()

    suspend fun getExistingSourceUris(): Set<String> = bookDao.getAllSourceUris().toSet()

    suspend fun getChapters(bookId: String): List<BookChapter> =
        bookDao.getChaptersForBook(bookId).map { it.toModel() }

    suspend fun getChunks(bookId: String): List<NarrationChunk> =
        bookDao.getChunksForBook(bookId).map { it.toModel() }

    suspend fun updatePlaybackProgress(
        bookId: String,
        pageIndex: Int,
        chapterIndex: Int,
        chunkIndex: Int,
        positionMs: Long,
        totalChunks: Int
    ) {
        val progress = if (totalChunks > 0) {
            ((chunkIndex + 0.5f) / totalChunks.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        bookDao.updatePlaybackProgress(
            bookId = bookId,
            pageIndex = pageIndex,
            chapterIndex = chapterIndex,
            chunkIndex = chunkIndex,
            positionMs = positionMs,
            progressFraction = progress,
            lastOpenedEpochMs = System.currentTimeMillis()
        )
    }

    suspend fun toggleFavorite(book: BookItem) {
        bookDao.setFavorite(book.id, !book.isFavorite)
    }

    suspend fun updateCollectionTag(bookId: String, collectionTag: String) {
        bookDao.updateCollectionTag(bookId, collectionTag.trim().ifBlank { "Personal Library" })
    }

    suspend fun updateBookMetadata(bookId: String, title: String, author: String) {
        bookDao.updateMetadata(
            bookId = bookId,
            title = title.trim().ifBlank { "Untitled Book" },
            author = author.trim().ifBlank { "Unknown Author" }
        )
    }

    suspend fun updateBookVoicePreference(bookId: String, voiceId: String?, speed: Float?) {
        bookDao.updateBookVoiceSettings(bookId, voiceId, speed)
    }

    suspend fun deleteBook(bookId: String) {
        bookDao.deleteBook(bookId)
    }

    fun observeBookmarks(bookId: String): Flow<List<BookmarkItem>> =
        bookmarkDao.observeBookmarksForBook(bookId).map { list -> list.map { it.toModel() } }

    suspend fun addBookmark(
        bookId: String,
        chapterIndex: Int,
        chunkIndex: Int,
        positionMs: Long,
        snippet: String,
        note: String = ""
    ): BookmarkItem {
        val item = BookmarkItem(
            id = UUID.randomUUID().toString(),
            bookId = bookId,
            chapterIndex = chapterIndex,
            chunkIndex = chunkIndex,
            positionMs = positionMs,
            note = note.trim().ifBlank { "Saved listening moment" },
            snippet = snippet.take(160).trim()
        )
        bookmarkDao.upsertBookmark(BookmarkEntity.fromModel(item))
        return item
    }

    suspend fun deleteBookmark(bookmarkId: String) {
        bookmarkDao.deleteBookmark(bookmarkId)
    }
}
