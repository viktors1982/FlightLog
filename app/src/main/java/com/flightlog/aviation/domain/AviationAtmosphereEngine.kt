package com.flightlog.aviation.domain

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

data class IsaAtmosphereState(
    val altitudeM: Double,
    val temperatureC: Double,
    val pressureHpa: Double,
    val densityKgPerM3: Double,
    val speedOfSoundMps: Double,
    val speedOfSoundKts: Double
)

object AviationAtmosphereEngine {
    private const val T0_K = 288.15
    private const val P0_HPA = 1013.25
    private const val LAPSE_RATE = 0.0065 // K/m
    private const val G0 = 9.80665
    private const val R_AIR = 287.05287 // J/(kg*K)
    private const val GAMMA = 1.4
    private const val TROPOPAUSE_M = 11_000.0
    private const val T_STRAT_K = 216.65
    private const val P_TROP_HPA = 226.3206

    /** International Standard Atmosphere (ISA) model valid from -500m to 20,000m */
    fun computeIsa(altitudeM: Double): IsaAtmosphereState {
        val h = altitudeM.coerceIn(-500.0, 20_000.0)
        val tempK: Double
        val pressureHpa: Double
        if (h <= TROPOPAUSE_M) {
            tempK = T0_K - LAPSE_RATE * h
            val exponent = G0 / (R_AIR * LAPSE_RATE) // ~5.255877
            pressureHpa = P0_HPA * (tempK / T0_K).pow(exponent)
        } else {
            tempK = T_STRAT_K
            pressureHpa = P_TROP_HPA * exp(-G0 * (h - TROPOPAUSE_M) / (R_AIR * T_STRAT_K))
        }
        val density = (pressureHpa * 100.0) / (R_AIR * tempK)
        val speedOfSoundMps = sqrt(GAMMA * R_AIR * tempK)
        return IsaAtmosphereState(
            altitudeM = h,
            temperatureC = tempK - 273.15,
            pressureHpa = pressureHpa,
            densityKgPerM3 = density,
            speedOfSoundMps = speedOfSoundMps,
            speedOfSoundKts = speedOfSoundMps * AviationGeoMath.KTS_PER_MPS
        )
    }

    /** Estimated Mach number from ground speed (approx TAS in zero wind) and ISA altitude */
    fun estimateMach(groundSpeedMps: Float, altitudeM: Double): Double {
        if (groundSpeedMps <= 15f) return 0.0
        val isa = computeIsa(altitudeM)
        return (groundSpeedMps.toDouble() / isa.speedOfSoundMps).coerceIn(0.0, 2.5)
    }

    /**
     * Estimates tailwind (+) or headwind (-) component in knots by comparing observed ground speed
     * at cruise altitude against the selected aircraft's nominal cruise TAS.
     */
    fun estimateWindComponentKts(
        groundSpeedKts: Double,
        altitudeFt: Double,
        typicalCruiseKts: Int
    ): Double {
        if (altitudeFt < 18_000.0 || groundSpeedKts < 150.0) return 0.0
        return (groundSpeedKts - typicalCruiseKts.toDouble()).coerceIn(-180.0, 220.0)
    }

    /**
     * ICAO Semicircular Cruising Level Rule (RVSM):
     * Magnetic track 000..179 deg -> Odd Flight Levels (FL310, FL330, FL350, FL370...)
     * Magnetic track 180..359 deg -> Even Flight Levels (FL300, FL320, FL340, FL360...)
     */
    fun semicircularRuleLabel(magneticTrackDeg: Double, altitudeFt: Double): String {
        if (altitudeFt < 10_000.0) return "Below Cruise"
        val fl = (altitudeFt / 100.0).toInt()
        val normTrack = AviationGeoMath.normalizeBearing(magneticTrackDeg)
        val eastbound = normTrack < 180.0
        val nearestTen = ((fl + 5) / 10) * 10
        val isOddFl = ((nearestTen / 10) % 2) != 0
        val expected = if (eastbound) "Odd FL (East)" else "Even FL (West)"
        val matches = (eastbound && isOddFl) || (!eastbound && !isOddFl)
        return if (matches) "FL$fl · $expected ✓" else "FL$fl · $expected"
    }

    /**
     * Water boiling point in Celsius at given cabin/ambient pressure (hPa)
     * via Clausius-Clapeyron approximation (100°C at 1013.25 hPa, ~92°C at 750 hPa cabin).
     */
    fun waterBoilingPointC(pressureHpa: Double): Double {
        val p = pressureHpa.coerceIn(100.0, 1200.0)
        val invT = (1.0 / 373.15) - (8.31446 / 40_660.0) * ln(p / P0_HPA)
        return (1.0 / invT) - 273.15
    }
}
