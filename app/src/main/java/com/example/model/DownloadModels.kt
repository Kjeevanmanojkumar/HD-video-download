package com.example.model

enum class AppDestination(val label: String) {
    DOWNLOADER("Downloader"),
    BATCH("Batch Download"),
    QUEUE("Queue"),
    HISTORY("History"),
    SUPPORTED_SITES("Supported Sites"),
    SETTINGS("Settings"),
    ABOUT("About"),
}

enum class DownloadStatus(val label: String) {
    ANALYZING("Analyzing"),
    READY("Ready"),
    QUEUED("Queued"),
    DOWNLOADING("Downloading"),
    PAUSED("Paused"),
    RETRYING("Retrying"),
    MERGING("Merging"),
    CONVERTING("Converting"),
    VERIFYING("Verifying"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled"),
    UNSUPPORTED("Unsupported");

    val isActiveWork: Boolean
        get() = this == ANALYZING || this == DOWNLOADING || this == RETRYING ||
            this == MERGING || this == CONVERTING || this == VERIFYING

    val isTerminal: Boolean
        get() = this == COMPLETED || this == FAILED || this == CANCELLED || this == UNSUPPORTED
}

enum class VideoQuality(
    val label: String,
    val heightPx: Int,
    val requiresPro: Boolean = false,
) {
    P144("144p", 144),
    P240("240p", 240),
    P360("360p", 360),
    P480("480p", 480),
    P720("720p HD", 720),
    P1080("1080p Full HD", 1080),
    P1440("1440p QHD", 1440, requiresPro = true),
    P2160("2160p 4K", 2160, requiresPro = true),
    P4320("4320p 8K", 4320, requiresPro = true),
    BEST("Best Available", Int.MAX_VALUE),
    ORIGINAL("Original Quality", Int.MAX_VALUE, requiresPro = true),
    AUDIO_ONLY("Audio Only", 0);

    companion object {
        fun fromHeight(height: Int): VideoQuality = when {
            height >= 4320 -> P4320
            height >= 2160 -> P2160
            height >= 1440 -> P1440
            height >= 1080 -> P1080
            height >= 720 -> P720
            height >= 480 -> P480
            height >= 360 -> P360
            height >= 240 -> P240
            height > 0 -> P144
            else -> BEST
        }

        fun availableForMode(isPro: Boolean): List<VideoQuality> =
            entries.filter { isPro || !it.requiresPro }
    }
}

enum class OutputFormat(val ext: String, val mimeType: String) {
    MP4("mp4", "video/mp4"),
    MKV("mkv", "video/x-matroska"),
    WEBM("webm", "video/webm"),
    MOV("mov", "video/quicktime"),
    AVI("avi", "video/x-msvideo"),
    FLV("flv", "video/x-flv"),
    WMV("wmv", "video/x-ms-wmv"),
    MPEG("mpeg", "video/mpeg"),
    M4V("m4v", "video/x-m4v"),
    TS("ts", "video/mp2t"),
    THREE_GP("3gp", "video/3gpp");

    companion object {
        fun fromExtension(ext: String?): OutputFormat {
            val clean = ext?.trim()?.lowercase()?.removePrefix(".") ?: return MP4
            return entries.firstOrNull { it.ext == clean } ?: MP4
        }
    }
}

enum class DownloadPriority(val label: String, val rank: Int) {
    HIGH("High", 3),
    NORMAL("Normal", 2),
    LOW("Low", 1),
}

enum class AppMode(val label: String) {
    NORMAL("Normal User"),
    DEVELOPER_PRO("Developer Pro"),
}

enum class CompatibilityStatus(val label: String) {
    VERIFIED("Verified"),
    PARTIAL("Partial"),
    UNSUPPORTED("Unsupported"),
}

data class MediaStreamOption(
    val quality: VideoQuality,
    val streamUrl: String,
    val audioStreamUrl: String? = null,
    val format: OutputFormat = OutputFormat.MP4,
    val width: Int = 0,
    val height: Int = quality.heightPx,
    val fps: Int = 0,
    val isHdr: Boolean = false,
    val bitrateBps: Long = 0L,
    val estimatedSizeBytes: Long = 0L,
    val labelOverride: String? = null,
)
