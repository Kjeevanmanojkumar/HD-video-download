package com.example.adapters

import android.net.Uri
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

class CloudAndPlatformAdapter(private val client: OkHttpClient) : SiteAdapter {
    override val id: String = "cloud_and_web"
    override val displayName: String = "Cloud & Web Platform Adapter"

    override fun canHandle(url: String): Boolean = SecurityUtils.isValidWebUrl(url)

    override suspend fun resolve(url: String, sharePassword: String?): SiteResolutionResult =
        withContext(Dispatchers.IO) {
            val host = SecurityUtils.extractHost(url)
            when {
                host.contains("drive.google.com") -> resolveGoogleDrive(url, host)
                host.contains("dropbox.com") -> resolveDropbox(url, host)
                host.contains("archive.org") -> resolveInternetArchive(url, host)
                host.contains("reddit.com") || host.contains("redd.it") -> resolveReddit(url, host)
                host.contains("vimeo.com") -> resolveVimeo(url, host)
                host.contains("youtube.com") || host == "youtu.be" -> resolveYouTubeMetadataOnly(url, host)
                else -> resolveGenericOpenGraph(url, host)
            }
        }

    private suspend fun resolveGoogleDrive(url: String, host: String): SiteResolutionResult {
        val fileId = Regex("/file/d/([a-zA-Z0-9_-]+)").find(url)?.groupValues?.getOrNull(1)
            ?: Uri.parse(url).getQueryParameter("id")
        if (fileId.isNullOrBlank()) {
            return SiteResolutionResult(
                status = ResolutionStatus.FAILED,
                adapterName = "Google Drive",
                sourceSite = host,
                title = "Google Drive Link",
                errorCode = "INVALID_DRIVE_ID",
                errorMessage = "Could not locate Google Drive file ID in URL.",
                requiresBrowserFallback = true,
            )
        }
        val exportUrl = "https://drive.google.com/uc?export=download&id=$fileId"
        val req = Request.Builder().url(exportUrl).header("User-Agent", DirectUrlAdapter.USER_AGENT).build()
        val resp = runCatching { client.newCall(req).execute() }.getOrElse { ex ->
            return SiteResolutionResult(
                status = ResolutionStatus.FAILED,
                adapterName = "Google Drive",
                sourceSite = host,
                title = "GoogleDrive_$fileId.mp4",
                errorCode = "NETWORK_ERROR",
                errorMessage = "Google Drive error: ${ex.localizedMessage}",
            )
        }
        return resp.use { r ->
            if (!r.isSuccessful) {
                return@use DirectUrlAdapter.mapHttpError(r.code, host, url, "Google Drive")
            }
            val ct = r.header("Content-Type")?.lowercase().orEmpty()
            if (!ct.contains("text/html")) {
                val filename = DirectUrlAdapter.parseDispositionFilename(r.header("Content-Disposition"))
                    ?: "GoogleDrive_$fileId.mp4"
                val format = OutputFormat.fromExtension(filename.substringAfterLast('.', "mp4"))
                return@use SiteResolutionResult(
                    status = ResolutionStatus.RESOLVED,
                    adapterName = "Google Drive",
                    sourceSite = host,
                    title = filename,
                    protocol = StreamProtocol.DIRECT,
                    suggestedFormat = format,
                    options = listOf(
                        MediaStreamOption(
                            quality = VideoQuality.ORIGINAL,
                            streamUrl = r.request.url.toString(),
                            format = format,
                            estimatedSizeBytes = r.header("Content-Length")?.toLongOrNull() ?: 0L,
                        )
                    ),
                )
            }
            val html = r.body?.string().orEmpty()
            val confirmToken = Regex("confirm=([a-zA-Z0-9_-]+)").find(html)?.groupValues?.getOrNull(1)
            if (confirmToken != null) {
                val confirmedUrl = "https://drive.usercontent.google.com/download?id=$fileId&export=download&confirm=$confirmToken"
                return@use SiteResolutionResult(
                    status = ResolutionStatus.RESOLVED,
                    adapterName = "Google Drive",
                    sourceSite = host,
                    title = "GoogleDrive_$fileId.mp4",
                    protocol = StreamProtocol.DIRECT,
                    suggestedFormat = OutputFormat.MP4,
                    options = listOf(
                        MediaStreamOption(quality = VideoQuality.ORIGINAL, streamUrl = confirmedUrl, format = OutputFormat.MP4)
                    ),
                )
            }
            SiteResolutionResult(
                status = ResolutionStatus.AUTH_REQUIRED,
                adapterName = "Google Drive",
                sourceSite = host,
                title = "GoogleDrive_$fileId",
                errorCode = "DRIVE_ACCESS_REQUIRED",
                errorMessage = "This Google Drive file is private or requires browser confirmation.",
                requiresBrowserFallback = true,
            )
        }
    }

    private suspend fun resolveDropbox(url: String, host: String): SiteResolutionResult {
        val uri = Uri.parse(url)
        val builder = uri.buildUpon().clearQuery()
        uri.queryParameterNames.filter { it != "dl" }.forEach { key ->
            uri.getQueryParameter(key)?.let { builder.appendQueryParameter(key, it) }
        }
        builder.appendQueryParameter("dl", "1")
        val directUrl = builder.build().toString()
        return DirectUrlAdapter(client).resolve(directUrl)
    }

    private suspend fun resolveInternetArchive(url: String, host: String): SiteResolutionResult {
        val identifier = Regex("/(?:details|download)/([^/?#]+)").find(url)?.groupValues?.getOrNull(1)
            ?: return resolveGenericOpenGraph(url, host)
        val metaUrl = "https://archive.org/metadata/$identifier"
        val req = Request.Builder().url(metaUrl).header("User-Agent", DirectUrlAdapter.USER_AGENT).build()
        val jsonStr = runCatching {
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return resolveGenericOpenGraph(url, host)
                r.body?.string().orEmpty()
            }
        }.getOrElse { return resolveGenericOpenGraph(url, host) }

        val json = runCatching { JSONObject(jsonStr) }.getOrNull() ?: return resolveGenericOpenGraph(url, host)
        val title = json.optJSONObject("metadata")?.optString("title").orEmpty().ifBlank { identifier }
        val files = json.optJSONArray("files") ?: return resolveGenericOpenGraph(url, host)
        val options = mutableListOf<MediaStreamOption>()
        for (i in 0 until files.length()) {
            val f = files.optJSONObject(i) ?: continue
            val name = f.optString("name")
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext in setOf("mp4", "mkv", "webm", "mov")) {
                val height = f.optString("height").toIntOrNull() ?: 0
                val width = f.optString("width").toIntOrNull() ?: 0
                val size = f.optString("size").toLongOrNull() ?: 0L
                val q = if (height > 0) VideoQuality.fromHeight(height) else VideoQuality.ORIGINAL
                val format = OutputFormat.fromExtension(ext)
                options.add(
                    MediaStreamOption(
                        quality = q,
                        streamUrl = "https://archive.org/download/$identifier/${Uri.encode(name)}",
                        format = format,
                        width = width,
                        height = height,
                        estimatedSizeBytes = size,
                    )
                )
            }
        }
        if (options.isEmpty()) return resolveGenericOpenGraph(url, host)
        return SiteResolutionResult(
            status = ResolutionStatus.RESOLVED,
            adapterName = "Internet Archive",
            sourceSite = host,
            title = SecurityUtils.sanitizeFilename(title, options.first().format.ext),
            thumbnailUrl = "https://archive.org/services/img/$identifier",
            protocol = StreamProtocol.DIRECT,
            suggestedFormat = options.first().format,
            options = options.sortedByDescending { it.height },
        )
    }

    private suspend fun resolveReddit(url: String, host: String): SiteResolutionResult {
        val cleanJsonUrl = url.substringBefore('?').trimEnd('/') + ".json"
        val req = Request.Builder().url(cleanJsonUrl).header("User-Agent", "UniversalHDDownloader/1.0").build()
        val body = runCatching {
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return resolveGenericOpenGraph(url, host)
                r.body?.string().orEmpty()
            }
        }.getOrElse { return resolveGenericOpenGraph(url, host) }

        val post = runCatching {
            org.json.JSONArray(body).optJSONObject(0)
                ?.optJSONObject("data")?.optJSONArray("children")
                ?.optJSONObject(0)?.optJSONObject("data")
        }.getOrNull() ?: return resolveGenericOpenGraph(url, host)

        val title = post.optString("title", "Reddit_Video")
        val thumb = post.optString("thumbnail").takeIf { it.startsWith("http") }
        val redditVideo = post.optJSONObject("secure_media")?.optJSONObject("reddit_video")
            ?: post.optJSONObject("media")?.optJSONObject("reddit_video")

        val hlsUrl = redditVideo?.optString("hls_url")?.takeIf { it.isNotBlank() }
        val fallbackUrl = redditVideo?.optString("fallback_url")?.takeIf { it.isNotBlank() }
        val height = redditVideo?.optInt("height", 0) ?: 0
        val width = redditVideo?.optInt("width", 0) ?: 0
        val durationMs = (redditVideo?.optLong("duration", 0L) ?: 0L) * 1000L

        if (hlsUrl != null) {
            return HlsAdapter(client).resolve(hlsUrl).copy(
                adapterName = "Reddit Video",
                sourceSite = host,
                title = SecurityUtils.sanitizeFilename(title, "mp4"),
                thumbnailUrl = thumb,
                durationMs = durationMs,
            )
        }
        if (fallbackUrl != null) {
            val audioGuess = fallbackUrl.substringBeforeLast('/') + "/DASH_audio.mp4"
            return SiteResolutionResult(
                status = ResolutionStatus.RESOLVED,
                adapterName = "Reddit Video",
                sourceSite = host,
                title = SecurityUtils.sanitizeFilename(title, "mp4"),
                thumbnailUrl = thumb,
                durationMs = durationMs,
                protocol = StreamProtocol.DIRECT,
                suggestedFormat = OutputFormat.MP4,
                options = listOf(
                    MediaStreamOption(
                        quality = VideoQuality.fromHeight(height),
                        streamUrl = fallbackUrl,
                        audioStreamUrl = audioGuess,
                        format = OutputFormat.MP4,
                        width = width,
                        height = height,
                    )
                ),
            )
        }
        return resolveGenericOpenGraph(url, host)
    }

    private suspend fun resolveVimeo(url: String, host: String): SiteResolutionResult {
        val oembedUrl = "https://vimeo.com/api/oembed.json?url=${Uri.encode(url)}"
        val req = Request.Builder().url(oembedUrl).header("User-Agent", DirectUrlAdapter.USER_AGENT).build()
        val json = runCatching {
            client.newCall(req).execute().use { r ->
                if (r.isSuccessful) JSONObject(r.body?.string().orEmpty()) else null
            }
        }.getOrNull()
        val ogRes = resolveGenericOpenGraph(url, host)
        if (ogRes.status == ResolutionStatus.RESOLVED) return ogRes
        return SiteResolutionResult(
            status = ResolutionStatus.AUTH_REQUIRED,
            adapterName = "Vimeo",
            sourceSite = host,
            title = SecurityUtils.sanitizeFilename(json?.optString("title") ?: ogRes.title),
            thumbnailUrl = json?.optString("thumbnail_url") ?: ogRes.thumbnailUrl,
            durationMs = (json?.optLong("duration", 0L) ?: 0L) * 1000L,
            errorCode = "VIMEO_RESTRICTED_STREAM",
            errorMessage = "Vimeo metadata retrieved, but this video has no unauthenticated progressive stream. Open in official browser.",
            requiresBrowserFallback = true,
        )
    }

    private suspend fun resolveYouTubeMetadataOnly(url: String, host: String): SiteResolutionResult {
        val oembedUrl = "https://www.youtube.com/oembed?url=${Uri.encode(url)}&format=json"
        val req = Request.Builder().url(oembedUrl).header("User-Agent", DirectUrlAdapter.USER_AGENT).build()
        val json = runCatching {
            client.newCall(req).execute().use { r ->
                if (r.isSuccessful) JSONObject(r.body?.string().orEmpty()) else null
            }
        }.getOrNull()
        val title = json?.optString("title")?.takeIf { it.isNotBlank() } ?: "YouTube Video"
        val thumb = json?.optString("thumbnail_url")?.takeIf { it.isNotBlank() }
        return SiteResolutionResult(
            status = ResolutionStatus.UNSUPPORTED,
            adapterName = "YouTube",
            sourceSite = host,
            title = SecurityUtils.sanitizeFilename(title),
            thumbnailUrl = thumb,
            errorCode = "PLATFORM_RESTRICTED",
            errorMessage = "YouTube streams require encrypted signature/cipher evaluation or Premium authorization, which this app does not bypass. Open in official YouTube/browser.",
            requiresBrowserFallback = true,
        )
    }

    private suspend fun resolveGenericOpenGraph(url: String, host: String): SiteResolutionResult {
        val req = Request.Builder().url(url).header("User-Agent", DirectUrlAdapter.USER_AGENT).build()
        val resp = runCatching { client.newCall(req).execute() }.getOrElse { ex ->
            return SiteResolutionResult(
                status = ResolutionStatus.FAILED,
                adapterName = displayName,
                sourceSite = host,
                title = DirectUrlAdapter.inferTitleFromUrl(url),
                errorCode = "NETWORK_ERROR",
                errorMessage = "Connection failed for $host: ${ex.localizedMessage}",
                requiresBrowserFallback = true,
            )
        }
        return resp.use { r ->
            if (!r.isSuccessful) {
                return@use DirectUrlAdapter.mapHttpError(r.code, host, url, displayName)
            }
            val ct = r.header("Content-Type")?.lowercase().orEmpty()
            if (ct.startsWith("video/") || ct.contains("mpegurl") || ct.contains("dash+xml")) {
                return@use when {
                    ct.contains("mpegurl") -> HlsAdapter(client).resolve(r.request.url.toString())
                    ct.contains("dash+xml") -> DashAdapter(client).resolve(r.request.url.toString())
                    else -> DirectUrlAdapter(client).resolve(r.request.url.toString())
                }
            }
            val html = r.body?.string().orEmpty()
            val title = extractMeta(html, "og:title")
                ?: Regex("<title[^>]*>([^<]+)</title>", RegexOption.IGNORE_CASE)
                    .find(html)?.groupValues?.getOrNull(1)?.trim()
                ?: DirectUrlAdapter.inferTitleFromUrl(url)
            val thumb = extractMeta(html, "og:image")
            val mediaUrl = extractMeta(html, "og:video:secure_url")
                ?: extractMeta(html, "og:video")
                ?: extractMeta(html, "twitter:player:stream")
                ?: Regex("""<video[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(html)?.groupValues?.getOrNull(1)
                ?: Regex("""<source[^>]+src=["']([^"']+\.(?:mp4|m3u8|webm)[^"']*)["']""", RegexOption.IGNORE_CASE)
                    .find(html)?.groupValues?.getOrNull(1)

            if (!mediaUrl.isNullOrBlank()) {
                val resolved = HlsAdapter.resolveUrl(r.request.url.toString(), mediaUrl)
                if (SecurityUtils.isValidWebUrl(resolved)) {
                    val isHls = resolved.contains(".m3u8", ignoreCase = true)
                    val isDash = resolved.contains(".mpd", ignoreCase = true)
                    return@use when {
                        isHls -> HlsAdapter(client).resolve(resolved).copy(
                            title = SecurityUtils.sanitizeFilename(title, "mp4"),
                            thumbnailUrl = thumb,
                            sourceSite = host,
                        )
                        isDash -> DashAdapter(client).resolve(resolved).copy(
                            title = SecurityUtils.sanitizeFilename(title, "mp4"),
                            thumbnailUrl = thumb,
                            sourceSite = host,
                        )
                        else -> SiteResolutionResult(
                            status = ResolutionStatus.RESOLVED,
                            adapterName = "OpenGraph Media",
                            sourceSite = host,
                            title = SecurityUtils.sanitizeFilename(title, "mp4"),
                            thumbnailUrl = thumb,
                            protocol = StreamProtocol.DIRECT,
                            suggestedFormat = OutputFormat.MP4,
                            options = listOf(
                                MediaStreamOption(
                                    quality = VideoQuality.BEST,
                                    streamUrl = resolved,
                                    format = OutputFormat.MP4,
                                )
                            ),
                        )
                    }
                }
            }

            SiteResolutionResult(
                status = ResolutionStatus.UNSUPPORTED,
                adapterName = displayName,
                sourceSite = host,
                title = SecurityUtils.sanitizeFilename(title),
                thumbnailUrl = thumb,
                errorCode = "NO_DIRECT_MEDIA",
                errorMessage = "No direct video stream or non-DRM playlist was exposed by $host. Open in browser to view or authorize.",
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
}

class AdapterRegistry(
    private val client: OkHttpClient,
    cookieVault: SecureCookieVault,
) {
    private val adapters: List<SiteAdapter> = listOf(
        TeraBoxAdapter(client, cookieVault),
        DiskWalaAdapter(client, cookieVault),
        HlsAdapter(client),
        DashAdapter(client),
        DirectUrlAdapter(client),
        CloudAndPlatformAdapter(client),
    )

    suspend fun resolve(url: String, sharePassword: String? = null): SiteResolutionResult {
        if (!SecurityUtils.isValidWebUrl(url)) {
            return SiteResolutionResult(
                status = ResolutionStatus.FAILED,
                adapterName = "Validator",
                sourceSite = "invalid",
                title = "Invalid URL",
                errorCode = "INVALID_URL",
                errorMessage = "Only valid http:// or https:// URLs are supported.",
            )
        }
        val adapter = adapters.firstOrNull { it.canHandle(url) } ?: adapters.last()
        return adapter.resolve(url, sharePassword)
    }
}
