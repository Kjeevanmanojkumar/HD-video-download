package com.example

import com.example.adapters.DashAdapter
import com.example.adapters.DirectUrlAdapter
import com.example.adapters.DiskWalaAdapter
import com.example.adapters.HlsAdapter
import com.example.adapters.ResolutionStatus
import com.example.adapters.TeraBoxAdapter
import com.example.data.prefs.UserPreferencesRepository
import com.example.engine.BatchImportProcessor
import com.example.engine.MediaValidator
import com.example.model.VideoQuality
import com.example.security.SecurityUtils
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.ServerSocket
import kotlin.concurrent.thread

class DownloaderCoreTests {

    @Test
    fun `batch processor parses 10000 URLs with deduplication and invalid filtering`() = runBlocking {
        val sb = StringBuilder()
        for (i in 1..10_000) {
            sb.append("https://cdn.example.com/videos/clip_$i.mp4\n")
        }
        sb.append("https://cdn.example.com/videos/clip_1.mp4\n")
        sb.append("https://cdn.example.com/videos/clip_500.mp4\n")
        sb.append("not-a-valid-url\n")
        sb.append("javascript:alert(1)\n")
        sb.append("ftp://unsupported.example.com/a.mp4\n")

        val existing = setOf("https://cdn.example.com/videos/clip_42.mp4")
        val result = BatchImportProcessor.parseText(
            rawText = sb.toString(),
            existingNormalizedUrls = existing,
            defaultQuality = VideoQuality.P1080,
        )

        assertEquals(9999, result.validItems.size)
        assertEquals(3, result.duplicateCount)
        assertEquals(3, result.invalidCount)
    }

    @Test
    fun `direct url adapter resolves local HTTP fixture MP4 and handles 403 error`() = runBlocking {
        val server = ServerSocket(0)
        val port = server.localPort
        val worker = thread(isDaemon = true) {
            repeat(2) {
                server.accept().use { socket ->
                    val reqLine = socket.getInputStream().bufferedReader().readLine().orEmpty()
                    val out = socket.getOutputStream()
                    if (reqLine.contains("/forbidden.mp4")) {
                        val resp = "HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        out.write(resp.toByteArray())
                    } else {
                        val resp = "HTTP/1.1 200 OK\r\nContent-Type: video/mp4\r\nContent-Length: 2048\r\nAccept-Ranges: bytes\r\nConnection: close\r\n\r\n"
                        out.write(resp.toByteArray())
                    }
                    out.flush()
                }
            }
        }

        try {
            val adapter = DirectUrlAdapter(OkHttpClient())
            val okRes = adapter.resolve("http://127.0.0.1:$port/sample_hd.mp4")
            assertEquals(ResolutionStatus.RESOLVED, okRes.status)
            assertEquals(2048L, okRes.options.first().estimatedSizeBytes)

            val forbiddenRes = adapter.resolve("http://127.0.0.1:$port/forbidden.mp4")
            assertEquals(ResolutionStatus.AUTH_REQUIRED, forbiddenRes.status)
            assertEquals("HTTP_403", forbiddenRes.errorCode)
            assertTrue(forbiddenRes.requiresBrowserFallback)
        } finally {
            server.close()
            worker.join(1000)
        }
    }

    @Test
    fun `hls parser extracts variants and rejects DRM streams`() {
        val masterM3u8 = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
            360p/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=3200000,RESOLUTION=1920x1080,FRAME-RATE=60
            1080p/index.m3u8
        """.trimIndent()

        val variants = HlsAdapter.parseMasterVariants("https://stream.example.com/master.m3u8", masterM3u8)
        assertEquals(2, variants.size)
        assertEquals(1080, variants.first().height)
        assertEquals("https://stream.example.com/1080p/index.m3u8", variants.first().streamUrl)
        assertFalse(HlsAdapter.isDrmProtected(masterM3u8))

        val drmM3u8 = """
            #EXTM3U
            #EXT-X-KEY:METHOD=SAMPLE-AES,URI="skd://keyserver.example.com/key"
            #EXTINF:4.0,
            seg0.ts
        """.trimIndent()
        assertTrue(HlsAdapter.isDrmProtected(drmM3u8))
    }

    @Test
    fun `dash parser extracts resolutions and detects CENC DRM`() {
        val cleanMpd = """
            <MPD mediaPresentationDuration="PT2M30S">
              <Period>
                <AdaptationSet mimeType="video/mp4" contentType="video">
                  <Representation width="1280" height="720" bandwidth="2500000">
                    <BaseURL>video_720p.mp4</BaseURL>
                  </Representation>
                  <Representation width="3840" height="2160" bandwidth="12000000">
                    <BaseURL>video_4k.mp4</BaseURL>
                  </Representation>
                </AdaptationSet>
                <AdaptationSet mimeType="audio/mp4" contentType="audio">
                  <Representation bandwidth="128000">
                    <BaseURL>audio_128k.mp4</BaseURL>
                  </Representation>
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()

        val parsed = DashAdapter.parseMpd("https://dash.example.com/manifest.mpd", cleanMpd)
        assertFalse(parsed.hasDrm)
        assertEquals(150_000L, parsed.durationMs)
        assertEquals(2, parsed.videoOptions.size)
        assertEquals(2160, parsed.videoOptions.first().height)
        assertEquals("https://dash.example.com/audio_128k.mp4", parsed.bestAudioUrl)

        val drmMpd = """
            <MPD><Period><AdaptationSet>
              <ContentProtection schemeIdUri="urn:uuid:edef8ba9-79d6-4ace-a3c8-27dcd51d21ed"/>
            </AdaptationSet></Period></MPD>
        """.trimIndent()
        assertTrue(DashAdapter.parseMpd("https://dash.example.com/drm.mpd", drmMpd).hasDrm)
    }

    @Test
    fun `terabox and diskwala domain and share code parsing`() {
        assertTrue(TeraBoxAdapter.isTeraBoxDomain("teraboxapp.com"))
        assertTrue(TeraBoxAdapter.isTeraBoxDomain("1024tera.com"))
        assertFalse(TeraBoxAdapter.isTeraBoxDomain("evil-terabox.example.org"))

        assertEquals("1AbCdEfGh", TeraBoxAdapter.extractShareCode("https://teraboxapp.com/s/1AbCdEfGh"))
        assertEquals("1XyZ987", TeraBoxAdapter.extractShareCode("https://terabox.com/wap/share/filelist?surl=1XyZ987"))

        assertTrue(DiskWalaAdapter.isDiskWalaDomain("diskwala.com"))
        assertTrue(DiskWalaAdapter.isDiskWalaDomain("cdn.diskwala.com"))
        assertFalse(DiskWalaAdapter.isDiskWalaDomain("notdiskwala.com"))
    }

    @Test
    fun `media validator accepts valid MP4 header and rejects HTML error page`() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "uhd_test_${System.nanoTime()}").apply { mkdirs() }
        try {
            val htmlFile = File(tempDir, "fake_video.mp4").apply {
                writeText("<!DOCTYPE html><html><body>403 Forbidden</body></html>".repeat(20))
            }
            val validator = MediaValidator()
            val htmlResult = validator.validateFile(htmlFile)
            assertFalse(htmlResult.isValid)
            assertEquals("HTML_ERROR_PAGE", htmlResult.errorCode)

            val mp4File = File(tempDir, "real_header.mp4")
            val mp4Bytes = ByteArray(1024)
            mp4Bytes[4] = 'f'.code.toByte()
            mp4Bytes[5] = 't'.code.toByte()
            mp4Bytes[6] = 'y'.code.toByte()
            mp4Bytes[7] = 'p'.code.toByte()
            mp4File.writeBytes(mp4Bytes)

            val mp4Result = validator.validateFile(mp4File)
            assertTrue(mp4Result.isValid)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `normal mode caps quality at 1080p while developer pro unlocks 4K and 8K`() {
        val normalQualities = VideoQuality.availableForMode(isPro = false)
        assertFalse(normalQualities.contains(VideoQuality.P1440))
        assertFalse(normalQualities.contains(VideoQuality.P2160))
        assertFalse(normalQualities.contains(VideoQuality.P4320))
        assertTrue(normalQualities.contains(VideoQuality.P1080))

        val proQualities = VideoQuality.availableForMode(isPro = true)
        assertTrue(proQualities.contains(VideoQuality.P2160))
        assertTrue(proQualities.contains(VideoQuality.P4320))

        val digest = UserPreferencesRepository.computeLocalProDigest("com.aistudio.videodownloader.uvdpkx")
        assertTrue(UserPreferencesRepository.verifyLocalProDigest("com.aistudio.videodownloader.uvdpkx", digest))
        assertFalse(UserPreferencesRepository.verifyLocalProDigest("com.aistudio.videodownloader.uvdpkx", "tampered"))
    }

    @Test
    fun `security utils sanitize path traversal and redact sensitive tokens`() {
        assertFalse(SecurityUtils.isValidWebUrl("javascript:alert(1)"))
        assertFalse(SecurityUtils.isValidWebUrl("file:///etc/passwd"))
        assertTrue(SecurityUtils.isValidWebUrl("https://example.com/video.mp4"))

        val safeName = SecurityUtils.sanitizeFilename("../../secret/my:video?.mp4")
        assertFalse(safeName.contains(".."))
        assertFalse(safeName.contains("/"))

        val redacted = SecurityUtils.redactSensitive("https://example.com/v.mp4?token=abc123&ndus=secret999")
        assertFalse(redacted.contains("abc123"))
        assertFalse(redacted.contains("secret999"))
        assertTrue(redacted.contains("[REDACTED]"))
    }

    @Test
    fun `batch processor parses CSV stream and blocks path traversal in resolveSafeChildFile`() = runBlocking {
        val csv = """
            title,url
            Sample One,"https://cdn.example.com/one.mp4"
            Sample Two,"https://cdn.example.com/two.mp4"
            Bad Row,"not-a-url"
        """.trimIndent()
        val parsed = BatchImportProcessor.parseStream(
            inputStream = csv.byteInputStream(),
            existingNormalizedUrls = emptySet(),
            defaultQuality = VideoQuality.P720,
        )
        assertEquals(2, parsed.validItems.size)
        assertEquals(1, parsed.invalidCount)

        val baseDir = File(System.getProperty("java.io.tmpdir"), "uhd_safe_${System.nanoTime()}").apply { mkdirs() }
        try {
            val safeFile = SecurityUtils.resolveSafeChildFile(baseDir, "../../escape_attempt.mp4")
            assertTrue(safeFile.canonicalPath.startsWith(baseDir.canonicalPath + File.separator))
        } finally {
            baseDir.deleteRecursively()
        }
    }

    @Test
    fun `direct url adapter maps HTTP 429 rate limit accurately`() = runBlocking {
        val server = ServerSocket(0)
        val port = server.localPort
        val worker = thread(isDaemon = true) {
            server.accept().use { socket ->
                socket.getInputStream().bufferedReader().readLine()
                val out = socket.getOutputStream()
                out.write("HTTP/1.1 429 Too Many Requests\r\nRetry-After: 10\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                out.flush()
            }
        }
        try {
            val res = DirectUrlAdapter(OkHttpClient()).resolve("http://127.0.0.1:$port/rate_limited.mp4")
            assertEquals(ResolutionStatus.FAILED, res.status)
            assertEquals("HTTP_429", res.errorCode)
        } finally {
            server.close()
            worker.join(1000)
        }
    }
}
