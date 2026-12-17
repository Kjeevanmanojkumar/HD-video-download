package com.example.adapters

import com.example.model.MediaStreamOption
import com.example.model.OutputFormat
import com.example.model.VideoQuality
import com.example.security.SecureCookieVault
import com.example.security.SecurityUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

class DiskWalaAdapter(
    private val client: OkHttpClient,
    private val cookieVault: SecureCookieVault,
) : SiteAdapter {

    override val id: String = "diskwala"
    override val displayName: String = "DiskWala Adapter"

    companion object {
        const val COOKIE_KEY = "diskwala"

        fun isDiskWalaDomain(host: String): Boolean {
            val clean = host.lowercase().removePrefix("www.")
            return clean == "diskwala.com" || clean.endsWith(".diskwala.com")
        }
    }

    override fun canHandle(url: String): Boolean {
        val host = SecurityUtils.extractHost(url)
        return isDiskWalaDomain(host)
    }

    override suspend fun resolve(url: String, sharePassword: String?): SiteResolutionResult =
        withContext(Dispatchers.IO) {
            val host = SecurityUtils.extractHost(url)
            if (!isDiskWalaDomain(host)) {
                return@withContext SiteResolutionResult(
                    status = ResolutionStatus.UNSUPPORTED,
                    adapterName = displayName,
                    sourceSite = host,
                    title = "Invalid DiskWala Domain",
                    errorCode = "INVALID_DOMAIN",
                    errorMessage = "Domain '$host' is not a recognized diskwala.com domain.",
                )
            }

            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", DirectUrlAdapter.USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/json")

            val storedCookie = cookieVault.getSiteCookie(COOKIE_KEY)?.takeIf { it.isNotBlank() }
            if (storedCookie != null) {
                reqBuilder.header("Cookie", storedCookie)
            }

            val resp = runCatching { client.newCall(reqBuilder.build()).execute() }.getOrElse { ex ->
                return@withContext SiteResolutionResult(
                    status = ResolutionStatus.FAILED,
                    adapterName = displayName,
                    sourceSite = host,
                    title = "DiskWala Share",
                    errorCode = "NETWORK_ERROR",
                    errorMessage = "Failed connecting to DiskWala: ${ex.localizedMessage}",
                    requiresBrowserFallback = true,
                )
            }

            resp.use { r ->
                if (!r.isSuccessful) {
                    return@withContext DirectUrlAdapter.mapHttpError(r.code, host, url, displayName)
                }

                val finalUrl = r.request.url.toString()
                val ct = r.header("Content-Type")?.lowercase().orEmpty()
                if (ct.startsWith("video/") || ct.startsWith("application/octet-stream")) {
                    val filename = DirectUrlAdapter.parseDispositionFilename(r.header("Content-Disposition"))
                        ?: DirectUrlAdapter.inferTitleFromUrl(finalUrl)
                    val format = OutputFormat.fromExtension(filename.substringAfterLast('.', "mp4"))
                    return@withContext SiteResolutionResult(
                        status = ResolutionStatus.RESOLVED,
                        adapterName = displayName,
                        sourceSite = host,
                        title = filename,
                        protocol = StreamProtocol.DIRECT,
                        suggestedFormat = format,
                        options = listOf(
                            MediaStreamOption(
                                quality = VideoQuality.ORIGINAL,
                                streamUrl = finalUrl,
                                format = format,
                                estimatedSizeBytes = r.header("Content-Length")?.toLongOrNull() ?: 0L,
                            )
                        ),
                    )
                }

                val html = r.body?.string().orEmpty()
                val lower = html.lowercase()
                if (lower.contains("not found") || lower.contains("expired") || lower.contains("removed")) {
                    return@withContext SiteResolutionResult(
                        status = ResolutionStatus.FAILED,
                        adapterName = displayName,
                        sourceSite = host,
                        title = "Expired DiskWala Link",
                        errorCode = "EXPIRED_OR_DELETED",
                        errorMessage = "DiskWala share link appears expired or deleted.",
                    )
                }

                val title = extractMeta(html, "og:title")
                    ?: extractTitle(html)
                    ?: "DiskWala_Video.mp4"
                val thumb = extractMeta(html, "og:image")
                val ogVideo = extractMeta(html, "og:video")
                    ?: extractMeta(html, "og:video:url")
                    ?: extractSourceVideo(html)

                if (ogVideo != null && SecurityUtils.isValidWebUrl(ogVideo)) {
                    val resolvedMedia = HlsAdapter.resolveUrl(finalUrl, ogVideo)
                    val isHls = resolvedMedia.contains(".m3u8", ignoreCase = true)
                    val format = OutputFormat.MP4
                    return@withContext SiteResolutionResult(
                        status = ResolutionStatus.RESOLVED,
                        adapterName = displayName,
                        sourceSite = host,
                        title = SecurityUtils.sanitizeFilename(title),
                        thumbnailUrl = thumb,
                        protocol = if (isHls) StreamProtocol.HLS else StreamProtocol.DIRECT,
                        suggestedFormat = format,
                        options = listOf(
                            MediaStreamOption(
                                quality = VideoQuality.ORIGINAL,
                                streamUrl = resolvedMedia,
                                format = format,
                            )
                        ),
                    )
                }

                // Honest fallback: DiskWala SPA/bot-protected pages require browser download
                SiteResolutionResult(
                    status = ResolutionStatus.UNSUPPORTED,
                    adapterName = displayName,
                    sourceSite = host,
                    title = SecurityUtils.sanitizeFilename(title),
                    thumbnailUrl = thumb,
                    errorCode = "NO_PUBLIC_STREAM_API",
                    errorMessage = "DiskWala does not expose a direct programmatic download URL for this page (client-rendered or verification-gated). Open the official DiskWala page in your browser.",
                    requiresBrowserFallback = true,
                )
            }
        }

    private fun extractMeta(html: String, prop: String): String? {
        val regex = Regex(
            """<meta[^>]+(?:property|name)=["']$prop["'][^>]+content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        )
        return regex.find(html)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun extractTitle(html: String): String? =
        Regex("<title[^>]*>([^<]+)</title>", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }

    private fun extractSourceVideo(html: String): String? =
        Regex("""<(?:video|source)[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
}
