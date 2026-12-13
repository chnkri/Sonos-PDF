package com.example.parser

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.ai.GeminiStudyAssistant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BookImportManager(
    private val context: Context,
    private val aiAssistant: GeminiStudyAssistant? = null
) {

    private val pdfParser = PdfDocumentParser(context, aiAssistant)
    private val epubParser = EpubDocumentParser()
    private val mobiParser = MobiDocumentParser()

    suspend fun importFromUri(
        uri: Uri,
        smartClean: Boolean = true,
        aiStudyCleanup: Boolean = true,
        onProgress: ((String) -> Unit)? = null
    ): ParsedBook = withContext(Dispatchers.IO) {
        cleanupStaleImportCaches()
        val displayName = resolveDisplayName(uri) ?: "imported_book"
        val tempFile = File(context.cacheDir, "import_${UUID.randomUUID()}_${displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")
        try {
            onProgress?.invoke("Copying \"$displayName\" for processing...")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: throw IllegalArgumentException("Unable to open the selected document.")

            if (tempFile.length() == 0L) {
                throw IllegalArgumentException("The selected file is empty.")
            }

            parseFile(tempFile, displayName, smartClean, aiStudyCleanup, onProgress)
        } finally {
            tempFile.delete()
        }
    }

    suspend fun importBuiltInSampleEpub(
        smartClean: Boolean = true,
        onProgress: ((String) -> Unit)? = null
    ): ParsedBook = withContext(Dispatchers.IO) {
        val sampleFile = File(context.cacheDir, "sample_around_the_world_in_80_days.epub")
        writeGenuineSampleEpub(sampleFile)
        try {
            parseFile(sampleFile, "Around the World in Eighty Days.epub", smartClean, false, onProgress)
        } finally {
            sampleFile.delete()
        }
    }

    private fun cleanupStaleImportCaches() {
        runCatching {
            val cutoff = System.currentTimeMillis() - 60 * 60 * 1000L
            context.cacheDir.listFiles()?.forEach { f ->
                if ((f.name.startsWith("import_") || f.name.startsWith("pdfbox_scratch_")) && f.lastModified() < cutoff) {
                    f.deleteRecursively()
                }
            }
        }
    }

    private suspend fun parseFile(
        file: File,
        displayName: String,
        smartClean: Boolean,
        aiStudyCleanup: Boolean,
        onProgress: ((String) -> Unit)?
    ): ParsedBook {
        val format = detectFormat(file, displayName)
        val coverDir = File(context.filesDir, "covers").apply { mkdirs() }
        val coverOutput = File(coverDir, "cover_${UUID.randomUUID()}.jpg")

        val parsed = when (format) {
            BookFormat.PDF -> pdfParser.parse(file, displayName, coverOutput, smartClean, aiStudyCleanup, onProgress)
            BookFormat.EPUB -> epubParser.parse(file, displayName, coverOutput, smartClean, onProgress)
            BookFormat.MOBI -> mobiParser.parse(file, displayName, coverOutput, smartClean, onProgress)
        }

        // Remove empty cover placeholder if no cover was written
        if (coverOutput.exists() && coverOutput.length() == 0L) {
            coverOutput.delete()
        }
        return parsed
    }

    private fun detectFormat(file: File, displayName: String): BookFormat {
        val lower = displayName.lowercase()
        when {
            lower.endsWith(".pdf") -> return BookFormat.PDF
            lower.endsWith(".epub") -> return BookFormat.EPUB
            lower.endsWith(".mobi") || lower.endsWith(".prc") || lower.endsWith(".azw") -> return BookFormat.MOBI
        }

        // Magic bytes inspection fallback
        val header = ByteArray(72)
        val read = file.inputStream().use { it.read(header) }
        if (read >= 4) {
            if (header[0] == '%'.code.toByte() && header[1] == 'P'.code.toByte() &&
                header[2] == 'D'.code.toByte() && header[3] == 'F'.code.toByte()
            ) {
                return BookFormat.PDF
            }
            if (header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte()) {
                return BookFormat.EPUB
            }
        }
        if (read >= 68) {
            val typeCreator = String(header, 60, 8, Charsets.US_ASCII)
            if (typeCreator == "BOOKMOBI" || typeCreator == "TEXtREAd") {
                return BookFormat.MOBI
            }
        }

        throw IllegalArgumentException(
            "Unsupported file format. Please choose a PDF, EPUB, or MOBI book."
        )
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Exception) {
            uri.lastPathSegment
        }
    }

    /**
     * Generates a genuine EPUB 3 archive (public domain excerpt from Jules Verne)
     * so users without local books on their device can immediately test the real
     * EPUB parser and TTS audiobook synthesis pipeline.
     */
    private fun writeGenuineSampleEpub(targetFile: File) {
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
                <dc:identifier id="uid">urn:uuid:foliovoice-sample-verne-1873</dc:identifier>
                <dc:title>Around the World in Eighty Days</dc:title>
                <dc:creator>Jules Verne</dc:creator>
                <dc:language>en</dc:language>
              </metadata>
              <manifest>
                <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                <item id="ch1" href="chapter1.xhtml" media-type="application/xhtml+xml"/>
                <item id="ch2" href="chapter2.xhtml" media-type="application/xhtml+xml"/>
                <item id="ch3" href="chapter3.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine toc="ncx">
                <itemref idref="ch1"/>
                <itemref idref="ch2"/>
                <itemref idref="ch3"/>
              </spine>
            </package>
        """.trimIndent()

        val ncxXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
              <navMap>
                <navPoint id="np1" playOrder="1">
                  <navLabel><text>Chapter I: Phileas Fogg of Savile Row</text></navLabel>
                  <content src="chapter1.xhtml"/>
                </navPoint>
                <navPoint id="np2" playOrder="2">
                  <navLabel><text>Chapter II: Passepartout Finds His Ideal</text></navLabel>
                  <content src="chapter2.xhtml"/>
                </navPoint>
                <navPoint id="np3" playOrder="3">
                  <navLabel><text>Chapter III: A Wager at the Reform Club</text></navLabel>
                  <content src="chapter3.xhtml"/>
                </navPoint>
              </navMap>
            </ncx>
        """.trimIndent()

        val ch1 = """
            <html xmlns="http://www.w3.org/1999/xhtml"><body>
            <p>AROUND THE WORLD IN EIGHTY DAYS</p>
            <h1>Chapter I: Phileas Fogg of Savile Row</h1>
            <p>Mr. Phileas Fogg lived, in 1872, at No. 7, Savile Row, Burlington Gardens, the house in which Sheridan died in 1814. He was one of the most noticeable members of the Reform Club, though he seemed always to avoid attracting attention; an enigmatical personage, about whom little was known, except that he was a polished man of the world.</p>
            <p>People said that he resembled Byron, at least that his head was Byronic; but he was a bearded, tranquil Byron, who might live on a thousand years without growing old. Certainly an Englishman, it was more doubtful whether Phileas Fogg was a Londoner. He was never seen on Change, nor at the Bank, nor in the counting-rooms of the City.</p>
            <p>He lived alone in his house in Savile Row, whither none penetrated. A single domestic sufficed to serve him. He breakfasted and dined at the club, at hours mathematically fixed, in the same room, at the same table, never taking his meals with other members, much less bringing a guest with him; and went home at exactly midnight.</p>
            <p>Downloaded from Archive.org</p>
            <p>Page 1</p>
            </body></html>
        """.trimIndent()

        val ch2 = """
            <html xmlns="http://www.w3.org/1999/xhtml"><body>
            <p>AROUND THE WORLD IN EIGHTY DAYS</p>
            <h1>Chapter II: Passepartout Finds His Ideal</h1>
            <p>Faith, muttered Passepartout, somewhat flurried, I have seen people at Madame Tussaud's as lively as my new master! Madame Tussaud's people, let it be said, are of wax, and are much visited in London; speech is all that is wanting to make them human.</p>
            <p>During his brief interview with Mr. Fogg, Passepartout had been carefully observing him. He appeared to be a man about forty years of age, with fine, handsome features, and a tall, well-shaped figure; his hair and whiskers were light, his forehead compact and unwrinkled, his face rather pale, his teeth magnificent.</p>
            <p>He was never in a hurry, and always ready; he was economical alike of his steps and his motions. He never took one step too many, and always went to his destination by the shortest cut; he made no superfluous gestures, and was never seen to be moved or agitated. He was the most deliberate person in the world, yet always reached his destination at the exact moment.</p>
            <p>Downloaded from Archive.org</p>
            <p>Page 2</p>
            </body></html>
        """.trimIndent()

        val ch3 = """
            <html xmlns="http://www.w3.org/1999/xhtml"><body>
            <p>AROUND THE WORLD IN EIGHTY DAYS</p>
            <h1>Chapter III: A Wager at the Reform Club</h1>
            <p>Phileas Fogg, having shut the door of his house at half-past eleven, and having put his right foot before his left five hundred and seventy-five times, and his left foot before his right five hundred and seventy-six times, reached the Reform Club, an imposing edifice in Pall Mall, which could not have cost less than three millions.</p>
            <p>The conversation around the whist table turned upon the shrinking of the globe. The world has grown smaller, remarked one gentleman, since a man can now go round it ten times more quickly than a hundred years ago. Indeed, the Daily Telegraph had published a schedule showing that the entire circuit could be accomplished in eighty days.</p>
            <p>I will bet twenty thousand pounds against anyone who wishes, declared Phileas Fogg calmly, that I will make the tour of the world in eighty days or less, in nineteen hundred and twenty hours, or a hundred and fifteen thousand two hundred minutes. Do you accept? We accept, replied his astonished companions. And so the extraordinary journey began that very evening.</p>
            <p>Downloaded from Archive.org</p>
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

            fun writeEntry(path: String, content: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }

            writeEntry("META-INF/container.xml", containerXml)
            writeEntry("OEBPS/content.opf", opfXml)
            writeEntry("OEBPS/toc.ncx", ncxXml)
            writeEntry("OEBPS/chapter1.xhtml", ch1)
            writeEntry("OEBPS/chapter2.xhtml", ch2)
            writeEntry("OEBPS/chapter3.xhtml", ch3)
        }
    }
}
