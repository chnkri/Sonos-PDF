package com.example.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val author: String,
    val format: String, // PDF, EPUB, MOBI
    val coverImagePath: String? = null,
    val totalWords: Int = 0,
    val estimatedDurationSec: Int = 0,
    val chapterCount: Int = 0,
    val fileSizeBytes: Long = 0,
    val currentChapterIndex: Int = 0,
    val currentParagraphIndex: Int = 0,
    val currentAudioPositionMs: Long = 0,
    val audioStatus: String = AUDIO_STATUS_TEXT_ONLY,
    val combinedAudioPath: String? = null,
    val headersFootersRemoved: Int = 0,
    val pageNumbersRemoved: Int = 0,
    val watermarksRemoved: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val lastPlayedAt: Long = 0
) {
    val totalCleanedItems: Int
        get() = headersFootersRemoved + pageNumbersRemoved + watermarksRemoved

    companion object {
        const val AUDIO_STATUS_TEXT_ONLY = "TEXT_ONLY"
        const val AUDIO_STATUS_BUILDING = "BUILDING"
        const val AUDIO_STATUS_READY = "READY"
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
    indices = [Index(value = ["bookId"])]
)
data class ChapterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val chapterIndex: Int,
    val title: String,
    val content: String,
    val wordCount: Int,
    val audioFilePath: String? = null,
    val audioDurationMs: Long = 0
)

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
    indices = [Index(value = ["bookId"])]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val chapterIndex: Int,
    val chapterTitle: String,
    val paragraphIndex: Int = 0,
    val positionMs: Long = 0,
    val excerpt: String = "",
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
