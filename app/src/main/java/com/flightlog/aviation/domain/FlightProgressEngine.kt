package com.flightlog.aviation.domain

import com.flightlog.aviation.data.model.Airport
import kotlin.math.roundToInt

data class FlightProgressSnapshot(
    val distanceFlownM: Double,
    val distanceRemainingM: Double,
    val totalRouteDistanceM: Double,
    val progressFraction: Float,
    val crossTrackErrorKm: Double,
    val eteSeconds: Long?,
    val etaEpochMs: Long?,
    val midpointDistanceKm: Double?,
    val todDistanceNm: Double?,
    val todMinutesRemaining: Int?,
    val requiredDescentFpm: Int?
)

object FlightProgressEngine {

    /**
     * Computes live flight progress, remaining distance, XTE, ETE/ETA, midpoint countdown,
     * and Pilot 3:1 Top-of-Descent (TOD) calculations.
     */
    fun computeProgress(
        origin: Airport?,
        destination: Airport?,
        currentLat: Double,
        currentLon: Double,
        altitudeFt: Double,
        groundSpeedMps: Float,
        nowEpochMs: Long,
        fallbackCruiseKts: Int = 450,
        accumulatedTrackM: Double = 0.0
    ): FlightProgressSnapshot {
        if (origin == null || destination == null) {
            return FlightProgressSnapshot(
                distanceFlownM = accumulatedTrackM,
                distanceRemainingM = 0.0,
                totalRouteDistanceM = accumulatedTrackM,
                progressFraction = 0f,
                crossTrackErrorKm = 0.0,
                eteSeconds = null,
                etaEpochMs = null,
                midpointDistanceKm = null,
                todDistanceNm = null,
                todMinutesRemaining = null,
                requiredDescentFpm = null
            )
        }

        val proj = AviationGeoMath.projectOntoRoute(
            originLat = origin.lat,
            originLon = origin.lon,
            destLat = destination.lat,
            destLon = destination.lon,
            curLat = currentLat,
            curLon = currentLon
        )

        val effectiveSpeedMps = if (groundSpeedMps > 35f) {
            groundSpeedMps.toDouble()
        } else {
            fallbackCruiseKts / AviationGeoMath.KTS_PER_MPS
        }

        val eteSec = if (proj.remainingM > 100.0 && effectiveSpeedMps > 1.0) {
            (proj.remainingM / effectiveSpeedMps).toLong().coerceAtLeast(0L)
        } else {
            0L
        }
        val etaMs = nowEpochMs + eteSec * 1000L

        val halfM = proj.totalDistanceM / 2.0
        val midpointKm = if (proj.alongTrackM < halfM) {
            (halfM - proj.alongTrackM) / 1000.0
        } else {
            null
        }

        // Standard Pilot 3:1 Top-of-Descent Rule:
        // Distance to descend (NM) = 3 * (currentAltFt - destElevFt) / 1000
        val altToLoseFt = (altitudeFt - destination.elevationFt).coerceAtLeast(0.0)
        val descentNeededNm = (altToLoseFt / 1000.0) * 3.0
        val remainingNm = proj.remainingM / AviationGeoMath.METERS_PER_NM
        val todDistanceNm = if (altitudeFt > destination.elevationFt + 3_000.0) {
            (remainingNm - descentNeededNm).coerceAtLeast(0.0)
        } else {
            null
        }
        val speedKts = (effectiveSpeedMps * AviationGeoMath.KTS_PER_MPS).coerceAtLeast(100.0)
        val todMin = todDistanceNm?.let { dist -> ((dist / speedKts) * 60.0).roundToInt() }

        // Required vertical speed to maintain a 3-degree glide path (~5 * GS_kts in fpm),
        // or exact rate needed over remaining distance.
        val reqDescentFpm = if (altToLoseFt > 500.0 && remainingNm > 2.0) {
            val timeRemainingMin = (remainingNm / speedKts) * 60.0
            if (timeRemainingMin > 0.5) (altToLoseFt / timeRemainingMin).roundToInt().coerceIn(200, 4000) else null
        } else {
            null
        }

        return FlightProgressSnapshot(
            distanceFlownM = maxOf(proj.alongTrackM, accumulatedTrackM * 0.0 + proj.alongTrackM),
            distanceRemainingM = proj.remainingM,
            totalRouteDistanceM = proj.totalDistanceM,
            progressFraction = proj.progressFraction,
            crossTrackErrorKm = proj.crossTrackM / 1000.0,
            eteSeconds = eteSec,
            etaEpochMs = etaMs,
            midpointDistanceKm = midpointKm,
            todDistanceNm = todDistanceNm,
            todMinutesRemaining = todMin,
            requiredDescentFpm = reqDescentFpm
        )
    }

    /**
     * Faraday-cage cabin Dead-Reckoning fallback: projects aircraft forward along the Great Circle
     * route when passive GNSS signal drops in middle/aisle seats.
     */
    fun estimateDeadReckoningPosition(
        lastLat: Double,
        lastLon: Double,
        origin: Airport?,
        destination: Airport?,
        lastGroundSpeedMps: Float,
        lastBearingDeg: Double,
        elapsedSinceFixSec: Double,
        cruiseSpeedKts: Int
    ): Pair<GeoPoint, Double> {
        val dt = elapsedSinceFixSec.coerceIn(0.0, 14_400.0)
        val speedMps = if (lastGroundSpeedMps > 50f) {
            lastGroundSpeedMps.toDouble()
        } else {
            cruiseSpeedKts / AviationGeoMath.KTS_PER_MPS
        }
        val advanceM = speedMps * dt

        if (origin != null && destination != null) {
            val proj = AviationGeoMath.projectOntoRoute(
                origin.lat, origin.lon, destination.lat, destination.lon, lastLat, lastLon
            )
            val newAlong = (proj.alongTrackM + advanceM).coerceIn(0.0, proj.totalDistanceM)
            val f = if (proj.totalDistanceM > 1.0) newAlong / proj.totalDistanceM else 1.0
            val pos = AviationGeoMath.interpolateGreatCircle(
                origin.lat, origin.lon, destination.lat, destination.lon, f
            )
            val bearing = AviationGeoMath.initialBearingDeg(pos.lat, pos.lon, destination.lat, destination.lon)
            return pos to bearing
        }

        val pos = AviationGeoMath.destinationPoint(lastLat, lastLon, lastBearingDeg, advanceM)
        return pos to lastBearingDeg
    }
}
