package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.model.CompatibilityStatus

@Database(
    entities = [
        DownloadTaskEntity::class,
        HistoryEntryEntity::class,
        DiagnosticLogEntity::class,
        SiteCompatibilityEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun downloadTaskDao(): DownloadTaskDao
    abstract fun historyDao(): HistoryDao
    abstract fun diagnosticLogDao(): DiagnosticLogDao
    abstract fun siteCompatibilityDao(): SiteCompatibilityDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "universal_hd_downloader.db",
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }

        fun defaultSupportedSites(): List<SiteCompatibilityEntity> = listOf(
            SiteCompatibilityEntity(
                domainKey = "direct_http",
                displayName = "Direct Video Servers (MP4 / WEBM / MKV / MOV)",
                category = "Direct & Streaming",
                status = CompatibilityStatus.VERIFIED.name,
                methodSummary = "Multi-thread HTTP Range + MediaMetadataRetriever verification",
                notes = "Full resume, 1-16 parallel chunking, and container validation.",
                sampleTestUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerBlazes.mp4",
            ),
            SiteCompatibilityEntity(
                domainKey = "hls_m3u8",
                displayName = "Non-DRM HLS Streams (.m3u8)",
                category = "Direct & Streaming",
                status = CompatibilityStatus.VERIFIED.name,
                methodSummary = "Master/Media M3U8 parser + concurrent segments + MediaMuxer",
                notes = "Detects variant resolutions and rejects AES/DRM-encrypted playlists cleanly.",
                sampleTestUrl = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
            ),
            SiteCompatibilityEntity(
                domainKey = "dash_mpd",
                displayName = "Non-DRM MPEG-DASH Streams (.mpd)",
                category = "Direct & Streaming",
                status = CompatibilityStatus.VERIFIED.name,
                methodSummary = "MPD AdaptationSet parser + A/V segment download + MediaMuxer",
                notes = "Supports separate video/audio muxing; refuses CENC/Widevine DRM streams.",
                sampleTestUrl = "https://dash.akamaized.net/akamai/bbb_30fps/bbb_30fps.mpd",
            ),
            SiteCompatibilityEntity(
                domainKey = "terabox",
                displayName = "TeraBox (terabox.com / 1024tera.com / teraboxapp.com)",
                category = "Cloud Storage",
                status = CompatibilityStatus.PARTIAL.name,
                methodSummary = "Dedicated TeraBox Adapter (Share API + Optional Session Cookie)",
                notes = "Extracts public share metadata, handles share passcodes, detects preview-only/403/429, and offers Browser Fallback when login is required.",
                sampleTestUrl = "https://teraboxapp.com/s/1exampleShareCode",
            ),
            SiteCompatibilityEntity(
                domainKey = "diskwala",
                displayName = "DiskWala (diskwala.com)",
                category = "Cloud Storage",
                status = CompatibilityStatus.PARTIAL.name,
                methodSummary = "Dedicated DiskWala Adapter (Redirect + Metadata + Optional Cookie)",
                notes = "Validates share URLs and extracts public stream/OpenGraph metadata; opens official page in browser when no direct programmatic stream is exposed.",
                sampleTestUrl = "https://diskwala.com/app/example",
            ),
            SiteCompatibilityEntity(
                domainKey = "google_drive",
                displayName = "Google Drive (Public Share Links)",
                category = "Cloud Storage",
                status = CompatibilityStatus.VERIFIED.name,
                methodSummary = "Drive direct export + virus-scan confirm token resolver",
                notes = "Works for publicly shared files ('Anyone with link'); private files require Browser Fallback.",
                sampleTestUrl = "https://drive.google.com/file/d/EXAMPLE_ID/view",
            ),
            SiteCompatibilityEntity(
                domainKey = "dropbox",
                displayName = "Dropbox (Public Share Links)",
                category = "Cloud Storage",
                status = CompatibilityStatus.VERIFIED.name,
                methodSummary = "Direct dl=1 stream rewrite + Range downloader",
                notes = "Supports public video links and original file preservation.",
                sampleTestUrl = "https://www.dropbox.com/s/example/video.mp4?dl=0",
            ),
            SiteCompatibilityEntity(
                domainKey = "onedrive",
                displayName = "OneDrive (Public Share Links)",
                category = "Cloud Storage",
                status = CompatibilityStatus.PARTIAL.name,
                methodSummary = "Redirect + OpenGraph / direct download parameter check",
                notes = "Public links supported; tenant/login-gated corporate shares fall back to browser.",
                sampleTestUrl = "https://1drv.ms/v/s!example",
            ),
            SiteCompatibilityEntity(
                domainKey = "internet_archive",
                displayName = "Internet Archive (archive.org)",
                category = "Educational & Open Media",
                status = CompatibilityStatus.VERIFIED.name,
                methodSummary = "Archive Metadata JSON API + direct MP4/MKV selection",
                notes = "Full public domain video metadata, file sizes, and high-speed direct downloads.",
                sampleTestUrl = "https://archive.org/details/BigBuckBunny_124",
            ),
            SiteCompatibilityEntity(
                domainKey = "vimeo",
                displayName = "Vimeo (Public Videos)",
                category = "Video Platforms",
                status = CompatibilityStatus.PARTIAL.name,
                methodSummary = "Public oEmbed + player config progressive/HLS inspection",
                notes = "Public unencrypted videos supported; private, passworded, or DRM streams require browser.",
                sampleTestUrl = "https://vimeo.com/76979871",
            ),
            SiteCompatibilityEntity(
                domainKey = "dailymotion",
                displayName = "Dailymotion",
                category = "Video Platforms",
                status = CompatibilityStatus.PARTIAL.name,
                methodSummary = "Public player metadata + HLS manifest extraction",
                notes = "Extracts available non-DRM qualities when publicly exposed.",
                sampleTestUrl = "https://www.dailymotion.com/video/x8example",
            ),
            SiteCompatibilityEntity(
                domainKey = "reddit",
                displayName = "Reddit (Public Hosted Videos)",
                category = "Social Platforms",
                status = CompatibilityStatus.VERIFIED.name,
                methodSummary = "Post JSON metadata + DASH/HLS/MP4 extraction",
                notes = "Extracts v.redd.it video and merges audio track automatically.",
                sampleTestUrl = "https://www.reddit.com/r/videos/comments/example/",
            ),
            SiteCompatibilityEntity(
                domainKey = "youtube",
                displayName = "YouTube (Permitted / Public Metadata)",
                category = "Video Platforms",
                status = CompatibilityStatus.PARTIAL.name,
                methodSummary = "oEmbed metadata check + policy-compliant Browser Fallback",
                notes = "Inspects title/thumbnail via oEmbed; respects cipher/DRM restrictions without bypassing signature protections.",
                sampleTestUrl = "https://www.youtube.com/watch?v=aqz-KE-bpKQ",
            ),
            SiteCompatibilityEntity(
                domainKey = "facebook_instagram_x_tiktok",
                displayName = "Facebook / Instagram / X / TikTok",
                category = "Social Platforms",
                status = CompatibilityStatus.PARTIAL.name,
                methodSummary = "OpenGraph public video tag extraction + Browser Fallback",
                notes = "Extracts direct og:video streams when publicly served; login-walled reels/stories open in official browser.",
                sampleTestUrl = "https://x.com/example/status/12345",
            ),
        )
    }
}
