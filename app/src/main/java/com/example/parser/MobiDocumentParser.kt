package com.example.parser

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset

/**
 * Pure-Kotlin binary parser for PalmDOC / MOBI (.mobi, .prc, .azw) ebooks.
 * Supports PalmDB header decoding, MOBI/EXTH metadata, embedded cover extraction,
 * trailing-byte stripping, and PalmDOC LZ77 decompression.
 */
class MobiDocumentParser {

    fun parse(file: File, displayName: String, coverOutputFile: File, smartClean: Boolean = true): ParsedBook {
        val bytes = file.readBytes()
        if (bytes.size < 86) {
            throw IllegalArgumentException("This file is too small to be a valid MOBI ebook.")
        }

        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)

        // PalmDB 32-byte header name
        val pdbName = String(bytes, 0, 32, Charsets.ISO_8859_1).substringBefore('\u0000').trim()
        val numRecords = buffer.getShort(76).toInt() and 0xFFFF
        if (numRecords < 2 || 78 + numRecords * 8 > bytes.size) {
            throw IllegalArgumentException("Invalid MOBI record table structure.")
        }

        val recordOffsets = IntArray(numRecords)
        for (i in 0 until numRecords) {
            recordOffsets[i] = buffer.getInt(78 + i * 8)
        }

        val rec0Start = recordOffsets[0]
        val rec0End = recordOffsets[1].coerceAtMost(bytes.size)
        if (rec0Start < 0 || rec0End <= rec0Start + 16) {
            throw IllegalArgumentException("Corrupted MOBI header record.")
        }

        val rec0 = bytes.copyOfRange(rec0Start, rec0End)
        val rec0Buf = ByteBuffer.wrap(rec0).order(ByteOrder.BIG_ENDIAN)

        // PalmDOC Header (first 16 bytes of Record 0)
        val compression = rec0Buf.getShort(0).toInt() and 0xFFFF
        val textRecordCount = rec0Buf.getShort(8).toInt() and 0xFFFF
        val encryptionType = rec0Buf.getShort(12).toInt() and 0xFFFF

        if (encryptionType != 0) {
            throw IllegalArgumentException(
                "This MOBI file is DRM-protected and cannot be converted to an audiobook."
            )
        }
        if (compression != 1 && compression != 2) {
            throw IllegalArgumentException(
                "This MOBI uses HuffCDIC compression (type $compression), which is not supported. Try an uncompressed, PalmDOC MOBI, EPUB, or PDF."
            )
        }

        // Parse MOBI Header if present ("MOBI" at offset 16)
        var title = ""
        var author = ""
        var charset: Charset = Charsets.UTF_8
        var extraDataFlags = 0
        var firstImageIndex = -1
        var coverOffsetIndex = -1

        if (rec0.size >= 36 && String(rec0, 16, 4, Charsets.US_ASCII) == "MOBI") {
            val mobiHeaderLength = rec0Buf.getInt(20)
            val textEncoding = rec0Buf.getInt(28)
            charset = if (textEncoding == 65001) Charsets.UTF_8 else Charset.forName("windows-1252")

            if (rec0.size >= 92) {
                val fullNameOffset = rec0Buf.getInt(84)
                val fullNameLength = rec0Buf.getInt(88)
                if (fullNameOffset > 0 && fullNameLength > 0 && fullNameOffset + fullNameLength <= rec0.size) {
                    title = String(rec0, fullNameOffset, fullNameLength, charset).trim()
                }
            }

            if (rec0.size >= 112) {
                firstImageIndex = rec0Buf.getInt(108)
            }

            if (mobiHeaderLength >= 228 && rec0.size >= 244) {
                extraDataFlags = rec0Buf.getShort(242).toInt() and 0xFFFF
            }

            // Parse EXTH header if bit 6 (0x40) of EXTH flags (offset 128) is set
            val exthFlags = if (rec0.size >= 132) rec0Buf.getInt(128) else 0
            val exthStart = 16 + mobiHeaderLength
            if ((exthFlags and 0x40) != 0 && exthStart + 12 <= rec0.size) {
                if (String(rec0, exthStart, 4, Charsets.US_ASCII) == "EXTH") {
                    val exthCount = rec0Buf.getInt(exthStart + 8)
                    var pos = exthStart + 12
                    for (i in 0 until exthCount) {
                        if (pos + 8 > rec0.size) break
                        val recordType = rec0Buf.getInt(pos)
                        val recordLen = rec0Buf.getInt(pos + 4)
                        val dataLen = recordLen - 8
                        if (dataLen <= 0 || pos + recordLen > rec0.size) break
                        val dataStart = pos + 8
                        when (recordType) {
                            100 -> if (author.isBlank()) {
                                author = String(rec0, dataStart, dataLen, charset).trim()
                            }
                            503 -> {
                                val updatedTitle = String(rec0, dataStart, dataLen, charset).trim()
                                if (updatedTitle.isNotBlank()) title = updatedTitle
                            }
                            201 -> if (dataLen >= 4) {
                                coverOffsetIndex = rec0Buf.getInt(dataStart)
                            }
                        }
                        pos += recordLen
                    }
                }
            }
        }

        // Extract cover image if valid
        val coverPath = if (firstImageIndex > 0 && coverOffsetIndex >= 0) {
            val coverRecordIdx = firstImageIndex + coverOffsetIndex
            if (coverRecordIdx in 1 until numRecords) {
                val start = recordOffsets[coverRecordIdx]
                val end = if (coverRecordIdx + 1 < numRecords) recordOffsets[coverRecordIdx + 1] else bytes.size
                if (start in 0 until end && end <= bytes.size) {
                    saveCoverIfImage(bytes.copyOfRange(start, end), coverOutputFile)
                } else null
            } else null
        } else null

        // Decompress text records (1..textRecordCount)
        val maxTextRecords = textRecordCount.coerceAtMost(numRecords - 1)
        val rawTextBytes = ByteArrayOutputStream()
        for (i in 1..maxTextRecords) {
            val start = recordOffsets[i]
            val end = if (i + 1 < numRecords) recordOffsets[i + 1] else bytes.size
            if (start < 0 || end <= start || end > bytes.size) continue

            val trimmedEnd = stripTrailingBytes(bytes, start, end, extraDataFlags)
            if (trimmedEnd <= start) continue

            if (compression == 1) {
                rawTextBytes.write(bytes, start, trimmedEnd - start)
            } else {
                val decompressed = decompressPalmDoc(bytes, start, trimmedEnd)
                rawTextBytes.write(decompressed)
            }
        }

        val fullMarkup = String(rawTextBytes.toByteArray(), charset)
        val rawChapters = splitMobiIntoChapters(fullMarkup)
        val (chapters, cleanupStats) = if (smartClean) {
            DocumentTextCleaner.cleanChapters(rawChapters)
        } else {
            rawChapters to CleanupStats()
        }

        if (chapters.isEmpty()) {
            throw IllegalArgumentException("Could not extract readable text from this MOBI file.")
        }

        val resolvedTitle = title
            .ifBlank { pdbName.replace('_', ' ').trim() }
            .ifBlank { TextCleaningUtils.cleanFileTitle(displayName) }

        val totalWords = chapters.sumOf { it.wordCount }
        return ParsedBook(
            title = resolvedTitle,
            author = author.ifBlank { "Unknown Author" },
            format = BookFormat.MOBI,
            coverImagePath = coverPath,
            chapters = chapters,
            totalWords = totalWords,
            estimatedDurationSec = TextCleaningUtils.estimateDurationSeconds(totalWords),
            fileSizeBytes = file.length(),
            cleanupStats = cleanupStats
        )
    }

    private fun stripTrailingBytes(data: ByteArray, start: Int, end: Int, flags: Int): Int {
        var currentEnd = end
        // Bit 1..15: variable-length trailing entries
        var flagBits = flags shr 1
        while (flagBits != 0 && currentEnd > start) {
            if ((flagBits and 1) != 0) {
                val size = readBackwardVarInt(data, start, currentEnd)
                currentEnd = (currentEnd - size).coerceAtLeast(start)
            }
            flagBits = flagBits shr 1
        }
        // Bit 0: multibyte overlap indicator
        if ((flags and 1) != 0 && currentEnd > start) {
            val overlap = (data[currentEnd - 1].toInt() and 0x03) + 1
            currentEnd = (currentEnd - overlap).coerceAtLeast(start)
        }
        return currentEnd
    }

    private fun readBackwardVarInt(data: ByteArray, start: Int, end: Int): Int {
        var value = 0
        var shift = 0
        var idx = end - 1
        var count = 0
        while (idx >= start && count < 4) {
            val b = data[idx].toInt() and 0xFF
            value = value or ((b and 0x7F) shl shift)
            shift += 7
            idx--
            count++
            if ((b and 0x80) != 0) break
        }
        return value.coerceIn(0, end - start)
    }

    private fun decompressPalmDoc(data: ByteArray, start: Int, end: Int): ByteArray {
        var buf = ByteArray(((end - start) * 2).coerceAtLeast(256))
        var len = 0

        fun ensureCapacity(extra: Int) {
            if (len + extra > buf.size) {
                val newCap = (buf.size * 2).coerceAtLeast(len + extra + 256)
                buf = buf.copyOf(newCap)
            }
        }

        var i = start
        while (i < end) {
            val b = data[i++].toInt() and 0xFF
            when {
                b == 0 -> {
                    ensureCapacity(1)
                    buf[len++] = 0
                }
                b in 1..8 -> {
                    val literalCount = b.coerceAtMost(end - i)
                    ensureCapacity(literalCount)
                    System.arraycopy(data, i, buf, len, literalCount)
                    len += literalCount
                    i += literalCount
                }
                b in 9..0x7F -> {
                    ensureCapacity(1)
                    buf[len++] = b.toByte()
                }
                b in 0xC0..0xFF -> {
                    ensureCapacity(2)
                    buf[len++] = ' '.code.toByte()
                    buf[len++] = (b xor 0x80).toByte()
                }
                else -> {
                    // 0x80..0xBF: 2-byte LZ77 distance-length pair
                    if (i >= end) break
                    val next = data[i++].toInt() and 0xFF
                    val combined = (b shl 8) or next
                    val distance = (combined shr 3) and 0x07FF
                    val copyLen = (combined and 0x07) + 3
                    if (distance in 1..len) {
                        ensureCapacity(copyLen)
                        for (k in 0 until copyLen) {
                            buf[len] = buf[len - distance]
                            len++
                        }
                    }
                }
            }
        }
        return buf.copyOf(len)
    }

    private fun splitMobiIntoChapters(markup: String): List<ParsedChapter> {
        val pageBreakRegex = Regex("<mbp:pagebreak\\s*/?>", RegexOption.IGNORE_CASE)
        val rawSections = if (pageBreakRegex.containsMatchIn(markup)) {
            markup.split(pageBreakRegex)
        } else {
            // Try splitting on <h1> or <h2> headings
            val headingSplit = markup.split(Regex("(?=<h[12][^>]*>)", RegexOption.IGNORE_CASE))
            if (headingSplit.size >= 2) headingSplit else listOf(markup)
        }

        val chapters = mutableListOf<ParsedChapter>()
        val headingRegex = Regex("<h[1-3][^>]*>([\\s\\S]*?)</h[1-3]>", RegexOption.IGNORE_CASE)

        for (section in rawSections) {
            val cleanText = TextCleaningUtils.htmlToCleanText(section)
            val words = TextCleaningUtils.countWords(cleanText)
            if (words < 8) continue

            val headingTitle = headingRegex.find(section)?.groupValues?.get(1)?.let {
                TextCleaningUtils.htmlToCleanText(it).replace("\n", " ").trim()
            }?.takeIf { it.length in 2..72 }

            // If a single section is very long (> 3500 words), split into readable parts
            if (words > 3500 && rawSections.size == 1) {
                val paragraphs = TextCleaningUtils.splitIntoParagraphs(cleanText, maxChunkChars = 1200)
                val partBuilder = StringBuilder()
                var partWords = 0
                var partIndex = 1
                for (para in paragraphs) {
                    partBuilder.append(para).append("\n\n")
                    partWords += TextCleaningUtils.countWords(para)
                    if (partWords >= 1600) {
                        chapters.add(
                            ParsedChapter(
                                index = chapters.size,
                                title = "Part $partIndex",
                                content = partBuilder.toString().trim(),
                                wordCount = partWords
                            )
                        )
                        partBuilder.clear()
                        partWords = 0
                        partIndex++
                    }
                }
                if (partWords > 0) {
                    chapters.add(
                        ParsedChapter(
                            index = chapters.size,
                            title = "Part $partIndex",
                            content = partBuilder.toString().trim(),
                            wordCount = partWords
                        )
                    )
                }
            } else {
                chapters.add(
                    ParsedChapter(
                        index = chapters.size,
                        title = headingTitle ?: "Chapter ${chapters.size + 1}",
                        content = cleanText,
                        wordCount = words
                    )
                )
            }
        }
        return chapters
    }

    private fun saveCoverIfImage(bytes: ByteArray, outputFile: File): String? {
        if (bytes.size < 16) return null
        val isJpeg = (bytes[0].toInt() and 0xFF) == 0xFF && (bytes[1].toInt() and 0xFF) == 0xD8
        val isPng = (bytes[0].toInt() and 0xFF) == 0x89 && bytes[1].toInt() == 0x50
        if (!isJpeg && !isPng) return null
        return try {
            outputFile.parentFile?.mkdirs()
            outputFile.writeBytes(bytes)
            outputFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }
}
