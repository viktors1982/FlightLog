package com.flightlog.aviation

import android.app.Application
import com.flightlog.aviation.data.local.FlightLogDatabase
import com.flightlog.aviation.data.map.MapTileCacheManager
import com.flightlog.aviation.data.prefs.FlightSettingsRepository
import com.flightlog.aviation.data.repository.FlightLogRepository
import com.flightlog.aviation.data.repository.OfflineWorldRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FlightLogApp : Application() {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: FlightLogDatabase by lazy { FlightLogDatabase.getInstance(this) }
    val flightRepository: FlightLogRepository by lazy {
        FlightLogRepository(database.flightDao(), database.flightNoteDao())
    }
    val worldRepository: OfflineWorldRepository by lazy { OfflineWorldRepository(this) }
    val settingsRepository: FlightSettingsRepository by lazy { FlightSettingsRepository(this) }
    val tileCacheManager: MapTileCacheManager by lazy { MapTileCacheManager(this) }

    override fun onCreate() {
        super.onCreate()
        // Pre-warm offline planet polygons, cities, and 5,463 airports asynchronously at startup
        applicationScope.launch {
            worldRepository.ensureLoaded()
        }
    }
}
