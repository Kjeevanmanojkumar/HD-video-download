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
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

class TeraBoxAdapter(
    private val client: OkHttpClient,
    private val cookieVault: SecureCookieVault,
) : SiteAdapter {

    override val id: String = "terabox"
    override val displayName: String = "TeraBox Adapter"

    companion object {
        const val COOKIE_KEY = "terabox"

        val SUPPORTED_DOMAINS = setOf(
            "terabox.com",
            "teraboxapp.com",
            "1024tera.com",
            "1024terabox.com",
            "freeterabox.com",
            "terasharelink.com",
            "teraboxshare.com",
            "terafileshare.com",
            "terasharefile.com",
            "nephobox.com",
            "4funbox.com",
            "mirrobox.com",
        )

        fun isTeraBoxDomain(host: String): Boolean {
            val clean = host.lowercase().removePrefix("www.")
            return SUPPORTED_DOMAINS.any { clean == it || clean.endsWith(".$it") }
        }

        fun extractShareCode(url: String): String? {
            val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
            val queryPairs = uri.rawQuery.orEmpty().split('&')
            val surlParam = queryPairs.firstOrNull { it.startsWith("surl=") }
                ?.substringAfter('=')?.let { URLDecoder.decode(it, "UTF-8") }?.trim()
            if (!surlParam.isNullOrBlank()) return surlParam
            val segments = uri.rawPath.orEmpty().split('/').filter { it.isNotBlank() }
            val sIdx = segments.indexOf("s")
            if (sIdx >= 0 && sIdx + 1 < segments.size) {
                return segments[sIdx + 1].trim().takeIf { it.isNotBlank() }
            }
            return null
        }
    }

    override fun canHandle(url: String): Boolean {
        val host = SecurityUtils.extractHost(url)
        return isTeraBoxDomain(host)
    }

    override suspend fun resolve(url: String, sharePassword: String?): SiteResolutionResult =
        withContext(Dispatchers.IO) {
            val host = SecurityUtils.extractHost(url)
            if (!isTeraBoxDomain(host)) {
                return@withContext SiteResolutionResult(
                    status = ResolutionStatus.UNSUPPORTED,
                    adapterName = displayName,
                    sourceSite = host,
                    title = "Unsupported TeraBox host",
                    errorCode = "INVALID_DOMAIN",
                    errorMessage = "Domain '$host' is not a recognized TeraBox share domain.",
                )
            }

            // 1. Follow legitimate redirects to capture canonical URL and share code
            val pageReqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", DirectUrlAdapter.USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/json")

            val storedCookie = cookieVault.getSiteCookie(COOKIE_KEY)?.takeIf { it.isNotBlank() }
            if (storedCookie != null) {
                pageReqBuilder.header("Cookie", storedCookie)
            }

            val pageResp = runCatching { client.newCall(pageReqBuilder.build()).execute() }.getOrElse { ex ->
                return@withContext SiteResolutionResult(
                    status = ResolutionStatus.FAILED,
                    adapterName = displayName,
                    sourceSite = host,
                    title = "TeraBox Share",
                    errorCode = "NETWORK_ERROR",
                    errorMessage = "Network error reaching TeraBox ($host): ${ex.localizedMessage}",
                    requiresBrowserFallback = true,
                )
            }

            val finalUrl: String
            val htmlBody: String
            pageResp.use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext DirectUrlAdapter.mapHttpError(resp.code, host, url, displayName)
                }
                finalUrl = resp.request.url.toString()
                htmlBody = resp.body?.string().orEmpty()
            }

            val finalHost = SecurityUtils.extractHost(finalUrl)
            if (!isTeraBoxDomain(finalHost)) {
                return@withContext SiteResolutionResult(
                    status = ResolutionStatus.FAILED,
                    adapterName = displayName,
                    sourceSite = host,
                    title = "TeraBox Share",
                    errorCode = "UNTRUSTED_REDIRECT",
                    errorMessage = "Share link redirected outside verified TeraBox domains ($finalHost).",
                    requiresBrowserFallback = true,
                )
            }

            val shareCode = extractShareCode(finalUrl) ?: extractShareCode(url)
            if (shareCode == null) {
                return@withContext SiteResolutionResult(
                    status = ResolutionStatus.FAILED,
                    adapterName = displayName,
                    sourceSite = finalHost,
                    title = "TeraBox Link",
                    errorCode = "INVALID_SHARE_URL",
                    errorMessage = "Could not extract a valid TeraBox /s/ or ?surl= share identifier from this URL.",
                    requiresBrowserFallback = true,
                )
            }

            // Detect deleted / expired / password-protected messages from landing HTML
            val lowerHtml = htmlBody.lowercase()
            if (lowerHtml.contains("share has been canceled") ||
                lowerHtml.contains("file has expired") ||
                lowerHtml.contains("page does not exist")
            ) {
                return@withContext SiteResolutionResult(
                    status = ResolutionStatus.FAILED,
                    adapterName = displayName,
                    sourceSite = finalHost,
                    title = "Expired TeraBox Share ($shareCode)",
                    errorCode = "EXPIRED_OR_DELETED",
                    errorMessage = "This TeraBox share link has expired or the file was deleted by its owner.",
                )
            }

            val ogTitle = extractMetaContent(htmlBody, "og:title")
                ?: extractTitleTag(htmlBody)
                ?: "TeraBox_$shareCode.mp4"
            val ogImage = extractMetaContent(htmlBody, "og:image")

            // 2. Query TeraBox official share list endpoint on the canonical host
            val shortUrlParam = URLEncoder.encode(shareCode, "UTF-8")
            val apiUrl = "https://$finalHost/share/list?app_id=250528&shorturl=$shortUrlParam&root=1"
            val apiReqBuilder = Request.Builder()
                .url(apiUrl)
                .header("User-Agent", DirectUrlAdapter.USER_AGENT)
                .header("Referer", finalUrl)
                .header("Accept", "application/json")
            if (storedCookie != null) {
                apiReqBuilder.header("Cookie", storedCookie)
            }

            val apiJsonText = runCatching {
                client.newCall(apiReqBuilder.build()).execute().use { r ->
                    if (!r.isSuccessful) {
                        return@withContext DirectUrlAdapter.mapHttpError(r.code, finalHost, finalUrl, displayName)
                    }
                    r.body?.string().orEmpty()
                }
            }.getOrNull()

            if (apiJsonText.isNullOrBlank() || !apiJsonText.trimStart().startsWith("{")) {
                return@withContext SiteResolutionResult(
                    status = ResolutionStatus.AUTH_REQUIRED,
                    adapterName = displayName,
                    sourceSite = finalHost,
                    title = SecurityUtils.sanitizeFilename(ogTitle),
                    thumbnailUrl = ogImage,
                    errorCode = "SESSION_OR_CAPTCHA_REQUIRED",
                    errorMessage = "TeraBox requires an authorized browser verification or session cookie in Settings to list this share.",
                    requiresBrowserFallback = true,
                )
            }

            val json = runCatching { JSONObject(apiJsonText) }.getOrNull()
            val errno = json?.optInt("errno", -1) ?: -1
            if (errno != 0) {
                val errMsg = when (errno) {
                    -9 -> "Share password required or incorrect extraction code."
                    -1, 400141, 400142 -> "TeraBox verification or authorized session cookie required (errno=$errno)."
                    115, 117, -7 -> "Share link expired or deleted (errno=$errno)."
                    else -> "TeraBox API returned errno=$errno."
                }
                return@withContext SiteResolutionResult(
                    status = if (errno == -9 || errno == 400141 || errno == 400142) {
                        ResolutionStatus.AUTH_REQUIRED
                    } else {
                        ResolutionStatus.FAILED
                    },
                    adapterName = displayName,
                    sourceSite = finalHost,
                    title = SecurityUtils.sanitizeFilename(ogTitle),
                    thumbnailUrl = ogImage,
                    errorCode = "TERABOX_ERR_$errno",
                    errorMessage = errMsg,
                    requiresBrowserFallback = true,
                )
            }

            val list = json?.optJSONArray("list")
            if (list == null || list.length() == 0) {
                return@withContext SiteResolutionResult(
                    status = ResolutionStatus.FAILED,
                    adapterName = displayName,
                    sourceSite = finalHost,
                    title = SecurityUtils.sanitizeFilename(ogTitle),
                    thumbnailUrl = ogImage,
                    errorCode = "EMPTY_SHARE",
                    errorMessage = "No downloadable video files found inside this TeraBox share.",
                    requiresBrowserFallback = true,
                )
            }

            // Pick first video or file entry
            val item = list.optJSONObject(0) ?: JSONObject()
            val serverFilename = SecurityUtils.sanitizeFilename(
                item.optString("server_filename", ogTitle)
            )
            val fileSize = item.optLong("size", 0L)
            val thumb = item.optJSONObject("thumbs")?.optString("url3")?.takeIf { it.isNotBlank() } ?: ogImage
            val dlink = item.optString("dlink", "").takeIf { SecurityUtils.isValidWebUrl(it) }
            val isDir = item.optInt("isdir", 0) == 1

            if (isDir) {
                return@withContext SiteResolutionResult(
                    status = ResolutionStatus.PREVIEW_ONLY,
                    adapterName = displayName,
                    sourceSite = finalHost,
                    title = "$serverFilename (Shared Folder - ${list.length()} items)",
                    thumbnailUrl = thumb,
                    errorCode = "FOLDER_REQUIRES_BROWSER",
                    errorMessage = "Shared folder detected (${list.length()} entries). Open in browser or add individual file links with an authorized session cookie.",
                    requiresBrowserFallback = true,
                )
            }

            if (dlink != null) {
                val format = OutputFormat.fromExtension(serverFilename.substringAfterLast('.', "mp4"))
                return@withContext SiteResolutionResult(
                    status = ResolutionStatus.RESOLVED,
                    adapterName = displayName,
                    sourceSite = finalHost,
                    title = serverFilename,
                    thumbnailUrl = thumb,
                    protocol = StreamProtocol.DIRECT,
                    suggestedFormat = format,
                    options = listOf(
                        MediaStreamOption(
                            quality = VideoQuality.ORIGINAL,
                            streamUrl = dlink,
                            format = format,
                            estimatedSizeBytes = fileSize,
                            labelOverride = "Original (${format.ext.uppercase()})",
                        )
                    ),
                )
            }

            // Never fake a full download if TeraBox withheld dlink without an authorized session
            SiteResolutionResult(
                status = ResolutionStatus.AUTH_REQUIRED,
                adapterName = displayName,
                sourceSite = finalHost,
                title = serverFilename,
                thumbnailUrl = thumb,
                errorCode = "NO_DIRECT_DLINK",
                errorMessage = "Metadata retrieved ($serverFilename), but TeraBox requires an authorized session cookie or browser verification to unlock the direct download link.",
                requiresBrowserFallback = true,
            )
        }

    private fun extractMetaContent(html: String, property: String): String? {
        val regex = Regex(
            """<meta[^>]+(?:property|name)=["']$property["'][^>]+content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        )
        return regex.find(html)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun extractTitleTag(html: String): String? =
        Regex("<title[^>]*>([^<]+)</title>", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
}
