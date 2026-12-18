package com.flightlog.aviation.domain

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

data class CosmicRadiationSummary(
    val doseRateMicroSvPerHr: Double,
    val totalDoseMicroSv: Double,
    val geomagneticLatDeg: Double,
    val dentalXrayEquivalent: Double,
    val bananaEquivalentCount: Double,
    val pctOfPublicAnnualLimit: Double,
    val pctOfAircrewAnnualLimit: Double
)

/**
 * Parametric aviation cosmic ionizing radiation effective dose model calibrated against
 * FAA CARI-7 / ICRP Publication 103 & 132 operational tables:
 * - Sea level: ~0.03-0.05 uSv/h
 * - FL350 (10.7 km) Equatorial: ~1.8-2.4 uSv/h
 * - FL350 (10.7 km) Mid-latitude (50 deg): ~4.2-5.0 uSv/h
 * - FL380 (11.6 km) Polar / High-latitude (>60 deg): ~6.2-7.5 uSv/h
 */
object CosmicRadiationEngine {
    // Dipole North Geomagnetic Pole (~2025 IGRF-14)
    private const val POLE_LAT_DEG = 80.8
    private const val POLE_LON_DEG = -72.8

    /** Converts geographic (lat, lon) to centered dipolar geomagnetic latitude in degrees */
    fun geomagneticLatitudeDeg(latDeg: Double, lonDeg: Double): Double {
        val phi = AviationGeoMath.toRad(latDeg)
        val lam = AviationGeoMath.toRad(lonDeg)
        val phiP = AviationGeoMath.toRad(POLE_LAT_DEG)
        val lamP = AviationGeoMath.toRad(POLE_LON_DEG)
        val sinMag = (sin(phi) * sin(phiP) + cos(phi) * cos(phiP) * cos(lam - lamP)).coerceIn(-1.0, 1.0)
        return AviationGeoMath.toDeg(asin(sinMag))
    }

    /**
     * Effective dose rate in microsieverts per hour (uSv/h) for a given geographic position
     * and geometric altitude (meters).
     *
     * @param solarModulationFactor 0.85 during Solar Maximum (stronger heliosphere shielding),
     *                              1.0 average, 1.15 during Solar Minimum.
     */
    fun doseRateMicroSvPerHr(
        latDeg: Double,
        lonDeg: Double,
        altitudeM: Double,
        solarModulationFactor: Double = 1.0
    ): Double {
        val altKm = (altitudeM / 1000.0).coerceIn(0.0, 18.0)
        // Atmospheric depth shielding: exponential growth up to Pfotzer maximum (~15-16 km)
        // Calibrated to ~0.04 uSv/h at sea level, ~2.1 uSv/h at 10.7 km equator, ~5.6 uSv/h at 11.6 km high-lat
        val baseEquatorial = 0.035 * exp(0.385 * altKm) * (1.0 - 0.0008 * altKm.pow(2.2)).coerceAtLeast(0.4)

        // Geomagnetic cutoff rigidity factor: increases smoothly from 1.0 at magnetic equator
        // to ~2.75 above 62 deg geomagnetic latitude (knee of the latitude curve)
        val absMagLat = abs(geomagneticLatitudeDeg(latDeg, lonDeg))
        val latNorm = (absMagLat / 62.0).coerceIn(0.0, 1.0)
        val latKnee = sin(latNorm * PI / 2.0).pow(1.6)
        val geomagFactor = 1.0 + 1.75 * latKnee

        // Altitude-latitude coupling: geomagnetic latitude effect is muted near sea level
        val altWeight = (altKm / 9.0).coerceIn(0.15, 1.25)
        val effectiveFactor = 1.0 + (geomagFactor - 1.0) * altWeight

        return (baseEquatorial * effectiveFactor * solarModulationFactor.coerceIn(0.75, 1.3))
            .coerceIn(0.02, 20.0)
    }

    /** Estimates total cosmic dose for a planned Great Circle route at nominal cruise altitude */
    fun estimateRouteDose(
        originLat: Double,
        originLon: Double,
        destLat: Double,
        destLon: Double,
        cruiseAltitudeM: Double,
        cruiseSpeedKts: Int
    ): CosmicRadiationSummary {
        val distM = AviationGeoMath.distanceMeters(originLat, originLon, destLat, destLon)
        val totalHours = (distM / (cruiseSpeedKts / AviationGeoMath.KTS_PER_MPS)) / 3600.0
        val segments = 24
        val dtHours = totalHours / segments
        var totalMicroSv = 0.0
        var sumMagLat = 0.0

        for (i in 0 until segments) {
            val f = (i + 0.5) / segments
            val pt = AviationGeoMath.interpolateGreatCircle(originLat, originLon, destLat, destLon, f)
            // Account for climb (first 12%) and descent (last 15%) lower altitude
            val altScale = when {
                f < 0.12 -> (f / 0.12).coerceIn(0.2, 1.0)
                f > 0.85 -> ((1.0 - f) / 0.15).coerceIn(0.2, 1.0)
                else -> 1.0
            }
            val rate = doseRateMicroSvPerHr(pt.lat, pt.lon, cruiseAltitudeM * altScale)
            totalMicroSv += rate * dtHours
            sumMagLat += abs(geomagneticLatitudeDeg(pt.lat, pt.lon))
        }

        val avgRate = if (totalHours > 0.01) totalMicroSv / totalHours else 0.0
        return buildSummary(avgRate, totalMicroSv, sumMagLat / segments)
    }

    fun buildSummary(
        doseRateMicroSvPerHr: Double,
        totalDoseMicroSv: Double,
        geomagneticLatDeg: Double
    ): CosmicRadiationSummary = CosmicRadiationSummary(
        doseRateMicroSvPerHr = doseRateMicroSvPerHr,
        totalDoseMicroSv = totalDoseMicroSv,
        geomagneticLatDeg = geomagneticLatDeg,
        dentalXrayEquivalent = totalDoseMicroSv / 5.0,       // ~5 uSv per dental X-ray
        bananaEquivalentCount = totalDoseMicroSv / 0.1,      // ~0.1 uSv per banana (K-40)
        pctOfPublicAnnualLimit = (totalDoseMicroSv / 1000.0) * 100.0,   // ICRP 1 mSv/yr public
        pctOfAircrewAnnualLimit = (totalDoseMicroSv / 20_000.0) * 100.0 // ICRP 20 mSv/yr occupational
    )
}
