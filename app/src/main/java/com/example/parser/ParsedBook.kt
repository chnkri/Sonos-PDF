package com.example.parser

import android.text.Html

enum class BookFormat(val label: String, val extension: String) {
    PDF("PDF", "pdf"),
    EPUB("EPUB", "epub"),
    MOBI("MOBI", "mobi");

    companion object {
        fun fromString(value: String): BookFormat =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: PDF
    }
}

data class ParsedChapter(
    val index: Int,
    val title: String,
    val content: String,
    val wordCount: Int
)

data class ParsedBook(
    val title: String,
    val author: String,
    val format: BookFormat,
    val coverImagePath: String?,
    val chapters: List<ParsedChapter>,
    val totalWords: Int,
    val estimatedDurationSec: Int,
    val fileSizeBytes: Long,
    val cleanupStats: CleanupStats = CleanupStats()
)

object TextCleaningUtils {
    private val scriptStyleRegex = Regex(
        pattern = "<(script|style|head|title)[^>]*>[\\s\\S]*?</\\1>",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val blockTagRegex = Regex(
        pattern = "</?(p|div|br|h[1-6]|li|tr|blockquote|section|article|hr)[^>]*>",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val anyTagRegex = Regex("<[^>]+>")
    private val multiSpaceRegex = Regex("[ \\t\\x0B\\f\\r]+")
    private val multiNewlineRegex = Regex("\\n{3,}")

    fun htmlToCleanText(rawHtml: String): String {
        val withoutScripts = scriptStyleRegex.replace(rawHtml, " ")
        val withLineBreaks = blockTagRegex.replace(withoutScripts, "\n\n")
        val withoutTags = anyTagRegex.replace(withLineBreaks, " ")
        val decoded = runCatching {
            Html.fromHtml(withoutTags, Html.FROM_HTML_MODE_LEGACY)?.toString()
        }.getOrNull() ?: decodeBasicHtmlEntities(withoutTags)
        return normalizePlainText(decoded)
    }

    private fun decodeBasicHtmlEntities(input: String): String {
        return input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace(Regex("&#(\\d+);")) { m ->
                m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value
            }
    }

    fun normalizePlainText(raw: String): String {
        val normalized = raw
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace("\u00A0", " ")
            .replace("\u200B", "")
            .replace(Regex("-\\n([a-z])")) { match -> match.groupValues[1] }

        val cleanedLines = normalized
            .lines()
            .map { multiSpaceRegex.replace(it, " ").trim() }

        val joined = cleanedLines.joinToString("\n")
        return multiNewlineRegex.replace(joined, "\n\n").trim()
    }

    fun countWords(text: String): Int {
        if (text.isBlank()) return 0
        return text.trim().split(Regex("\\s+")).count { it.isNotBlank() }
    }

    /** Average clear audiobook narration speed is ~150 words per minute. */
    fun estimateDurationSeconds(wordCount: Int): Int {
        if (wordCount <= 0) return 0
        return ((wordCount / 150.0) * 60.0).toInt().coerceAtLeast(1)
    }

    /**
     * Splits a chapter's text into comfortable paragraphs/sentences for live TTS highlighting
     * and safe chunk lengths under Android TextToSpeech's 4000-character utterance limit.
     */
    fun splitIntoParagraphs(text: String, maxChunkChars: Int = 900): List<String> {
        if (text.isBlank()) return emptyList()
        val rawParagraphs = text.split(Regex("\\n\\s*\\n+"))
            .map { it.replace("\n", " ").replace(multiSpaceRegex, " ").trim() }
            .filter { it.isNotBlank() }

        val result = mutableListOf<String>()
        for (para in rawParagraphs) {
            if (para.length <= maxChunkChars) {
                result.add(para)
            } else {
                // Split long paragraphs on sentence boundaries
                val sentences = para.split(Regex("(?<=[.!?])\\s+"))
                val current = StringBuilder()
                for (sentence in sentences) {
                    if (sentence.length > maxChunkChars) {
                        if (current.isNotEmpty()) {
                            result.add(current.toString().trim())
                            current.clear()
                        }
                        // Hard wrap extremely long run-on strings
                        var start = 0
                        while (start < sentence.length) {
                            val end = (start + maxChunkChars).coerceAtMost(sentence.length)
                            val cut = if (end < sentence.length) {
                                sentence.lastIndexOf(' ', end).takeIf { it > start } ?: end
                            } else end
                            result.add(sentence.substring(start, cut).trim())
                            start = cut
                            while (start < sentence.length && sentence[start] == ' ') start++
                        }
                    } else if (current.length + sentence.length + 1 > maxChunkChars) {
                        if (current.isNotEmpty()) {
                            result.add(current.toString().trim())
                            current.clear()
                        }
                        current.append(sentence)
                    } else {
                        if (current.isNotEmpty()) current.append(' ')
                        current.append(sentence)
                    }
                }
                if (current.isNotEmpty()) {
                    result.add(current.toString().trim())
                }
            }
        }
        return result.filter { it.isNotBlank() }
    }

    fun cleanFileTitle(fileName: String): String {
        return fileName
            .substringBeforeLast('.')
            .replace('_', ' ')
            .replace('-', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { "Untitled Book" }
    }
}
