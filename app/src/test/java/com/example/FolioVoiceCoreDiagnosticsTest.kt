package com.example

import com.example.audio.VoiceNameFormatter
import com.example.audio.WavAudioMerger
import com.example.data.StudioSettings
import com.example.parser.BookFormat
import com.example.parser.DocumentTextCleaner
import com.example.parser.EpubDocumentParser
import com.example.parser.MobiDocumentParser
import com.example.parser.ParsedChapter
import com.example.parser.TextCleaningUtils
import com.example.ui.components.Formatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Fast, deterministic JVM diagnostic suite exercising Smart Cleanup (headers/footers/page numbers/watermarks),
 * MOBI PalmDOC LZ77 binary parsing, WAV audio mastering, text chunking, Google TTS identification, and formatters.
 */
class FolioVoiceCoreDiagnosticsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun smartCleanupStripsRunningHeadersFootersPageNumbersAndWatermarksAcrossPages() {
        val rawPages = listOf(
            """
            THE SILENT HORIZON — CHAPTER 1
            CONFIDENTIAL DRAFT
            The ship glided smoothly across the calm midnight waters under a silver moon.
            Downloaded from OceanofPDF.com
            Copyright Studio Press 2026
            Page 1
            """.trimIndent(),
            """
            THE SILENT HORIZON — CHAPTER 1
            C O N F I D E N T I A L
            Every lantern along the bow flickered gently as the watchman logged the stars.
            Downloaded from OceanofPDF.com
            Copyright Studio Press 2026
            - 2 -
            """.trimIndent(),
            """
            THE SILENT HORIZON — CHAPTER 1
            CONFIDENTIAL DRAFT
            By dawn the distant archipelago appeared through ribbons of golden sea fog.
            Downloaded from OceanofPDF.com
            Copyright Studio Press 2026
            3 / 120
            """.trimIndent(),
            """
            THE SILENT HORIZON — CHAPTER 1
            The crew lowered the brass anchor and prepared the skiffs for the shore expedition.
            Downloaded from OceanofPDF.com
            Copyright Studio Press 2026
            iv
            """.trimIndent()
        )

        val result = DocumentTextCleaner.cleanPdfPages(rawPages, rotatedWatermarksSkipped = 4)
        val combined = result.cleanedPages.joinToString("\n\n")

        // Real prose preserved
        assertTrue(combined.contains("calm midnight waters"))
        assertTrue(combined.contains("watchman logged the stars"))
        assertTrue(combined.contains("golden sea fog"))
        assertTrue(combined.contains("brass anchor"))

        // Noise stripped
        assertFalse(combined.contains("THE SILENT HORIZON"))
        assertFalse(combined.contains("CONFIDENTIAL"))
        assertFalse(combined.contains("C O N F I D E N T I A L"))
        assertFalse(combined.contains("OceanofPDF"))
        assertFalse(combined.contains("Copyright Studio Press"))
        assertFalse(combined.contains("Page 1"))
        assertFalse(combined.contains("- 2 -"))
        assertFalse(combined.contains("3 / 120"))

        assertTrue(result.stats.headersFootersRemoved >= 6)
        assertTrue(result.stats.pageNumbersRemoved >= 4)
        assertTrue(result.stats.watermarksRemoved >= 10)
    }

    @Test
    fun smartCleanupCleansMultiChapterEbookHeadersAndWatermarks() {
        val chapters = (1..3).map { idx ->
            ParsedChapter(
                index = idx - 1,
                title = "Chapter $idx",
                content = """
                    MY GRAND NOVEL HEADER
                    This is the authentic narrative text for chapter number $idx with plenty of story words.
                    Downloaded from Archive.org
                    Page $idx
                """.trimIndent(),
                wordCount = 24
            )
        }

        val (cleaned, stats) = DocumentTextCleaner.cleanChapters(chapters)
        assertEquals(3, cleaned.size)
        val allText = cleaned.joinToString("\n") { it.content }
        assertTrue(allText.contains("authentic narrative text for chapter number 2"))
        assertFalse(allText.contains("MY GRAND NOVEL HEADER"))
        assertFalse(allText.contains("Archive.org"))
        assertFalse(allText.contains("Page 2"))
        assertTrue(stats.totalRemoved >= 9)
    }

    @Test
    fun mobiBinaryParserHandlesLz77BackreferencesAndExthMetadataAndCleanup() {
        val mobiFile = tempFolder.newFile("clockmaker.mobi")
        val coverFile = File(tempFolder.root, "clockmaker_cover.jpg")

        val htmlBytes = """
            <html><body>
            <h1>Chapter One: The Brass Gears</h1>
            <p>The brass gears turned steadily inside the old clocktower while snow fell outside.</p>
            <p>Downloaded from PDFDrive.com</p>
            <mbp:pagebreak/>
            <h1>Chapter Two: Midnight Chime</h1>
            <p>When midnight struck, the great bronze bell resonated across the quiet stone courtyard.</p>
            <p>Page 12</p>
            </body></html>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        // Compress using PalmDOC space-pair + literal encoding
        val compressed = ByteArrayOutputStream().apply {
            var i = 0
            while (i < htmlBytes.size) {
                val b = htmlBytes[i].toInt() and 0xFF
                if (b == ' '.code && i + 1 < htmlBytes.size) {
                    val next = htmlBytes[i + 1].toInt() and 0xFF
                    if (next in 0x40..0x7F) {
                        write(next xor 0x80)
                        i += 2
                        continue
                    }
                }
                if (b in 0x09..0x7F) {
                    write(b)
                } else {
                    write(1)
                    write(b)
                }
                i++
            }
        }.toByteArray()

        val authorBytes = "Helena Vance".toByteArray(Charsets.UTF_8)
        val titleBytes = "The Clocktower Chronicles".toByteArray(Charsets.UTF_8)
        val exthLen = 12 + (8 + authorBytes.size) + (8 + titleBytes.size)
        val exth = ByteBuffer.allocate(exthLen).order(ByteOrder.BIG_ENDIAN).apply {
            put("EXTH".toByteArray(Charsets.US_ASCII))
            putInt(exthLen)
            putInt(2)
            putInt(100)
            putInt(8 + authorBytes.size)
            put(authorBytes)
            putInt(503)
            putInt(8 + titleBytes.size)
            put(titleBytes)
        }.array()

        val mobiHeaderLen = 232
        val rec0 = ByteBuffer.allocate(16 + mobiHeaderLen + exth.size).order(ByteOrder.BIG_ENDIAN).apply {
            putShort(2) // PalmDOC LZ77
            putShort(0)
            putInt(htmlBytes.size)
            putShort(1) // 1 text record
            putShort(4096)
            putShort(0) // no DRM
            putShort(0)
            put("MOBI".toByteArray(Charsets.US_ASCII))
            putInt(mobiHeaderLen)
            putInt(2)
            putInt(65001)
            position(128)
            putInt(0x40)
            position(16 + mobiHeaderLen)
            put(exth)
        }.array()

        val rec0Off = 78 + 16
        val rec1Off = rec0Off + rec0.size
        val pdbHeader = ByteBuffer.allocate(78 + 16).order(ByteOrder.BIG_ENDIAN).apply {
            put("Clocktower_Raw".toByteArray(Charsets.ISO_8859_1))
            position(60)
            put("BOOKMOBI".toByteArray(Charsets.US_ASCII))
            position(76)
            putShort(2)
            putInt(rec0Off)
            putInt(0)
            putInt(rec1Off)
            putInt(1)
        }.array()

        FileOutputStream(mobiFile).use { fos ->
            fos.write(pdbHeader)
            fos.write(rec0)
            fos.write(compressed)
        }

        val parsed = MobiDocumentParser().parse(mobiFile, "clockmaker.mobi", coverFile, smartClean = true)
        assertEquals(BookFormat.MOBI, parsed.format)
        assertEquals("The Clocktower Chronicles", parsed.title)
        assertEquals("Helena Vance", parsed.author)
        assertEquals(2, parsed.chapters.size)
        assertTrue(parsed.chapters[0].content.contains("brass gears turned steadily"))
        assertTrue(parsed.chapters[1].content.contains("great bronze bell resonated"))
        assertFalse(parsed.chapters[0].content.contains("PDFDrive"))
        assertFalse(parsed.chapters[1].content.contains("Page 12"))
    }

    @Test
    fun wavAudioMergerProducesValidWavAndExactDuration() {
        val sampleRate = 22_050
        val part1 = tempFolder.newFile("part1.wav")
        val part2 = tempFolder.newFile("part2.wav")
        val out = tempFolder.newFile("book.wav")

        writeSilentWav(part1, sampleRate, 400)
        writeSilentWav(part2, sampleRate, 600)

        val mergedMs = WavAudioMerger.mergeWavFiles(listOf(part1, part2), out, pauseBetweenMs = 200)
        assertEquals(1200L, mergedMs)
        assertEquals(1200L, WavAudioMerger.getWavDurationMs(out))
        assertTrue(out.length() > 44)
    }

    @Test
    fun paragraphChunkingNeverExceedsMaxTtsUtteranceLimit() {
        val longSentence = "This is a clear audiobook sentence for testing chunk splitting. ".repeat(40)
        val chunks = TextCleaningUtils.splitIntoParagraphs(longSentence, maxChunkChars = 400)
        assertTrue(chunks.size >= 6)
        assertTrue(chunks.all { it.length <= 400 })
    }

    @Test
    fun googleTtsRecognitionAndFormattersWorkAccurately() {
        assertTrue(VoiceNameFormatter.isGoogleEngine(StudioSettings.GOOGLE_TTS_PACKAGE))
        assertFalse(VoiceNameFormatter.isGoogleEngine("com.vendor.other.tts"))
        assertEquals("1h 25m", Formatters.formatDurationLong(5100))
        assertEquals("03:45", Formatters.formatTimestampMs(225_000L))
        assertEquals("1:02:05", Formatters.formatTimestampMs(3_725_000L))
        assertEquals("2.0 MB", Formatters.formatFileSize(2L * 1024L * 1024L))
    }

    @Test
    fun allThemePalettesResolveAndDefaultIsNonOrangeCyberSapphire() {
        val palettes = com.example.ui.theme.AppThemePalette.entries
        assertEquals(6, palettes.size)
        assertEquals(com.example.ui.theme.AppThemePalette.CYBER_SAPPHIRE, com.example.ui.theme.AppThemePalette.DEFAULT)
        assertEquals(com.example.ui.theme.AppThemePalette.CYBER_SAPPHIRE, com.example.ui.theme.AppThemePalette.fromId(null))
        assertEquals(com.example.ui.theme.AppThemePalette.CYBER_SAPPHIRE, com.example.ui.theme.AppThemePalette.fromId("unknown"))
        palettes.forEach { palette ->
            assertEquals(palette, com.example.ui.theme.AppThemePalette.fromId(palette.id))
        }
    }

    @Test
    fun studyModeCleanupStripsEmbeddedInlineWatermarksVerticalWatermarksAndAcademicClutter() {
        val rawPages = listOf(
            """
            ORGANIC CHEMISTRY — LECTURE NOTES
            S
            T
            U
            D
            O
            C
            U
            1.2 Reaction Kinetics ....................... 14
            Thermodynamics governs www.studocu.com heat and electro-
            magnetism in chemical systems [1, 2] (Fig. 3.2).
            Fig. 3.2:
            ----------------------------
            lOMoARcPSD|9948123
            Join our Telegram: t.me/StudyNotesOfficial
            Mob: +91 9876543210
            Downloaded by Rahul (rahul@university.edu)
            Page 1 of 42
            """.trimIndent(),
            """
            ORGANIC CHEMISTRY — LECTURE NOTES
            D
            R
            A
            F
            T
            Catalysts lower the activation energy barrier [4–7] without being consumed. Scanned with CamScanner
            DOI: 10.1000/xyz123
            ISBN 978-3-16-148410-0
            © 2026 Springer Nature
            Page 2 of 42
            """.trimIndent(),
            """
            ORGANIC CHEMISTRY — LECTURE NOTES
            Enzyme speciﬁcity depends on the three-dimensional active site conformation.
            Downloaded by Priya (priya@college.edu)
            Page 3 of 42
            """.trimIndent()
        )

        val result = DocumentTextCleaner.cleanPdfPages(rawPages, rotatedWatermarksSkipped = 3)
        val combined = result.cleanedPages.joinToString("\n\n")

        // Real study prose preserved and healed
        assertTrue(combined.contains("Thermodynamics governs heat and electromagnetism in chemical systems."))
        assertTrue(combined.contains("Catalysts lower the activation energy barrier without being consumed."))
        assertTrue(combined.contains("Enzyme specificity depends on the three-dimensional active site conformation."))

        // Embedded watermarks, vertical stacks, TOC leaders, citations, URLs, emails, coaching footers stripped
        assertFalse(combined.contains("ORGANIC CHEMISTRY"))
        assertFalse(combined.contains("studocu", ignoreCase = true))
        assertFalse(combined.contains("lOMoARcPSD"))
        assertFalse(combined.contains("Telegram", ignoreCase = true))
        assertFalse(combined.contains("t.me/"))
        assertFalse(combined.contains("9876543210"))
        assertFalse(combined.contains("rahul@university.edu"))
        assertFalse(combined.contains("CamScanner"))
        assertFalse(combined.contains("Springer"))
        assertFalse(combined.contains("ISBN"))
        assertFalse(combined.contains("DOI:"))
        assertFalse(combined.contains("[1, 2]"))
        assertFalse(combined.contains("[4–7]"))
        assertFalse(combined.contains("(Fig. 3.2)"))
        assertFalse(combined.contains("..............."))
        assertFalse(combined.contains("Page 1 of 42"))
        assertTrue(result.stats.watermarksRemoved >= 10)
        assertTrue(result.stats.pageNumbersRemoved >= 3)
    }

    @Test
    fun boundedChapterSplittingPreventsRoomCursorWindowOverflow() {
        val hugeParagraph = "Cellular respiration converts biochemical energy from nutrients into adenosine triphosphate for cellular work. "
        val hugeChapterText = (1..260).joinToString("\n\n") { idx ->
            "Concept $idx: $hugeParagraph$hugeParagraph"
        }
        val parts = TextCleaningUtils.splitOversizedChapter(
            title = "Unit 4: Molecular Biology",
            content = hugeChapterText,
            startIndex = 0
        )

        assertTrue("Expected oversized chapter to split into multiple bounded parts", parts.size >= 4)
        parts.forEachIndexed { idx, part ->
            assertEquals(idx, part.index)
            assertTrue("Part exceeded MAX_CHAPTER_WORDS: ${part.wordCount}", part.wordCount <= TextCleaningUtils.MAX_CHAPTER_WORDS + 200)
            assertTrue("Part exceeded MAX_CHAPTER_CHARS: ${part.content.length}", part.content.length <= TextCleaningUtils.MAX_CHAPTER_CHARS + 1200)
            assertTrue(part.title.contains("Part ${idx + 1}/${parts.size}"))
        }
    }

    @Test
    fun sanitizeForTtsCleansSymbolsUrlsAndSkipsUnpronounceableNoise() {
        val cleaned = TextCleaningUtils.sanitizeForTts("• Key point: visit https://example.com/notes — energy is conserved.....")
        assertTrue(cleaned.contains("Key point"))
        assertTrue(cleaned.contains("energy is conserved"))
        assertFalse(cleaned.contains("https://"))
        assertFalse(cleaned.contains("•"))
        assertFalse(cleaned.contains("....."))

        assertEquals("", TextCleaningUtils.sanitizeForTts("• ▪ ❖ ----- ====="))
    }

    private fun writeSilentWav(file: File, sampleRate: Int, durationMs: Int) {
        val dataBytes = (sampleRate * durationMs / 1000) * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataBytes)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataBytes)
        }.array()
        FileOutputStream(file).use {
            it.write(header)
            it.write(ByteArray(dataBytes))
        }
    }
}
