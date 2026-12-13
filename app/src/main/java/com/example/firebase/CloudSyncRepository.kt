package com.example.firebase

import android.content.Context
import com.example.R
import com.example.ai.LessonBriefResult
import com.example.data.BookEntity
import com.example.data.BookmarkEntity
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Cloud persistence repository backed by the provisioned named Firestore Enterprise database
 * (`R.string.firestore_database_id`). Enforces strict per-user isolation under `/users/{userId}`
 * and never self-authenticates or falls back to `(default)`.
 */
class CloudSyncRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing cloud sync.")
        if (expectedUserId != null) {
            check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user Firestore operation." }
        }
        return uid
    }

    suspend fun ensureUserProfile(
        userId: String,
        displayName: String,
        email: String?
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val safeName = displayName.trim().take(80).ifBlank { "Sonos PDF Reader" }
            val safeEmail = email?.trim()?.take(160)?.takeIf { it.isNotBlank() }
            val docRef = db.collection("users").document(uid)
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                val updatePayload = buildMap<String, Any> {
                    put("displayName", safeName)
                    if (safeEmail != null) put("email", safeEmail)
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.update(updatePayload).await()
            } else {
                val createPayload = buildMap<String, Any> {
                    put("userId", uid)
                    put("displayName", safeName)
                    if (safeEmail != null) put("email", safeEmail)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeCloudBooks(userId: String): Flow<List<CloudBook>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/books"
        emitAll(
            db.collection("users").document(uid).collection("books")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CloudBook::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeCloudBookmarks(userId: String): Flow<List<CloudBookmark>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/bookmarks"
        emitAll(
            db.collection("users").document(uid).collection("bookmarks")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CloudBookmark::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeCloudLessonBriefs(userId: String): Flow<List<CloudLessonBrief>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/lessonBriefs"
        emitAll(
            db.collection("users").document(uid).collection("lessonBriefs")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CloudLessonBrief::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    private fun bookDocId(book: BookEntity): String =
        CloudIdUtils.deterministicDocId("book", book.title, book.format, book.totalWords.toString())

    suspend fun upsertCloudBook(userId: String, book: BookEntity): Result<String> {
        val docId = bookDocId(book)
        val path = "users/$userId/books/$docId"
        return try {
            val uid = requireUserId(userId)
            val safeTitle = book.title.trim().take(200).ifBlank { "Untitled Book" }
            val safeAuthor = book.author.trim().take(120).ifBlank { "Unknown Author" }
            val safeFormat = when (book.format.uppercase()) {
                "EPUB" -> "EPUB"
                "MOBI" -> "MOBI"
                else -> "PDF"
            }

            val docRef = db.collection("users").document(uid).collection("books").document(docId)
            val snap = docRef.get().await()
            if (snap.exists()) {
                val updatePayload = mapOf(
                    "title" to safeTitle,
                    "author" to safeAuthor,
                    "format" to safeFormat,
                    "totalWords" to book.totalWords.toLong().coerceIn(0L, 5_000_000L),
                    "estimatedDurationSec" to book.estimatedDurationSec.toLong().coerceIn(0L, 50_000_000L),
                    "chapterCount" to book.chapterCount.toLong().coerceIn(0L, 10_000L),
                    "currentChapterIndex" to book.currentChapterIndex.toLong().coerceIn(0L, 10_000L),
                    "currentParagraphIndex" to book.currentParagraphIndex.toLong().coerceIn(0L, 100_000L),
                    "currentAudioPositionMs" to book.currentAudioPositionMs.coerceIn(0L, 50_000_000_000L),
                    "headersFootersRemoved" to book.headersFootersRemoved.toLong().coerceIn(0L, 1_000_000L),
                    "pageNumbersRemoved" to book.pageNumbersRemoved.toLong().coerceIn(0L, 1_000_000L),
                    "watermarksRemoved" to book.watermarksRemoved.toLong().coerceIn(0L, 1_000_000L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            } else {
                val createPayload = mapOf(
                    "userId" to uid,
                    "title" to safeTitle,
                    "author" to safeAuthor,
                    "format" to safeFormat,
                    "totalWords" to book.totalWords.toLong().coerceIn(0L, 5_000_000L),
                    "estimatedDurationSec" to book.estimatedDurationSec.toLong().coerceIn(0L, 50_000_000L),
                    "chapterCount" to book.chapterCount.toLong().coerceIn(0L, 10_000L),
                    "currentChapterIndex" to book.currentChapterIndex.toLong().coerceIn(0L, 10_000L),
                    "currentParagraphIndex" to book.currentParagraphIndex.toLong().coerceIn(0L, 100_000L),
                    "currentAudioPositionMs" to book.currentAudioPositionMs.coerceIn(0L, 50_000_000_000L),
                    "headersFootersRemoved" to book.headersFootersRemoved.toLong().coerceIn(0L, 1_000_000L),
                    "pageNumbersRemoved" to book.pageNumbersRemoved.toLong().coerceIn(0L, 1_000_000L),
                    "watermarksRemoved" to book.watermarksRemoved.toLong().coerceIn(0L, 1_000_000L),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            }
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCloudBook(userId: String, book: BookEntity): Result<Unit> {
        val docId = bookDocId(book)
        val path = "users/$userId/books/$docId"
        return try {
            val uid = requireUserId(userId)
            db.collection("users").document(uid).collection("books").document(docId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addCloudBookmark(
        userId: String,
        bookTitle: String,
        bookmark: BookmarkEntity
    ): Result<Unit> {
        val path = "users/$userId/bookmarks"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid).collection("bookmarks").document()
            val safeNote = bookmark.note.trim().take(500).takeIf { it.isNotBlank() }
            val payload = buildMap<String, Any> {
                put("userId", uid)
                put("bookTitle", bookTitle.trim().take(200).ifBlank { "Untitled Book" })
                put("chapterIndex", bookmark.chapterIndex.toLong().coerceIn(0L, 10_000L))
                put("chapterTitle", bookmark.chapterTitle.trim().take(200).ifBlank { "Chapter" })
                put("paragraphIndex", bookmark.paragraphIndex.toLong().coerceIn(0L, 100_000L))
                put("positionMs", bookmark.positionMs.coerceIn(0L, 50_000_000_000L))
                put("excerpt", bookmark.excerpt.trim().take(300))
                if (safeNote != null) put("note", safeNote)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveCloudLessonBrief(
        userId: String,
        bookTitle: String,
        chapterTitle: String,
        brief: LessonBriefResult
    ): Result<Unit> {
        val docId = CloudIdUtils.deterministicDocId("brief", bookTitle, chapterTitle)
        val path = "users/$userId/lessonBriefs/$docId"
        return try {
            val uid = requireUserId(userId)
            val safeBookTitle = bookTitle.trim().take(200).ifBlank { "Untitled Book" }
            val safeChapterTitle = chapterTitle.trim().take(200).ifBlank { "Chapter" }
            val safeSummary = brief.listenSummary.trim().take(4000).ifBlank { "Chapter summary" }
            val safeConcepts = brief.keyConcepts.map { it.trim().take(300) }.filter { it.isNotBlank() }.take(12)
            val safeQuestions = brief.quickReviewQuestions.map { it.trim().take(300) }.filter { it.isNotBlank() }.take(10)

            val docRef = db.collection("users").document(uid).collection("lessonBriefs").document(docId)
            val snap = docRef.get().await()
            if (snap.exists()) {
                val updatePayload = mapOf(
                    "listenSummary" to safeSummary,
                    "keyConcepts" to safeConcepts,
                    "quickReviewQuestions" to safeQuestions,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            } else {
                val createPayload = mapOf(
                    "userId" to uid,
                    "bookTitle" to safeBookTitle,
                    "chapterTitle" to safeChapterTitle,
                    "listenSummary" to safeSummary,
                    "keyConcepts" to safeConcepts,
                    "quickReviewQuestions" to safeQuestions,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }
}
