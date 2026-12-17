package com.example.engine

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import java.io.File
import java.io.FileInputStream

data class MediaValidationResult(
    val isValid: Boolean,
    val fileSizeBytes: Long,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val hasVideoTrack: Boolean = false,
    val hasAudioTrack: Boolean = false,
    val errorCode: String? = null,
    val errorMessage: String? = null,
)

class MediaValidator {

    fun validateFile(file: File, expectedAudioOnly: Boolean = false): MediaValidationResult {
        if (!file.exists()) {
            return MediaValidationResult(
                isValid = false,
                fileSizeBytes = 0L,
                errorCode = "FILE_MISSING",
                errorMessage = "Output file does not exist after download.",
            )
        }
        val size = file.length()
        if (size < 512L) {
            return MediaValidationResult(
                isValid = false,
                fileSizeBytes = size,
                errorCode = "EMPTY_OR_CORRUPT",
                errorMessage = "Downloaded file is too small ($size bytes) to contain valid media.",
            )
        }

        // Inspect header bytes to reject HTML error pages / JSON responses saved as video
        val headerBytes = ByteArray(256)
        val readCount = runCatching {
            FileInputStream(file).use { it.read(headerBytes) }
        }.getOrDefault(0)
        val headerStr = String(headerBytes, 0, readCount.coerceAtLeast(0), Charsets.UTF_8).trimStart().lowercase()
        if (headerStr.startsWith("<!doctype") ||
            headerStr.startsWith("<html") ||
            headerStr.startsWith("<head") ||
            headerStr.startsWith("{\"error") ||
            headerStr.startsWith("<?xml")
        ) {
            return MediaValidationResult(
                isValid = false,
                fileSizeBytes = size,
                errorCode = "HTML_ERROR_PAGE",
                errorMessage = "Server returned an HTML/error page instead of video data.",
            )
        }

        // Attempt native MediaMetadataRetriever & MediaExtractor inspection
        var width = 0
        var height = 0
        var durationMs = 0L
        var hasVideo = false
        var hasAudio = false

        val extractorSucceeded = runCatching {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(file.absolutePath)
                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("video/")) {
                        hasVideo = true
                        if (format.containsKey(MediaFormat.KEY_WIDTH)) {
                            width = format.getInteger(MediaFormat.KEY_WIDTH)
                        }
                        if (format.containsKey(MediaFormat.KEY_HEIGHT)) {
                            height = format.getInteger(MediaFormat.KEY_HEIGHT)
                        }
                        if (format.containsKey(MediaFormat.KEY_DURATION)) {
                            durationMs = maxOf(durationMs, format.getLong(MediaFormat.KEY_DURATION) / 1000L)
                        }
                    } else if (mime.startsWith("audio/")) {
                        hasAudio = true
                        if (format.containsKey(MediaFormat.KEY_DURATION)) {
                            durationMs = maxOf(durationMs, format.getLong(MediaFormat.KEY_DURATION) / 1000L)
                        }
                    }
                }
                true
            } finally {
                extractor.release()
            }
        }.getOrDefault(false)

        if (!extractorSucceeded) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(file.absolutePath)
                    width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes" || height > 0
                    hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
                } finally {
                    retriever.release()
                }
            }
        }

        // Fallback container magic-byte signature validation (essential for Robolectric JVM tests or TS containers)
        if (!hasVideo && !hasAudio) {
            val looksLikeContainer = hasKnownMediaSignature(headerBytes, readCount)
            if (!looksLikeContainer) {
                return MediaValidationResult(
                    isValid = false,
                    fileSizeBytes = size,
                    errorCode = "CORRUPT_CONTAINER",
                    errorMessage = "File could not be verified as a valid video or audio container.",
                )
            }
            hasVideo = !expectedAudioOnly
            hasAudio = true
        }

        if (!expectedAudioOnly && !hasVideo && hasAudio) {
            return MediaValidationResult(
                isValid = false,
                fileSizeBytes = size,
                hasVideoTrack = false,
                hasAudioTrack = true,
                durationMs = durationMs,
                errorCode = "MISSING_VIDEO_TRACK",
                errorMessage = "Downloaded file contains audio only with no video stream.",
            )
        }

        return MediaValidationResult(
            isValid = true,
            fileSizeBytes = size,
            width = width,
            height = height,
            durationMs = durationMs,
            hasVideoTrack = hasVideo,
            hasAudioTrack = hasAudio,
        )
    }

    companion object {
        fun hasKnownMediaSignature(bytes: ByteArray, length: Int): Boolean {
            if (length < 8) return false
            // MP4 / M4V / MOV / 3GP: 'ftyp' at offset 4
            if (bytes[4] == 'f'.code.toByte() &&
                bytes[5] == 't'.code.toByte() &&
                bytes[6] == 'y'.code.toByte() &&
                bytes[7] == 'p'.code.toByte()
            ) return true
            // WebM / MKV EBML header: 0x1A 0x45 0xDF 0xA3
            if (bytes[0] == 0x1A.toByte() &&
                bytes[1] == 0x45.toByte() &&
                bytes[2] == 0xDF.toByte() &&
                bytes[3] == 0xA3.toByte()
            ) return true
            // MPEG-TS sync byte 0x47
            if (bytes[0] == 0x47.toByte()) return true
            // FLV header: 'FLV'
            if (bytes[0] == 'F'.code.toByte() && bytes[1] == 'L'.code.toByte() && bytes[2] == 'V'.code.toByte()) return true
            // AVI / RIFF
            if (bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte()) return true
            // ID3 / MP3 audio
            if (bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()) return true
            return false
        }
    }
}
