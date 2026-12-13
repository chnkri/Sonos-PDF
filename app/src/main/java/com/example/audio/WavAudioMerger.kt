package com.example.audio

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Merges multiple PCM WAV files synthesized by TextToSpeech into a single valid WAV audiobook file,
 * inserting natural silence pauses between paragraphs or chapters, and returns exact duration in ms.
 * Uses 64-bit Long offsets/sizes throughout and guards against the 32-bit RIFF WAV size ceiling.
 */
object WavAudioMerger {

    // Safe ceiling below 2 GiB signed 32-bit RIFF chunk limit so WAV headers are always valid
    const val MAX_WAV_DATA_BYTES = 1_900_000_000L

    private data class WavInfo(
        val sampleRate: Int,
        val numChannels: Int,
        val bitsPerSample: Int,
        val dataOffset: Long,
        val dataSize: Long
    )

    fun estimateMergedDataBytes(inputFiles: List<File>, pauseBetweenMs: Int = 260): Long {
        val validFiles = inputFiles.filter { it.exists() && it.length() > 44L }
        if (validFiles.isEmpty()) return 0L
        val firstInfo = parseWavHeader(validFiles.first()) ?: return 0L
        val bytesPerSampleFrame = ((firstInfo.numChannels * firstInfo.bitsPerSample) / 8).coerceAtLeast(1)
        val silenceBytes = if (pauseBetweenMs > 0) {
            ((firstInfo.sampleRate.toLong() * pauseBetweenMs) / 1000L) * bytesPerSampleFrame
        } else 0L

        var total = 0L
        validFiles.forEachIndexed { idx, file ->
            total += (file.length() - 44L).coerceAtLeast(0L)
            if (idx < validFiles.lastIndex) total += silenceBytes
        }
        return total
    }

    fun mergeWavFiles(
        inputFiles: List<File>,
        outputFile: File,
        pauseBetweenMs: Int = 260
    ): Long {
        val validFiles = inputFiles.filter { it.exists() && it.length() > 44L }
        if (validFiles.isEmpty()) return 0L

        val firstInfo = parseWavHeader(validFiles.first()) ?: return 0L
        val sampleRate = firstInfo.sampleRate
        val numChannels = firstInfo.numChannels
        val bitsPerSample = firstInfo.bitsPerSample
        val bytesPerSampleFrame = ((numChannels * bitsPerSample) / 8).coerceAtLeast(1)
        val byteRate = sampleRate.toLong() * bytesPerSampleFrame

        val silenceByteCount = if (pauseBetweenMs > 0) {
            (((sampleRate.toLong() * pauseBetweenMs) / 1000L) * bytesPerSampleFrame)
                .coerceAtMost(4L * 1024L * 1024L)
                .toInt()
        } else 0
        val silenceBytes = if (silenceByteCount > 0) ByteArray(silenceByteCount) else ByteArray(0)

        outputFile.parentFile?.mkdirs()
        var totalDataBytes = 0L

        BufferedOutputStream(FileOutputStream(outputFile), 64 * 1024).use { out ->
            // Write placeholder 44-byte WAV header
            out.write(ByteArray(44))
            val buffer = ByteArray(64 * 1024)

            for ((idx, file) in validFiles.withIndex()) {
                if (totalDataBytes >= MAX_WAV_DATA_BYTES) break
                val info = parseWavHeader(file) ?: continue
                // Only merge matching audio format chunks
                if (info.sampleRate == sampleRate &&
                    info.numChannels == numChannels &&
                    info.bitsPerSample == bitsPerSample &&
                    info.dataSize > 0L
                ) {
                    RandomAccessFile(file, "r").use { raf ->
                        raf.seek(info.dataOffset)
                        var remaining = minOf(info.dataSize, MAX_WAV_DATA_BYTES - totalDataBytes)
                        // Align remaining bytes to sample frame boundary
                        remaining -= (remaining % bytesPerSampleFrame)
                        while (remaining > 0L) {
                            val toRead = minOf(remaining, buffer.size.toLong()).toInt()
                            val read = raf.read(buffer, 0, toRead)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                            totalDataBytes += read
                            remaining -= read
                        }
                    }
                    if (idx < validFiles.lastIndex &&
                        silenceBytes.isNotEmpty() &&
                        totalDataBytes + silenceBytes.size <= MAX_WAV_DATA_BYTES
                    ) {
                        out.write(silenceBytes)
                        totalDataBytes += silenceBytes.size
                    }
                }
            }
            out.flush()
        }

        // Patch RIFF header with actual data size
        val header = buildWavHeader(
            totalAudioBytes = totalDataBytes,
            sampleRate = sampleRate,
            numChannels = numChannels,
            bitsPerSample = bitsPerSample
        )
        RandomAccessFile(outputFile, "rw").use { raf ->
            raf.seek(0L)
            raf.write(header)
        }

        return if (byteRate > 0L) (totalDataBytes * 1000L) / byteRate else 0L
    }

    fun getWavDurationMs(file: File): Long {
        if (!file.exists() || file.length() <= 44L) return 0L
        val info = parseWavHeader(file) ?: return 0L
        val byteRate = info.sampleRate.toLong() * info.numChannels * (info.bitsPerSample / 8)
        return if (byteRate > 0L) (info.dataSize * 1000L) / byteRate else 0L
    }

    private fun parseWavHeader(file: File): WavInfo? {
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val fileLen = raf.length()
                if (fileLen < 44L) return null
                val headerSize = minOf(fileLen, 4096L).toInt()
                val bytes = ByteArray(headerSize)
                raf.readFully(bytes)

                if (String(bytes, 0, 4, Charsets.US_ASCII) != "RIFF" ||
                    String(bytes, 8, 4, Charsets.US_ASCII) != "WAVE"
                ) {
                    return null
                }

                val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                var pos = 12
                var sampleRate = 22050
                var numChannels = 1
                var bitsPerSample = 16
                var dataOffset = -1L
                var dataSize = 0L

                while (pos + 8 <= bytes.size) {
                    val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
                    val chunkSizeUnsigned = buf.getInt(pos + 4).toLong() and 0xFFFFFFFFL
                    if (chunkId == "fmt " && pos + 24 <= bytes.size) {
                        numChannels = buf.getShort(pos + 10).toInt() and 0xFFFF
                        sampleRate = buf.getInt(pos + 12)
                        bitsPerSample = buf.getShort(pos + 22).toInt() and 0xFFFF
                    } else if (chunkId == "data") {
                        dataOffset = (pos + 8).toLong()
                        val available = (fileLen - dataOffset).coerceAtLeast(0L)
                        dataSize = minOf(chunkSizeUnsigned, available)
                        break
                    }
                    val stepLong = 8L + chunkSizeUnsigned + (chunkSizeUnsigned and 1L)
                    if (stepLong <= 8L || stepLong > Int.MAX_VALUE) break
                    pos += stepLong.toInt()
                }

                if (dataOffset < 0L) return null
                WavInfo(sampleRate, numChannels, bitsPerSample, dataOffset, dataSize)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun buildWavHeader(
        totalAudioBytes: Long,
        sampleRate: Int,
        numChannels: Int,
        bitsPerSample: Int
    ): ByteArray {
        val byteRate = sampleRate * numChannels * (bitsPerSample / 8)
        val blockAlign = (numChannels * (bitsPerSample / 8)).toShort()
        val dataSizeInt = totalAudioBytes.coerceAtMost(Int.MAX_VALUE.toLong() - 36L).toInt()
        val riffChunkSize = dataSizeInt + 36

        val buf = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(riffChunkSize)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16) // PCM fmt chunk size
        buf.putShort(1) // AudioFormat = 1 (PCM)
        buf.putShort(numChannels.toShort())
        buf.putInt(sampleRate)
        buf.putInt(byteRate)
        buf.putShort(blockAlign)
        buf.putShort(bitsPerSample.toShort())
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataSizeInt)
        return buf.array()
    }
}
