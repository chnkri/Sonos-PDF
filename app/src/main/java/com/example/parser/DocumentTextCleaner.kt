package com.example.parser

/**
 * Study-grade intelligent document cleaner that detects and strips:
 * - Running headers & footers (even when page numbers, dates, or chapter names vary)
 * - Standalone page numbers & roman numerals
 * - Embedded watermarks (diagonal, vertical stacked single-character runs, spaced letters,
 *   coaching/study portal stamps, download notices, URLs, emails, Telegram/WhatsApp tags,
 *   and inline watermarks injected directly inside prose sentences)
 * - Study-document clutter (TOC dot-leaders, ASCII borders/table rules, bare figure/table tags,
 *   inline numeric citations like [1, 2], DOI/ISBN metadata lines, and unpronounceable OCR junk).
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
        pattern = "^(?:page|pg\\.?|p\\.?|slide|sheet)\\s*\\d{1,5}(?:\\s*(?:of|/|-)\\s*\\d{1,5})?$",
        option = RegexOption.IGNORE_CASE
    )
    private val fractionPageRegex = Regex(
        pattern = "^\\d{1,5}\\s*/\\s*\\d{1,5}$"
    )
    private val romanNumeralRegex = Regex(
        pattern = "^[\\s\\-—–\\[\\](]*(?=[ivxlcdm]+$)m{0,3}(?:cm|cd|d?c{0,3})(?:xc|xl|l?x{0,3})(?:ix|iv|v?i{0,3})[\\s\\-—–\\[\\])]*$",
        option = RegexOption.IGNORE_CASE
    )

    private val trailingOrLeadingPageNumberRegex = Regex(
        pattern = "^(?:\\d{1,5}\\s{2,}.{2,75}|.{2,75}\\s{2,}\\d{1,5})$"
    )

    // Table of contents dot-leader lines: "2.3 Cellular Respiration ............ 45"
    private val tocDotLeaderRegex = Regex(
        pattern = "^.{2,90}(?:\\.{4,}|(?:\\.\\s){3,}|_{4,}|-{4,})\\s*\\d{1,5}\\s*$"
    )

    // Decorative separator lines / ASCII table borders
    private val dividerLineRegex = Regex(
        pattern = "^[\\s\\-–—_=*~•·|+\\\\/#<>\\[\\]()]{3,}$"
    )

    // Bare figure/table/diagram labels with no explanatory sentence
    private val bareFigureTableLabelRegex = Regex(
        pattern = "^(?:fig\\.?|figure|table|tbl\\.?|diagram|chart|exhibit|plate|box|scheme)\\s*[A-Za-z0-9.\\-–]{1,12}\\s*:?\\s*$",
        option = RegexOption.IGNORE_CASE
    )

    // Publication / bibliographic metadata lines
    private val academicMetadataLineRegex = Regex(
        pattern = "^\\s*(?:isbn|e-?isbn|issn|e-?issn|p-?issn|doi|pmid|arxiv|lccn|cataloging-in-publication)\\s*[:\\-#]?\\s*[\\w./\\-()\\s]{4,}$",
        option = RegexOption.IGNORE_CASE
    )

    // Coaching / study institute phone & helpline footers
    private val contactFooterLineRegex = Regex(
        pattern = "^\\s*(?:(?:mob|mobile|ph|phone|tel|call|helpline|whatsapp|toll\\s*free|contact|office|head\\s*office|branch|website|web|email|e-mail)\\s*[:\\-]?\\s*).{4,120}$",
        option = RegexOption.IGNORE_CASE
    )

    private val standaloneEmailLineRegex = Regex(
        pattern = "^\\s*[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\s*$"
    )

    private val watermarkPatterns = listOf(
        // Ebook, study-notes, and PDF sharing portals
        Regex(
            "\\b(?:oceanofpdf|pdfdrive|z-?lib(?:rary)?|libgen|epubbooks|free-?ebooks\\.net|manybooks|gutenberg\\.org|archive\\.org|" +
                "studocu|coursehero|scribd|academia\\.edu|researchgate|chegg|brainly|bartleby|numerade|slideshare|docplayer|" +
                "kupdf|dokumen\\.pub|pdfcoffee|vdoc\\.pub|epdf\\.pub|issuu|calameo|stuvia|docsity|" +
                "physicswallah|pw\\.live|allen\\.ac\\.in|aakash\\.ac\\.in|byjus|unacademy|vedantu|toppr|visionias|drishtiias|vajiram|nextias|forumias|insightsonindia|" +
                "camscanner|adobe\\s+scan|tapscanner|clearscanner|microsoft\\s+lens|office\\s+lens)\\b",
            RegexOption.IGNORE_CASE
        ),
        // Telegram / WhatsApp / social channel promos stamped on study notes
        Regex(
            "(?:\\bt\\.me/[A-Za-z0-9_]+|\\btelegram\\b.{0,40}(?:@|channel|join|t\\.me)|\\bjoin\\s+(?:our|us\\s+on)\\s+(?:telegram|whatsapp|channel|group)\\b|" +
                "\\bfollow\\s+us\\s+on\\b|\\bsubscribe\\s+to\\s+our\\b|\\bdownload\\s+(?:our|the)\\s+app\\b)",
            RegexOption.IGNORE_CASE
        ),
        // Classic watermark / copyright / distribution stamps
        Regex(
            "^\\s*(?:confidential|draft|draft\\s+copy|do\\s+not\\s+distribute|do\\s+not\\s+copy|internal\\s+use\\s+only|" +
                "for\\s+(?:review|personal|educational|private|internal|study|non-?commercial)\\s+use\\s+only|" +
                "sample\\s+copy|preview\\s+only|evaluation\\s+copy|uncorrected\\s+proof|advance\\s+reading\\s+copy|" +
                "watermark|not\\s+for\\s+(?:resale|sale|distribution|commercial\\s+use)|property\\s+of\\b|" +
                "all\\s+rights\\s+reserved).*$",
            RegexOption.IGNORE_CASE
        ),
        // Download / scan / license stamps
        Regex(
            "^\\s*(?:downloaded\\s+(?:from|by)|shared\\s+(?:via|by|on)|distributed\\s+by|uploaded\\s+by|" +
                "licensed\\s+to|authorized\\s+licensed\\s+use|prepared\\s+exclusively\\s+for|purchased\\s+by|" +
                "courtesy\\s+of|digitized\\s+by\\s+google|generated\\s+by|created\\s+with\\s+calibre|" +
                "scanned\\s+(?:with|by)|exported\\s+(?:from|with)|this\\s+document\\s+is\\s+available\\s+free\\s+of\\s+charge|" +
                "lOMoARcPSD).*$",
            RegexOption.IGNORE_CASE
        ),
        // Academic publisher running watermark stamps
        Regex(
            "^\\s*(?:©\\s*\\d{4}|springer|elsevier|sciencedirect|wiley|ieee\\s+xplore|jstor|taylor\\s*&\\s*francis|" +
                "sage\\s+publications|oxford\\s+university\\s+press|cambridge\\s+university\\s+press|pearson\\s+education|mcgraw-?hill|cengage)\\b.{0,110}$",
            RegexOption.IGNORE_CASE
        ),
        // Standalone URLs
        Regex("^\\s*(?:https?://\\S+|www\\.[a-z0-9.-]+\\.[a-z]{2,}\\S*)\\s*$", RegexOption.IGNORE_CASE),
        // Spaced-out watermarks like "C O N F I D E N T I A L", "D R A F T", "S t u d o c u"
        Regex("^\\s*(?:[A-Za-z]\\s+){4,}[A-Za-z]\\s*$")
    )

    // Inline watermark fragments that get injected into the middle of real study sentences
    private val inlineWatermarkPatterns = listOf(
        Regex("\\b(?:Downloaded|Shared|Uploaded)\\s+(?:by|from|via)\\s+[^.\\n]{3,90}?(?:\\([^)]{3,60}\\)|\\b(?:studocu|coursehero|scribd|oceanofpdf|pdfdrive|telegram|archive\\.org)\\S*)", RegexOption.IGNORE_CASE),
        Regex("\\bScanned\\s+(?:with|by)\\s+(?:CamScanner|Adobe\\s+Scan|TapScanner|ClearScanner|Microsoft\\s+Lens|Office\\s+Lens)\\b", RegexOption.IGNORE_CASE),
        Regex("\\blOMoARcPSD\\|[\\w-]+\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(?:https?://\\S+|www\\.[a-z0-9.-]+\\.[a-z]{2,}\\S*|t\\.me/[A-Za-z0-9_]+)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\b"),
        Regex("\\b(?:studocu|coursehero|scribd|oceanofpdf|pdfdrive|dokumen\\.pub|pdfcoffee|camscanner)(?:\\.[a-z]{2,})?\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(?:Telegram|Join\\s+Telegram)\\s*[:\\-]?\\s*@[A-Za-z0-9_]{3,}", RegexOption.IGNORE_CASE),
        Regex("\\bdoi\\s*:\\s*10\\.\\d{4,9}/\\S+", RegexOption.IGNORE_CASE)
    )

    // Inline academic citation brackets: [1], [12, 14], [2-5], [3, 4, 7–9]
    private val inlineCitationBracketRegex = Regex("\\s*\\[\\s*\\d{1,3}(?:\\s*[,\\-–—]\\s*\\d{1,3})*\\s*\\]")

    // Inline figure/table parentheticals when bare: "(Fig. 3.2)" or "(see Table 1.4)"
    private val inlineBareFigureRefRegex = Regex(
        "\\s*\\((?:see\\s+|cf\\.?\\s+)?(?:figs?\\.?|figures?|tables?|tbl\\.?|eqs?\\.?|equations?)\\s*[A-Za-z0-9.\\-–, ]{1,16}\\)",
        RegexOption.IGNORE_CASE
    )

    private val templateDateRegex = Regex("\\b\\d{1,4}[/-]\\d{1,2}[/-]\\d{1,4}\\b")
    private val templateEmailRegex = Regex("[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}")
    private val templateUrlRegex = Regex("(?:https?://\\S+|www\\.\\S+|t\\.me/\\S+)")
    private val templateDigitsRegex = Regex("\\d+")
    private val multiSpaceRegex = Regex("\\s+")

    private fun normalizeTemplate(line: String): String {
        return line.trim()
            .lowercase()
            .let { templateUrlRegex.replace(it, "<url>") }
            .let { templateEmailRegex.replace(it, "<email>") }
            .let { templateDateRegex.replace(it, "<date>") }
            .let { templateDigitsRegex.replace(it, "#") }
            .let { multiSpaceRegex.replace(it, " ") }
    }

    /**
     * Running headers/footers are short metadata lines (book/chapter title, copyright, page label),
     * not full narrative sentences ending with terminal punctuation.
     */
    private fun isHeaderOrFooterCandidate(line: String): Boolean {
        val trimmed = line.trim()
        if (trimmed.length !in 2..95) return false
        val endsLikeProseSentence = (trimmed.endsWith(".") || trimmed.endsWith("!") || trimmed.endsWith("?")) &&
            trimmed.length > 38 &&
            !trimmed.contains("copyright", ignoreCase = true) &&
            !trimmed.contains("all rights reserved", ignoreCase = true) &&
            !trimmed.contains("downloaded", ignoreCase = true) &&
            !trimmed.contains("licensed", ignoreCase = true)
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
        if (trimmed.isEmpty() || trimmed.length > 180) return false
        if (standaloneEmailLineRegex.matches(trimmed)) return true
        if (contactFooterLineRegex.matches(trimmed)) return true
        if (academicMetadataLineRegex.matches(trimmed)) return true
        return watermarkPatterns.any { it.containsMatchIn(trimmed) }
    }

    fun isStudyClutterLine(line: String): Boolean {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return false
        if (dividerLineRegex.matches(trimmed)) return true
        if (tocDotLeaderRegex.matches(trimmed)) return true
        if (bareFigureTableLabelRegex.matches(trimmed)) return true
        // Strip unpronounceable OCR / table / box-drawing symbol junk lines (4+ chars with <=1 letter)
        if (trimmed.length >= 4) {
            val letterCount = trimmed.count { it.isLetter() }
            val nonSpaceCount = trimmed.count { !it.isWhitespace() }
            if (nonSpaceCount >= 4 && letterCount <= 1 && !trimmed.any { it.isDigit() }) {
                return true
            }
            if (nonSpaceCount >= 8 && letterCount.toFloat() / nonSpaceCount.toFloat() < 0.20f) {
                return true
            }
        }
        return false
    }

    /**
     * Removes vertical stacked single-character watermark runs extracted from PDFs
     * (e.g., "D\nR\nA\nF\nT" or "S\nT\nU\nD\nO\nC\nU").
     */
    private fun stripVerticalSingleCharRuns(lines: List<String>): Pair<List<String>, Int> {
        if (lines.size < 4) return lines to 0
        val out = ArrayList<String>(lines.size)
        var removedRuns = 0
        var i = 0
        while (i < lines.size) {
            if (isSingleWatermarkCharLine(lines[i])) {
                var j = i
                while (j < lines.size && isSingleWatermarkCharLine(lines[j])) {
                    j++
                }
                val runLen = j - i
                if (runLen >= 4) {
                    removedRuns++
                } else {
                    for (k in i until j) out.add(lines[k])
                }
                i = j
            } else {
                out.add(lines[i])
                i++
            }
        }
        return out to removedRuns
    }

    private fun isSingleWatermarkCharLine(line: String): Boolean {
        val t = line.trim()
        return t.length == 1 && (t[0].isLetter() || t[0] in "@©®™•|/-")
    }

    /**
     * Strips inline embedded watermarks, URLs, emails, and academic citation brackets
     * inside a surviving prose line while keeping the educational content intact.
     */
    fun cleanInlineStudyNoise(
        line: String,
        repeatingWatermarks: Set<String> = emptySet()
    ): Pair<String, Int> {
        var result = line
        var inlineWatermarksRemoved = 0

        for (pattern in inlineWatermarkPatterns) {
            if (pattern.containsMatchIn(result)) {
                result = pattern.replace(result, " ")
                inlineWatermarksRemoved++
            }
        }

        // Remove repeating raw watermark phrases if embedded inside a body line
        if (repeatingWatermarks.isNotEmpty() && result.length > 20) {
            for (wm in repeatingWatermarks) {
                if (wm.length >= 6 && result.contains(wm, ignoreCase = true)) {
                    result = result.replace(wm, " ", ignoreCase = true)
                    inlineWatermarksRemoved++
                }
            }
        }

        // Smooth out academic study citations and bare figure references for natural audiobook narration
        result = inlineCitationBracketRegex.replace(result, "")
        result = inlineBareFigureRefRegex.replace(result, "")
        result = multiSpaceRegex.replace(result, " ")
            .replace(Regex("\\s+([,.;:!?])"), "$1")
            .trim()

        return result to inlineWatermarksRemoved
    }

    /**
     * Cleans a multi-page PDF document using cross-page frequency analysis, stacked-character
     * watermark detection, inline watermark stripping, and study-clutter filtering.
     */
    fun cleanPdfPages(
        rawPages: List<String>,
        rotatedWatermarksSkipped: Int = 0
    ): CleanedDocumentPages {
        if (rawPages.isEmpty()) {
            return CleanedDocumentPages(emptyList(), CleanupStats(watermarksRemoved = rotatedWatermarksSkipped))
        }

        var verticalWatermarksRemoved = 0
        val pageLinesList = rawPages.map { page ->
            val rawLines = page.replace("\r\n", "\n")
                .replace("\r", "\n")
                .lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            val (collapsed, removedRuns) = stripVerticalSingleCharRuns(rawLines)
            verticalWatermarksRemoved += removedRuns
            collapsed
        }

        val nonEmptyPageCount = pageLinesList.count { it.isNotEmpty() }.coerceAtLeast(1)

        // 1. Frequency count for top-3 (header candidates), bottom-3 (footer candidates), and body stamps
        val topFreq = mutableMapOf<String, Int>()
        val bottomFreq = mutableMapOf<String, Int>()
        val bodyLineFreq = mutableMapOf<String, Int>()
        val rawLineByTemplate = mutableMapOf<String, String>()

        for (lines in pageLinesList) {
            if (lines.isEmpty()) continue
            val topCandidates = lines.take(3).filter { isHeaderOrFooterCandidate(it) }.map { normalizeTemplate(it) }.distinct()
            val bottomCandidates = lines.takeLast(3).filter { isHeaderOrFooterCandidate(it) }.map { normalizeTemplate(it) }.distinct()
            topCandidates.forEach { topFreq[it] = (topFreq[it] ?: 0) + 1 }
            bottomCandidates.forEach { bottomFreq[it] = (bottomFreq[it] ?: 0) + 1 }

            // Track short non-prose lines repeating across many pages anywhere (repeating watermarks)
            lines.filter { isHeaderOrFooterCandidate(it) && it.length in 4..85 }
                .distinctBy { normalizeTemplate(it) }
                .forEach { rawLine ->
                    val key = normalizeTemplate(rawLine)
                    bodyLineFreq[key] = (bodyLineFreq[key] ?: 0) + 1
                    if (!rawLineByTemplate.containsKey(key)) {
                        rawLineByTemplate[key] = rawLine
                    }
                }
        }

        val headerThreshold = if (nonEmptyPageCount <= 3) 2 else (nonEmptyPageCount * 0.25).toInt().coerceAtLeast(2)
        val watermarkThreshold = when {
            nonEmptyPageCount <= 4 -> 3
            nonEmptyPageCount <= 12 -> (nonEmptyPageCount * 0.30).toInt().coerceAtLeast(3)
            else -> (nonEmptyPageCount * 0.22).toInt().coerceAtLeast(3)
        }

        val detectedHeaders = topFreq.filterValues { it >= headerThreshold }.keys
        val detectedFooters = bottomFreq.filterValues { it >= headerThreshold }.keys
        val detectedRepeatingWatermarks = bodyLineFreq
            .filterValues { it >= watermarkThreshold }
            .keys
            .filterNot { it in detectedHeaders || it in detectedFooters }
            .toSet()

        // Raw phrases for repeating watermarks (used to also strip them when embedded inline on other pages)
        val repeatingRawWatermarkPhrases = detectedRepeatingWatermarks
            .mapNotNull { rawLineByTemplate[it]?.trim() }
            .filter { it.length in 6..60 && !it.endsWith(".") && it.any { ch -> ch.isLetter() } }
            .toSet()

        var headersFootersRemoved = 0
        var pageNumbersRemoved = 0
        var watermarksRemoved = rotatedWatermarksSkipped + verticalWatermarksRemoved

        val cleanedPages = pageLinesList.map { lines ->
            val kept = mutableListOf<String>()
            val lastIdx = lines.lastIndex

            for ((index, line) in lines.withIndex()) {
                val isTopZone = index <= 2
                val isBottomZone = index >= lastIdx - 2
                val template = normalizeTemplate(line)

                when {
                    // Explicit watermark line (if inline watermark inside real study prose, strip only the watermark!)
                    isKnownWatermarkLine(line) -> {
                        val (stripped, inlineHits) = cleanInlineStudyNoise(line, repeatingRawWatermarkPhrases)
                        if (inlineHits > 0 &&
                            TextCleaningUtils.countWords(stripped) >= 4 &&
                            !isKnownWatermarkLine(stripped) &&
                            !isStudyClutterLine(stripped)
                        ) {
                            watermarksRemoved += inlineHits
                            kept.add(stripped)
                        } else {
                            watermarksRemoved++
                        }
                    }
                    // Repeating body watermark across pages
                    template in detectedRepeatingWatermarks -> {
                        watermarksRemoved++
                    }
                    // Standalone page numbers in header/footer zones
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
                    // Isolated numeric page number mid-page (multi-column / page break)
                    standaloneNumberRegex.matches(line) || pageLabelRegex.matches(line) -> {
                        pageNumbersRemoved++
                    }
                    // Study document clutter (TOC dot-leaders, ASCII dividers, bare figure labels, OCR symbol noise)
                    isStudyClutterLine(line) -> {
                        headersFootersRemoved++
                    }
                    else -> {
                        val (cleanedLine, inlineRemoved) = cleanInlineStudyNoise(line, repeatingRawWatermarkPhrases)
                        watermarksRemoved += inlineRemoved
                        if (cleanedLine.isNotBlank() &&
                            !isStandalonePageNumber(cleanedLine) &&
                            !isKnownWatermarkLine(cleanedLine) &&
                            !isStudyClutterLine(cleanedLine)
                        ) {
                            kept.add(cleanedLine)
                        }
                    }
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
     * injected ebook/study watermarks, inline watermarks, and standalone page number markers.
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

            (nonBlank.take(3) + nonBlank.takeLast(3))
                .filter { isHeaderOrFooterCandidate(it) }
                .map { normalizeTemplate(it) }
                .distinct()
                .forEach { key -> edgeFreq[key] = (edgeFreq[key] ?: 0) + 1 }
        }

        val repeatThreshold = if (chapters.size >= 3) (chapters.size * 0.55).toInt().coerceAtLeast(3) else Int.MAX_VALUE
        val repeatingEdgeLines = edgeFreq.filterValues { it >= repeatThreshold }.keys
        // Only treat repeating body lines as watermarks if they look like short stamps (not prose sentences)
        val repeatingWatermarkLines = lineFreq
            .filterValues { it >= repeatThreshold }
            .keys
            .filter { key ->
                key.length <= 60 &&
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
                val isEdge = idx <= firstNonBlank + 2 || idx >= lastNonBlank - 2
                val template = normalizeTemplate(line)
                when {
                    template in repeatingWatermarkLines -> {
                        watermarksRemoved++
                    }
                    isStandalonePageNumber(line) -> {
                        pageNumbersRemoved++
                    }
                    isEdge && template in repeatingEdgeLines -> {
                        headersFootersRemoved++
                    }
                    isStudyClutterLine(line) -> {
                        headersFootersRemoved++
                    }
                    isKnownWatermarkLine(line) -> {
                        val (stripped, inlineHits) = cleanInlineStudyNoise(line)
                        if (inlineHits > 0 &&
                            TextCleaningUtils.countWords(stripped) >= 4 &&
                            !isKnownWatermarkLine(stripped) &&
                            !isStudyClutterLine(stripped)
                        ) {
                            watermarksRemoved += inlineHits
                            outLines.add(stripped)
                        } else {
                            watermarksRemoved++
                        }
                    }
                    else -> {
                        val (cleanedLine, inlineRemoved) = cleanInlineStudyNoise(line)
                        watermarksRemoved += inlineRemoved
                        if (cleanedLine.isNotBlank()) {
                            outLines.add(cleanedLine)
                        }
                    }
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
