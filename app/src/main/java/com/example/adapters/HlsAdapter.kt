package com.example.adapters

import com.example.model.MediaStreamOption
import com.example.model.OutputFormat
import com.example.model.VideoQuality
import com.example.security.SecurityUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URL

class HlsAdapter(private val client: OkHttpClient) : SiteAdapter {
    override val id: String = "hls_m3u8"
    override val displayName: String = "HLS Stream (.m3u8)"

    override fun canHandle(url: String): Boolean {
        val clean = url.lowercase().substringBefore('?')
        return clean.endsWith(".m3u8") || url.lowercase().contains(".m3u8")
    }

    override suspend fun resolve(url: String, sharePassword: String?): SiteResolutionResult =
        withContext(Dispatchers.IO) {
            val host = SecurityUtils.extractHost(url)
            val req = Request.Builder().url(url).header("User-Agent", DirectUrlAdapter.USER_AGENT).build()
            val body = runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext DirectUrlAdapter.mapHttpError(resp.code, host, url, displayName)
                    }
                    resp.body?.string().orEmpty()
                }
            }.getOrElse { ex ->
                return@withContext SiteResolutionResult(
                    status = ResolutionStatus.FAILED,
                    adapterName = displayName,
                    sourceSite = host,
                    title = DirectUrlAdapter.inferTitleFromUrl(url),
                    errorCode = "HLS_FETCH_ERROR",
                    errorMessage = "Unable to fetch HLS playlist: ${ex.localizedMessage}",
                )
            }

            if (!body.contains("#EXTM3U")) {
                return@withContext SiteResolutionResult(
                    status = ResolutionStatus.FAILED,
                    adapterName = displayName,
                    sourceSite = host,
                    title = DirectUrlAdapter.inferTitleFromUrl(url),
                    errorCode = "INVALID_M3U8",
                    errorMessage = "Response is not a valid M3U8 playlist.",
                )
            }

            if (isDrmProtected(body)) {
                return@withContext SiteResolutionResult(
                    status = ResolutionStatus.DRM_PROTECTED,
                    adapterName = displayName,
                    sourceSite = host,
                    title = DirectUrlAdapter.inferTitleFromUrl(url),
                    errorCode = "DRM_PROTECTED",
                    errorMessage = "This HLS stream uses DRM or encrypted key protection and cannot be downloaded.",
                    requiresBrowserFallback = true,
                )
            }

            val options = parseMasterVariants(url, body)
            val durationMs = parseMediaDurationMs(body)

            val resolvedOptions = if (options.isNotEmpty()) {
                options
            } else {
                listOf(
                    MediaStreamOption(
                        quality = VideoQuality.BEST,
                        streamUrl = url,
                        format = OutputFormat.MP4,
                        labelOverride = "Best Available HLS",
                    )
                )
            }

            SiteResolutionResult(
                status = ResolutionStatus.RESOLVED,
                adapterName = displayName,
                sourceSite = host,
                title = DirectUrlAdapter.inferTitleFromUrl(url).substringBeforeLast('.') + ".mp4",
                durationMs = durationMs,
                protocol = StreamProtocol.HLS,
                suggestedFormat = OutputFormat.MP4,
                options = resolvedOptions,
            )
        }

    companion object {
        fun isDrmProtected(m3u8Text: String): Boolean {
            val upper = m3u8Text.uppercase()
            return upper.contains("#EXT-X-KEY:METHOD=SAMPLE-AES") ||
                upper.contains("SKD://") ||
                upper.contains("WIDEVINE") ||
                upper.contains("FAIRPLAY") ||
                (upper.contains("#EXT-X-KEY:METHOD=AES-128") && upper.contains("URI=\""))
        }

        fun parseMasterVariants(baseUrl: String, m3u8Text: String): List<MediaStreamOption> {
            val lines = m3u8Text.lines().map { it.trim() }
            val result = mutableListOf<MediaStreamOption>()
            var i = 0
            while (i < lines.size) {
                val line = lines[i]
                if (line.startsWith("#EXT-X-STREAM-INF:")) {
                    val attrs = line.removePrefix("#EXT-X-STREAM-INF:")
                    val resMatch = Regex("RESOLUTION=(\\d+)x(\\d+)").find(attrs)
                    val bwMatch = Regex("BANDWIDTH=(\\d+)").find(attrs)
                    val fpsMatch = Regex("FRAME-RATE=([\\d.]+)").find(attrs)
                    val width = resMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                    val height = resMatch?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
                    val bw = bwMatch?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                    val fps = fpsMatch?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.toInt() ?: 0

                    var nextIdx = i + 1
                    while (nextIdx < lines.size && (lines[nextIdx].isEmpty() || lines[nextIdx].startsWith("#"))) {
                        nextIdx++
                    }
                    if (nextIdx < lines.size) {
                        val variantUrl = resolveUrl(baseUrl, lines[nextIdx])
                        val quality = if (height > 0) VideoQuality.fromHeight(height) else VideoQuality.BEST
                        result.add(
                            MediaStreamOption(
                                quality = quality,
                                streamUrl = variantUrl,
                                format = OutputFormat.MP4,
                                width = width,
                                height = height,
                                fps = fps,
                                bitrateBps = bw,
                                labelOverride = if (height > 0) "${height}p" else "Stream (${bw / 1000} kbps)",
                            )
                        )
                    }
                    i = nextIdx
                }
                i++
            }
            return result.distinctBy { "${it.quality.name}_${it.height}" }.sortedByDescending { it.height }
        }

        fun parseMediaDurationMs(m3u8Text: String): Long {
            var totalSec = 0.0
            Regex("#EXTINF:([\\d.]+)").findAll(m3u8Text).forEach { match ->
                totalSec += match.groupValues[1].toDoubleOrNull() ?: 0.0
            }
            return (totalSec * 1000.0).toLong()
        }

        fun parseSegmentUrls(playlistUrl: String, m3u8Text: String): List<String> {
            return m3u8Text.lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .map { resolveUrl(playlistUrl, it) }
        }

        fun resolveUrl(baseUrl: String, relative: String): String {
            if (relative.startsWith("http://") || relative.startsWith("https://")) return relative
            return runCatching { URL(URL(baseUrl), relative).toString() }.getOrDefault(relative)
        }
    }
}
