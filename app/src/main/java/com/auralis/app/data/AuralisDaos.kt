package com.auralis.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY lastOpenedEpochMs DESC, addedAtEpochMs DESC")
    fun observeAllBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    suspend fun getBookById(bookId: String): BookEntity?

    @Query("SELECT sourceUri FROM books")
    suspend fun getAllSourceUris(): List<String>

    @Query("SELECT COUNT(*) FROM books")
    suspend fun countBooks(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBook(book: BookEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChapters(chapters: List<ChapterEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChunks(chunks: List<ChunkEntity>)

    @Transaction
    suspend fun insertBookWithContents(
        book: BookEntity,
        chapters: List<ChapterEntity>,
        chunks: List<ChunkEntity>
    ) {
        upsertBook(book)
        insertChapters(chapters)
        insertChunks(chunks)
    }

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY chapterIndex ASC")
    suspend fun getChaptersForBook(bookId: String): List<ChapterEntity>

    @Query("SELECT * FROM chunks WHERE bookId = :bookId ORDER BY chunkIndex ASC")
    suspend fun getChunksForBook(bookId: String): List<ChunkEntity>

    @Query("SELECT * FROM chunks WHERE bookId = :bookId AND chunkIndex = :chunkIndex LIMIT 1")
    suspend fun getChunk(bookId: String, chunkIndex: Int): ChunkEntity?

    @Query(
        """
        UPDATE books
        SET currentPageIndex = :pageIndex,
            currentChapterIndex = :chapterIndex,
            currentChunkIndex = :chunkIndex,
            currentPositionMs = :positionMs,
            progressFraction = :progressFraction,
            lastOpenedEpochMs = :lastOpenedEpochMs
        WHERE id = :bookId
        """
    )
    suspend fun updatePlaybackProgress(
        bookId: String,
        pageIndex: Int,
        chapterIndex: Int,
        chunkIndex: Int,
        positionMs: Long,
        progressFraction: Float,
        lastOpenedEpochMs: Long
    )

    @Query("UPDATE books SET isFavorite = :isFavorite WHERE id = :bookId")
    suspend fun setFavorite(bookId: String, isFavorite: Boolean)

    @Query("UPDATE books SET collectionTag = :collectionTag WHERE id = :bookId")
    suspend fun updateCollectionTag(bookId: String, collectionTag: String)

    @Query("UPDATE books SET title = :title, author = :author WHERE id = :bookId")
    suspend fun updateMetadata(bookId: String, title: String, author: String)

    @Query("UPDATE books SET preferredVoiceId = :voiceId, preferredSpeed = :speed WHERE id = :bookId")
    suspend fun updateBookVoiceSettings(bookId: String, voiceId: String?, speed: Float?)

    @Query("DELETE FROM books WHERE id = :bookId")
    suspend fun deleteBook(bookId: String)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY createdAtEpochMs DESC")
    fun observeBookmarksForBook(bookId: String): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookmark(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :bookmarkId")
    suspend fun deleteBookmark(bookmarkId: String)
}
