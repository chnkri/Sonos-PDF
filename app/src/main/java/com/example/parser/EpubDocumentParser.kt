package com.example.parser

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.InputStream
import java.net.URLDecoder
import java.util.zip.ZipFile

class EpubDocumentParser {

    companion object {
        private const val MAX_COVER_BYTES = 6L * 1024L * 1024L
        private const val MAX_CHAPTER_HTML_CHARS = 4 * 1024 * 1024
    }

    private data class ManifestItem(
        val id: String,
        val href: String,
        val mediaType: String,
        val properties: String
    )

    fun parse(
        file: File,
        displayName: String,
        coverOutputFile: File,
        smartClean: Boolean = true,
        onProgress: ((String) -> Unit)? = null
    ): ParsedBook {
        ZipFile(file).use { zip ->
            onProgress?.invoke("Reading EPUB package...")
            val opfPath = findOpfPath(zip)
                ?: throw IllegalArgumentException("Invalid EPUB file: missing container.xml or OPF package.")
            val opfDir = opfPath.substringBeforeLast('/', "")
            val opfEntry = findZipEntry(zip, opfPath)
                ?: throw IllegalArgumentException("Invalid EPUB file: package file not found.")

            var title = ""
            var author = ""
            var coverMetaId: String? = null
            var ncxHref: String? = null
            val manifest = mutableMapOf<String, ManifestItem>()
            val spineIds = mutableListOf<String>()

            zip.getInputStream(opfEntry).use { stream ->
                val parser = createXmlParser(stream)
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG) {
                        val tag = parser.name.substringAfter(':').lowercase()
                        when (tag) {
                            "title" -> {
                                val text = safeNextText(parser).trim()
                                if (title.isBlank() && text.isNotBlank()) title = text
                            }
                            "creator" -> {
                                val text = safeNextText(parser).trim()
                                if (author.isBlank() && text.isNotBlank()) author = text
                            }
                            "meta" -> {
                                val nameAttr = parser.getAttributeValue(null, "name")
                                val contentAttr = parser.getAttributeValue(null, "content")
                                if (nameAttr.equals("cover", ignoreCase = true) && !contentAttr.isNullOrBlank()) {
                                    coverMetaId = contentAttr.trim()
                                }
                            }
                            "item" -> {
                                val id = parser.getAttributeValue(null, "id").orEmpty()
                                val href = parser.getAttributeValue(null, "href").orEmpty()
                                val mediaType = parser.getAttributeValue(null, "media-type").orEmpty()
                                val properties = parser.getAttributeValue(null, "properties").orEmpty()
                                if (id.isNotBlank() && href.isNotBlank()) {
                                    manifest[id] = ManifestItem(id, href, mediaType, properties)
                                    if (mediaType.equals("application/x-dtbncx+xml", ignoreCase = true)) {
                                        ncxHref = href
                                    }
                                }
                            }
                            "itemref" -> {
                                val idref = parser.getAttributeValue(null, "idref").orEmpty()
                                val linear = parser.getAttributeValue(null, "linear")
                                if (idref.isNotBlank() && !linear.equals("no", ignoreCase = true)) {
                                    spineIds.add(idref)
                                }
                            }
                        }
                    }
                    event = parser.next()
                }
            }

            // Parse optional TOC labels from NCX
            val tocTitles = ncxHref?.let { parseNcxTitles(zip, resolveRelativePath(opfDir, it)) } ?: emptyMap()

            // Extract embedded cover image if present
            val coverItem = manifest.values.firstOrNull {
                it.properties.contains("cover-image", ignoreCase = true)
            } ?: coverMetaId?.let { manifest[it] }
                ?: manifest.values.firstOrNull {
                    it.mediaType.startsWith("image/") &&
                        (it.id.contains("cover", ignoreCase = true) || it.href.contains("cover", ignoreCase = true))
                }

            val coverPath = coverItem?.let { item ->
                val fullCoverPath = resolveRelativePath(opfDir, item.href)
                extractCoverImage(zip, fullCoverPath, coverOutputFile)
            }

            // Extract chapters in spine order
            val rawChapters = mutableListOf<ParsedChapter>()
            val spineItems = if (spineIds.isNotEmpty()) {
                spineIds.mapNotNull { manifest[it] }
            } else {
                manifest.values.filter {
                    it.mediaType.contains("html", ignoreCase = true) ||
                        it.href.endsWith(".xhtml", ignoreCase = true) ||
                        it.href.endsWith(".html", ignoreCase = true)
                }
            }

            for ((spineIdx, item) in spineItems.withIndex()) {
                if (spineIdx == 0 || spineIdx == spineItems.lastIndex || spineIdx % 10 == 0) {
                    onProgress?.invoke("Extracting chapter ${spineIdx + 1} of ${spineItems.size}...")
                }
                val fullPath = resolveRelativePath(opfDir, item.href)
                val entry = findZipEntry(zip, fullPath) ?: continue
                val rawHtml = readBoundedText(zip.getInputStream(entry), MAX_CHAPTER_HTML_CHARS)
                val cleanText = TextCleaningUtils.htmlToCleanText(rawHtml)
                val wordCount = TextCleaningUtils.countWords(cleanText)
                if (wordCount < 5) continue

                val normalizedHref = normalizePathKey(item.href)
                val chapterTitle = tocTitles[normalizedHref]
                    ?: extractHtmlHeading(rawHtml)
                    ?: "Chapter ${rawChapters.size + 1}"

                rawChapters.add(
                    ParsedChapter(
                        index = rawChapters.size,
                        title = chapterTitle.take(80),
                        content = cleanText,
                        wordCount = wordCount
                    )
                )
            }

            onProgress?.invoke("Cleaning watermarks & study clutter...")
            val (cleanedChapters, cleanupStats) = if (smartClean) {
                DocumentTextCleaner.cleanChapters(rawChapters)
            } else {
                rawChapters to CleanupStats()
            }

            // Enforce safe chapter bounds so oversized single-file EPUBs never trigger CursorWindow crashes
            val bounded = mutableListOf<ParsedChapter>()
            for (ch in cleanedChapters) {
                bounded.addAll(
                    TextCleaningUtils.splitOversizedChapter(
                        title = ch.title,
                        content = ch.content,
                        startIndex = bounded.size
                    )
                )
            }
            val finalChapters = bounded.mapIndexed { idx, ch -> ch.copy(index = idx) }

            if (finalChapters.isEmpty()) {
                throw IllegalArgumentException("Could not extract readable chapters from this EPUB file.")
            }

            val totalWords = finalChapters.sumOf { it.wordCount }
            return ParsedBook(
                title = title.ifBlank { TextCleaningUtils.cleanFileTitle(displayName) },
                author = author.ifBlank { "Unknown Author" },
                format = BookFormat.EPUB,
                coverImagePath = coverPath,
                chapters = finalChapters,
                totalWords = totalWords,
                estimatedDurationSec = TextCleaningUtils.estimateDurationSeconds(totalWords),
                fileSizeBytes = file.length(),
                cleanupStats = cleanupStats
            )
        }
    }

    private fun readBoundedText(stream: InputStream, maxChars: Int): String {
        stream.bufferedReader(Charsets.UTF_8).use { reader ->
            val sb = StringBuilder(8192)
            val buf = CharArray(8192)
            while (sb.length < maxChars) {
                val read = reader.read(buf, 0, minOf(buf.size, maxChars - sb.length))
                if (read <= 0) break
                sb.append(buf, 0, read)
            }
            return sb.toString()
        }
    }

    private fun findOpfPath(zip: ZipFile): String? {
        val containerEntry = findZipEntry(zip, "META-INF/container.xml")
        if (containerEntry != null) {
            zip.getInputStream(containerEntry).use { stream ->
                val parser = createXmlParser(stream)
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG && parser.name.substringAfter(':') == "rootfile") {
                        val fullPath = parser.getAttributeValue(null, "full-path")
                        if (!fullPath.isNullOrBlank()) return fullPath
                    }
                    event = parser.next()
                }
            }
        }
        val entries = zip.entries()
        while (entries.hasMoreElements()) {
            val e = entries.nextElement()
            if (e.name.endsWith(".opf", ignoreCase = true)) return e.name
        }
        return null
    }

    private fun parseNcxTitles(zip: ZipFile, ncxPath: String): Map<String, String> {
        val entry = findZipEntry(zip, ncxPath) ?: return emptyMap()
        val result = mutableMapOf<String, String>()
        try {
            zip.getInputStream(entry).use { stream ->
                val parser = createXmlParser(stream)
                var currentLabel = ""
                var inNavLabel = false
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            val tag = parser.name.substringAfter(':').lowercase()
                            when (tag) {
                                "navlabel" -> inNavLabel = true
                                "text" -> if (inNavLabel) {
                                    currentLabel = safeNextText(parser).trim()
                                }
                                "content" -> {
                                    val src = parser.getAttributeValue(null, "src").orEmpty()
                                    val cleanSrc = normalizePathKey(src.substringBefore('#'))
                                    if (cleanSrc.isNotBlank() && currentLabel.isNotBlank() && !result.containsKey(cleanSrc)) {
                                        result[cleanSrc] = currentLabel
                                    }
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            if (parser.name.substringAfter(':').equals("navlabel", ignoreCase = true)) {
                                inNavLabel = false
                            }
                        }
                    }
                    event = parser.next()
                }
            }
        } catch (_: Exception) {
            // Optional metadata
        }
        return result
    }

    private fun extractHtmlHeading(html: String): String? {
        val headingRegex = Regex("<h[1-3][^>]*>([\\s\\S]*?)</h[1-3]>", RegexOption.IGNORE_CASE)
        val match = headingRegex.find(html.take(4000)) ?: return null
        val cleaned = TextCleaningUtils.htmlToCleanText(match.groupValues[1])
            .replace("\n", " ")
            .trim()
        return cleaned.takeIf { it.length in 2..80 }
    }

    private fun extractCoverImage(zip: ZipFile, path: String, outputFile: File): String? {
        val entry = findZipEntry(zip, path) ?: return null
        if (entry.size > MAX_COVER_BYTES) return null
        return try {
            outputFile.parentFile?.mkdirs()
            zip.getInputStream(entry).use { input ->
                outputFile.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var copied = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        copied += read
                        if (copied > MAX_COVER_BYTES) {
                            outputFile.delete()
                            return null
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }
            if (outputFile.length() > 0) outputFile.absolutePath else null
        } catch (_: Throwable) {
            null
        }
    }

    private fun findZipEntry(zip: ZipFile, path: String) =
        zip.getEntry(path)
            ?: zip.getEntry(path.removePrefix("/"))
            ?: run {
                val decoded = runCatching { URLDecoder.decode(path, "UTF-8") }.getOrDefault(path)
                zip.getEntry(decoded) ?: zip.getEntry(decoded.removePrefix("/"))
            }

    private fun resolveRelativePath(baseDir: String, href: String): String {
        val cleanHref = href.substringBefore('#')
        val combined = if (baseDir.isBlank()) cleanHref else "$baseDir/$cleanHref"
        val stack = ArrayDeque<String>()
        for (segment in combined.split('/')) {
            when {
                segment.isEmpty() || segment == "." -> Unit
                segment == ".." -> if (stack.isNotEmpty()) stack.removeLast()
                else -> stack.addLast(segment)
            }
        }
        return stack.joinToString("/")
    }

    private fun normalizePathKey(href: String): String {
        val decoded = runCatching { URLDecoder.decode(href, "UTF-8") }.getOrDefault(href)
        return decoded.substringAfterLast('/').lowercase()
    }

    private fun createXmlParser(stream: InputStream): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = true
        }
        return factory.newPullParser().apply {
            setInput(stream, null)
        }
    }

    private fun safeNextText(parser: XmlPullParser): String {
        return try {
            parser.nextText().orEmpty()
        } catch (_: Exception) {
            ""
        }
    }
}
