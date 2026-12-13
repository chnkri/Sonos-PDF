package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.audio.VoiceNameFormatter
import com.example.audio.WavAudioMerger
import com.example.data.StudioSettings
import com.example.parser.BookFormat
import com.example.parser.BookImportManager
import com.example.parser.DocumentTextCleaner
import com.example.parser.MobiDocumentParser
import com.example.parser.PdfDocumentParser
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FolioVoiceParsersAndCleanerTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun pdfParserExtractsProseAndStripsHeadersFootersPageNumbersAndRotatedWatermarks() = runTest {
        PDFBoxResourceLoader.init(context)
        val pdfFile = File(context.cacheDir, "diagnostic_test.pdf")
        val coverFile = File(context.cacheDir, "diagnostic_pdf_cover.jpg")

        PDDocument().use { doc ->
            doc.documentInformation.title = "Voyage Across the Stars"
            doc.documentInformation.author = "Elena Vance"

            for (pageNum in 1..4) {
                val page = PDPage()
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    // Running Header
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 10f)
                    cs.newLineAtOffset(72f, 750f)
                    cs.showText("VOYAGE ACROSS THE STARS — RUNNING HEADER")
                    cs.endText()

                    // Rotated 45-degree diagonal watermark
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 36f)
                    cs.setTextMatrix(Matrix.getRotateInstance(Math.toRadians(45.0), 180f, 320f))
                    cs.showText("CONFIDENTIAL WATERMARK")
                    cs.endText()

                    // Main body paragraph
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(72f, 650f)
                    cs.showText("Page body story segment number $pageNum describes the quiet hum of starship engines.")
                    cs.endText()

                    // Repeating piracy/portal watermark line
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 9f)
                    cs.newLineAtOffset(72f, 120f)
                    cs.showText("Downloaded from OceanofPDF.com")
                    cs.endText()

                    // Page number footer
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 10f)
                    cs.newLineAtOffset(280f, 50f)
                    cs.showText("Page $pageNum")
                    cs.endText()
                }
            }
            doc.save(pdfFile)
        }

        val parser = PdfDocumentParser(context)
        val parsed = parser.parse(pdfFile, "diagnostic_test.pdf", coverFile, smartClean = true)

        assertEquals(BookFormat.PDF, parsed.format)
        assertEquals("Voyage Across the Stars", parsed.title)
        assertEquals("Elena Vance", parsed.author)
        assertTrue(parsed.chapters.isNotEmpty())

        val fullText = parsed.chapters.joinToString("\n") { it.content }
        // Real prose preserved
        assertTrue(fullText.contains("quiet hum of starship engines"))
        // Headers, watermarks, and page numbers intelligently ignored
        assertFalse("Running header should be stripped", fullText.contains("RUNNING HEADER"))
        assertFalse("Diagonal watermark should be stripped", fullText.contains("CONFIDENTIAL WATERMARK"))
        assertFalse("Portal watermark should be stripped", fullText.contains("OceanofPDF"))
        assertFalse("Standalone page numbers should be stripped", fullText.contains("Page 2"))
        assertTrue("Cleanup stats should count removed elements", parsed.cleanupStats.totalRemoved >= 10)

        pdfFile.delete()
        coverFile.delete()
    }

    @Test
    fun epubSampleParserExtractsChaptersAndAppliesSmartCleanup() = runTest {
        val importManager = BookImportManager(context)
        val parsed = importManager.importBuiltInSampleEpub(smartClean = true)

        assertEquals(BookFormat.EPUB, parsed.format)
        assertEquals("Around the World in Eighty Days", parsed.title)
        assertEquals("Jules Verne", parsed.author)
        assertEquals(3, parsed.chapters.size)

        val fullText = parsed.chapters.joinToString("\n") { it.content }
        assertTrue(fullText.contains("Phileas Fogg"))
        assertFalse("Running EPUB header should be removed", fullText.contains("AROUND THE WORLD IN EIGHTY DAYS"))
        assertFalse("Archive.org watermark should be removed", fullText.contains("Downloaded from Archive.org"))
        assertFalse("Standalone page numbers should be removed", fullText.contains("Page 1"))
        assertTrue(parsed.cleanupStats.totalRemoved >= 6)
    }

    @Test
    fun mobiBinaryParserDecompressesPalmDocLz77AndReadsExthMetadata() {
        val mobiFile = File(context.cacheDir, "diagnostic_test.mobi")
        val coverFile = File(context.cacheDir, "diagnostic_mobi_cover.jpg")

        // Craft a genuine PalmDB + PalmDOC + MOBI + EXTH binary file
        val htmlText = """
            <html><body>
            <h1>Chapter One: The Clockmaker</h1>
            <p>The brass gears turned steadily inside the tower as morning mist lifted over the valley.</p>
            <p>Downloaded from PDFDrive.com</p>
            <mbp:pagebreak/>
            <h1>Chapter Two: The Bell</h1>
            <p>When noon arrived the great bronze bell echoed clearly across the cobbled square and distant hills.</p>
            <p>Page 2</p>
            </body></html>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        // Compress with PalmDOC space+char encoding (0xC0..0xFF) & literal copy (1..8)
        val compressed = ByteArrayOutputStream().apply {
            var i = 0
            while (i < htmlText.size) {
                val b = htmlText[i].toInt() and 0xFF
                if (b == ' '.code && i + 1 < htmlText.size) {
                    val next = htmlText[i + 1].toInt() and 0xFF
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

        // Build EXTH header with Author (100) and Updated Title (503)
        val authorBytes = "Arthur Pendelton".toByteArray(Charsets.UTF_8)
        val titleBytes = "The Clockmaker of Prague".toByteArray(Charsets.UTF_8)
        val exthBodyLen = 12 + (8 + authorBytes.size) + (8 + titleBytes.size)
        val exth = ByteBuffer.allocate(exthBodyLen).order(ByteOrder.BIG_ENDIAN).apply {
            put("EXTH".toByteArray(Charsets.US_ASCII))
            putInt(exthBodyLen)
            putInt(2)
            putInt(100)
            putInt(8 + authorBytes.size)
            put(authorBytes)
            putInt(503)
            putInt(8 + titleBytes.size)
            put(titleBytes)
        }.array()

        // Record 0: 16-byte PalmDOC + 232-byte MOBI header + EXTH
        val mobiHeaderLen = 232
        val rec0 = ByteBuffer.allocate(16 + mobiHeaderLen + exth.size).order(ByteOrder.BIG_ENDIAN).apply {
            // PalmDOC header
            putShort(2) // compression = PalmDOC LZ77
            putShort(0)
            putInt(htmlText.size)
            putShort(1) // 1 text record
            putShort(4096)
            putShort(0) // encryption = none
            putShort(0)
            // MOBI header at offset 16
            put("MOBI".toByteArray(Charsets.US_ASCII))
            putInt(mobiHeaderLen)
            putInt(2) // mobi type
            putInt(65001) // UTF-8 encoding
            position(128)
            putInt(0x40) // EXTH flag bit 6 set
            position(16 + mobiHeaderLen)
            put(exth)
        }.array()

        // PalmDB header (78 bytes) + 2 record entries (16 bytes)
        val rec0Offset = 78 + 16
        val rec1Offset = rec0Offset + rec0.size
        val pdbHeader = ByteBuffer.allocate(78 + 16).order(ByteOrder.BIG_ENDIAN).apply {
            put("Clockmaker_Fallback".toByteArray(Charsets.ISO_8859_1))
            position(60)
            put("BOOKMOBI".toByteArray(Charsets.US_ASCII))
            position(76)
            putShort(2) // 2 records
            // Record 0 entry
            putInt(rec0Offset)
            putInt(0)
            // Record 1 entry
            putInt(rec1Offset)
            putInt(1)
        }.array()

        mobiFile.outputStream().use { fos ->
            fos.write(pdbHeader)
            fos.write(rec0)
            fos.write(compressed)
        }

        val parsed = MobiDocumentParser().parse(mobiFile, "diagnostic_test.mobi", coverFile, smartClean = true)

        assertEquals(BookFormat.MOBI, parsed.format)
        assertEquals("The Clockmaker of Prague", parsed.title)
        assertEquals("Arthur Pendelton", parsed.author)
        assertEquals(2, parsed.chapters.size)
        assertTrue(parsed.chapters[0].content.contains("brass gears turned steadily"))
        assertTrue(parsed.chapters[1].content.contains("great bronze bell echoed"))
        assertFalse("Watermark should be stripped", parsed.chapters[0].content.contains("PDFDrive"))
        assertFalse("Page number should be stripped", parsed.chapters[1].content.contains("Page 2"))

        mobiFile.delete()
        coverFile.delete()
    }

    @Test
    fun wavAudioMergerConcatenatesValidPcmWavesWithAccurateDuration() {
        val sampleRate = 16_000
        val wav1 = File(context.cacheDir, "chunk_1.wav")
        val wav2 = File(context.cacheDir, "chunk_2.wav")
        val merged = File(context.cacheDir, "merged_book.wav")

        // Create two 500ms silent 16kHz 16-bit mono WAV files (16000 bytes each)
        writeTestWav(wav1, sampleRate, 500)
        writeTestWav(wav2, sampleRate, 500)

        val mergedDurationMs = WavAudioMerger.mergeWavFiles(
            inputFiles = listOf(wav1, wav2),
            outputFile = merged,
            pauseBetweenMs = 250
        )

        assertTrue(merged.exists())
        // 500ms + 250ms pause + 500ms = 1250ms
        assertEquals(1250L, mergedDurationMs)
        assertEquals(1250L, WavAudioMerger.getWavDurationMs(merged))

        wav1.delete()
        wav2.delete()
        merged.delete()
    }

    @Test
    fun googleTtsEngineDetectionAndDocumentCleanerUnitChecks() {
        assertTrue(VoiceNameFormatter.isGoogleEngine(StudioSettings.GOOGLE_TTS_PACKAGE))
        assertFalse(VoiceNameFormatter.isGoogleEngine("com.samsung.SMT"))
        assertTrue(DocumentTextCleaner.isStandalonePageNumber("Page 14 of 220"))
        assertTrue(DocumentTextCleaner.isStandalonePageNumber("- 42 -"))
        assertTrue(DocumentTextCleaner.isStandalonePageNumber("xiv"))
        assertTrue(DocumentTextCleaner.isKnownWatermarkLine("C O N F I D E N T I A L"))
        assertTrue(DocumentTextCleaner.isKnownWatermarkLine("Downloaded from OceanofPDF.com"))
        assertFalse(DocumentTextCleaner.isKnownWatermarkLine("The lighthouse beam swept over the dark sea."))
    }

    private fun writeTestWav(file: File, sampleRate: Int, durationMs: Int) {
        val dataBytes = (sampleRate * durationMs / 1000) * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataBytes)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1) // PCM
            putShort(1) // mono
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataBytes)
        }.array()
        file.outputStream().use { out ->
            out.write(header)
            out.write(ByteArray(dataBytes))
        }
    }
}
