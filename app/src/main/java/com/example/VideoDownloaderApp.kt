package com.example

import android.app.Application
import com.example.adapters.AdapterRegistry
import com.example.data.db.AppDatabase
import com.example.data.db.DownloaderRepository
import com.example.data.prefs.UserPreferencesRepository
import com.example.engine.DownloadCoordinator
import com.example.engine.MediaValidator
import com.example.engine.StorageManager
import com.example.security.SecureCookieVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class VideoDownloaderApp : Application() {

    lateinit var database: AppDatabase
        private set
    lateinit var repository: DownloaderRepository
        private set
    lateinit var preferencesRepository: UserPreferencesRepository
        private set
    lateinit var cookieVault: SecureCookieVault
        private set
    lateinit var okHttpClient: OkHttpClient
        private set
    lateinit var adapterRegistry: AdapterRegistry
        private set
    lateinit var storageManager: StorageManager
        private set
    lateinit var mediaValidator: MediaValidator
        private set
    lateinit var downloadCoordinator: DownloadCoordinator
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getInstance(this)
        repository = DownloaderRepository(database)
        preferencesRepository = UserPreferencesRepository(this)
        cookieVault = SecureCookieVault(this)
        okHttpClient = OkHttpClient.Builder()
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
        adapterRegistry = AdapterRegistry(okHttpClient, cookieVault)
        storageManager = StorageManager(this)
        mediaValidator = MediaValidator()
        downloadCoordinator = DownloadCoordinator(
            context = this,
            client = okHttpClient,
            repository = repository,
            prefsRepo = preferencesRepository,
            adapterRegistry = adapterRegistry,
            storageManager = storageManager,
            mediaValidator = mediaValidator,
            cookieVault = cookieVault,
        )

        appScope.launch {
            repository.ensureSeededSites()
            repository.recoverInterruptedQueue()
        }
    }
}
