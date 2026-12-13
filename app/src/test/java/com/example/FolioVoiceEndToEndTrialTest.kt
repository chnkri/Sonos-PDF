package com.example

import com.example.ai.GeminiStudyAssistant
import com.example.audio.WavAudioMerger
import com.example.firebase.CloudBook
import com.example.firebase.CloudBookmark
import com.example.firebase.CloudIdUtils
import com.example.firebase.CloudLessonBrief
import com.example.firebase.UserProfile
import com.example.parser.BookFormat
import com.example.parser.EpubDocumentParser
import com.example.ui.screens.chapterMatchesQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Full end-to-end JVM trial suite covering EPUB parsing + cleanup, hard-copy Read-Along page
 * matching, Vision OCR batch page mapping, AI Deep Clean long-chapter chunking, resilient Lesson
 * Brief JSON parsing, Firebase Cloud Sync models/IDs, and WAV audio edge cases.
 */
class FolioVoiceEndToEndTrialTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun epubParserExtractsAllChaptersAndStripsHeadersWatermarksAndPageNumbers() {
        val epubFile = tempFolder.newFile("physics_study.epub")
        val coverFile = File(tempFolder.root, "physics_cover.jpg")
        writeTrialEpub(epubFile)

        val parsed = EpubDocumentParser().parse(
            file = epubFile,
            displayName = "physics_study.epub",
            coverOutputFile = coverFile,
            smartClean = true
        )

        assertEquals(BookFormat.EPUB, parsed.format)
        assertEquals("Principles of Wave Optics", parsed.title)
        assertEquals("Dr. Maya Lin", parsed.author)
        assertEquals(3, parsed.chapters.size)

        val combined = parsed.chapters.joinToString("\n\n") { it.content }
        assertTrue(combined.contains("Constructive interference occurs when wave crests align"))
        assertTrue(combined.contains("Diffraction bends waves around narrow apertures"))
        assertTrue(combined.contains("Polarization filters transverse electromagnetic oscillations"))

        assertFalse("Repeating header must be removed", combined.contains("PRINCIPLES OF WAVE OPTICS"))
        assertFalse("Watermark must be removed", combined.contains("OceanofPDF"))
        assertFalse("Page number must be removed", combined.contains("Page 2"))
        assertTrue(parsed.cleanupStats.totalRemoved >= 6)
        assertTrue(parsed.totalWords >= 30)
    }

    @Test
    fun hardCopyChapterSearchMatchesPageRangesSinglePagesAndTitlesAccurately() {
        assertTrue(chapterMatchesQuery("Chapter 3: Optics (p. 38–45)", "42"))
        assertTrue(chapterMatchesQuery("Chapter 3: Optics (p. 38–45)", "38"))
        assertTrue(chapterMatchesQuery("Chapter 3: Optics (p. 38–45)", "45"))
        assertFalse(chapterMatchesQuery("Chapter 3: Optics (p. 38–45)", "37"))
        assertFalse(chapterMatchesQuery("Chapter 3: Optics (p. 38–45)", "46"))

        assertTrue(chapterMatchesQuery("Part 2 (p. 10-14)", "12"))
        assertTrue(chapterMatchesQuery("Summary (p. 7)", "7"))
        assertTrue(chapterMatchesQuery("Page 19", "19"))
        assertFalse(chapterMatchesQuery("Page 19", "20"))

        assertTrue(chapterMatchesQuery("Chapter 3: Optics (p. 38–45)", "optics"))
        assertTrue(chapterMatchesQuery("Chapter 3: Optics (p. 38–45)", ""))
        assertFalse(chapterMatchesQuery("Chapter 3: Optics (p. 38–45)", "thermodynamics"))
    }

    @Test
    fun scannedPdfVisionOcrBatchSplitsAccuratelyAcrossPageSlots() {
        val rawWithMarkers = """
            Page one explains Newton's first law of inertia.
            [[PAGE_BREAK]]
            Page two derives force equals mass times acceleration.
            [[PAGE_BREAK]]
            Page three covers equal and opposite action-reaction pairs.
        """.trimIndent()

        val pages = GeminiStudyAssistant.splitOcrBatchIntoPages(rawWithMarkers, pageCount = 3)
        assertEquals(3, pages.size)
        assertTrue(pages[0].contains("first law of inertia"))
        assertTrue(pages[1].contains("mass times acceleration"))
        assertTrue(pages[2].contains("action-reaction pairs"))

        // Fallback distribution when markers are omitted
        val unmarked = (1..6).joinToString("\n\n") { "Paragraph $it of scanned study notes." }
        val distributed = GeminiStudyAssistant.splitOcrBatchIntoPages(unmarked, pageCount = 3)
        assertEquals(3, distributed.size)
        assertTrue(distributed.all { it.isNotBlank() })
        assertTrue(distributed[0].contains("Paragraph 1"))
        assertTrue(distributed[2].contains("Paragraph 6"))
    }

    @Test
    fun aiDeepCleanChunkingPreservesAllParagraphsUnderTokenSafeLimit() {
        val longChapter = (1..40).joinToString("\n\n") { idx ->
            "Study paragraph $idx: " + "Quantum states evolve unitarily under the Hamiltonian operator. ".repeat(7)
        }
        assertTrue(longChapter.length > 16_000)

        val chunks = GeminiStudyAssistant.chunkTextForAiCleanup(longChapter, maxChunkChars = 6_000)
        assertTrue("Expected at least 3 chunks for 16k+ char chapter", chunks.size >= 3)
        assertTrue(chunks.all { it.length <= 6_000 })
        val reassembled = chunks.joinToString("\n\n")
        assertTrue(reassembled.contains("Study paragraph 1:"))
        assertTrue(reassembled.contains("Study paragraph 40:"))
    }

    @Test
    fun lessonBriefJsonParserHandlesRawAndMarkdownFencedResponses() {
        val fenced = """
            ```json
            {
              "listenSummary": "This chapter explains how enzymes speed up biochemical reactions by lowering activation energy.",
              "keyConcepts": [
                "Active site binds substrates specifically",
                "Enzymes are not consumed in reactions"
              ],
              "quickReviewQuestions": [
                "What does an enzyme lower? (Activation energy)"
              ]
            }
            ```
        """.trimIndent()

        val parsed = GeminiStudyAssistant.parseLessonBriefJson(fenced)
        assertTrue(parsed.listenSummary.contains("lowering activation energy"))
        assertEquals(2, parsed.keyConcepts.size)
        assertEquals(1, parsed.quickReviewQuestions.size)

        var threwOnEmpty = false
        try {
            GeminiStudyAssistant.parseLessonBriefJson("   ")
        } catch (_: IllegalStateException) {
            threwOnEmpty = true
        }
        assertTrue("Blank lesson brief JSON must throw cleanly", threwOnEmpty)
    }

    @Test
    fun cloudSyncDeterministicIdsAndFirestoreModelsMatchSecurityRuleConstraints() {
        val idRegex = Regex("^[a-zA-Z0-9_\\-]+$")
        val id1 = CloudIdUtils.deterministicDocId("book", "Organic Chemistry", "PDF", "12400")
        val id2 = CloudIdUtils.deterministicDocId("book", "  organic chemistry ", "pdf", "12400")
        val id3 = CloudIdUtils.deterministicDocId("book", "Linear Algebra", "PDF", "12400")
        val briefId = CloudIdUtils.deterministicDocId("brief", "Organic Chemistry", "Chapter 1 (p. 1–12)")

        assertEquals(id1, id2)
        assertNotEquals(id1, id3)
        assertTrue(idRegex.matches(id1) && id1.length in 1..128)
        assertTrue(idRegex.matches(briefId) && briefId.length in 1..128)

        // Verify Firestore zero-argument deserialization constructors work with safe defaults
        val profile = UserProfile()
        val book = CloudBook()
        val bookmark = CloudBookmark()
        val brief = CloudLessonBrief()
        assertEquals("", profile.userId)
        assertEquals("PDF", book.format)
        assertEquals(0L, bookmark.positionMs)
        assertTrue(brief.keyConcepts.isEmpty())
    }

    @Test
    fun wavAudioMergerHandlesSingleAndMissingFilesSafely() {
        val part = tempFolder.newFile("single_ch.wav")
        val missing = File(tempFolder.root, "does_not_exist.wav")
        val output = tempFolder.newFile("merged_single.wav")

        writeSilentWav(part, sampleRate = 16_000, durationMs = 500)
        val mergedMs = WavAudioMerger.mergeWavFiles(listOf(missing, part), output, pauseBetweenMs = 200)
        assertEquals(500L, mergedMs)
        assertEquals(500L, WavAudioMerger.getWavDurationMs(output))
    }

    private fun writeTrialEpub(targetFile: File) {
        val mimetype = "application/epub+zip".toByteArray(Charsets.US_ASCII)
        val containerXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
        """.trimIndent()

        val opfXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:title>Principles of Wave Optics</dc:title>
                <dc:creator>Dr. Maya Lin</dc:creator>
              </metadata>
              <manifest>
                <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
                <item id="ch2" href="ch2.xhtml" media-type="application/xhtml+xml"/>
                <item id="ch3" href="ch3.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine>
                <itemref idref="ch1"/>
                <itemref idref="ch2"/>
                <itemref idref="ch3"/>
              </spine>
            </package>
        """.trimIndent()

        val ch1 = """
            <html xmlns="http://www.w3.org/1999/xhtml"><body>
            <p>PRINCIPLES OF WAVE OPTICS</p>
            <h1>Chapter 1: Interference</h1>
            <p>Constructive interference occurs when wave crests align in phase across coherent light sources.</p>
            <p>Downloaded from OceanofPDF.com</p>
            <p>Page 1</p>
            </body></html>
        """.trimIndent()
        val ch2 = """
            <html xmlns="http://www.w3.org/1999/xhtml"><body>
            <p>PRINCIPLES OF WAVE OPTICS</p>
            <h1>Chapter 2: Diffraction</h1>
            <p>Diffraction bends waves around narrow apertures and produces distinct alternating bright and dark fringes.</p>
            <p>Downloaded from OceanofPDF.com</p>
            <p>Page 2</p>
            </body></html>
        """.trimIndent()
        val ch3 = """
            <html xmlns="http://www.w3.org/1999/xhtml"><body>
            <p>PRINCIPLES OF WAVE OPTICS</p>
            <h1>Chapter 3: Polarization</h1>
            <p>Polarization filters transverse electromagnetic oscillations along a single preferred geometric plane.</p>
            <p>Downloaded from OceanofPDF.com</p>
            <p>Page 3</p>
            </body></html>
        """.trimIndent()

        ZipOutputStream(FileOutputStream(targetFile)).use { zos ->
            val mimeEntry = ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mimetype.size.toLong()
                compressedSize = mimetype.size.toLong()
                crc = CRC32().apply { update(mimetype) }.value
            }
            zos.putNextEntry(mimeEntry)
            zos.write(mimetype)
            zos.closeEntry()

            fun add(path: String, text: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(text.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            add("META-INF/container.xml", containerXml)
            add("OEBPS/content.opf", opfXml)
            add("OEBPS/ch1.xhtml", ch1)
            add("OEBPS/ch2.xhtml", ch2)
            add("OEBPS/ch3.xhtml", ch3)
        }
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
