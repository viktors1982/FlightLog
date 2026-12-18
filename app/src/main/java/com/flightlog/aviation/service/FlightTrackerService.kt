package com.flightlog.aviation.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.flightlog.aviation.FlightLogApp
import com.flightlog.aviation.MainActivity
import com.flightlog.aviation.R
import com.flightlog.aviation.data.local.FlightEntity
import com.flightlog.aviation.data.local.FlightPointEntity
import com.flightlog.aviation.data.model.Airport
import com.flightlog.aviation.data.model.CabinClass
import com.flightlog.aviation.data.model.FlightPhase
import com.flightlog.aviation.data.model.GnssConstellation
import com.flightlog.aviation.data.model.LiveFlightTelemetry
import com.flightlog.aviation.data.model.PositionSource
import com.flightlog.aviation.data.model.SatelliteInfo
import com.flightlog.aviation.data.model.TrackRenderSample
import com.flightlog.aviation.data.model.TurbulenceLevel
import com.flightlog.aviation.domain.AircraftCatalog
import com.flightlog.aviation.domain.AviationAtmosphereEngine
import com.flightlog.aviation.domain.AviationCarbonEngine
import com.flightlog.aviation.domain.AviationGeoMath
import com.flightlog.aviation.domain.CabinBarometerEngine
import com.flightlog.aviation.domain.CabinHealthEngine
import com.flightlog.aviation.domain.CosmicRadiationEngine
import com.flightlog.aviation.domain.FlightPhaseClassifier
import com.flightlog.aviation.domain.FlightPointFilter
import com.flightlog.aviation.domain.FlightProgressEngine
import com.flightlog.aviation.domain.FlightSimulatorEngine
import com.flightlog.aviation.domain.FlyoverAndDiversionEngine
import com.flightlog.aviation.domain.GnssAviationAnalyzer
import com.flightlog.aviation.domain.MagneticDeclinationEngine
import com.flightlog.aviation.domain.RawFlightFix
import com.flightlog.aviation.domain.SolarTerminatorEngine
import com.flightlog.aviation.domain.TurbulenceAndLandingEngine
import com.flightlog.aviation.util.FlightFormatUtils
import com.flightlog.aviation.widget.FlightLogGlanceWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.atan2
import kotlin.math.sqrt

class FlightTrackerService : LifecycleService(), LocationListener, SensorEventListener {

    private lateinit var app: FlightLogApp
    private var locationManager: LocationManager? = null
    private var sensorManager: SensorManager? = null

    private val pointFilter = FlightPointFilter()
    private val barometerEngine = CabinBarometerEngine()
    private val phaseClassifier = FlightPhaseClassifier()
    private val turbulenceEngine = TurbulenceAndLandingEngine()

    @Volatile
    private var activeFlight: FlightEntity? = null
    private var originAirport: Airport? = null
    private var destinationAirport: Airport? = null
    private var isSimulated = false
    private var isPaused = false
    private var simSpeedMultiplier = 15
    private var simProgress = 0.0

    private var accumulatedDistanceM = 0.0
    private var maxAltitudeM = 0.0
    private var maxSpeedMps = 0f
    private var maxCabinAltM = 0.0
    private var minCabinPressureHpa = 0.0
    private var cumulativeCosmicMicroSv = 0.0
    private var pointCount = 0
    private var lastFixEpochMs = 0L
    private var lastSampledEpochMs = 0L
    private var lastDbPersistMs = 0L
    private var lastSpatialRefreshMs = 0L
    private var lastNotifUpdateMs = 0L
    private var lastWidgetUpdateMs = 0L
    private var latestBaroPressureHpa: Double? = null
    private var latestCabinAltM: Double? = null
    private var latestPitchDeg = 0f
    private var latestRollDeg = 0f
    private val isStopping = AtomicBoolean(false)
    private val sessionMutex = Mutex()
    @Volatile
    private var latestStartId = -1
    @Volatile
    private var latestSessionStartId = -1
    @Volatile
    private var lastPersistedFixEpochMs = 0L
    private var gnssRegistered = false
    private var speedSumMps = 0.0
    private var speedSampleCount = 0
    private var simElapsedMs = 0L
    private var simTakeoffSampled = false
    private var simTouchdownSampled = false
    private var lastAccelPublishMs = 0L
    private var lastPublishedTurbLevel = TurbulenceLevel.SMOOTH
    private var lastLandingScore: Int? = null

    private val liveTrackCoords = ArrayList<Pair<Double, Double>>(512)
    private val liveTrackSamples = ArrayList<TrackRenderSample>(512)
    private var tickJob: Job? = null
    private var persistJob: Job? = null

    private val gnssCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            val sats = ArrayList<SatelliteInfo>(status.satelliteCount)
            for (i in 0 until status.satelliteCount) {
                val constellation = when (status.getConstellationType(i)) {
                    GnssStatus.CONSTELLATION_GPS -> GnssConstellation.GPS
                    GnssStatus.CONSTELLATION_GALILEO -> GnssConstellation.GALILEO
                    GnssStatus.CONSTELLATION_GLONASS -> GnssConstellation.GLONASS
                    GnssStatus.CONSTELLATION_BEIDOU -> GnssConstellation.BEIDOU
                    GnssStatus.CONSTELLATION_QZSS -> GnssConstellation.QZSS
                    GnssStatus.CONSTELLATION_IRNSS -> GnssConstellation.IRNSS
                    GnssStatus.CONSTELLATION_SBAS -> GnssConstellation.SBAS
                    else -> GnssConstellation.UNKNOWN
                }
                val hasL5 = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && status.hasCarrierFrequencyHz(i)) {
                    val freqMhz = status.getCarrierFrequencyHz(i) / 1_000_000f
                    freqMhz in 1164f..1215f // L5 / E5a / B2a dual-band
                } else false

                sats.add(
                    SatelliteInfo(
                        svid = status.getSvid(i),
                        constellation = constellation,
                        azimuthDeg = status.getAzimuthDegrees(i),
                        elevationDeg = status.getElevationDegrees(i),
                        cn0DbHz = status.getCn0DbHz(i),
                        usedInFix = status.usedInFix(i),
                        hasDualFreqL5 = hasL5
                    )
                )
            }
            val metrics = GnssAviationAnalyzer.analyze(sats)
            LiveFlightTelemetryBus.update {
                it.copy(
                    satellitesVisible = metrics.satellitesVisible,
                    satellitesUsed = metrics.satellitesUsed,
                    dualBandL5Count = metrics.dualBandL5Count,
                    avgCn0DbHz = metrics.avgCn0DbHz,
                    hdop = metrics.hdop,
                    pdop = metrics.pdop,
                    windowReceptionQuality = metrics.windowQualityLabel,
                    satellites = sats
                )
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        app = application as FlightLogApp
        locationManager = getSystemService(LocationManager::class.java)
        sensorManager = getSystemService(SensorManager::class.java)
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        latestStartId = startId
        // On START_STICKY process-death restart (intent == null), always recover the active flight
        val action = intent?.action ?: ACTION_RESUME_RECOVERY

        when (action) {
            ACTION_START_LIVE, ACTION_START_SIM -> {
                val simulate = action == ACTION_START_SIM
                latestSessionStartId = startId
                if (!promoteForeground(getString(R.string.notif_flight_starting), useLocationType = !simulate)) {
                    return START_NOT_STICKY
                }
                val originIata = intent?.getStringExtra(EXTRA_ORIGIN_IATA)
                val destIata = intent?.getStringExtra(EXTRA_DEST_IATA)
                val flightNumber = intent?.getStringExtra(EXTRA_FLIGHT_NUMBER).orEmpty()
                val airline = intent?.getStringExtra(EXTRA_AIRLINE).orEmpty()
                val aircraftCode = intent?.getStringExtra(EXTRA_AIRCRAFT_CODE) ?: "A223"
                val seat = intent?.getStringExtra(EXTRA_SEAT).orEmpty()
                val cabinClassName = intent?.getStringExtra(EXTRA_CABIN_CLASS) ?: CabinClass.ECONOMY.name
                val simSpeed = intent?.getIntExtra(EXTRA_SIM_SPEED, 15) ?: 15

                lifecycleScope.launch {
                    sessionMutex.withLock {
                        startFlightSession(
                            originIata = originIata,
                            destIata = destIata,
                            flightNumber = flightNumber,
                            airline = airline,
                            aircraftCode = aircraftCode,
                            seatNumber = seat,
                            cabinClass = runCatching { CabinClass.valueOf(cabinClassName) }.getOrDefault(CabinClass.ECONOMY),
                            simulate = simulate,
                            simSpeed = simSpeed
                        )
                    }
                }
            }

            ACTION_RESUME_RECOVERY -> {
                latestSessionStartId = startId
                val preferLocation = intent?.getBooleanExtra(EXTRA_PREFER_LOCATION, true) ?: true
                if (!promoteForeground(getString(R.string.notif_flight_resuming), useLocationType = preferLocation)) {
                    return START_NOT_STICKY
                }
                lifecycleScope.launch {
                    sessionMutex.withLock {
                        resumeActiveFlightFromDb(triggerStartId = startId)
                    }
                }
            }

            ACTION_PAUSE_TOGGLE -> {
                isPaused = !isPaused
                LiveFlightTelemetryBus.update { it.copy(isPaused = isPaused) }
                updateNotification()
            }

            ACTION_SET_SIM_SPEED -> {
                val spd = (intent?.getIntExtra(EXTRA_SIM_SPEED, 15) ?: 15).coerceIn(1, 120)
                simSpeedMultiplier = spd
                LiveFlightTelemetryBus.update { it.copy(simSpeedMultiplier = spd) }
            }

            ACTION_STOP -> {
                lifecycleScope.launch {
                    stopFlightSession()
                }
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            super.onTimeout(startId, fgsType)
        }
        dataSyncTimedOut = true
        val flight = activeFlight
        stopSensorsAndTicker()
        activeFlight = null
        FlightWatchdogWorker.cancel(this)
        LiveFlightTelemetryBus.update {
            it.copy(isRecording = false, isPaused = false, positionSource = PositionSource.NONE)
        }
        if (flight != null) {
            postTapToResumeNotification(this, flight)
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    private fun promoteForeground(contentText: String, useLocationType: Boolean = true): Boolean {
        val notif = buildNotification(contentText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val hasFine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val hasCoarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

            if (useLocationType && (hasFine || hasCoarse)) {
                try {
                    ServiceCompat.startForeground(this, NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
                    return true
                } catch (_: SecurityException) {
                    // Android 14-16 throws SecurityException for background LOCATION FGS without ACCESS_BACKGROUND_LOCATION;
                    // safely fall back to DATA_SYNC below.
                } catch (_: IllegalStateException) {
                    // Fall through to DATA_SYNC attempt or clean abort if OS disallows background FGS start.
                }
            }

            return try {
                ServiceCompat.startForeground(this, NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                true
            } catch (_: SecurityException) {
                if (activeFlight == null) stopSelf()
                false
            } catch (_: IllegalStateException) {
                // Android 12-16 ForegroundServiceStartNotAllowedException (e.g. DATA_SYNC from BOOT_COMPLETED on Android 15+);
                // stop cleanly without crashing — FlightLogViewModel recovers the active flight when opened in foreground.
                if (activeFlight == null) stopSelf()
                false
            }
        } else {
            return try {
                startForeground(NOTIF_ID, notif)
                true
            } catch (_: SecurityException) {
                if (activeFlight == null) stopSelf()
                false
            } catch (_: IllegalStateException) {
                if (activeFlight == null) stopSelf()
                false
            }
        }
    }

    private suspend fun startFlightSession(
        originIata: String?,
        destIata: String?,
        flightNumber: String,
        airline: String,
        aircraftCode: String,
        seatNumber: String,
        cabinClass: CabinClass,
        simulate: Boolean,
        simSpeed: Int
    ) {
        stopSensorsAndTicker()
        app.worldRepository.ensureLoaded()

        originAirport = app.worldRepository.findAirportByIata(originIata)
        destinationAirport = app.worldRepository.findAirportByIata(destIata)
        if (simulate && (originAirport == null || destinationAirport == null)) {
            originAirport = app.worldRepository.findAirportByIata("RIX")
            destinationAirport = app.worldRepository.findAirportByIata("LHR")
        }

        isSimulated = simulate
        isPaused = false
        isStopping.set(false)
        dataSyncTimedOut = false
        cancelTapToResumeNotification(this)
        simSpeedMultiplier = simSpeed.coerceIn(1, 120)
        simProgress = 0.0
        simElapsedMs = 0L
        simTakeoffSampled = false
        simTouchdownSampled = false
        accumulatedDistanceM = 0.0
        maxAltitudeM = 0.0
        maxSpeedMps = 0f
        speedSumMps = 0.0
        speedSampleCount = 0
        maxCabinAltM = 0.0
        minCabinPressureHpa = 0.0
        cumulativeCosmicMicroSv = 0.0
        pointCount = 0
        lastFixEpochMs = 0L
        lastPersistedFixEpochMs = 0L
        lastSampledEpochMs = System.currentTimeMillis()
        lastDbPersistMs = 0L
        lastSpatialRefreshMs = 0L
        lastAccelPublishMs = 0L
        lastPublishedTurbLevel = TurbulenceLevel.SMOOTH
        lastLandingScore = null
        liveTrackCoords.clear()
        liveTrackSamples.clear()
        persistJob?.cancel()
        persistJob = null

        pointFilter.reset()
        barometerEngine.reset()
        phaseClassifier.reset()
        turbulenceEngine.reset()

        val created = app.flightRepository.createActiveFlight(
            origin = originAirport,
            destination = destinationAirport,
            flightNumber = flightNumber,
            airline = airline,
            aircraftCode = aircraftCode,
            seatNumber = seatNumber,
            cabinClass = cabinClass,
            isSimulated = simulate
        )
        activeFlight = created
        app.settingsRepository.setActiveFlightId(created.id)

        val initLat = originAirport?.lat ?: 56.9208
        val initLon = originAirport?.lon ?: 23.9707
        val hasBaro = sensorManager?.getDefaultSensor(Sensor.TYPE_PRESSURE) != null

        LiveFlightTelemetryBus.set(
            LiveFlightTelemetry(
                isRecording = true,
                isPaused = false,
                isSimulated = simulate,
                activeFlightId = created.id,
                flightNumber = created.flightNumber,
                aircraftCode = created.aircraftCode,
                originAirport = originAirport,
                destinationAirport = destinationAirport,
                cabinClass = cabinClass,
                positionSource = if (simulate) PositionSource.SIMULATED else PositionSource.NONE,
                lat = initLat,
                lon = initLon,
                hasValidFix = simulate,
                hasBarometerSensor = hasBaro || simulate,
                totalRouteDistanceM = created.greatCircleDistanceM,
                distanceRemainingM = created.greatCircleDistanceM,
                co2KgIcao = created.co2KgIcao,
                co2eKgRfi = created.co2eKgRfi,
                simSpeedMultiplier = simSpeedMultiplier,
                lastUpdatedMs = System.currentTimeMillis()
            )
        )

        if (!simulate) {
            registerHardwareSensors()
            startGnssListening()
        }
        startTickerLoop()
        FlightWatchdogWorker.schedule(this)
        updateNotification()
        refreshWidget()
    }

    private suspend fun resumeActiveFlightFromDb(triggerStartId: Int) {
        if (isStopping.get()) return
        app.worldRepository.ensureLoaded()
        val existing = app.flightRepository.getActiveFlight()
        if (existing == null) {
            if (latestSessionStartId == triggerStartId) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                if (latestStartId >= 0) stopSelf(latestStartId) else stopSelf()
            }
            return
        }
        dataSyncTimedOut = false
        cancelTapToResumeNotification(this)
        if (activeFlight?.id == existing.id && !isStopping.get() && tickJob?.isActive == true) {
            if (!isSimulated && !gnssRegistered) {
                startGnssListening()
            }
            return
        }
        stopSensorsAndTicker()
        activeFlight = existing
        originAirport = app.worldRepository.findAirportByIata(existing.originIata)
        destinationAirport = app.worldRepository.findAirportByIata(existing.destIata)
        isSimulated = existing.isSimulated
        isPaused = false
        isStopping.set(false)
        simSpeedMultiplier = app.settingsRepository.settingsFlow.first().simSpeedMultiplier.coerceIn(1, 120)
        accumulatedDistanceM = existing.distanceFlownM
        maxAltitudeM = existing.maxAltitudeM
        maxSpeedMps = existing.maxSpeedMps
        maxCabinAltM = existing.maxCabinAltitudeM
        minCabinPressureHpa = existing.minCabinPressureHpa
        cumulativeCosmicMicroSv = existing.cosmicDoseMicroSv
        lastSampledEpochMs = System.currentTimeMillis()
        lastFixEpochMs = 0L
        lastDbPersistMs = 0L
        lastSpatialRefreshMs = 0L
        lastPersistedFixEpochMs = 0L
        lastAccelPublishMs = 0L
        lastPublishedTurbLevel = TurbulenceLevel.SMOOTH
        lastLandingScore = existing.landingScore

        pointFilter.reset()
        barometerEngine.reset()
        turbulenceEngine.reset()
        turbulenceEngine.restoreState(
            minG = existing.minTurbulenceG,
            maxG = existing.maxTurbulenceG,
            peakTakeoffG = existing.peakTakeoffG,
            peakLandingG = existing.peakLandingG,
            landingScore = existing.landingScore
        )

        val existingPts = app.flightRepository.getPointsForFlight(existing.id)
        pointCount = existingPts.size
        speedSumMps = existingPts.filter { it.speedMps > 5f }.sumOf { it.speedMps.toDouble() }
        speedSampleCount = existingPts.count { it.speedMps > 5f }
        liveTrackCoords.clear()
        liveTrackSamples.clear()
        val tail = existingPts.takeLast(400)
        liveTrackCoords.addAll(tail.map { it.lat to it.lon })
        liveTrackSamples.addAll(
            tail.map { TrackRenderSample(it.lat, it.lon, it.altitudeM, it.speedMps, it.verticalG, it.phase) }
        )
        val lastPt = existingPts.lastOrNull()
        val lat = lastPt?.lat ?: existing.originLat ?: 56.9208
        val lon = lastPt?.lon ?: existing.originLon ?: 23.9707
        val wasAirborne = existing.maxAltitudeM > 300.0 || existingPts.any {
            it.phase == FlightPhase.CLIMB || it.phase == FlightPhase.CRUISE ||
                it.phase == FlightPhase.DESCENT || it.phase == FlightPhase.APPROACH
        }
        phaseClassifier.restoreState(lastPt?.phase ?: FlightPhase.PARKED, wasAirborne)
        val aircraft = AircraftCatalog.findByCode(existing.aircraftCode)
        if (isSimulated) {
            val simRec = FlightSimulatorEngine.estimateRecoveryState(
                distanceFlownM = existing.distanceFlownM,
                greatCircleDistanceM = existing.greatCircleDistanceM,
                aircraft = aircraft
            )
            simProgress = simRec.progress
            simElapsedMs = simRec.elapsedMs
            simTakeoffSampled = simRec.takeoffSampled
            simTouchdownSampled = simRec.touchdownSampled
        } else {
            simProgress = 0.0
            simElapsedMs = 0L
            simTakeoffSampled = false
            simTouchdownSampled = false
        }
        val hasBaro = sensorManager?.getDefaultSensor(Sensor.TYPE_PRESSURE) != null
        val nowMs = System.currentTimeMillis()
        val restoredElapsedMs = if (isSimulated && simElapsedMs > 0L) {
            simElapsedMs
        } else {
            (nowMs - existing.startTimeMs).coerceAtLeast(0L)
        }
        val restoredAltM = lastPt?.altitudeM ?: 0.0
        val restoredSpeedMps = lastPt?.speedMps ?: 0f
        val restoredProgress = FlightProgressEngine.computeProgress(
            origin = originAirport,
            destination = destinationAirport,
            currentLat = lat,
            currentLon = lon,
            altitudeFt = restoredAltM * AviationGeoMath.FEET_PER_METER,
            groundSpeedMps = restoredSpeedMps,
            nowEpochMs = nowMs,
            fallbackCruiseKts = aircraft.cruiseSpeedKts,
            accumulatedTrackM = accumulatedDistanceM
        )
        val restoredDistRemainingM = if (originAirport != null && destinationAirport != null) {
            restoredProgress.distanceRemainingM
        } else {
            (existing.greatCircleDistanceM - accumulatedDistanceM).coerceAtLeast(0.0)
        }
        val restoredProgFrac = if (originAirport != null && destinationAirport != null) {
            restoredProgress.progressFraction
        } else if (existing.greatCircleDistanceM > 1000.0) {
            (accumulatedDistanceM / existing.greatCircleDistanceM).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }

        LiveFlightTelemetryBus.set(
            LiveFlightTelemetry(
                isRecording = true,
                isSimulated = isSimulated,
                activeFlightId = existing.id,
                flightNumber = existing.flightNumber,
                aircraftCode = existing.aircraftCode,
                originAirport = originAirport,
                destinationAirport = destinationAirport,
                cabinClass = existing.cabinClass,
                positionSource = if (isSimulated) PositionSource.SIMULATED else PositionSource.NONE,
                hasBarometerSensor = hasBaro || isSimulated,
                lat = lat,
                lon = lon,
                hasValidFix = lastPt != null || isSimulated,
                altitudeM = restoredAltM,
                groundSpeedMps = restoredSpeedMps,
                trueTrackDeg = lastPt?.bearingDeg ?: 0f,
                cabinPressureHpa = lastPt?.cabinPressureHpa,
                cabinAltitudeM = lastPt?.cabinAltitudeM,
                flightPhase = lastPt?.phase ?: FlightPhase.PARKED,
                distanceFlownM = accumulatedDistanceM,
                distanceRemainingM = restoredDistRemainingM,
                totalRouteDistanceM = existing.greatCircleDistanceM,
                progressFraction = restoredProgFrac,
                elapsedMs = restoredElapsedMs,
                etaEpochMs = restoredProgress.etaEpochMs,
                eteSeconds = restoredProgress.eteSeconds,
                minVerticalG = if (existing.minTurbulenceG in 0.1f..1.0f) existing.minTurbulenceG else 1.0f,
                maxVerticalG = if (existing.maxTurbulenceG in 1.0f..3.5f) existing.maxTurbulenceG else 1.0f,
                peakTakeoffG = existing.peakTakeoffG,
                peakLandingG = existing.peakLandingG,
                landingScore = existing.landingScore,
                cumulativeCosmicDoseMicroSv = cumulativeCosmicMicroSv,
                co2KgIcao = existing.co2KgIcao,
                co2eKgRfi = existing.co2eKgRfi,
                liveTrackPoints = liveTrackCoords.toList(),
                liveTrackSamples = liveTrackSamples.toList(),
                maxAltitudeM = maxAltitudeM,
                maxSpeedMps = maxSpeedMps,
                simSpeedMultiplier = simSpeedMultiplier,
                lastUpdatedMs = nowMs
            )
        )
        if (!isSimulated) {
            registerHardwareSensors()
            startGnssListening()
        }
        startTickerLoop()
        FlightWatchdogWorker.schedule(this)
        updateNotification()
        refreshWidget()
    }

    @SuppressLint("MissingPermission")
    private fun startGnssListening() {
        val hasFine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine) return
        val lm = locationManager ?: return
        runCatching {
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1500L, 0f, this, Looper.getMainLooper())
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                lm.registerGnssStatusCallback(mainExecutor, gnssCallback)
            } else {
                @Suppress("DEPRECATION")
                lm.registerGnssStatusCallback(gnssCallback, Handler(Looper.getMainLooper()))
            }
            gnssRegistered = true
        }
    }

    private fun registerHardwareSensors() {
        val sm = sensorManager ?: return
        sm.getDefaultSensor(Sensor.TYPE_PRESSURE)?.let { baro ->
            sm.registerListener(this, baro, SensorManager.SENSOR_DELAY_NORMAL)
        }
        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { accel ->
            sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_UI)
        }
    }

    override fun onLocationChanged(location: Location) {
        if (isPaused || isSimulated) return
        val now = System.currentTimeMillis()
        val raw = RawFlightFix(
            timestampMs = now,
            lat = location.latitude,
            lon = location.longitude,
            altitudeM = if (location.hasAltitude()) location.altitude else LiveFlightTelemetryBus.telemetry.value.altitudeM,
            speedMps = if (location.hasSpeed()) location.speed else 0f,
            bearingDeg = if (location.hasBearing()) location.bearing else LiveFlightTelemetryBus.telemetry.value.trueTrackDeg,
            accuracyM = if (location.hasAccuracy()) location.accuracy else 25f
        )
        val filtered = pointFilter.filter(raw)
        if (!filtered.accepted) return

        lastFixEpochMs = now
        accumulatedDistanceM += filtered.segmentDistanceM
        processPositionUpdate(
            nowMs = now,
            lat = filtered.lat,
            lon = filtered.lon,
            altitudeM = filtered.altitudeM,
            speedMps = filtered.speedMps,
            vsiMps = filtered.verticalSpeedMps,
            bearingDeg = filtered.bearingDeg,
            accuracyM = raw.accuracyM,
            source = PositionSource.GNSS_LIVE,
            simBaroHpa = null,
            simLoadG = null,
            simTakeoffG = 0f,
            simPitch = null,
            simRoll = null
        )
    }

    @Deprecated("Deprecated in Android API")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    override fun onSensorChanged(event: SensorEvent) {
        if (isPaused || isSimulated) return
        val now = System.currentTimeMillis()
        when (event.sensor.type) {
            Sensor.TYPE_PRESSURE -> {
                val hpa = event.values[0].toDouble()
                val curAltM = LiveFlightTelemetryBus.telemetry.value.altitudeM
                val reading = barometerEngine.processSample(now, hpa, curAltM)
                latestBaroPressureHpa = reading.pressureHpa
                latestCabinAltM = reading.cabinAltitudeM
                if (reading.cabinAltitudeM > maxCabinAltM) maxCabinAltM = reading.cabinAltitudeM
                if (minCabinPressureHpa == 0.0 || reading.pressureHpa < minCabinPressureHpa) {
                    minCabinPressureHpa = reading.pressureHpa
                }
                LiveFlightTelemetryBus.update {
                    it.copy(
                        hasBarometerSensor = true,
                        cabinPressureHpa = reading.pressureHpa,
                        cabinAltitudeM = reading.cabinAltitudeM,
                        cabinPressureRateHpaPerMin = reading.pressureRateHpaPerMin,
                        fuselageDiffPsi = reading.fuselageDiffPsi,
                        earEqualizationAlert = reading.earEqualizationAlert,
                        cabinBoilingPointC = reading.cabinBoilingPointC
                    )
                }
            }

            Sensor.TYPE_ACCELEROMETER -> {
                val ax = event.values[0]
                val ay = event.values[1]
                val az = event.values[2]
                // Smooth artificial horizon pitch & roll
                val pitch = Math.toDegrees(atan2(ay.toDouble(), sqrt((ax * ax + az * az).toDouble()))).toFloat()
                val roll = Math.toDegrees(atan2(-ax.toDouble(), az.toDouble())).toFloat()
                latestPitchDeg = latestPitchDeg * 0.85f + pitch * 0.15f
                latestRollDeg = latestRollDeg * 0.85f + roll * 0.15f

                val cur = LiveFlightTelemetryBus.telemetry.value
                val refElevFt = (if (phaseClassifier.hasBeenAirborne()) destinationAirport?.elevationFt else originAirport?.elevationFt)
                    ?.toDouble() ?: 0.0
                val aglFt = (cur.altitudeFt - refElevFt).coerceAtLeast(0.0)
                val turb = turbulenceEngine.processAccelSample(
                    ax = ax,
                    ay = ay,
                    az = az,
                    phase = cur.flightPhase,
                    verticalSpeedFpm = cur.verticalSpeedFpm,
                    timestampMs = now,
                    aglFt = aglFt
                )
                // Throttle UI StateFlow emission to ~5 Hz (200 ms) to avoid 50 FPS Compose recomposition drain,
                // while publishing immediately on turbulence band transition or touchdown score capture.
                val urgent = turb.level != lastPublishedTurbLevel || turb.landingScore != lastLandingScore
                if (urgent || now - lastAccelPublishMs >= 200L) {
                    lastAccelPublishMs = now
                    lastPublishedTurbLevel = turb.level
                    lastLandingScore = turb.landingScore
                    LiveFlightTelemetryBus.update {
                        it.copy(
                            pitchDeg = latestPitchDeg,
                            rollDeg = latestRollDeg,
                            currentVerticalG = turb.currentVerticalG,
                            turbulenceRmsG = turb.rmsDeltaG,
                            turbulenceLevel = turb.level,
                            minVerticalG = turb.minG,
                            maxVerticalG = turb.maxG,
                            peakTakeoffG = turb.peakTakeoffG,
                            peakLandingG = turb.peakLandingG,
                            landingScore = turb.landingScore,
                            recentGHistory = turb.recentGHistory
                        )
                    }
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun startTickerLoop() {
        tickJob?.cancel()
        tickJob = lifecycleScope.launch {
            while (isActive) {
                delay(1000L)
                if (isStopping.get()) break
                if (isPaused) continue
                val now = System.currentTimeMillis()
                if (isSimulated) {
                    runSimulatedTick(now)
                } else {
                    runDeadReckoningCheck(now)
                }
            }
        }
    }

    private fun runSimulatedTick(now: Long) {
        val origin = originAirport ?: return
        val dest = destinationAirport ?: return
        val flight = activeFlight ?: return
        val aircraft = AircraftCatalog.findByCode(flight.aircraftCode)
        val totalDistM = AviationGeoMath.distanceMeters(origin.lat, origin.lon, dest.lat, dest.lon).coerceAtLeast(10_000.0)
        val nominalSec = totalDistM / (aircraft.cruiseSpeedKts / AviationGeoMath.KTS_PER_MPS)
        val rawStep = (simSpeedMultiplier.toDouble() * 4.0) / nominalSec.coerceAtLeast(300.0)
        val targetProgress = (simProgress + rawStep).coerceAtMost(1.0)
        // Guarantee sampling takeoff (0.03) and runway touchdown (0.987) milestones even at 60x-120x sim speed
        val nextProgress = when {
            !simTakeoffSampled && simProgress < 0.03 && targetProgress >= 0.03 -> {
                simTakeoffSampled = true
                0.03
            }
            !simTouchdownSampled && simProgress < 0.987 && targetProgress >= 0.987 -> {
                simTouchdownSampled = true
                0.987
            }
            else -> targetProgress
        }
        val actualStep = (nextProgress - simProgress).coerceAtLeast(0.0)
        simProgress = nextProgress
        simElapsedMs += (actualStep * nominalSec * 1000.0).toLong()

        val prev = LiveFlightTelemetryBus.telemetry.value
        val sample = FlightSimulatorEngine.sampleAtProgress(
            origin = origin,
            destination = dest,
            aircraft = aircraft,
            progressRaw = simProgress
        )
        if (prev.hasValidFix) {
            accumulatedDistanceM += AviationGeoMath.distanceMeters(prev.lat, prev.lon, sample.lat, sample.lon)
        }

        // Inject synthetic multi-constellation GNSS satellites for realistic skyplot preview
        if (prev.satellites.isEmpty()) {
            val demoSats = listOf(
                SatelliteInfo(1, GnssConstellation.GPS, 35f, 58f, 38f, true, true),
                SatelliteInfo(7, GnssConstellation.GPS, 118f, 44f, 35f, true, true),
                SatelliteInfo(14, GnssConstellation.GPS, 212f, 62f, 41f, true, false),
                SatelliteInfo(22, GnssConstellation.GPS, 305f, 31f, 29f, true, true),
                SatelliteInfo(4, GnssConstellation.GALILEO, 72f, 68f, 42f, true, true),
                SatelliteInfo(11, GnssConstellation.GALILEO, 165f, 39f, 33f, true, true),
                SatelliteInfo(25, GnssConstellation.GALILEO, 260f, 52f, 37f, true, true),
                SatelliteInfo(3, GnssConstellation.GLONASS, 15f, 28f, 26f, true, false),
                SatelliteInfo(19, GnssConstellation.BEIDOU, 240f, 22f, 24f, false, false)
            )
            val gm = GnssAviationAnalyzer.analyze(demoSats)
            LiveFlightTelemetryBus.update {
                it.copy(
                    satellitesVisible = gm.satellitesVisible,
                    satellitesUsed = gm.satellitesUsed,
                    dualBandL5Count = gm.dualBandL5Count,
                    avgCn0DbHz = gm.avgCn0DbHz,
                    hdop = gm.hdop,
                    pdop = gm.pdop,
                    windowReceptionQuality = "SIMULATED WINDOW LOCK",
                    satellites = demoSats
                )
            }
        }

        processPositionUpdate(
            nowMs = now,
            lat = sample.lat,
            lon = sample.lon,
            altitudeM = sample.altitudeM,
            speedMps = sample.groundSpeedMps,
            vsiMps = sample.verticalSpeedMps,
            bearingDeg = sample.bearingDeg,
            accuracyM = 5f,
            source = PositionSource.SIMULATED,
            simBaroHpa = sample.cabinPressureHpa,
            simLoadG = sample.verticalG,
            simTakeoffG = sample.takeoffHorizG,
            simPitch = sample.pitchDeg,
            simRoll = sample.rollDeg
        )

        if (sample.isFinished) {
            lifecycleScope.launch { stopFlightSession() }
        }
    }

    private suspend fun runDeadReckoningCheck(now: Long) {
        val cur = LiveFlightTelemetryBus.telemetry.value
        val settings = app.settingsRepository.settingsFlow.first()
        val staleSec = if (lastFixEpochMs > 0L) (now - lastFixEpochMs) / 1000L else (now - (activeFlight?.startTimeMs ?: now)) / 1000L
        LiveFlightTelemetryBus.update {
            it.copy(
                elapsedMs = now - (activeFlight?.startTimeMs ?: now),
                secondsSinceLastGnssFix = staleSec
            )
        }
        // Only engage Faraday Dead-Reckoning after the aircraft is genuinely airborne and has not landed,
        // preventing false cruise projection while sitting at the departure gate or high-altitude arrival gate (DEN/MEX).
        val refElevM = (if (phaseClassifier.hasBeenAirborne()) destinationAirport?.elevationFt else originAirport?.elevationFt)
            ?.div(AviationGeoMath.FEET_PER_METER) ?: 0.0
        val aglM = (cur.altitudeM - refElevM).coerceAtLeast(0.0)
        val shouldEstimate = settings.deadReckoningFallbackEnabled &&
            staleSec >= 18L &&
            originAirport != null &&
            destinationAirport != null &&
            lastFixEpochMs > 0L &&
            phaseClassifier.hasBeenAirborne() &&
            cur.flightPhase != FlightPhase.LANDED &&
            (cur.groundSpeedMps > 45f || aglM > 500.0)

        if (shouldEstimate) {
            val aircraft = AircraftCatalog.findByCode(cur.aircraftCode)
            val (estPos, estBrg) = FlightProgressEngine.estimateDeadReckoningPosition(
                lastLat = cur.lat,
                lastLon = cur.lon,
                origin = originAirport,
                destination = destinationAirport,
                lastGroundSpeedMps = cur.groundSpeedMps,
                lastBearingDeg = cur.trueTrackDeg.toDouble(),
                elapsedSinceFixSec = 1.0,
                cruiseSpeedKts = aircraft.cruiseSpeedKts
            )
            val estSpeedMps = if (cur.groundSpeedMps > 45f) cur.groundSpeedMps else (aircraft.cruiseSpeedKts / AviationGeoMath.KTS_PER_MPS).toFloat()
            val estAltM = if (cur.altitudeM > 1000.0) cur.altitudeM else 10_668.0
            accumulatedDistanceM += AviationGeoMath.distanceMeters(cur.lat, cur.lon, estPos.lat, estPos.lon)
            processPositionUpdate(
                nowMs = now,
                lat = estPos.lat,
                lon = estPos.lon,
                altitudeM = estAltM,
                speedMps = estSpeedMps,
                vsiMps = 0f,
                bearingDeg = estBrg.toFloat(),
                accuracyM = 500f,
                source = PositionSource.DEAD_RECKONING,
                simBaroHpa = null,
                simLoadG = null,
                simTakeoffG = 0f,
                simPitch = null,
                simRoll = null
            )
        }
    }

    private fun processPositionUpdate(
        nowMs: Long,
        lat: Double,
        lon: Double,
        altitudeM: Double,
        speedMps: Float,
        vsiMps: Float,
        bearingDeg: Float,
        accuracyM: Float,
        source: PositionSource,
        simBaroHpa: Double?,
        simLoadG: Float?,
        simTakeoffG: Float,
        simPitch: Float?,
        simRoll: Float?
    ) {
        val flight = activeFlight ?: return
        if (isStopping.get()) return
        val aircraft = AircraftCatalog.findByCode(flight.aircraftCode)

        if (altitudeM > maxAltitudeM) maxAltitudeM = altitudeM
        if (speedMps > maxSpeedMps) maxSpeedMps = speedMps
        if (speedMps > 5f) {
            speedSumMps += speedMps.toDouble()
            speedSampleCount++
        }

        val dtHours = ((nowMs - lastSampledEpochMs).coerceIn(200L, 60_000L) / 3_600_000.0) *
            if (isSimulated) simSpeedMultiplier.toDouble() * 4.0 else 1.0
        lastSampledEpochMs = nowMs

        val doseRate = CosmicRadiationEngine.doseRateMicroSvPerHr(lat, lon, altitudeM)
        cumulativeCosmicMicroSv += doseRate * dtHours

        val altFt = altitudeM * AviationGeoMath.FEET_PER_METER
        val speedKts = speedMps * AviationGeoMath.KTS_PER_MPS
        val vsiFpm = vsiMps * AviationGeoMath.FPM_PER_MPS

        val progress = FlightProgressEngine.computeProgress(
            origin = originAirport,
            destination = destinationAirport,
            currentLat = lat,
            currentLon = lon,
            altitudeFt = altFt,
            groundSpeedMps = speedMps,
            nowEpochMs = nowMs,
            fallbackCruiseKts = aircraft.cruiseSpeedKts,
            accumulatedTrackM = accumulatedDistanceM
        )

        val phase = phaseClassifier.classify(
            groundSpeedKts = speedKts,
            altitudeFt = altFt,
            verticalSpeedFpm = vsiFpm,
            originElevationFt = originAirport?.elevationFt ?: 0,
            destElevationFt = destinationAirport?.elevationFt ?: 0,
            longitudinalG = simTakeoffG,
            distanceRemainingNm = if (destinationAirport != null) progress.distanceRemainingM / AviationGeoMath.METERS_PER_NM else null
        )

        val isa = AviationAtmosphereEngine.computeIsa(altitudeM)
        val mach = AviationAtmosphereEngine.estimateMach(speedMps, altitudeM)
        val windKts = AviationAtmosphereEngine.estimateWindComponentKts(speedKts, altFt, aircraft.cruiseSpeedKts)
        val decl = MagneticDeclinationEngine.declinationDeg(lat, lon)
        val magHdg = AviationGeoMath.normalizeBearing(bearingDeg.toDouble() - decl).toFloat()
        val semiRule = AviationAtmosphereEngine.semicircularRuleLabel(magHdg.toDouble(), altFt)

        val baroReading = simBaroHpa?.let { hpa ->
            barometerEngine.processSample(nowMs, hpa, altitudeM).also {
                latestBaroPressureHpa = it.pressureHpa
                latestCabinAltM = it.cabinAltitudeM
                if (it.cabinAltitudeM > maxCabinAltM) maxCabinAltM = it.cabinAltitudeM
                if (minCabinPressureHpa == 0.0 || it.pressureHpa < minCabinPressureHpa) minCabinPressureHpa = it.pressureHpa
            }
        }

        val destElevFt = destinationAirport?.elevationFt?.toDouble() ?: 0.0
        val aglFt = (altFt - (if (phaseClassifier.hasBeenAirborne()) destElevFt else (originAirport?.elevationFt?.toDouble() ?: 0.0))).coerceAtLeast(0.0)
        val turbSnapshot = simLoadG?.let { g ->
            turbulenceEngine.processSimulatedLoadG(g, phase, vsiFpm, simTakeoffG, nowMs, aglFt)
        }

        val effectiveCabinAltFt = (baroReading?.cabinAltitudeFt ?: (latestCabinAltM?.times(AviationGeoMath.FEET_PER_METER))
            ?: if (altFt > 10_000.0) aircraft.typicalCabinAltFt.toDouble() else altFt)
        val elapsedMs = if (isSimulated && simElapsedMs > 0L) simElapsedMs else (nowMs - flight.startTimeMs)
        val health = CabinHealthEngine.evaluate(
            cabinAltitudeFt = effectiveCabinAltFt,
            elapsedFlightMs = elapsedMs,
            earEqualizationAlert = baroReading?.earEqualizationAlert ?: LiveFlightTelemetryBus.telemetry.value.earEqualizationAlert
        )

        // Spatial discovery ("What's Below Me?", ETOPS Diversion Airports, Sun Window Side) every 4 seconds
        var countryName = LiveFlightTelemetryBus.telemetry.value.overflownCountry
        var countryIso = LiveFlightTelemetryBus.telemetry.value.overflownIso2
        var nearbyCities = LiveFlightTelemetryBus.telemetry.value.nearbyCities
        var diversions = LiveFlightTelemetryBus.telemetry.value.diversionAirports
        var sunInfo = LiveFlightTelemetryBus.telemetry.value.sunWindowInfo

        if (nowMs - lastSpatialRefreshMs >= 4_000L || countryName.isEmpty()) {
            lastSpatialRefreshMs = nowMs
            val world = app.worldRepository.worldData.value
            if (world.isLoaded) {
                val flyover = FlyoverAndDiversionEngine.analyze(
                    lat = lat,
                    lon = lon,
                    altitudeM = altitudeM,
                    groundSpeedMps = speedMps,
                    headingDeg = bearingDeg.toDouble(),
                    glideRatio = aircraft.glideRatio,
                    countries = world.countries,
                    cities = world.cities,
                    airports = world.airports
                )
                countryName = flyover.countryName
                countryIso = flyover.countryIso2
                nearbyCities = flyover.nearbyCities
                diversions = flyover.diversionAirports
            }
            sunInfo = SolarTerminatorEngine.computeSunWindowInfo(
                latDeg = lat,
                lonDeg = lon,
                altitudeM = altitudeM,
                headingDeg = bearingDeg.toDouble(),
                epochMs = nowMs
            )
        }

        val curG = turbSnapshot?.currentVerticalG ?: LiveFlightTelemetryBus.telemetry.value.currentVerticalG
        val lastCoord = liveTrackCoords.lastOrNull()
        if (lastCoord == null || AviationGeoMath.distanceMeters(lastCoord.first, lastCoord.second, lat, lon) > 150.0) {
            liveTrackCoords.add(lat to lon)
            liveTrackSamples.add(TrackRenderSample(lat, lon, altitudeM, speedMps, curG, phase))
            if (liveTrackCoords.size > 600) liveTrackCoords.removeAt(0)
            if (liveTrackSamples.size > 600) liveTrackSamples.removeAt(0)
        }

        val distKm = maxOf(progress.distanceFlownM, progress.totalRouteDistanceM, accumulatedDistanceM) / 1000.0
        val carbon = AviationCarbonEngine.calculate(distKm, aircraft, flight.cabinClass)

        LiveFlightTelemetryBus.update { cur ->
            cur.copy(
                isRecording = true,
                isPaused = isPaused,
                isSimulated = isSimulated,
                positionSource = source,
                lat = lat,
                lon = lon,
                hasValidFix = true,
                altitudeM = altitudeM,
                groundSpeedMps = speedMps,
                verticalSpeedMps = vsiMps,
                trueTrackDeg = bearingDeg,
                magneticHeadingDeg = magHdg,
                magneticDeclinationDeg = decl,
                accuracyM = accuracyM,
                pitchDeg = simPitch ?: cur.pitchDeg,
                rollDeg = simRoll ?: cur.rollDeg,
                distanceFlownM = if (originAirport != null && destinationAirport != null) progress.distanceFlownM else accumulatedDistanceM,
                distanceRemainingM = progress.distanceRemainingM,
                totalRouteDistanceM = progress.totalRouteDistanceM,
                progressFraction = progress.progressFraction,
                crossTrackErrorKm = progress.crossTrackErrorKm,
                elapsedMs = elapsedMs,
                etaEpochMs = progress.etaEpochMs,
                eteSeconds = progress.eteSeconds,
                midpointDistanceKm = progress.midpointDistanceKm,
                todDistanceNm = progress.todDistanceNm,
                todMinutesRemaining = progress.todMinutesRemaining,
                requiredDescentFpm = progress.requiredDescentFpm,
                estimatedOatC = isa.temperatureC,
                ambientPressureHpa = isa.pressureHpa,
                speedOfSoundKts = isa.speedOfSoundKts,
                estimatedMach = mach,
                windComponentKts = windKts,
                semicircularRuleLabel = semiRule,
                cabinPressureHpa = baroReading?.pressureHpa ?: cur.cabinPressureHpa,
                cabinAltitudeM = baroReading?.cabinAltitudeM ?: cur.cabinAltitudeM,
                cabinPressureRateHpaPerMin = baroReading?.pressureRateHpaPerMin ?: cur.cabinPressureRateHpaPerMin,
                fuselageDiffPsi = baroReading?.fuselageDiffPsi ?: cur.fuselageDiffPsi,
                earEqualizationAlert = baroReading?.earEqualizationAlert ?: cur.earEqualizationAlert,
                cabinBoilingPointC = baroReading?.cabinBoilingPointC ?: cur.cabinBoilingPointC,
                flightPhase = phase,
                currentVerticalG = turbSnapshot?.currentVerticalG ?: cur.currentVerticalG,
                turbulenceRmsG = turbSnapshot?.rmsDeltaG ?: cur.turbulenceRmsG,
                turbulenceLevel = turbSnapshot?.level ?: cur.turbulenceLevel,
                minVerticalG = turbSnapshot?.minG ?: cur.minVerticalG,
                maxVerticalG = turbSnapshot?.maxG ?: cur.maxVerticalG,
                peakTakeoffG = turbSnapshot?.peakTakeoffG ?: cur.peakTakeoffG,
                peakLandingG = turbSnapshot?.peakLandingG ?: cur.peakLandingG,
                landingScore = turbSnapshot?.landingScore ?: cur.landingScore,
                recentGHistory = turbSnapshot?.recentGHistory ?: cur.recentGHistory,
                cosmicDoseRateMicroSvPerHr = doseRate,
                cumulativeCosmicDoseMicroSv = cumulativeCosmicMicroSv,
                estimatedSpo2Pct = health.estimatedSpo2Pct,
                hypoxiaLevel = health.hypoxiaLevel,
                recommendedWaterMl = health.recommendedWaterMlSoFar,
                nextStretchMinutes = health.nextDvtStretchMinutes,
                dvtStretchDue = health.dvtStretchDue,
                co2KgIcao = carbon.co2KgIcaoDirect,
                co2eKgRfi = carbon.co2eKgRfi,
                overflownCountry = countryName,
                overflownIso2 = countryIso,
                nearbyCities = nearbyCities,
                diversionAirports = diversions,
                sunWindowInfo = sunInfo,
                liveTrackPoints = liveTrackCoords.toList(),
                liveTrackSamples = liveTrackSamples.toList(),
                maxAltitudeM = maxAltitudeM,
                maxSpeedMps = maxSpeedMps,
                secondsSinceLastGnssFix = if (source == PositionSource.GNSS_LIVE) 0L else cur.secondsSinceLastGnssFix,
                lastUpdatedMs = nowMs
            )
        }

        // Persist point to crash-safe WAL SQLite every 3 seconds (serialized & guarded against stop race)
        if (nowMs - lastDbPersistMs >= 3_000L && !isStopping.get()) {
            lastDbPersistMs = nowMs
            pointCount++
            val snap = LiveFlightTelemetryBus.telemetry.value
            val pt = FlightPointEntity(
                flightId = flight.id,
                timestampMs = nowMs,
                lat = lat,
                lon = lon,
                altitudeM = altitudeM,
                speedMps = speedMps,
                bearingDeg = bearingDeg,
                verticalSpeedMps = vsiMps,
                accuracyM = accuracyM,
                cabinPressureHpa = snap.cabinPressureHpa,
                cabinAltitudeM = snap.cabinAltitudeM,
                verticalG = snap.currentVerticalG,
                phase = phase,
                isEstimated = source == PositionSource.DEAD_RECKONING
            )
            val prevPersist = persistJob
            persistJob = lifecycleScope.launch(Dispatchers.IO) {
                prevPersist?.join()
                if (isStopping.get() || activeFlight?.id != flight.id) return@launch
                app.flightRepository.insertPoint(pt)
                lastPersistedFixEpochMs = nowMs
                val updated = flight.copy(
                    distanceFlownM = maxOf(accumulatedDistanceM, snap.distanceFlownM),
                    maxAltitudeM = maxAltitudeM,
                    maxSpeedMps = maxSpeedMps,
                    maxCabinAltitudeM = maxCabinAltM,
                    minCabinPressureHpa = minCabinPressureHpa,
                    maxTurbulenceG = snap.maxVerticalG,
                    minTurbulenceG = snap.minVerticalG,
                    peakTakeoffG = snap.peakTakeoffG,
                    peakLandingG = snap.peakLandingG,
                    landingScore = snap.landingScore,
                    cosmicDoseMicroSv = cumulativeCosmicMicroSv,
                    co2KgIcao = snap.co2KgIcao,
                    co2eKgRfi = snap.co2eKgRfi,
                    pointCount = pointCount
                )
                if (!isStopping.get() && activeFlight?.id == flight.id) {
                    activeFlight = updated
                    app.flightRepository.updateFlight(updated)
                }
            }
        }

        if (nowMs - lastNotifUpdateMs >= 4_000L) {
            lastNotifUpdateMs = nowMs
            updateNotification()
        }
        if (nowMs - lastWidgetUpdateMs >= 15_000L) {
            lastWidgetUpdateMs = nowMs
            refreshWidget()
        }
    }

    private suspend fun stopFlightSession() {
        // Atomic re-entrancy guard: prevents duplicate final point / double Room update
        // if simulator finishes simultaneously with user tapping Stop.
        if (!isStopping.compareAndSet(false, true)) return
        try {
            sessionMutex.withLock {
                val stoppingSessionStartId = latestSessionStartId
                stopSensorsAndTicker()
                // Wait for any in-flight 3-second DB persist to finish so it can never resurrect isActive=true
                persistJob?.join()
                persistJob = null

                val flight = activeFlight
                activeFlight = null
                val snap = LiveFlightTelemetryBus.telemetry.value
                val now = System.currentTimeMillis()
                if (flight != null) {
                    if (snap.hasValidFix && lastPersistedFixEpochMs != snap.lastUpdatedMs) {
                        app.flightRepository.insertPoint(
                            FlightPointEntity(
                                flightId = flight.id,
                                timestampMs = now,
                                lat = snap.lat,
                                lon = snap.lon,
                                altitudeM = snap.altitudeM,
                                speedMps = snap.groundSpeedMps,
                                bearingDeg = snap.trueTrackDeg,
                                verticalSpeedMps = snap.verticalSpeedMps,
                                accuracyM = snap.accuracyM,
                                cabinPressureHpa = snap.cabinPressureHpa,
                                cabinAltitudeM = snap.cabinAltitudeM,
                                verticalG = snap.currentVerticalG,
                                phase = snap.flightPhase,
                                isEstimated = snap.positionSource == PositionSource.DEAD_RECKONING
                            )
                        )
                    }
                    val authoritativePointCount = app.flightRepository.getPointCount(flight.id)
                    pointCount = authoritativePointCount
                    val effectiveEndMs = if (isSimulated && simElapsedMs > 60_000L) {
                        flight.startTimeMs + simElapsedMs
                    } else {
                        now
                    }
                    val durSec = ((effectiveEndMs - flight.startTimeMs) / 1000.0).coerceAtLeast(1.0)
                    val finalDistM = maxOf(accumulatedDistanceM, snap.distanceFlownM)
                    val computedAvgSpeed = if (speedSampleCount > 0) {
                        (speedSumMps / speedSampleCount).toFloat()
                    } else {
                        (finalDistM / durSec).toFloat().coerceAtMost(380f)
                    }
                    val finished = flight.copy(
                        endTimeMs = effectiveEndMs,
                        distanceFlownM = finalDistM,
                        maxAltitudeM = maxAltitudeM,
                        maxSpeedMps = maxSpeedMps,
                        avgSpeedMps = computedAvgSpeed,
                        maxCabinAltitudeM = maxCabinAltM,
                        minCabinPressureHpa = minCabinPressureHpa,
                        maxTurbulenceG = snap.maxVerticalG,
                        minTurbulenceG = snap.minVerticalG,
                        peakTakeoffG = snap.peakTakeoffG,
                        peakLandingG = snap.peakLandingG,
                        landingScore = snap.landingScore,
                        cosmicDoseMicroSv = cumulativeCosmicMicroSv,
                        co2KgIcao = snap.co2KgIcao,
                        co2eKgRfi = snap.co2eKgRfi,
                        isActive = false,
                        pointCount = authoritativePointCount
                    )
                    app.flightRepository.updateFlight(finished)
                }
                app.settingsRepository.setActiveFlightId(-1L)
                FlightWatchdogWorker.cancel(this)
                cancelTapToResumeNotification(this)
                LiveFlightTelemetryBus.update {
                    it.copy(isRecording = false, isPaused = false, activeFlightId = null, positionSource = PositionSource.NONE)
                }
                refreshWidget()
                if (latestSessionStartId == stoppingSessionStartId) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    if (latestStartId >= 0) stopSelf(latestStartId) else stopSelf()
                }
            }
        } finally {
            isStopping.set(false)
        }
    }

    private fun stopSensorsAndTicker() {
        tickJob?.cancel()
        tickJob = null
        gnssRegistered = false
        runCatching { locationManager?.removeUpdates(this) }
        runCatching { locationManager?.unregisterGnssStatusCallback(gnssCallback) }
        runCatching { sensorManager?.unregisterListener(this) }
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val ch = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_tracking_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notif_channel_tracking_desc)
            setShowBadge(false)
        }
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FlightTrackerService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val snap = LiveFlightTelemetryBus.telemetry.value
        val title = buildString {
            if (snap.isSimulated) append("[SIM] ")
            if (snap.originAirport != null && snap.destinationAirport != null) {
                append("${snap.originAirport.iata} → ${snap.destinationAirport.iata}")
            } else {
                append(getString(R.string.app_name))
            }
            if (snap.isPaused) append(" (PAUSED)")
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_flightlog)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.btn_end_flight), stopIntent)
            .build()
    }

    private fun updateNotification() {
        val snap = LiveFlightTelemetryBus.telemetry.value
        val altTxt = String.format(Locale.US, "FL%03d · %.0f kt", snap.flightLevel, snap.groundSpeedKts)
        val remTxt = if (snap.totalRouteDistanceM > 1000.0) {
            " · ${(snap.progressFraction * 100).toInt()}% · ${FlightFormatUtils.formatDurationSeconds(snap.eteSeconds ?: 0L)} left"
        } else {
            " · ${snap.overflownCountry}"
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm?.notify(NOTIF_ID, buildNotification("$altTxt$remTxt"))
    }

    private fun refreshWidget() {
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { FlightLogGlanceWidget().updateAll(this@FlightTrackerService) }
        }
    }

    override fun onDestroy() {
        stopSensorsAndTicker()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "flightlog_live_tracking"
        private const val NOTIF_ID = 4101
        private const val NOTIF_ID_RESUME = 4102

        @Volatile
        private var dataSyncTimedOut = false

        const val ACTION_START_LIVE = "com.flightlog.aviation.ACTION_START_LIVE"
        const val ACTION_START_SIM = "com.flightlog.aviation.ACTION_START_SIM"
        const val ACTION_RESUME_RECOVERY = "com.flightlog.aviation.ACTION_RESUME_RECOVERY"
        const val ACTION_PAUSE_TOGGLE = "com.flightlog.aviation.ACTION_PAUSE_TOGGLE"
        const val ACTION_SET_SIM_SPEED = "com.flightlog.aviation.ACTION_SET_SIM_SPEED"
        const val ACTION_STOP = "com.flightlog.aviation.ACTION_STOP"

        const val EXTRA_ORIGIN_IATA = "extra_origin_iata"
        const val EXTRA_DEST_IATA = "extra_dest_iata"
        const val EXTRA_FLIGHT_NUMBER = "extra_flight_number"
        const val EXTRA_AIRLINE = "extra_airline"
        const val EXTRA_AIRCRAFT_CODE = "extra_aircraft_code"
        const val EXTRA_SEAT = "extra_seat"
        const val EXTRA_CABIN_CLASS = "extra_cabin_class"
        const val EXTRA_SIM_SPEED = "extra_sim_speed"
        const val EXTRA_PREFER_LOCATION = "extra_prefer_location"

        fun startLive(
            context: Context,
            originIata: String?,
            destIata: String?,
            flightNumber: String,
            airline: String,
            aircraftCode: String,
            seat: String,
            cabinClass: CabinClass
        ) {
            val i = Intent(context, FlightTrackerService::class.java).apply {
                action = ACTION_START_LIVE
                putExtra(EXTRA_ORIGIN_IATA, originIata)
                putExtra(EXTRA_DEST_IATA, destIata)
                putExtra(EXTRA_FLIGHT_NUMBER, flightNumber)
                putExtra(EXTRA_AIRLINE, airline)
                putExtra(EXTRA_AIRCRAFT_CODE, aircraftCode)
                putExtra(EXTRA_SEAT, seat)
                putExtra(EXTRA_CABIN_CLASS, cabinClass.name)
            }
            runCatching { ContextCompat.startForegroundService(context, i) }
        }

        fun startSimulated(
            context: Context,
            originIata: String,
            destIata: String,
            flightNumber: String,
            aircraftCode: String,
            cabinClass: CabinClass,
            simSpeed: Int = 15
        ) {
            val i = Intent(context, FlightTrackerService::class.java).apply {
                action = ACTION_START_SIM
                putExtra(EXTRA_ORIGIN_IATA, originIata)
                putExtra(EXTRA_DEST_IATA, destIata)
                putExtra(EXTRA_FLIGHT_NUMBER, flightNumber)
                putExtra(EXTRA_AIRCRAFT_CODE, aircraftCode)
                putExtra(EXTRA_CABIN_CLASS, cabinClass.name)
                putExtra(EXTRA_SIM_SPEED, simSpeed)
            }
            runCatching { ContextCompat.startForegroundService(context, i) }
        }

        fun resumeRecovery(context: Context, preferLocation: Boolean = true) {
            val i = Intent(context, FlightTrackerService::class.java).apply {
                action = ACTION_RESUME_RECOVERY
                putExtra(EXTRA_PREFER_LOCATION, preferLocation)
            }
            runCatching { ContextCompat.startForegroundService(context, i) }
        }

        /**
         * Android 11–16 safe background recovery entrypoint for BootCompletedReceiver & FlightWatchdogWorker.
         * Pre-evaluates OS FGS eligibility before calling startForegroundService() so Android 15+
         * BOOT_COMPLETED without ACCESS_BACKGROUND_LOCATION never triggers ForegroundServiceDidNotStartInTimeException.
         */
        fun attemptBackgroundRecovery(
            context: Context,
            activeFlight: FlightEntity,
            isBootOrPackageRestart: Boolean
        ) {
            val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val hasBg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
            when (
                BackgroundFgsRecoveryPolicy.decide(
                    sdkInt = Build.VERSION.SDK_INT,
                    hasFineOrCoarseLocation = hasFine || hasCoarse,
                    hasBackgroundLocation = hasBg,
                    isBootOrPackageRestart = isBootOrPackageRestart,
                    dataSyncTimedOut = dataSyncTimedOut
                )
            ) {
                BackgroundRecoveryAction.START_LOCATION_FGS -> resumeRecovery(context, preferLocation = true)
                BackgroundRecoveryAction.START_DATA_SYNC_FGS -> resumeRecovery(context, preferLocation = false)
                BackgroundRecoveryAction.DEFER_TO_FOREGROUND -> postTapToResumeNotification(context, activeFlight)
            }
        }

        fun postTapToResumeNotification(context: Context, flight: FlightEntity) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val hasNotif = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                if (!hasNotif) return
            }
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notif_channel_tracking_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.notif_channel_tracking_desc)
                    setShowBadge(false)
                }
                nm.createNotificationChannel(ch)
            }
            val openIntent = PendingIntent.getActivity(
                context,
                2,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val title = if (flight.originIata.isNotBlank() && flight.destIata.isNotBlank()) {
                "${flight.originIata} → ${flight.destIata}"
            } else {
                context.getString(R.string.app_name)
            }
            val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_flightlog)
                .setContentTitle(title)
                .setContentText(context.getString(R.string.notif_flight_tap_to_resume))
                .setAutoCancel(true)
                .setContentIntent(openIntent)
                .build()
            runCatching { nm.notify(NOTIF_ID_RESUME, notif) }
        }

        private fun cancelTapToResumeNotification(context: Context) {
            runCatching {
                context.getSystemService(NotificationManager::class.java)?.cancel(NOTIF_ID_RESUME)
            }
        }

        fun stop(context: Context) {
            val i = Intent(context, FlightTrackerService::class.java).apply { action = ACTION_STOP }
            runCatching { context.startService(i) }
        }

        fun togglePause(context: Context) {
            val i = Intent(context, FlightTrackerService::class.java).apply { action = ACTION_PAUSE_TOGGLE }
            runCatching { context.startService(i) }
        }

        fun setSimSpeed(context: Context, speed: Int) {
            val i = Intent(context, FlightTrackerService::class.java).apply {
                action = ACTION_SET_SIM_SPEED
                putExtra(EXTRA_SIM_SPEED, speed)
            }
            runCatching { context.startService(i) }
        }
    }
}
