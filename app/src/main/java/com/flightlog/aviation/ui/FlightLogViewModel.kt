package com.flightlog.aviation.ui

import android.app.Application
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.flightlog.aviation.FlightLogApp
import com.flightlog.aviation.data.local.FlightEntity
import com.flightlog.aviation.data.local.FlightNoteEntity
import com.flightlog.aviation.data.local.FlightPointEntity
import com.flightlog.aviation.data.model.Airport
import com.flightlog.aviation.data.model.AppThemeMode
import com.flightlog.aviation.data.model.CabinClass
import com.flightlog.aviation.data.model.CoordFormat
import com.flightlog.aviation.data.model.FlightNoteCategory
import com.flightlog.aviation.data.model.FlightUnitSystem
import com.flightlog.aviation.data.model.LiveFlightTelemetry
import com.flightlog.aviation.data.model.MapProjectionMode
import com.flightlog.aviation.data.model.MapTileSource
import com.flightlog.aviation.data.model.TrackColorMode
import com.flightlog.aviation.data.prefs.FlightSettings
import com.flightlog.aviation.data.repository.OfflineWorldData
import com.flightlog.aviation.domain.FlightExporter
import com.flightlog.aviation.domain.FlightImporter
import com.flightlog.aviation.domain.FlightPassportEngine
import com.flightlog.aviation.domain.FlightPassportStats
import com.flightlog.aviation.domain.SimFlightPreset
import com.flightlog.aviation.service.FlightTrackerService
import com.flightlog.aviation.service.LiveFlightTelemetryBus
import com.flightlog.aviation.util.FlightCardRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

sealed interface FlightUiEvent {
    data class ShowMessage(val message: String) : FlightUiEvent
    data class ShareFile(val file: File, val mimeType: String, val title: String) : FlightUiEvent
}

class FlightLogViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as FlightLogApp

    val telemetry: StateFlow<LiveFlightTelemetry> = LiveFlightTelemetryBus.telemetry
    val worldData: StateFlow<OfflineWorldData> = app.worldRepository.worldData
    val settingsLoaded: StateFlow<FlightSettings?> = app.settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val settings: StateFlow<FlightSettings> = app.settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FlightSettings())

    val flights: StateFlow<List<FlightEntity>> = app.flightRepository.observeAllFlights()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _includeSimInPassport = MutableStateFlow(false)
    val includeSimInPassport: StateFlow<Boolean> = _includeSimInPassport.asStateFlow()

    val passportStats: StateFlow<FlightPassportStats> = combine(flights, _includeSimInPassport) { list, incSim ->
        FlightPassportEngine.compute(list, includeSimulated = incSim)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        FlightPassportEngine.compute(emptyList(), false)
    )

    private val _prefetchStatus = MutableStateFlow<String?>(null)
    val prefetchStatus: StateFlow<String?> = _prefetchStatus.asStateFlow()

    private val _tileCacheSizeBytes = MutableStateFlow(0L)
    val tileCacheSizeBytes: StateFlow<Long> = _tileCacheSizeBytes.asStateFlow()

    private val _events = MutableSharedFlow<FlightUiEvent>(extraBufferCapacity = 16)
    val events = _events.asSharedFlow()

    private val recoveryCheckInFlight = AtomicBoolean(false)

    val tileCacheManager get() = app.tileCacheManager

    init {
        viewModelScope.launch {
            recoverOrphanedActiveFlightIfNeededInternal()
            app.worldRepository.ensureLoaded()
            refreshCacheSize()
        }
    }

    /**
     * Foreground orphan recovery: called on ViewModel init AND whenever MainActivity returns to ON_START
     * so an active flight paused by OS background FGS restrictions (e.g. Android 15+ BOOT_COMPLETED or
     * DATA_SYNC onTimeout) resumes immediately in foreground.
     */
    fun recoverOrphanedActiveFlightIfNeeded() {
        viewModelScope.launch {
            recoverOrphanedActiveFlightIfNeededInternal()
        }
    }

    private suspend fun recoverOrphanedActiveFlightIfNeededInternal() {
        if (LiveFlightTelemetryBus.telemetry.value.isRecording) return
        if (!recoveryCheckInFlight.compareAndSet(false, true)) return
        try {
            val active = withContext(Dispatchers.IO) {
                app.flightRepository.getActiveFlight()
            } ?: return
            if (LiveFlightTelemetryBus.telemetry.value.isRecording) return
            FlightTrackerService.resumeRecovery(app, preferLocation = !active.isSimulated)
        } finally {
            recoveryCheckInFlight.set(false)
        }
    }

    fun searchAirports(query: String): List<Airport> = app.worldRepository.searchAirports(query)

    fun findAirport(iata: String?): Airport? = app.worldRepository.findAirportByIata(iata)

    fun toggleIncludeSimInPassport(include: Boolean) {
        _includeSimInPassport.value = include
    }

    fun startLiveFlight(
        origin: Airport?,
        destination: Airport?,
        flightNumber: String,
        airline: String,
        aircraftCode: String,
        seat: String,
        cabinClass: CabinClass
    ) {
        FlightTrackerService.startLive(
            context = app,
            originIata = origin?.iata,
            destIata = destination?.iata,
            flightNumber = flightNumber,
            airline = airline,
            aircraftCode = aircraftCode,
            seat = seat,
            cabinClass = cabinClass
        )
    }

    fun startSimulatedFlight(
        origin: Airport,
        destination: Airport,
        flightNumber: String,
        aircraftCode: String,
        cabinClass: CabinClass,
        simSpeed: Int = settings.value.simSpeedMultiplier
    ) {
        FlightTrackerService.startSimulated(
            context = app,
            originIata = origin.iata,
            destIata = destination.iata,
            flightNumber = flightNumber,
            aircraftCode = aircraftCode,
            cabinClass = cabinClass,
            simSpeed = simSpeed
        )
    }

    fun startPresetSimulation(preset: SimFlightPreset) {
        viewModelScope.launch {
            app.worldRepository.ensureLoaded()
            val o = app.worldRepository.findAirportByIata(preset.originIata)
            val d = app.worldRepository.findAirportByIata(preset.destIata)
            if (o != null && d != null) {
                startSimulatedFlight(
                    origin = o,
                    destination = d,
                    flightNumber = preset.flightNumber,
                    aircraftCode = preset.aircraftCode,
                    cabinClass = settings.value.defaultCabinClass,
                    simSpeed = settings.value.simSpeedMultiplier
                )
            }
        }
    }

    fun togglePauseFlight() = FlightTrackerService.togglePause(app)

    fun stopActiveFlight() = FlightTrackerService.stop(app)

    fun setSimSpeed(speed: Int) {
        viewModelScope.launch {
            app.settingsRepository.setSimSpeedMultiplier(speed)
            FlightTrackerService.setSimSpeed(app, speed)
        }
    }

    fun addInFlightSighting(category: FlightNoteCategory, title: String, description: String) {
        val snap = telemetry.value
        val flightId = snap.activeFlightId ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val city = snap.nearbyCities.firstOrNull()?.let { "${it.name}, ${it.subtitle}" }
                ?: snap.overflownCountry
            app.flightRepository.insertNote(
                FlightNoteEntity(
                    flightId = flightId,
                    timestampMs = System.currentTimeMillis(),
                    lat = snap.lat,
                    lon = snap.lon,
                    altitudeM = snap.altitudeM,
                    speedMps = snap.groundSpeedMps,
                    category = category,
                    title = title.trim().ifBlank { category.name },
                    description = description.trim(),
                    nearestCity = city
                )
            )
            _events.tryEmit(FlightUiEvent.ShowMessage("Sighting logged at FL${snap.flightLevel}"))
        }
    }

    fun logManualPastFlight(
        origin: Airport,
        destination: Airport,
        flightNumber: String,
        airline: String,
        aircraftCode: String,
        seat: String,
        cabinClass: CabinClass,
        startTimeMs: Long,
        notes: String
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            app.flightRepository.logManualFlight(
                origin = origin,
                destination = destination,
                flightNumber = flightNumber,
                airline = airline,
                aircraftCode = aircraftCode,
                seatNumber = seat,
                cabinClass = cabinClass,
                startTimeMs = startTimeMs,
                notes = notes
            )
            _events.tryEmit(FlightUiEvent.ShowMessage("Logged ${origin.iata} → ${destination.iata} to Passport"))
        }
    }

    fun deleteFlight(flightId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            app.flightRepository.deleteFlightById(flightId)
            _events.tryEmit(FlightUiEvent.ShowMessage("Flight deleted"))
        }
    }

    fun observeFlight(flightId: Long) = app.flightRepository.observeFlight(flightId)
    fun observePoints(flightId: Long) = app.flightRepository.observePointsForFlight(flightId)
    fun observeNotes(flightId: Long) = app.flightRepository.observeNotesForFlight(flightId)

    fun exportFlight(flightId: Long, format: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val flight = app.flightRepository.getFlightById(flightId) ?: return@launch
            val points = app.flightRepository.getPointsForFlight(flightId)
            val notes = app.flightRepository.getNotesForFlight(flightId)
            val tag = "${flight.originIata.ifBlank { "FLT" }}_${flight.destIata.ifBlank { "LOG" }}_${flight.id}"

            if (format == "PNG_CARD") {
                app.worldRepository.ensureLoaded()
                val file = FlightCardRenderer.renderToFile(
                    context = app,
                    flight = flight,
                    points = points,
                    countries = app.worldRepository.worldData.value.countries,
                    units = settings.value.unitSystem
                )
                _events.tryEmit(FlightUiEvent.ShareFile(file, "image/png", "Share FlightLog Story Card"))
                return@launch
            }

            val (ext, mime, content) = when (format) {
                "GPX" -> Triple("gpx", "application/gpx+xml", FlightExporter.toGpx(flight, points, notes))
                "KML" -> Triple("kml", "application/vnd.google-earth.kml+xml", FlightExporter.toKml3D(flight, points, notes))
                "GEOJSON" -> Triple("geojson", "application/geo+json", FlightExporter.toGeoJson(flight, points, notes))
                "IGC" -> Triple("igc", "text/plain", FlightExporter.toIgc(flight, points))
                "CSV" -> Triple("csv", "text/csv", FlightExporter.toCsv(points))
                else -> Triple("md", "text/markdown", FlightExporter.toMarkdownDossier(flight, notes))
            }

            val dir = File(app.cacheDir, "exports").apply { mkdirs() }
            val file = File(dir, "FlightLog_${tag}.$ext")
            file.writeText(content, Charsets.UTF_8)
            _events.tryEmit(FlightUiEvent.ShareFile(file, mime, "Export Flight ($format)"))
        }
    }

    fun exportFullBackup() {
        viewModelScope.launch(Dispatchers.IO) {
            val all = app.flightRepository.getAllFlightsOnce()
            val pts = all.associate { it.id to app.flightRepository.getPointsForFlight(it.id) }
            val notes = all.associate { it.id to app.flightRepository.getNotesForFlight(it.id) }
            val json = FlightExporter.toBackupJson(all, pts, notes)
            val dir = File(app.cacheDir, "exports").apply { mkdirs() }
            val file = File(dir, "FlightLog_Backup_${System.currentTimeMillis() / 1000}.json")
            file.writeText(json, Charsets.UTF_8)
            _events.tryEmit(FlightUiEvent.ShareFile(file, "application/json", "Export FlightLog Backup"))
        }
    }

    fun importFromText(rawText: String, fileName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val bundles = runCatching { FlightImporter.importAuto(rawText, fileName) }.getOrDefault(emptyList())
            if (bundles.isEmpty()) {
                _events.tryEmit(FlightUiEvent.ShowMessage("No recognizable flight tracks found"))
            } else {
                val count = app.flightRepository.saveImportedBundles(bundles)
                _events.tryEmit(FlightUiEvent.ShowMessage("Imported $count flight(s) into Logbook"))
            }
        }
    }

    fun prefetchCorridorTiles(origin: Airport, destination: Airport) {
        if (_prefetchStatus.value != null) return
        viewModelScope.launch {
            _prefetchStatus.value = "Caching corridor ${origin.iata} → ${destination.iata}…"
            try {
                val initialSource = app.settingsRepository.settingsFlow.first().mapTileSource
                val src = if (initialSource == MapTileSource.OFFLINE_VECTOR) {
                    MapTileSource.CARTO_DARK
                } else {
                    initialSource
                }
                val count = app.tileCacheManager.prefetchRouteCorridor(src, origin, destination) { done, total ->
                    _prefetchStatus.value = "Cached $done / $total tiles…"
                }
                if (count > 0) {
                    val latestSettings = app.settingsRepository.settingsFlow.first()
                    if (latestSettings.mapTileSource == MapTileSource.OFFLINE_VECTOR) {
                        app.settingsRepository.setMapTileSource(src)
                    }
                    if (latestSettings.mapProjection == MapProjectionMode.PLANET_GLOBE_3D) {
                        app.settingsRepository.setMapProjection(MapProjectionMode.WORLD_FLAT_2D)
                    }
                }
                refreshCacheSize()
                _events.tryEmit(FlightUiEvent.ShowMessage("Prefetched $count corridor map tiles offline"))
            } finally {
                _prefetchStatus.value = null
            }
        }
    }

    fun clearTileCache() {
        viewModelScope.launch(Dispatchers.IO) {
            app.tileCacheManager.clearCache()
            refreshCacheSize()
            _events.tryEmit(FlightUiEvent.ShowMessage("Map tile cache cleared"))
        }
    }

    fun refreshCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            _tileCacheSizeBytes.value = app.tileCacheManager.getCacheSizeBytes()
        }
    }

    fun buildShareIntent(file: File, mimeType: String, title: String): Intent {
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    // Settings updates
    fun setThemeMode(m: AppThemeMode) = viewModelScope.launch { app.settingsRepository.setThemeMode(m) }
    fun setUnitSystem(u: FlightUnitSystem) = viewModelScope.launch { app.settingsRepository.setUnitSystem(u) }
    fun setCoordFormat(f: CoordFormat) = viewModelScope.launch { app.settingsRepository.setCoordFormat(f) }
    fun setMapProjection(p: MapProjectionMode) = viewModelScope.launch { app.settingsRepository.setMapProjection(p) }
    fun setMapTileSource(s: MapTileSource) = viewModelScope.launch { app.settingsRepository.setMapTileSource(s) }
    fun setAllowOnlineTiles(a: Boolean) = viewModelScope.launch { app.settingsRepository.setAllowOnlineTiles(a) }
    fun setTrackColorMode(c: TrackColorMode) = viewModelScope.launch { app.settingsRepository.setTrackColorMode(c) }
    fun setHomeAirportIata(iata: String) = viewModelScope.launch { app.settingsRepository.setHomeAirportIata(iata) }
    fun setDefaultCabinClass(c: CabinClass) = viewModelScope.launch { app.settingsRepository.setDefaultCabinClass(c) }
    fun setDefaultAircraftCode(code: String) = viewModelScope.launch { app.settingsRepository.setDefaultAircraftCode(code) }
    fun setIncludeRfiInCarbon(e: Boolean) = viewModelScope.launch { app.settingsRepository.setIncludeRfiInCarbon(e) }
    fun setShowTerminator(s: Boolean) = viewModelScope.launch { app.settingsRepository.setShowTerminator(s) }
    fun setShowGraticule(s: Boolean) = viewModelScope.launch { app.settingsRepository.setShowGraticule(s) }
    fun setShowCitiesOnMap(s: Boolean) = viewModelScope.launch { app.settingsRepository.setShowCitiesOnMap(s) }
    fun setShowAirportsOnMap(s: Boolean) = viewModelScope.launch { app.settingsRepository.setShowAirportsOnMap(s) }
    fun setShowPassportArcsOnMap(s: Boolean) = viewModelScope.launch { app.settingsRepository.setShowPassportArcsOnMap(s) }
    fun setEarPressureAlertEnabled(e: Boolean) = viewModelScope.launch { app.settingsRepository.setEarPressureAlertEnabled(e) }
    fun setCabinHealthRemindersEnabled(e: Boolean) = viewModelScope.launch { app.settingsRepository.setCabinHealthRemindersEnabled(e) }
    fun setDeadReckoningFallbackEnabled(e: Boolean) = viewModelScope.launch { app.settingsRepository.setDeadReckoningFallbackEnabled(e) }
    fun setOnboardingCompleted(d: Boolean) = viewModelScope.launch { app.settingsRepository.setOnboardingCompleted(d) }
}
