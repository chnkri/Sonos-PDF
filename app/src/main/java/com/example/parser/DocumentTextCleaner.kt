package com.example.parser

/**
 * Intelligent document cleaner that detects and strips running headers, footers,
 * standalone page numbers, and repeating or pattern-based watermarks across
 * PDF pages, EPUB chapters, and MOBI sections.
 */
data class CleanupStats(
    val headersFootersRemoved: Int = 0,
    val pageNumbersRemoved: Int = 0,
    val watermarksRemoved: Int = 0
) {
    val totalRemoved: Int get() = headersFootersRemoved + pageNumbersRemoved + watermarksRemoved
}

data class CleanedDocumentPages(
    val cleanedPages: List<String>,
    val stats: CleanupStats
)

object DocumentTextCleaner {

    private val standaloneNumberRegex = Regex(
        pattern = "^[\\s\\-—–•·|\\[\\](]*\\d{1,5}[\\s\\-—–•·|\\[\\])]*$"
    )
    private val pageLabelRegex = Regex(
        pattern = "^(?:page|pg\\.?|p\\.?)\\s*\\d{1,5}(?:\\s*(?:of|/|-)\\s*\\d{1,5})?$",
        option = RegexOption.IGNORE_CASE
    )
    private val fractionPageRegex = Regex(
        pattern = "^\\d{1,5}\\s*/\\s*\\d{1,5}$"
    )
    private val romanNumeralRegex = Regex(
        pattern = "^[\\s\\-—–\\[\\](]*(?=[ivxlcdm]+$)m{0,3}(?:cm|cd|d?c{0,3})(?:xc|xl|l?x{0,3})(?:ix|iv|v?i{0,3})[\\s\\-—–\\[\\])]*$",
        option = RegexOption.IGNORE_CASE
    )

    private val watermarkPatterns = listOf(
        Regex("\\b(?:oceanofpdf|pdfdrive|z-?lib(?:rary)?|libgen|epubbooks|free-?ebooks\\.net|manybooks|gutenberg\\.org|archive\\.org)\\b", RegexOption.IGNORE_CASE),
        Regex("^\\s*(?:confidential|draft|draft\\s+copy|do\\s+not\\s+distribute|internal\\s+use\\s+only|for\\s+review\\s+only|sample\\s+copy|preview\\s+only|evaluation\\s+copy|uncorrected\\s+proof|advance\\s+reading\\s+copy|watermark|not\\s+for\\s+resale|property\\s+of\\b).*$", RegexOption.IGNORE_CASE),
        Regex("^\\s*(?:downloaded\\s+from|licensed\\s+to|prepared\\s+exclusively\\s+for|purchased\\s+by|courtesy\\s+of|digitized\\s+by\\s+google|generated\\s+by|created\\s+with\\s+calibre)\\b.*$", RegexOption.IGNORE_CASE),
        Regex("^\\s*https?://\\S+\\s*$", RegexOption.IGNORE_CASE),
        Regex("^\\s*www\\.[a-z0-9.-]+\\.[a-z]{2,}\\S*\\s*$", RegexOption.IGNORE_CASE),
        // Spaced-out diagonal/stamp watermarks like "C O N F I D E N T I A L" or "D R A F T"
        Regex("^\\s*(?:[A-Z]\\s+){4,}[A-Z]\\s*$")
    )

    private val trailingOrLeadingPageNumberRegex = Regex(
        pattern = "^(?:\\d{1,5}\\s{2,}|.{2,75}\\s{2,}\\d{1,5})$"
    )

    private fun normalizeTemplate(line: String): String {
        return line.trim()
            .lowercase()
            .replace(Regex("\\d+"), "#")
            .replace(Regex("\\s+"), " ")
    }

    /**
     * Running headers/footers are short metadata lines (book/chapter title, copyright, page label),
     * not full narrative sentences ending with terminal punctuation.
     */
    private fun isHeaderOrFooterCandidate(line: String): Boolean {
        val trimmed = line.trim()
        if (trimmed.length !in 2..80) return false
        val endsLikeProseSentence = (trimmed.endsWith(".") || trimmed.endsWith("!") || trimmed.endsWith("?")) &&
            trimmed.length > 35 &&
            !trimmed.contains("copyright", ignoreCase = true) &&
            !trimmed.contains("all rights reserved", ignoreCase = true)
        return !endsLikeProseSentence
    }

    fun isStandalonePageNumber(line: String): Boolean {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.length > 28) return false
        return standaloneNumberRegex.matches(trimmed) ||
            pageLabelRegex.matches(trimmed) ||
            fractionPageRegex.matches(trimmed) ||
            (trimmed.length <= 8 && romanNumeralRegex.matches(trimmed))
    }

    fun isKnownWatermarkLine(line: String): Boolean {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.length > 140) return false
        return watermarkPatterns.any { it.containsMatchIn(trimmed) }
    }

    /**
     * Cleans a multi-page PDF document using cross-page frequency analysis to detect
     * recurring headers, footers, repeating watermarks, and standalone page numbers.
     */
    fun cleanPdfPages(
        rawPages: List<String>,
        rotatedWatermarksSkipped: Int = 0
    ): CleanedDocumentPages {
        if (rawPages.isEmpty()) {
            return CleanedDocumentPages(emptyList(), CleanupStats(watermarksRemoved = rotatedWatermarksSkipped))
        }

        val pageLinesList = rawPages.map { page ->
            page.replace("\r\n", "\n")
                .replace("\r", "\n")
                .lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
        }

        val nonEmptyPageCount = pageLinesList.count { it.isNotEmpty() }.coerceAtLeast(1)

        // 1. Frequency count for top-2 (header candidates) & bottom-2 (footer candidates)
        val topFreq = mutableMapOf<String, Int>()
        val bottomFreq = mutableMapOf<String, Int>()
        val bodyLineFreq = mutableMapOf<String, Int>()

        for (lines in pageLinesList) {
            if (lines.isEmpty()) continue
            val topCandidates = lines.take(2).filter { isHeaderOrFooterCandidate(it) }.map { normalizeTemplate(it) }.distinct()
            val bottomCandidates = lines.takeLast(2).filter { isHeaderOrFooterCandidate(it) }.map { normalizeTemplate(it) }.distinct()
            topCandidates.forEach { topFreq[it] = (topFreq[it] ?: 0) + 1 }
            bottomCandidates.forEach { bottomFreq[it] = (bottomFreq[it] ?: 0) + 1 }

            // Track short non-prose lines repeating across many pages anywhere (repeating watermarks)
            lines.filter { isHeaderOrFooterCandidate(it) && it.length in 4..75 }
                .map { normalizeTemplate(it) }
                .distinct()
                .forEach { key -> bodyLineFreq[key] = (bodyLineFreq[key] ?: 0) + 1 }
        }

        val headerThreshold = if (nonEmptyPageCount <= 3) 2 else (nonEmptyPageCount * 0.30).toInt().coerceAtLeast(2)
        val watermarkThreshold = if (nonEmptyPageCount <= 4) 3 else (nonEmptyPageCount * 0.35).toInt().coerceAtLeast(3)

        val detectedHeaders = topFreq.filterValues { it >= headerThreshold }.keys
        val detectedFooters = bottomFreq.filterValues { it >= headerThreshold }.keys
        val detectedRepeatingWatermarks = bodyLineFreq
            .filterValues { it >= watermarkThreshold }
            .keys
            .filterNot { it in detectedHeaders || it in detectedFooters }
            .toSet()

        var headersFootersRemoved = 0
        var pageNumbersRemoved = 0
        var watermarksRemoved = rotatedWatermarksSkipped

        val cleanedPages = pageLinesList.map { lines ->
            val kept = mutableListOf<String>()
            val lastIdx = lines.lastIndex

            for ((index, line) in lines.withIndex()) {
                val isTopZone = index <= 1
                val isBottomZone = index >= lastIdx - 1
                val template = normalizeTemplate(line)

                when {
                    // Explicit watermark patterns anywhere on the page
                    isKnownWatermarkLine(line) -> {
                        watermarksRemoved++
                    }
                    // Repeating body watermark across many pages
                    template in detectedRepeatingWatermarks -> {
                        watermarksRemoved++
                    }
                    // Standalone page numbers in header/footer zones (or isolated lines)
                    (isTopZone || isBottomZone) && isStandalonePageNumber(line) -> {
                        pageNumbersRemoved++
                    }
                    // Detected recurring header in top zone
                    isTopZone && (template in detectedHeaders || trailingOrLeadingPageNumberRegex.matches(line)) -> {
                        headersFootersRemoved++
                    }
                    // Detected recurring footer in bottom zone
                    isBottomZone && (template in detectedFooters || trailingOrLeadingPageNumberRegex.matches(line)) -> {
                        headersFootersRemoved++
                    }
                    // Isolated numeric page number even mid-extraction from multi-column/page break
                    standaloneNumberRegex.matches(line) || pageLabelRegex.matches(line) -> {
                        pageNumbersRemoved++
                    }
                    else -> kept.add(line)
                }
            }
            TextCleaningUtils.normalizePlainText(kept.joinToString("\n"))
        }

        return CleanedDocumentPages(
            cleanedPages = cleanedPages,
            stats = CleanupStats(
                headersFootersRemoved = headersFootersRemoved,
                pageNumbersRemoved = pageNumbersRemoved,
                watermarksRemoved = watermarksRemoved
            )
        )
    }

    /**
     * Cleans EPUB / MOBI chapters by stripping repeating running headers/footers,
     * injected ebook watermarks, and standalone page number markers.
     */
    fun cleanChapters(chapters: List<ParsedChapter>): Pair<List<ParsedChapter>, CleanupStats> {
        if (chapters.isEmpty()) return emptyList<ParsedChapter>() to CleanupStats()

        val chapterLines = chapters.map { chapter ->
            chapter.content.lines().map { it.trim() }
        }

        // Cross-chapter repeating short-line frequency for ebook portal watermarks / running headers
        val lineFreq = mutableMapOf<String, Int>()
        val edgeFreq = mutableMapOf<String, Int>()
        for (lines in chapterLines) {
            val nonBlank = lines.filter { it.isNotEmpty() }
            if (nonBlank.isEmpty()) continue
            nonBlank.filter { it.length in 4..95 }
                .map { normalizeTemplate(it) }
                .distinct()
                .forEach { key -> lineFreq[key] = (lineFreq[key] ?: 0) + 1 }

            (nonBlank.take(2) + nonBlank.takeLast(2))
                .filter { isHeaderOrFooterCandidate(it) }
                .map { normalizeTemplate(it) }
                .distinct()
                .forEach { key -> edgeFreq[key] = (edgeFreq[key] ?: 0) + 1 }
        }

        val repeatThreshold = if (chapters.size >= 3) (chapters.size * 0.6).toInt().coerceAtLeast(3) else Int.MAX_VALUE
        val repeatingEdgeLines = edgeFreq.filterValues { it >= repeatThreshold }.keys
        // Only treat repeating body lines as watermarks if they look like short stamps (not prose sentences)
        val repeatingWatermarkLines = lineFreq
            .filterValues { it >= repeatThreshold }
            .keys
            .filter { key ->
                key.length <= 55 &&
                    !key.endsWith(".") &&
                    !key.endsWith("!") &&
                    !key.endsWith("?") &&
                    !key.endsWith("\"")
            }
            .toSet() - repeatingEdgeLines

        var headersFootersRemoved = 0
        var pageNumbersRemoved = 0
        var watermarksRemoved = 0

        val cleanedChapters = chapters.mapIndexedNotNull { chIdx, chapter ->
            val lines = chapterLines[chIdx]
            val nonBlankIndices = lines.indices.filter { lines[it].isNotEmpty() }
            val firstNonBlank = nonBlankIndices.firstOrNull() ?: 0
            val lastNonBlank = nonBlankIndices.lastOrNull() ?: 0

            val outLines = mutableListOf<String>()
            for ((idx, line) in lines.withIndex()) {
                if (line.isEmpty()) {
                    outLines.add("")
                    continue
                }
                val isEdge = idx <= firstNonBlank + 1 || idx >= lastNonBlank - 1
                val template = normalizeTemplate(line)
                when {
                    isKnownWatermarkLine(line) || template in repeatingWatermarkLines -> {
                        watermarksRemoved++
                    }
                    isStandalonePageNumber(line) -> {
                        pageNumbersRemoved++
                    }
                    isEdge && template in repeatingEdgeLines -> {
                        headersFootersRemoved++
                    }
                    else -> outLines.add(line)
                }
            }

            val cleanedText = TextCleaningUtils.normalizePlainText(outLines.joinToString("\n"))
            val wordCount = TextCleaningUtils.countWords(cleanedText)
            if (wordCount < 5) null else chapter.copy(content = cleanedText, wordCount = wordCount)
        }.mapIndexed { idx, ch -> ch.copy(index = idx) }

        return cleanedChapters to CleanupStats(
            headersFootersRemoved = headersFootersRemoved,
            pageNumbersRemoved = pageNumbersRemoved,
            watermarksRemoved = watermarksRemoved
        )
    }
}
