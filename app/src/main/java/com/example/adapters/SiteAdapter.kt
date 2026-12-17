package com.example.adapters

import com.example.model.MediaStreamOption
import com.example.model.OutputFormat

enum class ResolutionStatus {
    RESOLVED,
    PREVIEW_ONLY,
    AUTH_REQUIRED,
    DRM_PROTECTED,
    UNSUPPORTED,
    FAILED,
}

enum class StreamProtocol {
    DIRECT,
    HLS,
    DASH,
}

data class SiteResolutionResult(
    val status: ResolutionStatus,
    val adapterName: String,
    val sourceSite: String,
    val title: String,
    val thumbnailUrl: String? = null,
    val durationMs: Long = 0L,
    val protocol: StreamProtocol = StreamProtocol.DIRECT,
    val options: List<MediaStreamOption> = emptyList(),
    val suggestedFormat: OutputFormat = OutputFormat.MP4,
    val subtitleUrl: String? = null,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val technicalDetails: String? = null,
    val requiresBrowserFallback: Boolean = false,
)

interface SiteAdapter {
    val id: String
    val displayName: String
    fun canHandle(url: String): Boolean
    suspend fun resolve(url: String, sharePassword: String? = null): SiteResolutionResult
}
