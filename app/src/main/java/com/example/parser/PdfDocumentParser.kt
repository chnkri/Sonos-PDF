package com.example.parser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.atan2

/**
 * Custom PDFTextStripper that automatically skips rotated/diagonal watermark text
 * (such as diagonal "DRAFT", "CONFIDENTIAL", or website stamps overlaid across pages).
 */
private class SmartPdfTextStripper : PDFTextStripper() {
    var skippedRotatedGlyphRuns: Int = 0
        private set

    private var lastSkippedPage = -1

    override fun processTextPosition(text: TextPosition) {
        val matrix = text.textMatrix
        if (matrix != null) {
            val angleDeg = Math.toDegrees(atan2(matrix.shearY.toDouble(), matrix.scaleX.toDouble()))
            val normalizedAngle = abs(angleDeg % 180.0)
            // Normal horizontal text is ~0°/180°; landscape pages can be ~90°.
            // Diagonal watermarks sit in 12°..78° or 102°..168°.
            val isRotatedWatermark = (normalizedAngle in 12.0..78.0) || (normalizedAngle in 102.0..168.0)
            if (isRotatedWatermark) {
                if (currentPageNo != lastSkippedPage) {
                    skippedRotatedGlyphRuns++
                    lastSkippedPage = currentPageNo
                }
                return
            }
        }
        super.processTextPosition(text)
    }
}

class PdfDocumentParser(private val context: Context) {

    @Volatile
    private var initialized = false

    private fun ensureInitialized() {
        if (!initialized) {
            synchronized(this) {
                if (!initialized) {
                    PDFBoxResourceLoader.init(context.applicationContext)
                    initialized = true
                }
            }
        }
    }

    fun parse(file: File, displayName: String, coverOutputFile: File, smartClean: Boolean = true): ParsedBook {
        ensureInitialized()
        val coverPath = renderCoverPage(file, coverOutputFile)

        PDDocument.load(file).use { document ->
            if (document.isEncrypted) {
                throw IllegalArgumentException(
                    "This PDF is password-protected or encrypted and cannot be converted."
                )
            }

            val totalPages = document.numberOfPages
            if (totalPages == 0) {
                throw IllegalArgumentException("This PDF contains no pages.")
            }

            val info = document.documentInformation
            val rawTitle = info?.title?.trim().orEmpty()
            val title = if (rawTitle.length >= 2 && !rawTitle.equals("untitled", ignoreCase = true)) {
                rawTitle
            } else {
                TextCleaningUtils.cleanFileTitle(displayName)
            }
            val author = info?.author?.trim().orEmpty().ifBlank { "Unknown Author" }

            // Extract every page individually so we can run intelligent cross-page header/footer/watermark detection
            val stripper = if (smartClean) SmartPdfTextStripper() else PDFTextStripper()
            stripper.sortByPosition = true
            stripper.paragraphEnd = "\n\n"

            val rawPages = ArrayList<String>(totalPages)
            for (pageNum in 1..totalPages) {
                stripper.startPage = pageNum
                stripper.endPage = pageNum
                rawPages.add(stripper.getText(document))
            }

            val rotatedSkipped = (stripper as? SmartPdfTextStripper)?.skippedRotatedGlyphRuns ?: 0
            val cleanedResult = if (smartClean) {
                DocumentTextCleaner.cleanPdfPages(rawPages, rotatedWatermarksSkipped = rotatedSkipped)
            } else {
                CleanedDocumentPages(
                    cleanedPages = rawPages.map { TextCleaningUtils.normalizePlainText(it) },
                    stats = CleanupStats()
                )
            }
            val pages = cleanedResult.cleanedPages

            val outlineSections = extractOutlinePageRanges(document, totalPages)
            val chapters = mutableListOf<ParsedChapter>()

            if (outlineSections.isNotEmpty()) {
                for ((idx, section) in outlineSections.withIndex()) {
                    val startIdx = (section.startPage - 1).coerceIn(0, pages.lastIndex)
                    val endIdx = (section.endPage - 1).coerceIn(startIdx, pages.lastIndex)
                    val combinedText = pages.subList(startIdx, endIdx + 1)
                        .filter { it.isNotBlank() }
                        .joinToString("\n\n")
                    val words = TextCleaningUtils.countWords(combinedText)
                    if (words > 0) {
                        chapters.add(
                            ParsedChapter(
                                index = chapters.size,
                                title = section.title.ifBlank { "Section ${idx + 1}" },
                                content = combinedText,
                                wordCount = words
                            )
                        )
                    }
                }
            }

            // Fallback: group cleaned pages into balanced chapters
            if (chapters.isEmpty()) {
                val pagesPerChapter = when {
                    totalPages <= 5 -> 1
                    totalPages <= 30 -> 3
                    totalPages <= 120 -> 6
                    else -> 10
                }
                var startPage = 1
                var chapterNum = 1
                while (startPage <= totalPages) {
                    val endPage = (startPage + pagesPerChapter - 1).coerceAtMost(totalPages)
                    val combinedText = pages.subList(startPage - 1, endPage)
                        .filter { it.isNotBlank() }
                        .joinToString("\n\n")
                    val words = TextCleaningUtils.countWords(combinedText)
                    if (words > 0) {
                        val chapterTitle = detectHeadingOrFallback(
                            text = combinedText,
                            chapterNum = chapterNum,
                            startPage = startPage,
                            endPage = endPage
                        )
                        chapters.add(
                            ParsedChapter(
                                index = chapters.size,
                                title = chapterTitle,
                                content = combinedText,
                                wordCount = words
                            )
                        )
                        chapterNum++
                    }
                    startPage = endPage + 1
                }
            }

            if (chapters.isEmpty()) {
                throw IllegalArgumentException(
                    "No selectable text was found in this PDF. Scanned image-only PDFs are not supported yet."
                )
            }

            val totalWords = chapters.sumOf { it.wordCount }
            return ParsedBook(
                title = title,
                author = author,
                format = BookFormat.PDF,
                coverImagePath = coverPath,
                chapters = chapters,
                totalWords = totalWords,
                estimatedDurationSec = TextCleaningUtils.estimateDurationSeconds(totalWords),
                fileSizeBytes = file.length(),
                cleanupStats = cleanedResult.stats
            )
        }
    }

    private data class OutlineSection(val title: String, val startPage: Int, val endPage: Int)

    private fun extractOutlinePageRanges(document: PDDocument, totalPages: Int): List<OutlineSection> {
        val outline = document.documentCatalog?.documentOutline ?: return emptyList()
        val entries = mutableListOf<Pair<String, Int>>()
        var current: PDOutlineItem? = outline.firstChild
        while (current != null && entries.size < 120) {
            try {
                val destPage = current.findDestinationPage(document)
                if (destPage != null) {
                    val pageNum = document.pages.indexOf(destPage) + 1
                    if (pageNum in 1..totalPages) {
                        entries.add((current.title?.trim().orEmpty()) to pageNum)
                    }
                }
            } catch (_: Exception) {
                // Ignore malformed bookmark entries
            }
            current = current.nextSibling
        }

        val sorted = entries.distinctBy { it.second }.sortedBy { it.second }
        if (sorted.size < 2) return emptyList()

        val sections = mutableListOf<OutlineSection>()
        if (sorted.first().second > 1) {
            sections.add(OutlineSection("Front Matter", 1, sorted.first().second - 1))
        }
        for (i in sorted.indices) {
            val start = sorted[i].second
            val end = if (i + 1 < sorted.size) {
                (sorted[i + 1].second - 1).coerceAtLeast(start)
            } else {
                totalPages
            }
            sections.add(OutlineSection(sorted[i].first, start, end))
        }
        return sections
    }

    private fun detectHeadingOrFallback(
        text: String,
        chapterNum: Int,
        startPage: Int,
        endPage: Int
    ): String {
        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        if (firstLine.length in 3..64 && !firstLine.endsWith(".") && !firstLine.endsWith(",")) {
            return firstLine
        }
        return if (startPage == endPage) {
            "Page $startPage"
        } else {
            "Part $chapterNum (Pages $startPage–$endPage)"
        }
    }

    private fun renderCoverPage(file: File, outputFile: File): String? {
        return try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) return null
                    renderer.openPage(0).use { page ->
                        val targetWidth = 480
                        val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                        val targetHeight = (page.height * scale).toInt().coerceIn(320, 820)
                        val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(bitmap)
                        canvas.drawColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        outputFile.parentFile?.mkdirs()
                        FileOutputStream(outputFile).use { fos ->
                            bitmap.compress(Bitmap.CompressFormat.JPEG, 88, fos)
                        }
                        bitmap.recycle()
                        outputFile.absolutePath
                    }
                }
            }
        } catch (_: Exception) {
            null
        }
    }
}
