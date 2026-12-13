package com.example.parser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max

/**
 * Study-grade PDFTextStripper that filters embedded PDF watermarks at the glyph/graphics-state
 * level before text assembly:
 *  - Diagonal rotated watermarks (12°..78° / 102°..168°)
 *  - Vertical side-margin edge stamps (~90° placed inside outer 7% left/right margins)
 *  - Low-opacity / translucent watermarks (alpha < 0.55 on visible text)
 *  - Faint light-gray background watermark stamps (luminance > 0.72 with larger font or translucent alpha)
 *  - Giant background stamp text (>= 42pt stamped across body pages 2..N)
 * Preserves invisible OCR text layers (RenderingMode.NEITHER) so searchable scanned study PDFs work properly.
 */
private class SmartPdfTextStripper : PDFTextStripper() {
    var skippedWatermarkPages: Int = 0
        private set

    private var lastSkippedPage = -1

    private fun markPageWatermarkSkipped() {
        if (currentPageNo != lastSkippedPage) {
            skippedWatermarkPages++
            lastSkippedPage = currentPageNo
        }
    }

    override fun processTextPosition(text: TextPosition) {
        val matrix = text.textMatrix
        val pageWidth = text.pageWidth
        var effectiveFontPt = text.fontSizeInPt

        if (matrix != null) {
            val scaleMag = hypot(matrix.scaleX.toDouble(), matrix.shearY.toDouble()).toFloat()
            effectiveFontPt = max(effectiveFontPt, scaleMag)

            val angleDeg = Math.toDegrees(atan2(matrix.shearY.toDouble(), matrix.scaleX.toDouble()))
            val normalizedAngle = abs(angleDeg % 180.0)

            // 1. Diagonal watermarks (e.g. 30°–60° "CONFIDENTIAL", "STUDOCU", coaching institute names)
            val isDiagonalWatermark = (normalizedAngle in 12.0..78.0) || (normalizedAngle in 102.0..168.0)
            if (isDiagonalWatermark) {
                markPageWatermarkSkipped()
                return
            }

            // 2. Vertical edge/margin watermark printed along far-left or far-right page border
            val isVertical = normalizedAngle in 78.0..102.0
            if (isVertical && pageWidth > 0f) {
                val xRatio = text.xDirAdj / pageWidth
                if (xRatio < 0.075f || xRatio > 0.925f) {
                    markPageWatermarkSkipped()
                    return
                }
            }
        }

        // 3. Graphics-state watermark inspection (transparency & faint gray background stamps)
        val gs = runCatching { graphicsState }.getOrNull()
        if (gs != null) {
            val renderMode = runCatching { gs.textState?.renderingMode }.getOrNull()
            val isInvisibleOcrLayer = renderMode == RenderingMode.NEITHER
            if (!isInvisibleOcrLayer) {
                val alpha = runCatching { gs.alphaConstant }.getOrDefault(1.0)
                if (alpha < 0.55) {
                    markPageWatermarkSkipped()
                    return
                }

                val luminance = computeColorLuminance(gs.nonStrokingColor?.components)
                // Very light gray/pastel text used as background watermark (e.g. faint coaching logo or URL)
                if (luminance != null && luminance > 0.72 && (effectiveFontPt >= 16f || alpha < 0.78)) {
                    markPageWatermarkSkipped()
                    return
                }
            }
        }

        // 4. Oversized background stamp text on body pages (keep page 1 for book cover title)
        if (currentPageNo > 1 && effectiveFontPt >= 42f) {
            markPageWatermarkSkipped()
            return
        }

        super.processTextPosition(text)
    }

    /**
     * Estimates perceived luminance [0.0 = black .. 1.0 = white] for DeviceGray (1),
     * DeviceRGB (3), or DeviceCMYK (4) PDF color components.
     */
    private fun computeColorLuminance(components: FloatArray?): Double? {
        if (components == null || components.isEmpty()) return null
        return when (components.size) {
            1 -> components[0].toDouble().coerceIn(0.0, 1.0)
            3 -> {
                val r = components[0].toDouble().coerceIn(0.0, 1.0)
                val g = components[1].toDouble().coerceIn(0.0, 1.0)
                val b = components[2].toDouble().coerceIn(0.0, 1.0)
                0.299 * r + 0.587 * g + 0.114 * b
            }
            4 -> {
                val c = components[0].toDouble().coerceIn(0.0, 1.0)
                val m = components[1].toDouble().coerceIn(0.0, 1.0)
                val y = components[2].toDouble().coerceIn(0.0, 1.0)
                val k = components[3].toDouble().coerceIn(0.0, 1.0)
                val r = (1.0 - c) * (1.0 - k)
                val g = (1.0 - m) * (1.0 - k)
                val b = (1.0 - y) * (1.0 - k)
                0.299 * r + 0.587 * g + 0.114 * b
            }
            else -> null
        }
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

    fun parse(
        file: File,
        displayName: String,
        coverOutputFile: File,
        smartClean: Boolean = true,
        onProgress: ((String) -> Unit)? = null
    ): ParsedBook {
        ensureInitialized()
        onProgress?.invoke("Preparing PDF cover & disk-backed reader...")
        val coverPath = renderCoverPage(file, coverOutputFile)

        // Use disk-backed mixed scratch memory (16 MB RAM cap + cacheDir temp files) so 50–300 MB
        // study textbooks never exhaust JVM heap and crash the app.
        val scratchDir = File(context.cacheDir, "pdfbox_scratch_${UUID.randomUUID()}").apply { mkdirs() }
        val memUsage = MemoryUsageSetting.setupMixed(16L * 1024L * 1024L).setTempDir(scratchDir)

        try {
            PDDocument.load(file, memUsage).use { document ->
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

                // Extract every page individually so we can run intelligent cross-page watermark/header/footer cleaning
                val stripper = if (smartClean) SmartPdfTextStripper() else PDFTextStripper()
                stripper.sortByPosition = true
                stripper.paragraphEnd = "\n\n"

                val rawPages = ArrayList<String>(totalPages)
                val progressStep = when {
                    totalPages <= 30 -> 5
                    totalPages <= 150 -> 15
                    else -> 25
                }

                for (pageNum in 1..totalPages) {
                    if (pageNum == 1 || pageNum == totalPages || pageNum % progressStep == 0) {
                        onProgress?.invoke("Extracting page $pageNum of $totalPages...")
                    }
                    stripper.startPage = pageNum
                    stripper.endPage = pageNum
                    val pageText = try {
                        stripper.getText(document)
                    } catch (_: OutOfMemoryError) {
                        System.gc()
                        ""
                    } catch (_: Exception) {
                        ""
                    }
                    rawPages.add(pageText)
                }

                onProgress?.invoke("Cleaning watermarks, headers, footers & page numbers...")
                val watermarkPagesSkipped = (stripper as? SmartPdfTextStripper)?.skippedWatermarkPages ?: 0
                val cleanedResult = if (smartClean) {
                    DocumentTextCleaner.cleanPdfPages(rawPages, rotatedWatermarksSkipped = watermarkPagesSkipped)
                } else {
                    CleanedDocumentPages(
                        cleanedPages = rawPages.map { TextCleaningUtils.normalizePlainText(it) },
                        stats = CleanupStats()
                    )
                }
                // Immediately release raw page strings to free heap before assembling chapters
                rawPages.clear()

                val pages = cleanedResult.cleanedPages
                onProgress?.invoke("Organizing study chapters...")

                val outlineSections = extractOutlinePageRanges(document, totalPages)
                val chapters = mutableListOf<ParsedChapter>()

                if (outlineSections.isNotEmpty()) {
                    for ((idx, section) in outlineSections.withIndex()) {
                        val startIdx = (section.startPage - 1).coerceIn(0, pages.lastIndex)
                        val endIdx = (section.endPage - 1).coerceIn(startIdx, pages.lastIndex)
                        val combinedText = pages.subList(startIdx, endIdx + 1)
                            .filter { it.isNotBlank() }
                            .joinToString("\n\n")
                        if (combinedText.isNotBlank()) {
                            val sectionTitle = section.title.ifBlank { "Section ${idx + 1}" }
                            chapters.addAll(
                                TextCleaningUtils.splitOversizedChapter(
                                    title = sectionTitle,
                                    content = combinedText,
                                    startIndex = chapters.size
                                )
                            )
                        }
                    }
                }

                // Fallback: group cleaned pages into balanced, bounded study chapters
                if (chapters.isEmpty()) {
                    val pagesPerChapter = when {
                        totalPages <= 5 -> 1
                        totalPages <= 30 -> 3
                        totalPages <= 120 -> 5
                        else -> 8
                    }
                    var startPage = 1
                    var partNum = 1
                    while (startPage <= totalPages) {
                        val endPage = (startPage + pagesPerChapter - 1).coerceAtMost(totalPages)
                        val combinedText = pages.subList(startPage - 1, endPage)
                            .filter { it.isNotBlank() }
                            .joinToString("\n\n")
                        if (combinedText.isNotBlank()) {
                            val chapterTitle = detectHeadingOrFallback(
                                text = combinedText,
                                chapterNum = partNum,
                                startPage = startPage,
                                endPage = endPage
                            )
                            chapters.addAll(
                                TextCleaningUtils.splitOversizedChapter(
                                    title = chapterTitle,
                                    content = combinedText,
                                    startIndex = chapters.size
                                )
                            )
                            partNum++
                        }
                        startPage = endPage + 1
                    }
                }

                if (chapters.isEmpty()) {
                    throw IllegalArgumentException(
                        "No selectable text was found in this PDF. Scanned image-only PDFs without an OCR text layer cannot be converted yet."
                    )
                }

                val indexedChapters = chapters.mapIndexed { idx, ch -> ch.copy(index = idx) }
                val totalWords = indexedChapters.sumOf { it.wordCount }
                return ParsedBook(
                    title = title,
                    author = author,
                    format = BookFormat.PDF,
                    coverImagePath = coverPath,
                    chapters = indexedChapters,
                    totalWords = totalWords,
                    estimatedDurationSec = TextCleaningUtils.estimateDurationSeconds(totalWords),
                    fileSizeBytes = file.length(),
                    cleanupStats = cleanedResult.stats
                )
            }
        } finally {
            scratchDir.deleteRecursively()
        }
    }

    private data class OutlineSection(val title: String, val startPage: Int, val endPage: Int)

    private fun extractOutlinePageRanges(document: PDDocument, totalPages: Int): List<OutlineSection> {
        val outline = runCatching { document.documentCatalog?.documentOutline }.getOrNull() ?: return emptyList()
        val entries = mutableListOf<Pair<String, Int>>()
        var current: PDOutlineItem? = outline.firstChild
        while (current != null && entries.size < 200) {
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
                        val targetWidth = 420
                        val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                        val targetHeight = (page.height * scale).toInt().coerceIn(280, 720)
                        val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.RGB_565)
                        try {
                            val canvas = Canvas(bitmap)
                            canvas.drawColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            outputFile.parentFile?.mkdirs()
                            FileOutputStream(outputFile).use { fos ->
                                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, fos)
                            }
                            outputFile.absolutePath
                        } finally {
                            bitmap.recycle()
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            null
        }
    }
}
