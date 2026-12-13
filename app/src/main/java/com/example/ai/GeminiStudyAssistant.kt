package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "GeminiStudyAssistant"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class LessonBriefResult(
    val listenSummary: String,
    val keyConcepts: List<String>,
    val quickReviewQuestions: List<String>
)

sealed interface LessonBriefUiState {
    data object Idle : LessonBriefUiState
    data object Loading : LessonBriefUiState
    data class Success(val chapterId: Long, val brief: LessonBriefResult) : LessonBriefUiState
    data class Error(val message: String) : LessonBriefUiState
}

sealed interface StudyQaUiState {
    data object Idle : StudyQaUiState
    data object Loading : StudyQaUiState
    data class Streaming(val answer: String) : StudyQaUiState
    data class Success(val answer: String) : StudyQaUiState
    data class Error(val message: String) : StudyQaUiState
}

sealed interface AiCleanChapterUiState {
    data object Idle : AiCleanChapterUiState
    data object Cleaning : AiCleanChapterUiState
    data class Success(val message: String) : AiCleanChapterUiState
    data class Error(val message: String) : AiCleanChapterUiState
}

/**
 * Firebase AI Logic assistant powering:
 * 1. Multimodal Vision OCR for scanned image-only PDFs (simultaneously ignoring watermarks,
 *    running headers, footers, page numbers, and scanner stamps).
 * 2. AI Deep Study Cleanup for heavily watermarked or cluttered extracted chapters.
 * 3. Reading & Audio Lesson Companion (structured Lesson Briefs + streaming chapter Q&A).
 */
class GeminiStudyAssistant {

    private val lessonBriefSchema = Schema.obj(
        properties = mapOf(
            "listenSummary" to Schema.string(
                description = "A clear, spoken-friendly 3 to 5 sentence audio lesson summary explaining the main ideas smoothly without markdown or bullet characters."
            ),
            "keyConcepts" to Schema.array(
                items = Schema.string(),
                description = "4 to 6 concise key study takeaways from this chapter."
            ),
            "quickReviewQuestions" to Schema.array(
                items = Schema.string(),
                description = "3 short self-check study questions with brief answers in parentheses."
            )
        )
    )

    private fun createGeneralModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private fun createLessonBriefModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = lessonBriefSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    // Lazy initialization ensures Firebase.ai is only accessed after App Check is configured
    private val primaryModel by lazy {
        createGeneralModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createGeneralModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL)
    }

    private val primaryBriefModel by lazy {
        createLessonBriefModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW)
    }

    private val fallbackBriefModel by lazy {
        createLessonBriefModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel = primaryModel,
        fallback: GenerativeModel = fallbackModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    companion object {
        internal const val OCR_PAGE_BREAK_TOKEN = "[[PAGE_BREAK]]"
        internal const val MAX_AI_CLEAN_CHUNK_CHARS = 6_000

        /**
         * Splits long chapters at paragraph boundaries before sending to AI Deep Clean so output
         * token limits never silently truncate study material.
         */
        internal fun chunkTextForAiCleanup(
            text: String,
            maxChunkChars: Int = MAX_AI_CLEAN_CHUNK_CHARS
        ): List<String> {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return emptyList()
            if (trimmed.length <= maxChunkChars) return listOf(trimmed)

            val paragraphs = trimmed.split(Regex("\\n{2,}")).map { it.trim() }.filter { it.isNotEmpty() }
            val chunks = mutableListOf<String>()
            val current = StringBuilder()

            for (para in paragraphs) {
                if (current.isNotEmpty() && current.length + para.length + 2 > maxChunkChars) {
                    chunks.add(current.toString().trim())
                    current.clear()
                }
                if (para.length > maxChunkChars) {
                    var start = 0
                    while (start < para.length) {
                        val end = (start + maxChunkChars).coerceAtMost(para.length)
                        chunks.add(para.substring(start, end).trim())
                        start = end
                    }
                } else {
                    if (current.isNotEmpty()) current.append("\n\n")
                    current.append(para)
                }
            }
            if (current.isNotEmpty()) {
                chunks.add(current.toString().trim())
            }
            return chunks
        }

        /**
         * Maps batched Vision OCR output back to individual PDF page slots so hard-copy page
         * numbers and cross-page header/footer cleaning remain accurate on scanned PDFs.
         */
        internal fun splitOcrBatchIntoPages(ocrText: String, pageCount: Int): List<String> {
            val safeCount = pageCount.coerceAtLeast(1)
            val cleaned = ocrText.trim()
            if (cleaned.isEmpty()) return List(safeCount) { "" }
            if (safeCount == 1) return listOf(cleaned.replace(OCR_PAGE_BREAK_TOKEN, "").trim())

            if (cleaned.contains(OCR_PAGE_BREAK_TOKEN, ignoreCase = true)) {
                val parts = cleaned.split(Regex("\\[\\[PAGE_BREAK]]", RegexOption.IGNORE_CASE))
                    .map { it.trim() }
                if (parts.size == safeCount) return parts
                if (parts.size > safeCount) {
                    val mergedTail = parts.drop(safeCount - 1).filter { it.isNotBlank() }.joinToString("\n\n")
                    return parts.take(safeCount - 1) + mergedTail
                }
                return parts + List(safeCount - parts.size) { "" }
            }

            // Fallback when model omits markers: distribute paragraphs evenly across batch pages
            val paragraphs = cleaned.split(Regex("\\n{2,}")).map { it.trim() }.filter { it.isNotEmpty() }
            if (paragraphs.size >= safeCount) {
                val perPage = (paragraphs.size + safeCount - 1) / safeCount
                val grouped = paragraphs.chunked(perPage).map { it.joinToString("\n\n") }
                return if (grouped.size >= safeCount) {
                    grouped.take(safeCount - 1) + grouped.drop(safeCount - 1).joinToString("\n\n")
                } else {
                    grouped + List(safeCount - grouped.size) { "" }
                }
            }
            return List(safeCount) { idx -> if (idx == 0) cleaned else "" }
        }

        /**
         * Resiliently parses LessonBrief JSON even if wrapped in markdown code fences or prose.
         */
        internal fun parseLessonBriefJson(rawJson: String): LessonBriefResult {
            val trimmed = rawJson.trim()
            if (trimmed.isBlank()) {
                throw IllegalStateException("AI returned an empty lesson brief. Please try again.")
            }
            val unfenced = trimmed
                .removePrefix("```json")
                .removePrefix("```JSON")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val startIdx = unfenced.indexOf('{')
            val endIdx = unfenced.lastIndexOf('}')
            val jsonCandidate = if (startIdx >= 0 && endIdx > startIdx) {
                unfenced.substring(startIdx, endIdx + 1)
            } else {
                unfenced
            }

            val parsed = parseSimpleJsonObject(jsonCandidate)
            val summary = (parsed["listenSummary"] as? String).orEmpty().trim()
            val concepts = (parsed["keyConcepts"] as? List<*>)
                ?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotBlank() } }
                .orEmpty()
            val questions = (parsed["quickReviewQuestions"] as? List<*>)
                ?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotBlank() } }
                .orEmpty()

            if (summary.isBlank() && concepts.isEmpty()) {
                throw IllegalStateException("AI lesson brief could not be parsed.")
            }
            return LessonBriefResult(
                listenSummary = summary,
                keyConcepts = concepts,
                quickReviewQuestions = questions
            )
        }

        private fun parseSimpleJsonObject(input: String): Map<String, Any?> {
            var pos = 0
            fun skipWs() {
                while (pos < input.length && input[pos].isWhitespace()) pos++
            }
            fun parseString(): String {
                if (pos >= input.length || input[pos] != '"') {
                    throw IllegalStateException("Expected JSON string at position $pos")
                }
                pos++
                val sb = StringBuilder()
                while (pos < input.length) {
                    val c = input[pos++]
                    when (c) {
                        '"' -> return sb.toString()
                        '\\' -> {
                            if (pos >= input.length) break
                            when (val esc = input[pos++]) {
                                '"', '\\', '/' -> sb.append(esc)
                                'b' -> sb.append('\b')
                                'f' -> sb.append('\u000C')
                                'n' -> sb.append('\n')
                                'r' -> sb.append('\r')
                                't' -> sb.append('\t')
                                'u' -> {
                                    if (pos + 4 <= input.length) {
                                        val hex = input.substring(pos, pos + 4)
                                        sb.append(hex.toInt(16).toChar())
                                        pos += 4
                                    }
                                }
                                else -> sb.append(esc)
                            }
                        }
                        else -> sb.append(c)
                    }
                }
                throw IllegalStateException("Unterminated JSON string")
            }
            fun parseValue(): Any? {
                skipWs()
                if (pos >= input.length) return null
                return when (input[pos]) {
                    '"' -> parseString()
                    '[' -> {
                        pos++
                        val list = mutableListOf<Any?>()
                        skipWs()
                        if (pos < input.length && input[pos] == ']') {
                            pos++
                            return list
                        }
                        while (pos < input.length) {
                            list.add(parseValue())
                            skipWs()
                            if (pos < input.length && input[pos] == ',') {
                                pos++
                            } else if (pos < input.length && input[pos] == ']') {
                                pos++
                                break
                            } else {
                                break
                            }
                        }
                        list
                    }
                    '{' -> {
                        pos++
                        val map = linkedMapOf<String, Any?>()
                        skipWs()
                        if (pos < input.length && input[pos] == '}') {
                            pos++
                            return map
                        }
                        while (pos < input.length) {
                            skipWs()
                            val key = parseString()
                            skipWs()
                            if (pos < input.length && input[pos] == ':') pos++
                            map[key] = parseValue()
                            skipWs()
                            if (pos < input.length && input[pos] == ',') {
                                pos++
                            } else if (pos < input.length && input[pos] == '}') {
                                pos++
                                break
                            } else {
                                break
                            }
                        }
                        map
                    }
                    else -> {
                        val start = pos
                        while (pos < input.length && input[pos] !in charArrayOf(',', '}', ']', ' ', '\n', '\r', '\t')) {
                            pos++
                        }
                        val token = input.substring(start, pos)
                        when (token) {
                            "true" -> true
                            "false" -> false
                            "null" -> null
                            else -> token.toDoubleOrNull() ?: token
                        }
                    }
                }
            }
            @Suppress("UNCHECKED_CAST")
            return (parseValue() as? Map<String, Any?>)
                ?: throw IllegalStateException("AI lesson brief was not a JSON object.")
        }
    }

    /**
     * Multimodal Gemini Vision OCR for scanned PDF pages.
     * Visually reads page bitmaps and outputs ONLY clean, listenable educational body text—
     * discarding diagonal/background watermarks, headers, footers, page numbers, URLs, and scanner logos.
     */
    suspend fun extractCleanTextFromScannedPages(pageBitmaps: List<Bitmap>): String {
        if (pageBitmaps.isEmpty()) return ""
        val pageBreakInstruction = if (pageBitmaps.size > 1) {
            "You are given ${pageBitmaps.size} consecutive scanned pages. Insert the exact marker $OCR_PAGE_BREAK_TOKEN on its own line between each page's transcription."
        } else {
            ""
        }
        val prompt = content {
            text(
                """
                You are preparing a clean audiobook transcript for a student from scanned document pages.
                Transcribe ONLY the main body text, headings, and meaningful study content from these page images in natural reading order.
                STRICTLY IGNORE AND OMIT:
                - All watermarks (diagonal, faded, transparent, background logos, coaching institute names, website stamps)
                - Running headers, running footers, page numbers, slide numbers
                - Scanner badges (CamScanner, Adobe Scan, Studocu, CourseHero, Telegram links, phone numbers, emails, copyright lines)
                - Table-of-contents dot leaders, decorative borders, and meaningless artifacts
                Fix broken hyphenated words across line wraps and keep clean paragraph breaks.
                $pageBreakInstruction
                Output ONLY the clean study text ready to be read aloud—no intro, no markdown code blocks, and no commentary.
                """.trimIndent()
            )
            pageBitmaps.forEach { bitmap ->
                image(bitmap)
            }
        }

        return runWithFallback { model ->
            val sb = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    sb.append(delta)
                }
            }
            sb.toString().trim()
        }
    }

    /**
     * Uses Gemini to intelligently strip stubborn embedded watermarks, headers, footers,
     * page numbers, footnotes, and non-essential noise from extracted text while preserving
     * 100% of the authentic study material for reading and audio listening.
     */
    suspend fun deepCleanStudyText(rawText: String): String {
        val chunks = chunkTextForAiCleanup(rawText)
        if (chunks.isEmpty()) return ""

        val cleanedSegments = chunks.map { segment ->
            val prompt = """
                You are cleaning study material so a student can read along and listen to it as an audio lesson.
                Remove ONLY non-essential clutter:
                - Embedded or inline watermarks, coaching/portal names, URLs, emails, Telegram/WhatsApp tags, copyright/download notices
                - Running headers, footers, stray page numbers, table-of-contents dot leaders, citation brackets like [1, 2], bare figure tags, and garbled OCR junk
                IMPORTANT:
                - Keep ALL authentic educational text, explanations, definitions, headings, and examples intact—do NOT summarize or omit real lesson content.
                - Fix awkward line breaks or split hyphenated words so text-to-speech reads smoothly.
                - Return ONLY the cleaned text with clean paragraph breaks and no commentary or markdown fences.

                TEXT TO CLEAN:
                $segment
            """.trimIndent()

            runWithFallback { model ->
                val sb = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        sb.append(delta)
                    }
                }
                sb.toString().trim().ifBlank { segment }
            }
        }
        return cleanedSegments.joinToString("\n\n").trim()
    }

    /**
     * Generates a structured Audio Lesson Brief (listen-first summary, key takeaways, and quick
     * self-check questions) for the active chapter using strict JSON Schema output.
     */
    suspend fun generateLessonBrief(chapterTitle: String, chapterText: String): LessonBriefResult {
        val excerpt = chapterText.take(14_000)
        val prompt = """
            Create a focused study companion audio lesson brief for the chapter "$chapterTitle".
            Make the listenSummary natural and clear to hear aloud via Text-to-Speech (no markdown symbols or bullet characters).

            CHAPTER TEXT:
            $excerpt
        """.trimIndent()

        val jsonString = runWithFallback(
            primary = primaryBriefModel,
            fallback = fallbackBriefModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        return parseLessonBriefJson(jsonString)
    }

    /**
     * Streaming Study Q&A grounded in the active chapter so students can ask questions
     * while reading along or listening to an audio lesson.
     */
    suspend fun askChapterQuestionStream(
        chapterTitle: String,
        chapterText: String,
        question: String,
        onPartialText: (String) -> Unit
    ): String {
        val excerpt = chapterText.take(14_000)
        val prompt = """
            You are a concise, clear study tutor helping a student who is reading and listening to "$chapterTitle".
            Answer the student's question accurately based on the chapter content below in plain, easy-to-read language (no excessive markdown).

            CHAPTER CONTENT:
            $excerpt

            STUDENT QUESTION:
            $question
        """.trimIndent()

        return runWithFallback { model ->
            val accumulated = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onPartialText(accumulated.toString())
                }
            }
            accumulated.toString().trim()
        }
    }
}
