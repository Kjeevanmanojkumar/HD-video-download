package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppMode
import com.example.model.OutputFormat
import com.example.model.VideoQuality
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.MessageDigest

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "uhd_downloader_prefs")

data class UserSettings(
    val defaultFolderUri: String? = null,
    val defaultFolderDisplay: String = "Internal App Downloads",
    val defaultQuality: VideoQuality = VideoQuality.P1080,
    val defaultFormat: OutputFormat = OutputFormat.MP4,
    val maxSimultaneousDownloads: Int = 3,
    val threadConcurrency: Int = 4,
    val speedLimitKbps: Int = 0, // 0 = Unlimited
    val autoRetryCount: Int = 3,
    val scheduleEnabled: Boolean = false,
    val scheduleStartHour: Int = 23,
    val scheduleEndHour: Int = 6,
    val notificationsEnabled: Boolean = true,
    val clipboardMonitorEnabled: Boolean = true,
    val animationsEnabled: Boolean = true,
    val backgroundServiceEnabled: Boolean = true,
    val developerProEnabled: Boolean = false,
    val localProConfigHash: String = "",
) {
    val appMode: AppMode
        get() = if (developerProEnabled) AppMode.DEVELOPER_PRO else AppMode.NORMAL
}

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val DEFAULT_FOLDER_URI = stringPreferencesKey("default_folder_uri")
        val DEFAULT_FOLDER_DISPLAY = stringPreferencesKey("default_folder_display")
        val DEFAULT_QUALITY = stringPreferencesKey("default_quality")
        val DEFAULT_FORMAT = stringPreferencesKey("default_format")
        val MAX_SIMULTANEOUS = intPreferencesKey("max_simultaneous")
        val THREAD_CONCURRENCY = intPreferencesKey("thread_concurrency")
        val SPEED_LIMIT_KBPS = intPreferencesKey("speed_limit_kbps")
        val AUTO_RETRY_COUNT = intPreferencesKey("auto_retry_count")
        val SCHEDULE_ENABLED = booleanPreferencesKey("schedule_enabled")
        val SCHEDULE_START_HOUR = intPreferencesKey("schedule_start_hour")
        val SCHEDULE_END_HOUR = intPreferencesKey("schedule_end_hour")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val CLIPBOARD_MONITOR = booleanPreferencesKey("clipboard_monitor")
        val ANIMATIONS_ENABLED = booleanPreferencesKey("animations_enabled")
        val BACKGROUND_SERVICE = booleanPreferencesKey("background_service")
        val DEVELOPER_PRO = booleanPreferencesKey("developer_pro")
        val PRO_HASH = stringPreferencesKey("pro_config_hash")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val proFlag = prefs[Keys.DEVELOPER_PRO] ?: false
        val proHash = prefs[Keys.PRO_HASH] ?: ""
        val validPro = proFlag && verifyLocalProDigest(context.packageName, proHash)
        UserSettings(
            defaultFolderUri = prefs[Keys.DEFAULT_FOLDER_URI],
            defaultFolderDisplay = prefs[Keys.DEFAULT_FOLDER_DISPLAY] ?: "Internal App Downloads",
            defaultQuality = runCatching {
                VideoQuality.valueOf(prefs[Keys.DEFAULT_QUALITY] ?: VideoQuality.P1080.name)
            }.getOrDefault(VideoQuality.P1080),
            defaultFormat = runCatching {
                OutputFormat.valueOf(prefs[Keys.DEFAULT_FORMAT] ?: OutputFormat.MP4.name)
            }.getOrDefault(OutputFormat.MP4),
            maxSimultaneousDownloads = (prefs[Keys.MAX_SIMULTANEOUS] ?: 3).coerceIn(1, 6),
            threadConcurrency = (prefs[Keys.THREAD_CONCURRENCY] ?: 4).coerceIn(1, 16),
            speedLimitKbps = (prefs[Keys.SPEED_LIMIT_KBPS] ?: 0).coerceAtLeast(0),
            autoRetryCount = (prefs[Keys.AUTO_RETRY_COUNT] ?: 3).coerceIn(0, 10),
            scheduleEnabled = prefs[Keys.SCHEDULE_ENABLED] ?: false,
            scheduleStartHour = (prefs[Keys.SCHEDULE_START_HOUR] ?: 23).coerceIn(0, 23),
            scheduleEndHour = (prefs[Keys.SCHEDULE_END_HOUR] ?: 6).coerceIn(0, 23),
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            clipboardMonitorEnabled = prefs[Keys.CLIPBOARD_MONITOR] ?: true,
            animationsEnabled = prefs[Keys.ANIMATIONS_ENABLED] ?: true,
            backgroundServiceEnabled = prefs[Keys.BACKGROUND_SERVICE] ?: true,
            developerProEnabled = validPro,
            localProConfigHash = proHash,
        )
    }

    suspend fun updateFolder(uri: String?, display: String) {
        context.dataStore.edit {
            if (uri == null) it.remove(Keys.DEFAULT_FOLDER_URI) else it[Keys.DEFAULT_FOLDER_URI] = uri
            it[Keys.DEFAULT_FOLDER_DISPLAY] = display
        }
    }

    suspend fun updateQuality(quality: VideoQuality) {
        context.dataStore.edit { it[Keys.DEFAULT_QUALITY] = quality.name }
    }

    suspend fun updateFormat(format: OutputFormat) {
        context.dataStore.edit { it[Keys.DEFAULT_FORMAT] = format.name }
    }

    suspend fun updateMaxSimultaneous(count: Int) {
        context.dataStore.edit { it[Keys.MAX_SIMULTANEOUS] = count.coerceIn(1, 6) }
    }

    suspend fun updateThreadConcurrency(count: Int) {
        context.dataStore.edit { it[Keys.THREAD_CONCURRENCY] = count.coerceIn(1, 16) }
    }

    suspend fun updateSpeedLimitKbps(kbps: Int) {
        context.dataStore.edit { it[Keys.SPEED_LIMIT_KBPS] = kbps.coerceAtLeast(0) }
    }

    suspend fun updateAutoRetryCount(count: Int) {
        context.dataStore.edit { it[Keys.AUTO_RETRY_COUNT] = count.coerceIn(0, 10) }
    }

    suspend fun updateSchedule(enabled: Boolean, startHour: Int, endHour: Int) {
        context.dataStore.edit {
            it[Keys.SCHEDULE_ENABLED] = enabled
            it[Keys.SCHEDULE_START_HOUR] = startHour.coerceIn(0, 23)
            it[Keys.SCHEDULE_END_HOUR] = endHour.coerceIn(0, 23)
        }
    }

    suspend fun updateNotifications(enabled: Boolean) {
        context.dataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun updateClipboardMonitor(enabled: Boolean) {
        context.dataStore.edit { it[Keys.CLIPBOARD_MONITOR] = enabled }
    }

    suspend fun updateAnimationsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ANIMATIONS_ENABLED] = enabled }
    }

    suspend fun updateBackgroundService(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BACKGROUND_SERVICE] = enabled }
    }

    suspend fun setDeveloperProMode(enabled: Boolean) {
        context.dataStore.edit {
            it[Keys.DEVELOPER_PRO] = enabled
            if (enabled) {
                it[Keys.PRO_HASH] = computeLocalProDigest(context.packageName)
            } else {
                it.remove(Keys.PRO_HASH)
                // Clamp default quality to 1080p in Normal User mode
                val currentQuality = runCatching {
                    VideoQuality.valueOf(it[Keys.DEFAULT_QUALITY] ?: VideoQuality.P1080.name)
                }.getOrDefault(VideoQuality.P1080)
                if (currentQuality.requiresPro) {
                    it[Keys.DEFAULT_QUALITY] = VideoQuality.P1080.name
                }
            }
        }
    }

    companion object {
        fun computeLocalProDigest(packageName: String): String {
            val payload = "$packageName::UHD_PRO_1.0.0_LOCAL_CONFIG"
            val bytes = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }
        }

        fun verifyLocalProDigest(packageName: String, digest: String): Boolean {
            if (digest.isBlank()) return false
            return MessageDigest.isEqual(
                computeLocalProDigest(packageName).toByteArray(Charsets.UTF_8),
                digest.toByteArray(Charsets.UTF_8),
            )
        }
    }
}
