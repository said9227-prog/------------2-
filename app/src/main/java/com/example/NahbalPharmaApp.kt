package com.example

import android.app.Application
import android.util.Log
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.alerts.ExpiryNotificationManager
import com.example.data.local.AppPreferences
import com.example.data.local.NahbalDatabase
import com.example.data.local.ReferenceDataSeed
import com.example.data.repository.NahbalRepository
import com.example.media.MediaStorageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NahbalPharmaApp : Application(), Configuration.Provider, ImageLoaderFactory {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val preferences: AppPreferences by lazy { AppPreferences(this) }
    val database: NahbalDatabase by lazy { NahbalDatabase.getInstance(this) }
    val mediaStorage: MediaStorageManager by lazy { MediaStorageManager(this) }
    val repository: NahbalRepository by lazy { NahbalRepository(this, database, mediaStorage) }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setMinimumLoggingLevel(Log.INFO)
            .build()

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_image_cache"))
                    .maxSizeBytes(64L * 1024L * 1024L)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(true)
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        ExpiryNotificationManager.ensureChannels(this)
        ExpiryNotificationManager.schedulePeriodicMonitoring(this)

        appScope.launch {
            ReferenceDataSeed.ensureSeeded(this@NahbalPharmaApp, database)
            // Catch up on any missed alerts (including after app restart / Force Stop reopen)
            ExpiryNotificationManager.evaluateAndDispatchAlerts(this@NahbalPharmaApp)
        }
    }
}
