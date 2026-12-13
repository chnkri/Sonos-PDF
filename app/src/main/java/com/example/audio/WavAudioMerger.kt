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
 */
object WavAudioMerger {

    private data class WavInfo(
        val sampleRate: Int,
        val numChannels: Int,
        val bitsPerSample: Int,
        val dataOffset: Int,
        val dataSize: Int
    )

    fun mergeWavFiles(
        inputFiles: List<File>,
        outputFile: File,
        pauseBetweenMs: Int = 260
    ): Long {
        val validFiles = inputFiles.filter { it.exists() && it.length() > 44 }
        if (validFiles.isEmpty()) return 0L

        val firstInfo = parseWavHeader(validFiles.first()) ?: return 0L
        val sampleRate = firstInfo.sampleRate
        val numChannels = firstInfo.numChannels
        val bitsPerSample = firstInfo.bitsPerSample
        val bytesPerSampleFrame = (numChannels * bitsPerSample) / 8
        val byteRate = sampleRate * bytesPerSampleFrame

        val silenceByteCount = if (pauseBetweenMs > 0) {
            ((sampleRate.toLong() * pauseBetweenMs) / 1000L).toInt() * bytesPerSampleFrame
        } else 0
        val silenceBytes = if (silenceByteCount > 0) ByteArray(silenceByteCount) else ByteArray(0)

        outputFile.parentFile?.mkdirs()
        var totalDataBytes = 0L

        BufferedOutputStream(FileOutputStream(outputFile)).use { out ->
            // Write placeholder 44-byte WAV header
            out.write(ByteArray(44))

            validFiles.forEachIndexed { idx, file ->
                val info = parseWavHeader(file) ?: return@forEachIndexed
                // Only merge matching audio format chunks
                if (info.sampleRate == sampleRate &&
                    info.numChannels == numChannels &&
                    info.bitsPerSample == bitsPerSample &&
                    info.dataSize > 0
                ) {
                    RandomAccessFile(file, "r").use { raf ->
                        raf.seek(info.dataOffset.toLong())
                        var remaining = info.dataSize
                        val buffer = ByteArray(16 * 1024)
                        while (remaining > 0) {
                            val toRead = remaining.coerceAtMost(buffer.size)
                            val read = raf.read(buffer, 0, toRead)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                            totalDataBytes += read
                            remaining -= read
                        }
                    }
                    if (idx < validFiles.lastIndex && silenceBytes.isNotEmpty()) {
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
            raf.seek(0)
            raf.write(header)
        }

        return if (byteRate > 0) (totalDataBytes * 1000L) / byteRate else 0L
    }

    fun getWavDurationMs(file: File): Long {
        if (!file.exists() || file.length() <= 44) return 0L
        val info = parseWavHeader(file) ?: return 0L
        val byteRate = info.sampleRate * info.numChannels * (info.bitsPerSample / 8)
        return if (byteRate > 0) (info.dataSize.toLong() * 1000L) / byteRate else 0L
    }

    private fun parseWavHeader(file: File): WavInfo? {
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val fileLen = raf.length().toInt()
                if (fileLen < 44) return null
                val headerSize = fileLen.coerceAtMost(4096)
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
                var dataOffset = -1
                var dataSize = 0

                while (pos + 8 <= bytes.size) {
                    val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
                    val chunkSize = buf.getInt(pos + 4)
                    if (chunkId == "fmt " && pos + 24 <= bytes.size) {
                        numChannels = buf.getShort(pos + 10).toInt() and 0xFFFF
                        sampleRate = buf.getInt(pos + 12)
                        bitsPerSample = buf.getShort(pos + 22).toInt() and 0xFFFF
                    } else if (chunkId == "data") {
                        dataOffset = pos + 8
                        dataSize = chunkSize.coerceAtMost(fileLen - dataOffset).coerceAtLeast(0)
                        break
                    }
                    val step = 8 + chunkSize + (chunkSize and 1)
                    if (step <= 8) break
                    pos += step
                }

                if (dataOffset < 0) return null
                WavInfo(sampleRate, numChannels, bitsPerSample, dataOffset, dataSize)
            }
        } catch (_: Exception) {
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
        val dataSizeInt = totalAudioBytes.coerceAtMost(Int.MAX_VALUE.toLong() - 36).toInt()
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
