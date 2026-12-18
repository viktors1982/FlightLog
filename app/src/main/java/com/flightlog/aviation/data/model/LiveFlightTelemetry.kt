package com.flightlog.aviation.data.model

data class SatelliteInfo(
    val svid: Int,
    val constellation: GnssConstellation,
    val azimuthDeg: Float,
    val elevationDeg: Float,
    val cn0DbHz: Float,
    val usedInFix: Boolean,
    val hasDualFreqL5: Boolean
)

data class NearbyFeature(
    val name: String,
    val subtitle: String,
    val lat: Double,
    val lon: Double,
    val distanceKm: Double,
    val bearingDeg: Double,
    val relativeClockHour: Int,
    val windowSide: SeatSide,
    val extraTag: String = ""
)

data class DiversionAirport(
    val airport: Airport,
    val distanceNm: Double,
    val distanceKm: Double,
    val bearingDeg: Double,
    val estimatedMinutes: Int,
    val withinGlideRange: Boolean
)

data class SunWindowInfo(
    val solarElevationDeg: Double,
    val solarAzimuthDeg: Double,
    val sunRelativeSide: SeatSide,
    val recommendedViewSide: SeatSide,
    val isDaylightAtAltitude: Boolean,
    val horizonDipDeg: Double,
    val sunriseUtcLabel: String,
    val sunsetUtcLabel: String,
    val goldenHourMinutesRemaining: Int?
)

data class TrackRenderSample(
    val lat: Double,
    val lon: Double,
    val altitudeM: Double,
    val speedMps: Float,
    val verticalG: Float,
    val phase: FlightPhase
)

data class LiveFlightTelemetry(
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val isSimulated: Boolean = false,
    val activeFlightId: Long? = null,
    val flightNumber: String = "",
    val aircraftCode: String = "A223",
    val originAirport: Airport? = null,
    val destinationAirport: Airport? = null,
    val cabinClass: CabinClass = CabinClass.ECONOMY,
    val positionSource: PositionSource = PositionSource.NONE,

    // Core position & kinematics
    val lat: Double = 56.9208,
    val lon: Double = 23.9707,
    val hasValidFix: Boolean = false,
    val altitudeM: Double = 0.0,
    val groundSpeedMps: Float = 0f,
    val verticalSpeedMps: Float = 0f,
    val trueTrackDeg: Float = 0f,
    val magneticHeadingDeg: Float = 0f,
    val magneticDeclinationDeg: Double = 0.0,
    val accuracyM: Float = 0f,
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,

    // Flight progress
    val distanceFlownM: Double = 0.0,
    val distanceRemainingM: Double = 0.0,
    val totalRouteDistanceM: Double = 0.0,
    val progressFraction: Float = 0f,
    val crossTrackErrorKm: Double = 0.0,
    val elapsedMs: Long = 0L,
    val etaEpochMs: Long? = null,
    val eteSeconds: Long? = null,
    val midpointDistanceKm: Double? = null,
    val todDistanceNm: Double? = null,
    val todMinutesRemaining: Int? = null,
    val requiredDescentFpm: Int? = null,

    // Aviation atmosphere & Mach
    val estimatedOatC: Double = 15.0,
    val ambientPressureHpa: Double = 1013.25,
    val speedOfSoundKts: Double = 661.5,
    val estimatedMach: Double = 0.0,
    val windComponentKts: Double = 0.0, // positive = tailwind, negative = headwind
    val semicircularRuleLabel: String = "—",

    // Cabin barometer & fuselage physics
    val hasBarometerSensor: Boolean = false,
    val cabinPressureHpa: Double? = null,
    val cabinAltitudeM: Double? = null,
    val cabinPressureRateHpaPerMin: Double = 0.0,
    val fuselageDiffPsi: Double = 0.0,
    val earEqualizationAlert: Boolean = false,
    val cabinBoilingPointC: Double = 100.0,

    // Flight phase, turbulence & G-loads
    val flightPhase: FlightPhase = FlightPhase.PARKED,
    val currentVerticalG: Float = 1.0f,
    val turbulenceRmsG: Float = 0f,
    val turbulenceLevel: TurbulenceLevel = TurbulenceLevel.SMOOTH,
    val minVerticalG: Float = 1.0f,
    val maxVerticalG: Float = 1.0f,
    val peakTakeoffG: Float = 0f,
    val peakLandingG: Float = 0f,
    val landingScore: Int? = null,
    val recentGHistory: List<Float> = emptyList(),

    // Health & Radiation & Emissions
    val cosmicDoseRateMicroSvPerHr: Double = 0.0,
    val cumulativeCosmicDoseMicroSv: Double = 0.0,
    val estimatedSpo2Pct: Double = 98.5,
    val hypoxiaLevel: String = "Optimal (Dreamliner/A350 class)",
    val recommendedWaterMl: Int = 0,
    val nextStretchMinutes: Int = 90,
    val dvtStretchDue: Boolean = false,
    val co2KgIcao: Double = 0.0,
    val co2eKgRfi: Double = 0.0,

    // GNSS & Window Seat Reception
    val satellitesVisible: Int = 0,
    val satellitesUsed: Int = 0,
    val dualBandL5Count: Int = 0,
    val avgCn0DbHz: Float = 0f,
    val hdop: Float = 0f,
    val pdop: Float = 0f,
    val windowReceptionQuality: String = "SEARCHING",
    val satellites: List<SatelliteInfo> = emptyList(),
    val secondsSinceLastGnssFix: Long = 0L,

    // Spatial Discovery ("What's Below Me?")
    val overflownCountry: String = "",
    val overflownIso2: String = "",
    val nearbyCities: List<NearbyFeature> = emptyList(),
    val diversionAirports: List<DiversionAirport> = emptyList(),
    val sunWindowInfo: SunWindowInfo? = null,

    // Live track snippet for fast map rendering
    val liveTrackPoints: List<Pair<Double, Double>> = emptyList(),
    val liveTrackSamples: List<TrackRenderSample> = emptyList(),
    val maxAltitudeM: Double = 0.0,
    val maxSpeedMps: Float = 0f,
    val simSpeedMultiplier: Int = 10,
    val lastUpdatedMs: Long = 0L
) {
    val altitudeFt: Double get() = altitudeM * 3.280839895
    val flightLevel: Int get() = (altitudeFt / 100.0).toInt()
    val groundSpeedKts: Double get() = groundSpeedMps * 1.943844492
    val groundSpeedKmh: Double get() = groundSpeedMps * 3.6
    val verticalSpeedFpm: Double get() = verticalSpeedMps * 196.8503937
    val cabinAltitudeFt: Double? get() = cabinAltitudeM?.let { it * 3.280839895 }
}
