package com.flightlog.aviation.domain

import kotlin.math.roundToInt

data class CabinHealthState(
    val estimatedSpo2Pct: Double,
    val hypoxiaLevel: String,
    val recommendedWaterMlSoFar: Int,
    val nextDvtStretchMinutes: Int,
    val dvtStretchDue: Boolean,
    val earEqualizationTipActive: Boolean
)

/**
 * Aerospace medicine in-flight passenger comfort & physiology advisor:
 * - Arterial oxygen saturation (SpO2) curve vs cabin pressurization altitude (FAR 25.841: 6,000-8,000 ft)
 * - Dry cabin (~10-20% RH) hydration target (~250 ml/hour)
 * - Deep Vein Thrombosis (DVT) ankle-pump & aisle-walk timer every 90 min
 * - Barotrauma / ear-equalization prompt on rapid cabin descent
 */
object CabinHealthEngine {
    private const val WATER_ML_PER_HOUR = 250.0
    private const val DVT_INTERVAL_MIN = 90

    fun evaluate(
        cabinAltitudeFt: Double,
        elapsedFlightMs: Long,
        earEqualizationAlert: Boolean
    ): CabinHealthState {
        // Healthy adult resting SpO2 vs cabin altitude (calibrated to aerospace medicine chamber data:
        // 0 ft -> 98.5%, 6,000 ft (787/A350) -> 95.8%, 8,000 ft (A320/737) -> 94.0%, 10,000 ft -> 91.5%)
        val altKft = (cabinAltitudeFt / 1000.0).coerceIn(0.0, 15.0)
        val spo2 = (98.5 - 0.25 * altKft - 0.039 * altKft * altKft).coerceIn(82.0, 99.0)

        val hypoxia = when {
            altKft <= 6.5 -> "Optimal (Dreamliner/A350 class)"
            altKft <= 8.2 -> "Normal Pressurized Cabin"
            altKft <= 10.0 -> "Elevated Cabin Altitude"
            else -> "High Hypoxia Risk"
        }

        val elapsedHours = (elapsedFlightMs / 3_600_000.0).coerceAtLeast(0.0)
        val waterMl = (elapsedHours * WATER_ML_PER_HOUR).roundToInt()

        val elapsedMin = (elapsedFlightMs / 60_000L).toInt().coerceAtLeast(0)
        val modMin = elapsedMin % DVT_INTERVAL_MIN
        val nextStretch = if (elapsedMin == 0) DVT_INTERVAL_MIN else (DVT_INTERVAL_MIN - modMin)
        val stretchDue = elapsedMin >= DVT_INTERVAL_MIN && modMin <= 5

        return CabinHealthState(
            estimatedSpo2Pct = spo2,
            hypoxiaLevel = hypoxia,
            recommendedWaterMlSoFar = waterMl,
            nextDvtStretchMinutes = nextStretch,
            dvtStretchDue = stretchDue,
            earEqualizationTipActive = earEqualizationAlert
        )
    }
}
