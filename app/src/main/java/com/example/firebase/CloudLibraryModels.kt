package com.example.firebase

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.security.MessageDigest

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudBook(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val author: String = "",
    val format: String = "PDF",
    val totalWords: Long = 0L,
    val estimatedDurationSec: Long = 0L,
    val chapterCount: Long = 0L,
    val currentChapterIndex: Long = 0L,
    val currentParagraphIndex: Long = 0L,
    val currentAudioPositionMs: Long = 0L,
    val headersFootersRemoved: Long = 0L,
    val pageNumbersRemoved: Long = 0L,
    val watermarksRemoved: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudBookmark(
    @DocumentId val id: String = "",
    val userId: String = "",
    val bookTitle: String = "",
    val chapterIndex: Long = 0L,
    val chapterTitle: String = "",
    val paragraphIndex: Long = 0L,
    val positionMs: Long = 0L,
    val excerpt: String = "",
    val note: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudLessonBrief(
    @DocumentId val id: String = "",
    val userId: String = "",
    val bookTitle: String = "",
    val chapterTitle: String = "",
    val listenSummary: String = "",
    val keyConcepts: List<String> = emptyList(),
    val quickReviewQuestions: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

object CloudIdUtils {
    /**
     * Generates a deterministic, rule-safe Firestore document ID matching `^[a-zA-Z0-9_\-]+$`
     * (length <= 48) from domain keys so updates merge cleanly across devices.
     */
    fun deterministicDocId(prefix: String, vararg parts: String): String {
        val raw = parts.joinToString("|") { it.trim().lowercase() }
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        val hex = digest.take(16).joinToString("") { "%02x".format(it) }
        val safePrefix = prefix.replace(Regex("[^a-zA-Z0-9_-]"), "").take(12).ifBlank { "doc" }
        return "${safePrefix}_$hex"
    }
}
