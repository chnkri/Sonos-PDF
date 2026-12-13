package com.example.data

import android.content.Context
import com.example.parser.ParsedBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class AudiobookRepository(
    private val context: Context,
    private val dao: AudiobookDao
) {
    val allBooks: Flow<List<BookEntity>> = dao.observeAllBooks()

    fun observeBook(bookId: Long): Flow<BookEntity?> = dao.observeBook(bookId)

    fun observeChapters(bookId: Long): Flow<List<ChapterEntity>> = dao.observeChapters(bookId)

    fun observeBookmarks(bookId: Long): Flow<List<BookmarkEntity>> = dao.observeBookmarks(bookId)

    suspend fun getBookById(bookId: Long): BookEntity? = dao.getBookById(bookId)

    suspend fun getMostRecentlyPlayedBook(): BookEntity? = dao.getMostRecentlyPlayedBook()

    suspend fun getChaptersForBook(bookId: Long): List<ChapterEntity> = dao.getChaptersForBook(bookId)

    suspend fun saveParsedBook(parsed: ParsedBook): Long = withContext(Dispatchers.IO) {
        val bookId = dao.insertBook(
            BookEntity(
                title = parsed.title,
                author = parsed.author,
                format = parsed.format.name,
                coverImagePath = parsed.coverImagePath,
                totalWords = parsed.totalWords,
                estimatedDurationSec = parsed.estimatedDurationSec,
                chapterCount = parsed.chapters.size,
                fileSizeBytes = parsed.fileSizeBytes,
                headersFootersRemoved = parsed.cleanupStats.headersFootersRemoved,
                pageNumbersRemoved = parsed.cleanupStats.pageNumbersRemoved,
                watermarksRemoved = parsed.cleanupStats.watermarksRemoved
            )
        )
        val chapterEntities = parsed.chapters.map { ch ->
            ChapterEntity(
                bookId = bookId,
                chapterIndex = ch.index,
                title = ch.title,
                content = ch.content,
                wordCount = ch.wordCount
            )
        }
        // Batch inserts to keep SQLite transaction memory bounded on massive textbooks
        chapterEntities.chunked(25).forEach { batch ->
            dao.insertChapters(batch)
        }
        bookId
    }

    suspend fun updatePlaybackProgress(
        bookId: Long,
        chapterIndex: Int,
        paragraphIndex: Int,
        positionMs: Long
    ) {
        dao.updatePlaybackProgress(bookId, chapterIndex, paragraphIndex, positionMs)
    }

    suspend fun updateBookAudioStatus(bookId: Long, status: String, combinedAudioPath: String?) {
        dao.updateBookAudioStatus(bookId, status, combinedAudioPath)
    }

    suspend fun updateChapterAudio(chapterId: Long, audioFilePath: String?, durationMs: Long) {
        dao.updateChapterAudio(chapterId, audioFilePath, durationMs)
    }

    suspend fun updateChapterContent(chapterId: Long, content: String, wordCount: Int) {
        dao.updateChapterContent(chapterId, content, wordCount)
    }

    suspend fun addBookmark(bookmark: BookmarkEntity): Long = dao.insertBookmark(bookmark)

    suspend fun deleteBookmark(bookmarkId: Long) = dao.deleteBookmarkById(bookmarkId)

    suspend fun deleteBook(bookId: Long) = withContext(Dispatchers.IO) {
        val book = dao.getBookById(bookId)
        book?.coverImagePath?.let { path ->
            runCatching { File(path).delete() }
        }
        val audioDir = File(context.filesDir, "audiobooks/book_$bookId")
        if (audioDir.exists()) {
            audioDir.deleteRecursively()
        }
        dao.deleteBookById(bookId)
    }
}
