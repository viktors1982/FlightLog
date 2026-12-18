package com.flightlog.aviation.domain

import com.flightlog.aviation.data.model.AircraftProfile
import com.flightlog.aviation.data.model.Airport
import kotlin.math.PI
import kotlin.math.sin

data class SimFlightPreset(
    val id: String,
    val label: String,
    val originIata: String,
    val destIata: String,
    val flightNumber: String,
    val aircraftCode: String,
    val cruiseAltitudeFt: Int
)

data class SimulatedFlightSample(
    val progress: Double,
    val lat: Double,
    val lon: Double,
    val altitudeM: Double,
    val groundSpeedMps: Float,
    val verticalSpeedMps: Float,
    val bearingDeg: Float,
    val cabinPressureHpa: Double,
    val verticalG: Float,
    val takeoffHorizG: Float,
    val pitchDeg: Float,
    val rollDeg: Float,
    val isFinished: Boolean
)

data class SimRecoveryState(
    val progress: Double,
    val elapsedMs: Long,
    val takeoffSampled: Boolean,
    val touchdownSampled: Boolean
)

/**
 * Physics-driven flight simulator enabling full offline testing of Cockpit PFD, 3D Planet Globe,
 * Day/Night Terminator, Cabin Barometer Pressurization Curve, Turbulence, and Butter Landing Scorer
 * from anywhere on Earth.
 */
object FlightSimulatorEngine {

    /**
     * Restores simulated flight progress and proportional elapsed duration from persisted Room distance
     * after service/process recovery so completed simulated flights preserve realistic total duration.
     */
    fun estimateRecoveryState(
        distanceFlownM: Double,
        greatCircleDistanceM: Double,
        aircraft: AircraftProfile
    ): SimRecoveryState {
        if (greatCircleDistanceM <= 1_000.0) {
            return SimRecoveryState(0.0, 0L, takeoffSampled = false, touchdownSampled = false)
        }
        val totalDistM = greatCircleDistanceM.coerceAtLeast(10_000.0)
        val nominalSec = totalDistM / (aircraft.cruiseSpeedKts / AviationGeoMath.KTS_PER_MPS)
        val progress = (distanceFlownM / greatCircleDistanceM).coerceIn(0.0, 0.98)
        val elapsedMs = (progress * nominalSec * 1000.0).toLong().coerceAtLeast(0L)
        return SimRecoveryState(
            progress = progress,
            elapsedMs = elapsedMs,
            takeoffSampled = progress >= 0.03,
            touchdownSampled = progress >= 0.987
        )
    }

    val presets: List<SimFlightPreset> = listOf(
        SimFlightPreset("rix_lhr", "RIX → LHR · Riga to London", "RIX", "LHR", "BT651", "A223", 38_000),
        SimFlightPreset("rix_jfk", "RIX → JFK · Transatlantic", "RIX", "JFK", "BT901", "A359", 39_000),
        SimFlightPreset("lhr_hnd", "LHR → HND · Polar Route", "LHR", "HND", "BA007", "B789", 40_000),
        SimFlightPreset("fra_dxb", "FRA → DXB · Europe to Gulf", "FRA", "DXB", "EK046", "A388", 37_000),
        SimFlightPreset("lax_syd", "LAX → SYD · Pacific Crossing", "LAX", "SYD", "QF012", "B789", 38_000)
    )

    fun sampleAtProgress(
        origin: Airport,
        destination: Airport,
        aircraft: AircraftProfile,
        progressRaw: Double,
        cruiseAltitudeFt: Int = 37_000
    ): SimulatedFlightSample {
        val f = progressRaw.coerceIn(0.0, 1.0)
        val pos = AviationGeoMath.interpolateGreatCircle(origin.lat, origin.lon, destination.lat, destination.lon, f)
        val lookAhead = AviationGeoMath.interpolateGreatCircle(
            origin.lat, origin.lon, destination.lat, destination.lon, (f + 0.005).coerceAtMost(1.0)
        )
        val bearing = if (f < 0.999) {
            AviationGeoMath.initialBearingDeg(pos.lat, pos.lon, lookAhead.lat, lookAhead.lon)
        } else {
            AviationGeoMath.initialBearingDeg(origin.lat, origin.lon, destination.lat, destination.lon)
        }

        val originAltM = origin.elevationFt / AviationGeoMath.FEET_PER_METER
        val destAltM = destination.elevationFt / AviationGeoMath.FEET_PER_METER
        val ceilingAltM = aircraft.ceilingFt / AviationGeoMath.FEET_PER_METER
        val baseCruiseAltM = cruiseAltitudeFt.coerceAtMost(aircraft.ceilingFt) / AviationGeoMath.FEET_PER_METER
        val stepDeltaM = (600.0).coerceAtMost((ceilingAltM - baseCruiseAltM).coerceAtLeast(0.0))
        val steppedCruiseAltM = baseCruiseAltM + stepDeltaM
        val cruiseSpeedMps = (aircraft.cruiseSpeedKts / AviationGeoMath.KTS_PER_MPS).toFloat()

        // Flight phases along normalized progress f in [0, 1]:
        // 0.00..0.02 Taxi, 0.02..0.04 Takeoff Roll, 0.04..0.16 Climb, 0.16..0.82 Cruise,
        // 0.82..0.95 Descent, 0.95..0.99 Approach & Touchdown, 0.99..1.00 Rollout/Landed
        val altM: Double
        val speedMps: Float
        val vsiMps: Float
        val pitchDeg: Float
        var verticalG = 1.0f
        var takeoffG = 0f

        when {
            f < 0.02 -> {
                altM = originAltM
                speedMps = 8f
                vsiMps = 0f
                pitchDeg = 0f
            }
            f < 0.04 -> {
                val u = (f - 0.02) / 0.02
                altM = originAltM + u * 250.0
                speedMps = (12.0 + u * 75.0).toFloat()
                vsiMps = (u * 10.0).toFloat()
                pitchDeg = (u * 14.0).toFloat()
                takeoffG = 0.31f
                verticalG = 1.0f + (u * 0.14f).toFloat()
            }
            f < 0.16 -> {
                val u = (f - 0.04) / 0.12
                val smooth = sin(u * PI / 2.0)
                altM = originAltM + 250.0 + smooth * (baseCruiseAltM - originAltM - 250.0).coerceAtLeast(0.0)
                speedMps = (87.0 + smooth * (cruiseSpeedMps - 87.0)).toFloat()
                vsiMps = ((1.0 - u * 0.6) * 11.5).toFloat()
                pitchDeg = (9.0 - u * 6.5).toFloat()
                verticalG = 1.0f + (0.04 * sin(f * 310.0)).toFloat()
            }
            f < 0.82 -> {
                // Smooth step climb between f=0.52 and f=0.58 clamped cleanly to aircraft ceiling
                val stepFrac = ((f - 0.52) / 0.06).coerceIn(0.0, 1.0)
                val smoothStep = sin(stepFrac * PI / 2.0)
                altM = baseCruiseAltM + smoothStep * stepDeltaM
                val jetStreamDelta = (18.0 * sin(f * 2.0 * PI)).toFloat()
                speedMps = (cruiseSpeedMps + jetStreamDelta).coerceAtLeast(150f)
                vsiMps = if (stepFrac > 0.0 && stepFrac < 1.0 && stepDeltaM > 10.0) 4.0f else 0f
                pitchDeg = if (stepFrac > 0.0 && stepFrac < 1.0 && stepDeltaM > 10.0) 3.5f else 2.0f
                // Light-to-moderate turbulence pocket around f ~ 0.48
                val turbAmp = if (f in 0.45..0.52) 0.19 else 0.03
                verticalG = (1.0 + turbAmp * sin(f * 950.0) + turbAmp * 0.4 * sin(f * 2130.0)).toFloat()
            }
            f < 0.95 -> {
                val u = (f - 0.82) / 0.13
                val startDescAlt = steppedCruiseAltM
                val targetAppAlt = destAltM + 900.0
                altM = startDescAlt - u * (startDescAlt - targetAppAlt).coerceAtLeast(0.0)
                speedMps = (cruiseSpeedMps - u * (cruiseSpeedMps - 95.0)).toFloat()
                vsiMps = -9.0f
                pitchDeg = -2.5f
                verticalG = 1.0f + (0.05 * sin(f * 420.0)).toFloat()
            }
            f < 0.99 -> {
                val u = (f - 0.95) / 0.04
                altM = (destAltM + (1.0 - u) * 900.0).coerceAtLeast(destAltM)
                speedMps = (95.0 - u * 30.0).toFloat()
                vsiMps = -3.8f
                pitchDeg = if (u > 0.85) 4.0f else -3.0f
                // Touchdown spike right at f ~ 0.985
                verticalG = if (u > 0.88) 1.18f else 1.0f + (0.03 * sin(f * 500.0)).toFloat()
            }
            else -> {
                altM = destAltM
                speedMps = ((1.0 - (f - 0.99) / 0.01) * 45.0).toFloat().coerceAtLeast(0f)
                vsiMps = 0f
                pitchDeg = 0f
                verticalG = 1.0f
            }
        }

        // Realistic pressurized cabin altitude schedule: smoothly transitions from origin field elevation
        // up to typicalCabinAltFt at cruise, and back down to DESTINATION field elevation on arrival
        val cabinCeilingM = maxOf(aircraft.typicalCabinAltFt / AviationGeoMath.FEET_PER_METER, originAltM, destAltM)
        val fieldRefAltM = if (f < 0.5) originAltM else destAltM
        val cabinAltM = when {
            altM <= fieldRefAltM + 150.0 -> fieldRefAltM
            else -> {
                val ratio = ((altM - fieldRefAltM) / (steppedCruiseAltM - fieldRefAltM).coerceAtLeast(1000.0)).coerceIn(0.0, 1.0)
                fieldRefAltM + ratio * (cabinCeilingM - fieldRefAltM).coerceAtLeast(0.0)
            }
        }
        val cabinPressureHpa = CabinBarometerEngine.altitudeMToPressureHpa(cabinAltM)
        val rollDeg = (3.5 * sin(f * 18.0)).toFloat()

        return SimulatedFlightSample(
            progress = f,
            lat = pos.lat,
            lon = pos.lon,
            altitudeM = altM,
            groundSpeedMps = speedMps,
            verticalSpeedMps = vsiMps,
            bearingDeg = bearing.toFloat(),
            cabinPressureHpa = cabinPressureHpa,
            verticalG = verticalG,
            takeoffHorizG = takeoffG,
            pitchDeg = pitchDeg,
            rollDeg = rollDeg,
            isFinished = f >= 1.0
        )
    }
}
