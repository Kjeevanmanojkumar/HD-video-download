package com.example.engine

import com.example.adapters.DirectUrlAdapter
import com.example.model.VideoQuality
import com.example.security.SecurityUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

data class BatchUrlItem(
    val index: Int,
    val url: String,
    val normalizedUrl: String,
    val title: String,
    val sourceSite: String,
    val selectedQuality: VideoQuality,
    val isSelected: Boolean = true,
)

data class BatchImportResult(
    val totalLinesRead: Int,
    val validItems: List<BatchUrlItem>,
    val duplicateCount: Int,
    val invalidCount: Int,
)

object BatchImportProcessor {

    suspend fun parseText(
        rawText: String,
        existingNormalizedUrls: Set<String>,
        defaultQuality: VideoQuality,
        onProgress: (Int) -> Unit = {},
    ): BatchImportResult = withContext(Dispatchers.IO) {
        val lines = rawText.lineSequence()
        parseSequence(lines, existingNormalizedUrls, defaultQuality, onProgress)
    }

    suspend fun parseStream(
        inputStream: InputStream,
        existingNormalizedUrls: Set<String>,
        defaultQuality: VideoQuality,
        onProgress: (Int) -> Unit = {},
    ): BatchImportResult = withContext(Dispatchers.IO) {
        BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { reader ->
            parseSequence(reader.lineSequence(), existingNormalizedUrls, defaultQuality, onProgress)
        }
    }

    private fun parseSequence(
        lines: Sequence<String>,
        existingNormalizedUrls: Set<String>,
        defaultQuality: VideoQuality,
        onProgress: (Int) -> Unit,
    ): BatchImportResult {
        val seen = HashSet<String>(existingNormalizedUrls.size + 1024).apply {
            addAll(existingNormalizedUrls)
        }
        val items = ArrayList<BatchUrlItem>(256)
        var totalLines = 0
        var dupCount = 0
        var invalidCount = 0

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            val lowerTrimmed = trimmed.lowercase()
            if (totalLines == 0 && (lowerTrimmed == "url" || lowerTrimmed == "title,url" || lowerTrimmed == "url,title" || lowerTrimmed == "link")) {
                continue
            }
            totalLines++

            // Handle CSV rows by picking first cell or cell containing http
            val candidateUrl = if (trimmed.contains(',') && !trimmed.startsWith("http")) {
                trimmed.split(',').map { it.trim().trim('"') }
                    .firstOrNull { it.startsWith("http://") || it.startsWith("https://") }
                    ?: trimmed.substringBefore(',').trim().trim('"')
            } else {
                trimmed.trim('"')
            }

            if (!SecurityUtils.isValidWebUrl(candidateUrl)) {
                invalidCount++
                continue
            }

            val normalized = SecurityUtils.normalizeUrl(candidateUrl)
            if (!seen.add(normalized)) {
                dupCount++
                continue
            }

            val host = SecurityUtils.extractHost(candidateUrl)
            items.add(
                BatchUrlItem(
                    index = items.size + 1,
                    url = candidateUrl,
                    normalizedUrl = normalized,
                    title = DirectUrlAdapter.inferTitleFromUrl(candidateUrl),
                    sourceSite = host,
                    selectedQuality = defaultQuality,
                    isSelected = true,
                )
            )
            if (totalLines % 500 == 0) {
                onProgress(totalLines)
            }
        }
        onProgress(totalLines)
        return BatchImportResult(
            totalLinesRead = totalLines,
            validItems = items,
            duplicateCount = dupCount,
            invalidCount = invalidCount,
        )
    }
}
