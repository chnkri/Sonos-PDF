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
    val cleanupStats: CleanupStats = CleanupStats(),
    val scannedPagesOcrCount: Int = 0
)

object TextCleaningUtils {
    // Hard bounds per stored chapter to guarantee Room/SQLite never exceeds Android's 2 MB CursorWindow limit
    const val MAX_CHAPTER_WORDS = 2000
    const val MAX_CHAPTER_CHARS = 16_000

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
    private val hyphenLineBreakRegex = Regex("([A-Za-z])-\\s*\\n\\s*([a-z])")
    private val controlCharsRegex = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]")
    private val decorativeSymbolsRegex = Regex("[•▪▫■□●○◆◇❖➤➢➔►▸★☆✓✔✗✘※¶†‡▬▭▮▯▲△▼▽◄◁◊○◎◉◈]+")
    private val repeatedPunctuationRegex = Regex("([._=~*\\-–—#|/\\\\])\\1{3,}")
    private val inlineUrlRegex = Regex("\\b(?:https?://\\S+|www\\.[a-z0-9.-]+\\.[a-z]{2,}\\S*)", RegexOption.IGNORE_CASE)
    private val speakableCharRegex = Regex("[\\p{L}\\p{N}]")

    fun htmlToCleanText(rawHtml: String): String {
        if (rawHtml.isBlank()) return ""
        // For huge HTML payloads, avoid slow regex backtracking and use linear tag stripping
        val stripped = if (rawHtml.length > 250_000) {
            stripHtmlLinear(rawHtml)
        } else {
            val withoutScripts = scriptStyleRegex.replace(rawHtml, " ")
            val withLineBreaks = blockTagRegex.replace(withoutScripts, "\n\n")
            anyTagRegex.replace(withLineBreaks, " ")
        }

        val decoded = if (stripped.length <= 150_000) {
            runCatching {
                Html.fromHtml(stripped, Html.FROM_HTML_MODE_LEGACY)?.toString()
            }.getOrNull() ?: decodeBasicHtmlEntities(stripped)
        } else {
            decodeBasicHtmlEntities(stripped)
        }
        return normalizePlainText(decoded)
    }

    /**
     * Linear-time HTML tag stripper that cannot trigger regex StackOverflowError or catastrophic
     * backtracking on massive single-file EPUB/MOBI chapters.
     */
    private fun stripHtmlLinear(html: String): String {
        val sb = StringBuilder((html.length * 0.65).toInt().coerceAtLeast(256))
        var i = 0
        val n = html.length
        while (i < n) {
            val c = html[i]
            if (c == '<') {
                val close = html.indexOf('>', i + 1)
                if (close == -1) break
                val tagContent = html.substring(i + 1, close).trim().lowercase()
                val tagName = tagContent.removePrefix("/").substringBefore(' ').substringBefore('/')
                when {
                    !tagContent.startsWith("/") && (tagName == "script" || tagName == "style" || tagName == "head") -> {
                        val endTag = html.indexOf("</$tagName", close + 1, ignoreCase = true)
                        if (endTag != -1) {
                            val endClose = html.indexOf('>', endTag)
                            i = if (endClose != -1) endClose + 1 else n
                            continue
                        }
                    }
                    tagName == "p" || tagName == "div" || tagName == "br" || tagName == "li" ||
                        tagName == "tr" || tagName == "blockquote" || tagName == "section" ||
                        tagName == "article" || tagName == "hr" ||
                        (tagName.length == 2 && tagName[0] == 'h' && tagName[1] in '1'..'6') -> {
                        sb.append("\n\n")
                    }
                    else -> sb.append(' ')
                }
                i = close + 1
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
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
            .replace("&hellip;", "...")
            .replace("&rsquo;", "'")
            .replace("&lsquo;", "'")
            .replace("&rdquo;", "\"")
            .replace("&ldquo;", "\"")
            .replace(Regex("&#(\\d+);")) { m ->
                m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value
            }
    }

    fun normalizePlainText(raw: String): String {
        if (raw.isEmpty()) return ""
        val normalized = controlCharsRegex.replace(raw, "")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace("\u00A0", " ")
            .replace("\u200B", "")
            .replace("\u200C", "")
            .replace("\u200D", "")
            .replace("\uFEFF", "")
            .replace("\u00AD", "") // soft hyphen
            .replace("\uFB00", "ff")
            .replace("\uFB01", "fi")
            .replace("\uFB02", "fl")
            .replace("\uFB03", "ffi")
            .replace("\uFB04", "ffl")
            .replace("\uFB05", "ft")
            .replace("\uFB06", "st")
            .let { hyphenLineBreakRegex.replace(it) { match -> "${match.groupValues[1]}${match.groupValues[2]}" } }

        val cleanedLines = normalized
            .lines()
            .map { multiSpaceRegex.replace(it, " ").trim() }

        val joined = cleanedLines.joinToString("\n")
        return multiNewlineRegex.replace(joined, "\n\n").trim()
    }

    /**
     * Cleans a narration chunk right before passing it to Android / Google TextToSpeech so stray
     * bullet symbols, broken OCR punctuation, or embedded URLs never interrupt speech or cause
     * TTS synthesis errors.
     */
    fun sanitizeForTts(raw: String): String {
        if (raw.isBlank()) return ""
        var s = controlCharsRegex.replace(raw, " ")
            .replace("\u00AD", "")
            .replace("\u200B", "")
            .replace("\uFEFF", "")
            .replace("\uFB00", "ff")
            .replace("\uFB01", "fi")
            .replace("\uFB02", "fl")
            .replace("\uFB03", "ffi")
            .replace("\uFB04", "ffl")

        s = inlineUrlRegex.replace(s, " ")
        s = decorativeSymbolsRegex.replace(s, ", ")
        s = repeatedPunctuationRegex.replace(s, " ")
        s = multiSpaceRegex.replace(s, " ")
            .replace(Regex("\\s+([,.;:!?])"), "$1")
            .replace(Regex("([,;:])\\s*([,.;:!?])"), "$2")
            .trim()
            .trimStart(',', ';', ':', '-', '–', '—')
            .trim()

        return if (speakableCharRegex.containsMatchIn(s)) s else ""
    }

    /**
     * Splits an oversized chapter into clean, bounded parts (<= [maxWords] words and <= [maxChars] chars)
     * so large study textbooks never trigger SQLite CursorWindow crashes or lag during playback.
     */
    fun splitOversizedChapter(
        title: String,
        content: String,
        startIndex: Int,
        maxWords: Int = MAX_CHAPTER_WORDS,
        maxChars: Int = MAX_CHAPTER_CHARS
    ): List<ParsedChapter> {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return emptyList()
        val words = countWords(trimmed)
        if (words <= maxWords && trimmed.length <= maxChars) {
            return listOf(
                ParsedChapter(
                    index = startIndex,
                    title = title.take(88),
                    content = trimmed,
                    wordCount = words
                )
            )
        }

        val paragraphs = splitIntoParagraphs(trimmed, maxChunkChars = 1100)
        val parts = mutableListOf<String>()
        val builder = StringBuilder()
        var currentWords = 0

        for (para in paragraphs) {
            val paraWords = countWords(para)
            val exceedsWords = currentWords > 0 && currentWords + paraWords > maxWords
            val exceedsChars = builder.isNotEmpty() && builder.length + para.length + 2 > maxChars
            if (exceedsWords || exceedsChars) {
                parts.add(builder.toString().trim())
                builder.clear()
                currentWords = 0
            }
            if (builder.isNotEmpty()) builder.append("\n\n")
            builder.append(para)
            currentWords += paraWords
        }
        if (builder.isNotEmpty()) {
            parts.add(builder.toString().trim())
        }

        if (parts.size <= 1) {
            val single = parts.firstOrNull().orEmpty()
            return if (single.isBlank()) emptyList() else listOf(
                ParsedChapter(
                    index = startIndex,
                    title = title.take(88),
                    content = single,
                    wordCount = countWords(single)
                )
            )
        }

        val baseTitle = title.take(72).trim().ifBlank { "Section" }
        return parts.mapIndexedNotNull { partIdx, partContent ->
            val partWordCount = countWords(partContent)
            if (partWordCount == 0) {
                null
            } else {
                ParsedChapter(
                    index = startIndex + partIdx,
                    title = "$baseTitle (Part ${partIdx + 1}/${parts.size})",
                    content = partContent,
                    wordCount = partWordCount
                )
            }
        }
    }

    fun countWords(text: String): Int {
        if (text.isBlank()) return 0
        var count = 0
        var inWord = false
        for (c in text) {
            if (c.isWhitespace()) {
                inWord = false
            } else if (!inWord) {
                inWord = true
                count++
            }
        }
        return count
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
