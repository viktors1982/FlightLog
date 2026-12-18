package com.flightlog.aviation.domain

import kotlin.math.abs

data class RawFlightFix(
    val timestampMs: Long,
    val lat: Double,
    val lon: Double,
    val altitudeM: Double,
    val speedMps: Float,
    val bearingDeg: Float,
    val accuracyM: Float
)

data class FilteredFlightFix(
    val accepted: Boolean,
    val lat: Double,
    val lon: Double,
    val altitudeM: Double,
    val speedMps: Float,
    val bearingDeg: Float,
    val verticalSpeedMps: Float,
    val segmentDistanceM: Double,
    val rejectReason: String? = null
)

/**
 * Aviation-grade GNSS filter tuned specifically for commercial aircraft velocities
 * (up to 420 m/s = ~1,512 km/h / 816 kt tailwind cruise, up to 18,000 m altitude)
 * while aggressively rejecting indoor/cabin multipath teleport spikes and stationary drift.
 */
class FlightPointFilter {
    private var lastFix: RawFlightFix? = null
    private var smoothedAltM: Double? = null
    private var smoothedVsiMps: Float = 0f

    fun reset() {
        lastFix = null
        smoothedAltM = null
        smoothedVsiMps = 0f
    }

    fun filter(fix: RawFlightFix): FilteredFlightFix {
        // Reject impossible coordinates or extreme cabin multipath error (> 250 m)
        if (!fix.lat.isFinite() || !fix.lon.isFinite() || abs(fix.lat) > 90.0 || abs(fix.lon) > 180.0) {
            return reject(fix, "Invalid coordinate")
        }
        if (fix.accuracyM > 250f) {
            return reject(fix, "Poor GNSS accuracy (${fix.accuracyM.toInt()}m)")
        }

        val prev = lastFix
        if (prev == null) {
            lastFix = fix
            smoothedAltM = fix.altitudeM
            return FilteredFlightFix(
                accepted = true,
                lat = fix.lat,
                lon = fix.lon,
                altitudeM = fix.altitudeM,
                speedMps = fix.speedMps.coerceIn(0f, MAX_AIRCRAFT_SPEED_MPS),
                bearingDeg = fix.bearingDeg,
                verticalSpeedMps = 0f,
                segmentDistanceM = 0.0
            )
        }

        val dtSec = (fix.timestampMs - prev.timestampMs) / 1000.0
        if (dtSec <= 0.05) {
            return reject(fix, "Duplicate timestamp")
        }

        val distM = AviationGeoMath.distanceMeters(prev.lat, prev.lon, fix.lat, fix.lon)
        val impliedSpeedMps = distM / dtSec

        // Reject impossible teleport spike (> 430 m/s = 1,548 km/h)
        if (impliedSpeedMps > MAX_AIRCRAFT_SPEED_MPS.toDouble() && distM > 800.0) {
            return reject(fix, "Teleport spike (${(impliedSpeedMps * 3.6).toInt()} km/h)")
        }

        // Smooth vertical altitude jitter (GPS vertical error is 2-3x horizontal)
        val prevAlt = smoothedAltM ?: prev.altitudeM
        val rawDeltaAlt = fix.altitudeM - prevAlt
        // Reject vertical multipath glitch (> 60 m/s = 11,800 fpm sustained)
        val clampedAlt = if (abs(rawDeltaAlt / dtSec) > 60.0) {
            prevAlt + rawDeltaAlt.coerceIn(-35.0 * dtSec, 35.0 * dtSec)
        } else {
            prevAlt * 0.4 + fix.altitudeM * 0.6
        }
        val rawVsi = ((clampedAlt - prevAlt) / dtSec).toFloat().coerceIn(-35f, 35f)
        smoothedVsiMps = smoothedVsiMps * 0.65f + rawVsi * 0.35f
        smoothedAltM = clampedAlt

        // Suppress tiny stationary cabin drift when parked at the gate
        val reportedSpeed = fix.speedMps.coerceIn(0f, MAX_AIRCRAFT_SPEED_MPS)
        val isStationaryDrift = reportedSpeed < 1.2f && distM < maxOf(12.0, fix.accuracyM * 0.7)
        val effectiveDistM = if (isStationaryDrift) 0.0 else distM
        val effectiveSpeed = if (reportedSpeed > 1.5f) {
            reportedSpeed
        } else if (!isStationaryDrift && dtSec <= 30.0) {
            impliedSpeedMps.toFloat().coerceIn(0f, MAX_AIRCRAFT_SPEED_MPS)
        } else {
            0f
        }

        val bearing = if (effectiveDistM > 20.0) {
            AviationGeoMath.initialBearingDeg(prev.lat, prev.lon, fix.lat, fix.lon).toFloat()
        } else {
            fix.bearingDeg
        }

        lastFix = fix.copy(altitudeM = clampedAlt)

        return FilteredFlightFix(
            accepted = true,
            lat = fix.lat,
            lon = fix.lon,
            altitudeM = clampedAlt,
            speedMps = effectiveSpeed,
            bearingDeg = bearing,
            verticalSpeedMps = smoothedVsiMps,
            segmentDistanceM = effectiveDistM
        )
    }

    private fun reject(fix: RawFlightFix, reason: String) = FilteredFlightFix(
        accepted = false,
        lat = fix.lat,
        lon = fix.lon,
        altitudeM = fix.altitudeM,
        speedMps = fix.speedMps,
        bearingDeg = fix.bearingDeg,
        verticalSpeedMps = smoothedVsiMps,
        segmentDistanceM = 0.0,
        rejectReason = reason
    )

    companion object {
        const val MAX_AIRCRAFT_SPEED_MPS = 430f // ~1,548 km/h (~835 kt) covers jetstream supersonic groundspeeds
    }
}
