package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AudiobookDao {

    @Query("SELECT * FROM books ORDER BY CASE WHEN lastPlayedAt > 0 THEN lastPlayedAt ELSE createdAt END DESC")
    fun observeAllBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :bookId")
    fun observeBook(bookId: Long): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE id = :bookId")
    suspend fun getBookById(bookId: Long): BookEntity?

    @Query("SELECT * FROM books WHERE lastPlayedAt > 0 ORDER BY lastPlayedAt DESC LIMIT 1")
    suspend fun getMostRecentlyPlayedBook(): BookEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBook(book: BookEntity): Long

    @Query("DELETE FROM books WHERE id = :bookId")
    suspend fun deleteBookById(bookId: Long)

    @Query(
        "UPDATE books SET currentChapterIndex = :chapterIndex, currentParagraphIndex = :paragraphIndex, " +
            "currentAudioPositionMs = :positionMs, lastPlayedAt = :lastPlayedAt WHERE id = :bookId"
    )
    suspend fun updatePlaybackProgress(
        bookId: Long,
        chapterIndex: Int,
        paragraphIndex: Int,
        positionMs: Long,
        lastPlayedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE books SET audioStatus = :status, combinedAudioPath = :combinedAudioPath WHERE id = :bookId")
    suspend fun updateBookAudioStatus(bookId: Long, status: String, combinedAudioPath: String?)

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY chapterIndex ASC")
    fun observeChapters(bookId: Long): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY chapterIndex ASC")
    suspend fun getChaptersForBook(bookId: Long): List<ChapterEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChapters(chapters: List<ChapterEntity>)

    @Query("UPDATE chapters SET audioFilePath = :audioFilePath, audioDurationMs = :durationMs WHERE id = :chapterId")
    suspend fun updateChapterAudio(chapterId: Long, audioFilePath: String?, durationMs: Long)

    @Query("UPDATE chapters SET content = :content, wordCount = :wordCount WHERE id = :chapterId")
    suspend fun updateChapterContent(chapterId: Long, content: String, wordCount: Int)

    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY createdAt DESC")
    fun observeBookmarks(bookId: Long): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity): Long

    @Query("DELETE FROM bookmarks WHERE id = :bookmarkId")
    suspend fun deleteBookmarkById(bookmarkId: Long)
}
