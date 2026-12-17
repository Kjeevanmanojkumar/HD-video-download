package com.example.adapters

import com.example.model.MediaStreamOption
import com.example.model.OutputFormat
import com.example.model.VideoQuality
import com.example.security.SecurityUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.net.URLDecoder

class DirectUrlAdapter(private val client: OkHttpClient) : SiteAdapter {
    override val id: String = "direct_http"
    override val displayName: String = "Direct Media HTTP"

    private val videoExtensions = setOf(
        "mp4", "mkv", "webm", "mov", "avi", "flv", "wmv", "mpeg", "mpg", "m4v", "ts", "3gp"
    )

    override fun canHandle(url: String): Boolean {
        val path = runCatching { URI(url.trim()).path?.lowercase() }.getOrNull() ?: return false
        val seg = path.substringAfterLast('/', "")
        val ext = seg.substringAfterLast('.', "")
        return ext in videoExtensions
    }

    override suspend fun resolve(url: String, sharePassword: String?): SiteResolutionResult =
        withContext(Dispatchers.IO) {
            val host = SecurityUtils.extractHost(url)
            val request = Request.Builder()
                .url(url)
                .head()
                .header("User-Agent", USER_AGENT)
                .build()

            val response = runCatching { client.newCall(request).execute() }.getOrElse { ex ->
                return@withContext SiteResolutionResult(
                    status = ResolutionStatus.FAILED,
                    adapterName = displayName,
                    sourceSite = host,
                    title = inferTitleFromUrl(url),
                    errorCode = "NETWORK_ERROR",
                    errorMessage = "Network error reaching $host: ${ex.localizedMessage ?: "connection failed"}",
                    technicalDetails = ex.stackTraceToString().take(800),
                )
            }

            response.use { resp ->
                if (!resp.isSuccessful && resp.code != 405) {
                    return@withContext mapHttpError(resp.code, host, url, displayName)
                }

                // If HEAD not allowed (405), probe with a tiny Range GET
                if (resp.code == 405) {
                    return@withContext probeWithRangeGet(url, host)
                }

                val contentType = resp.header("Content-Type")?.lowercase().orEmpty()
                if (contentType.contains("text/html")) {
                    return@withContext SiteResolutionResult(
                        status = ResolutionStatus.FAILED,
                        adapterName = displayName,
                        sourceSite = host,
                        title = inferTitleFromUrl(url),
                        errorCode = "HTML_RESPONSE",
                        errorMessage = "URL returned an HTML webpage instead of a direct video file.",
                        requiresBrowserFallback = true,
                    )
                }

                val contentLength = resp.header("Content-Length")?.toLongOrNull() ?: 0L
                val disposition = resp.header("Content-Disposition")
                val filename = parseDispositionFilename(disposition) ?: inferTitleFromUrl(url)
                val ext = filename.substringAfterLast('.', "mp4")
                val format = OutputFormat.fromExtension(ext)

                SiteResolutionResult(
                    status = ResolutionStatus.RESOLVED,
                    adapterName = displayName,
                    sourceSite = host,
                    title = filename,
                    protocol = StreamProtocol.DIRECT,
                    suggestedFormat = format,
                    options = listOf(
                        MediaStreamOption(
                            quality = VideoQuality.ORIGINAL,
                            streamUrl = resp.request.url.toString(),
                            format = format,
                            estimatedSizeBytes = contentLength,
                            labelOverride = "Original (${format.ext.uppercase()})",
                        )
                    ),
                )
            }
        }

    private fun probeWithRangeGet(url: String, host: String): SiteResolutionResult {
        val getReq = Request.Builder()
            .url(url)
            .get()
            .header("Range", "bytes=0-1023")
            .header("User-Agent", USER_AGENT)
            .build()
        val resp = runCatching { client.newCall(getReq).execute() }.getOrElse { ex ->
            return SiteResolutionResult(
                status = ResolutionStatus.FAILED,
                adapterName = displayName,
                sourceSite = host,
                title = inferTitleFromUrl(url),
                errorCode = "NETWORK_ERROR",
                errorMessage = "Unable to probe media headers: ${ex.localizedMessage}",
            )
        }
        return resp.use { r ->
            if (!r.isSuccessful && r.code != 206) {
                return@use mapHttpError(r.code, host, url, displayName)
            }
            val ct = r.header("Content-Type")?.lowercase().orEmpty()
            if (ct.contains("text/html")) {
                return@use SiteResolutionResult(
                    status = ResolutionStatus.FAILED,
                    adapterName = displayName,
                    sourceSite = host,
                    title = inferTitleFromUrl(url),
                    errorCode = "HTML_RESPONSE",
                    errorMessage = "Server responded with HTML instead of video media.",
                    requiresBrowserFallback = true,
                )
            }
            val contentRange = r.header("Content-Range")
            val totalBytes = contentRange?.substringAfterLast('/')?.toLongOrNull()
                ?: r.header("Content-Length")?.toLongOrNull()
                ?: 0L
            val filename = parseDispositionFilename(r.header("Content-Disposition")) ?: inferTitleFromUrl(url)
            val format = OutputFormat.fromExtension(filename.substringAfterLast('.', "mp4"))
            SiteResolutionResult(
                status = ResolutionStatus.RESOLVED,
                adapterName = displayName,
                sourceSite = host,
                title = filename,
                protocol = StreamProtocol.DIRECT,
                suggestedFormat = format,
                options = listOf(
                    MediaStreamOption(
                        quality = VideoQuality.ORIGINAL,
                        streamUrl = r.request.url.toString(),
                        format = format,
                        estimatedSizeBytes = totalBytes,
                    )
                ),
            )
        }
    }

    companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"

        fun inferTitleFromUrl(url: String): String {
            val seg = runCatching {
                URI(url.trim()).path?.substringAfterLast('/')
            }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: "video_${System.currentTimeMillis()}.mp4"
            return SecurityUtils.sanitizeFilename(seg)
        }

        fun parseDispositionFilename(header: String?): String? {
            if (header.isNullOrBlank()) return null
            val utfMatch = Regex("filename\\*=UTF-8''([^;]+)", RegexOption.IGNORE_CASE).find(header)
            if (utfMatch != null) {
                return SecurityUtils.sanitizeFilename(URLDecoder.decode(utfMatch.groupValues[1], "UTF-8"))
            }
            val plainMatch = Regex("filename=\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(header)
            return plainMatch?.groupValues?.getOrNull(1)?.let { SecurityUtils.sanitizeFilename(it) }
        }

        fun mapHttpError(code: Int, host: String, url: String, adapter: String): SiteResolutionResult {
            val (errCode, msg, browser) = when (code) {
                401 -> Triple("HTTP_401", "Authentication required by $host (HTTP 401).", true)
                403 -> Triple("HTTP_403", "Access forbidden by $host (HTTP 403). Signed URL may be expired or require authorized session.", true)
                404 -> Triple("HTTP_404", "Media not found or deleted on $host (HTTP 404).", false)
                410 -> Triple("HTTP_410", "Share link has expired on $host (HTTP 410).", false)
                429 -> Triple("HTTP_429", "Rate limit exceeded on $host (HTTP 429). Retry shortly.", false)
                else -> Triple("HTTP_$code", "Server $host returned HTTP $code.", code >= 400)
            }
            return SiteResolutionResult(
                status = if (code == 401 || code == 403) ResolutionStatus.AUTH_REQUIRED else ResolutionStatus.FAILED,
                adapterName = adapter,
                sourceSite = host,
                title = inferTitleFromUrl(url),
                errorCode = errCode,
                errorMessage = msg,
                requiresBrowserFallback = browser,
            )
        }
    }
}
