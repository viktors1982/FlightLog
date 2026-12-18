package com.flightlog.aviation.domain

import kotlin.math.pow

data class CabinBarometerReading(
    val pressureHpa: Double,
    val pressureInHg: Double,
    val cabinAltitudeM: Double,
    val cabinAltitudeFt: Double,
    val pressureRateHpaPerMin: Double,
    val cabinVerticalSpeedFpm: Double,
    val fuselageDiffPsi: Double,
    val earEqualizationAlert: Boolean,
    val cabinBoilingPointC: Double
)

/**
 * Models pressurized aircraft cabin barometry based on smartphone MEMS pressure sensor studies
 * (arXiv:2402.17035, Physics Education IOP).
 */
class CabinBarometerEngine {
    private val window = ArrayDeque<Pair<Long, Double>>() // timestampMs to hPa
    private var smoothedPressureHpa: Double? = null

    fun reset() {
        window.clear()
        smoothedPressureHpa = null
    }

    fun processSample(
        timestampMs: Long,
        rawPressureHpa: Double,
        gpsAltitudeM: Double,
        qnhHpa: Double = 1013.25
    ): CabinBarometerReading {
        val clamped = rawPressureHpa.coerceIn(300.0, 1100.0)
        val filtered = smoothedPressureHpa?.let { prev -> prev * 0.75 + clamped * 0.25 } ?: clamped
        smoothedPressureHpa = filtered

        window.addLast(timestampMs to filtered)
        while (window.size > 2 && timestampMs - window.first().first > 60_000L) {
            window.removeFirst()
        }

        val cabinAltM = pressureToAltitudeM(filtered, qnhHpa)
        val cabinAltFt = cabinAltM * AviationGeoMath.FEET_PER_METER

        var rateHpaPerMin = 0.0
        var cabinVsiFpm = 0.0
        if (window.size >= 2) {
            val first = window.first()
            val dtMin = (timestampMs - first.first) / 60_000.0
            if (dtMin >= 0.15) {
                rateHpaPerMin = (filtered - first.second) / dtMin
                val altFirstFt = pressureToAltitudeM(first.second, qnhHpa) * AviationGeoMath.FEET_PER_METER
                cabinVsiFpm = (cabinAltFt - altFirstFt) / dtMin
            }
        }

        val outsideHpa = AviationAtmosphereEngine.computeIsa(gpsAltitudeM).pressureHpa
        // 1 hPa = 0.0145037738 psi
        val diffPsi = ((filtered - outsideHpa).coerceAtLeast(0.0)) * 0.0145037738

        // Positive pressure rate (increasing pressure = cabin descending) > 2.2 hPa/min (~350-400 fpm cabin descent)
        // is the prime trigger for passenger barotrauma / ear popping.
        val earAlert = rateHpaPerMin >= 2.2 || cabinVsiFpm <= -380.0

        return CabinBarometerReading(
            pressureHpa = filtered,
            pressureInHg = filtered * 0.029529983,
            cabinAltitudeM = cabinAltM,
            cabinAltitudeFt = cabinAltFt,
            pressureRateHpaPerMin = rateHpaPerMin,
            cabinVerticalSpeedFpm = cabinVsiFpm,
            fuselageDiffPsi = diffPsi,
            earEqualizationAlert = earAlert,
            cabinBoilingPointC = AviationAtmosphereEngine.waterBoilingPointC(filtered)
        )
    }

    companion object {
        /** Standard ISA barometric hypsometric equation (hPa -> meters) */
        fun pressureToAltitudeM(pressureHpa: Double, qnhHpa: Double = 1013.25): Double {
            val p = pressureHpa.coerceIn(226.32, 1100.0)
            val p0 = qnhHpa.coerceIn(940.0, 1060.0)
            return 44_330.77 * (1.0 - (p / p0).pow(0.1902632))
        }

        /** Inverse ISA equation for simulation: cabin altitude (m) -> pressure (hPa) */
        fun altitudeMToPressureHpa(altitudeM: Double, qnhHpa: Double = 1013.25): Double {
            val h = altitudeM.coerceIn(-500.0, 11_000.0)
            return qnhHpa * (1.0 - h / 44_330.77).pow(5.25588)
        }
    }
}
