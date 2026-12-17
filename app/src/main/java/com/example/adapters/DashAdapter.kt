package com.example.adapters

import com.example.model.MediaStreamOption
import com.example.model.OutputFormat
import com.example.model.VideoQuality
import com.example.security.SecurityUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

class DashAdapter(private val client: OkHttpClient) : SiteAdapter {
    override val id: String = "dash_mpd"
    override val displayName: String = "MPEG-DASH Stream (.mpd)"

    override fun canHandle(url: String): Boolean {
        val clean = url.lowercase().substringBefore('?')
        return clean.endsWith(".mpd") || url.lowercase().contains(".mpd")
    }

    override suspend fun resolve(url: String, sharePassword: String?): SiteResolutionResult =
        withContext(Dispatchers.IO) {
            val host = SecurityUtils.extractHost(url)
            val req = Request.Builder().url(url).header("User-Agent", DirectUrlAdapter.USER_AGENT).build()
            val xmlText = runCatching {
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
                    errorCode = "DASH_FETCH_ERROR",
                    errorMessage = "Unable to fetch DASH manifest: ${ex.localizedMessage}",
                )
            }

            if (!xmlText.contains("<MPD", ignoreCase = true)) {
                return@withContext SiteResolutionResult(
                    status = ResolutionStatus.FAILED,
                    adapterName = displayName,
                    sourceSite = host,
                    title = DirectUrlAdapter.inferTitleFromUrl(url),
                    errorCode = "INVALID_MPD",
                    errorMessage = "Response is not a valid MPEG-DASH MPD manifest.",
                )
            }

            val parsed = parseMpd(url, xmlText)
            if (parsed.hasDrm) {
                return@withContext SiteResolutionResult(
                    status = ResolutionStatus.DRM_PROTECTED,
                    adapterName = displayName,
                    sourceSite = host,
                    title = DirectUrlAdapter.inferTitleFromUrl(url),
                    errorCode = "DRM_PROTECTED",
                    errorMessage = "This DASH stream is protected by CENC/Widevine DRM and cannot be downloaded.",
                    requiresBrowserFallback = true,
                )
            }

            val options = parsed.videoOptions.ifEmpty {
                listOf(
                    MediaStreamOption(
                        quality = VideoQuality.BEST,
                        streamUrl = url,
                        audioStreamUrl = parsed.bestAudioUrl,
                        format = OutputFormat.MP4,
                    )
                )
            }

            SiteResolutionResult(
                status = ResolutionStatus.RESOLVED,
                adapterName = displayName,
                sourceSite = host,
                title = DirectUrlAdapter.inferTitleFromUrl(url).substringBeforeLast('.') + ".mp4",
                durationMs = parsed.durationMs,
                protocol = StreamProtocol.DASH,
                suggestedFormat = OutputFormat.MP4,
                options = options,
            )
        }

    data class MpdParseResult(
        val hasDrm: Boolean,
        val durationMs: Long,
        val videoOptions: List<MediaStreamOption>,
        val bestAudioUrl: String?,
    )

    companion object {
        fun parseMpd(mpdUrl: String, xmlText: String): MpdParseResult {
            var hasDrm = xmlText.contains("cenc", ignoreCase = true) ||
                xmlText.contains("edef8ba9-79d6-4ace-a3c8-27dcd51d21ed", ignoreCase = true)
            var durationMs = 0L
            val videoReps = mutableListOf<MediaStreamOption>()
            var bestAudioUrl: String? = null
            var bestAudioBw = -1L

            runCatching {
                val factory = DocumentBuilderFactory.newInstance().apply {
                    isNamespaceAware = false
                }
                val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xmlText)))
                val mpdNodes = doc.getElementsByTagName("MPD")
                if (mpdNodes.length > 0) {
                    val mpdEl = mpdNodes.item(0) as? Element
                    durationMs = parseIso8601DurationMs(mpdEl?.getAttribute("mediaPresentationDuration"))
                }

                val cpNodes = doc.getElementsByTagName("ContentProtection")
                for (i in 0 until cpNodes.length) {
                    val el = cpNodes.item(i) as? Element ?: continue
                    val scheme = el.getAttribute("schemeIdUri").orEmpty()
                    if (scheme.isNotBlank() && !scheme.contains("mp4protection:2011", ignoreCase = true)) {
                        hasDrm = true
                    }
                }

                val adaptNodes = doc.getElementsByTagName("AdaptationSet")
                for (i in 0 until adaptNodes.length) {
                    val adaptEl = adaptNodes.item(i) as? Element ?: continue
                    val adaptMime = adaptEl.getAttribute("mimeType").orEmpty()
                    val adaptContentType = adaptEl.getAttribute("contentType").orEmpty()
                    val repNodes = adaptEl.getElementsByTagName("Representation")
                    for (j in 0 until repNodes.length) {
                        val repEl = repNodes.item(j) as? Element ?: continue
                        val mime = repEl.getAttribute("mimeType").ifBlank { adaptMime }
                        val width = repEl.getAttribute("width").toIntOrNull() ?: 0
                        val height = repEl.getAttribute("height").toIntOrNull() ?: 0
                        val bw = repEl.getAttribute("bandwidth").toLongOrNull() ?: 0L
                        val baseNodes = repEl.getElementsByTagName("BaseURL")
                        val baseRel = if (baseNodes.length > 0) baseNodes.item(0).textContent?.trim() else null
                        val resolvedUrl = if (!baseRel.isNullOrBlank()) HlsAdapter.resolveUrl(mpdUrl, baseRel) else mpdUrl

                        val isAudio = adaptContentType.equals("audio", ignoreCase = true) ||
                            mime.startsWith("audio/", ignoreCase = true)
                        val isVideo = adaptContentType.equals("video", ignoreCase = true) ||
                            mime.startsWith("video/", ignoreCase = true) ||
                            height > 0
                        if (isAudio && bw > bestAudioBw) {
                            bestAudioBw = bw
                            bestAudioUrl = resolvedUrl
                        } else if (isVideo) {
                            val q = if (height > 0) VideoQuality.fromHeight(height) else VideoQuality.BEST
                            videoReps.add(
                                MediaStreamOption(
                                    quality = q,
                                    streamUrl = resolvedUrl,
                                    format = OutputFormat.MP4,
                                    width = width,
                                    height = height,
                                    bitrateBps = bw,
                                )
                            )
                        }
                    }
                }
            }

            val finalVideos = videoReps
                .map { it.copy(audioStreamUrl = bestAudioUrl) }
                .distinctBy { "${it.quality.name}_${it.height}" }
                .sortedByDescending { it.height }

            return MpdParseResult(
                hasDrm = hasDrm,
                durationMs = durationMs,
                videoOptions = finalVideos,
                bestAudioUrl = bestAudioUrl,
            )
        }

        fun parseIso8601DurationMs(raw: String?): Long {
            if (raw.isNullOrBlank()) return 0L
            val match = Regex("PT(?:(\\d+)H)?(?:(\\d+)M)?(?:([\\d.]+)S)?", RegexOption.IGNORE_CASE).find(raw)
                ?: return 0L
            val h = match.groupValues[1].toDoubleOrNull() ?: 0.0
            val m = match.groupValues[2].toDoubleOrNull() ?: 0.0
            val s = match.groupValues[3].toDoubleOrNull() ?: 0.0
            return ((h * 3600.0 + m * 60.0 + s) * 1000.0).toLong()
        }
    }
}
