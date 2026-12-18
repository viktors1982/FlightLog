package com.flightlog.aviation.domain

import com.flightlog.aviation.data.model.SatelliteInfo
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class GnssAviationMetrics(
    val satellitesVisible: Int,
    val satellitesUsed: Int,
    val dualBandL5Count: Int,
    val avgCn0DbHz: Float,
    val hdop: Float,
    val vdop: Float,
    val pdop: Float,
    val windowQualityLabel: String
)

/**
 * Aviation GNSS sky-geometry DOP solver (4x4 (H^T H)^-1 inversion) and
 * Cabin Window-Seat Reception Analyzer (detecting Faraday fuselage attenuation).
 */
object GnssAviationAnalyzer {

    fun analyze(satellites: List<SatelliteInfo>): GnssAviationMetrics {
        val visible = satellites.size
        val usedSats = satellites.filter { it.usedInFix && it.elevationDeg > 2f }
        val used = usedSats.size
        val l5Count = satellites.count { it.usedInFix && it.hasDualFreqL5 }
        val avgCn0 = if (used > 0) {
            usedSats.map { it.cn0DbHz }.average().toFloat()
        } else if (visible > 0) {
            satellites.map { it.cn0DbHz }.average().toFloat()
        } else 0f

        val (hdop, vdop, pdop) = computeDop(if (used >= 4) usedSats else satellites.filter { it.elevationDeg > 5f })

        val quality = when {
            used >= 8 && avgCn0 >= 30f && hdop in 0.5f..2.2f -> "EXCELLENT WINDOW LOCK"
            used >= 5 && avgCn0 >= 22f -> "GOOD WINDOW SIGNAL"
            used >= 4 -> "FAIR (MOVE NEAR WINDOW)"
            visible >= 3 -> "WEAK CABIN SHIELDING"
            else -> "NO LOCK (HOLD AT WINDOW)"
        }

        return GnssAviationMetrics(
            satellitesVisible = visible,
            satellitesUsed = used,
            dualBandL5Count = l5Count,
            avgCn0DbHz = avgCn0,
            hdop = hdop,
            vdop = vdop,
            pdop = pdop,
            windowQualityLabel = quality
        )
    }

    /** Solves Q = (H^T H)^-1 via Gauss-Jordan elimination to obtain HDOP, VDOP, PDOP */
    fun computeDop(sats: List<SatelliteInfo>): Triple<Float, Float, Float> {
        if (sats.size < 4) return Triple(99.9f, 99.9f, 99.9f)
        val ata = Array(4) { DoubleArray(4) }
        for (sat in sats) {
            val az = AviationGeoMath.toRad(sat.azimuthDeg.toDouble())
            val el = AviationGeoMath.toRad(sat.elevationDeg.toDouble())
            val row = doubleArrayOf(
                cos(el) * sin(az), // East
                cos(el) * cos(az), // North
                sin(el),           // Up
                1.0                // Clock bias
            )
            for (r in 0 until 4) {
                for (c in 0 until 4) {
                    ata[r][c] += row[r] * row[c]
                }
            }
        }
        val inv = invert4x4(ata) ?: return Triple(99.9f, 99.9f, 99.9f)
        val h2 = (inv[0][0] + inv[1][1]).coerceAtLeast(0.0)
        val v2 = inv[2][2].coerceAtLeast(0.0)
        val hdop = sqrt(h2).toFloat().coerceIn(0.4f, 99.9f)
        val vdop = sqrt(v2).toFloat().coerceIn(0.4f, 99.9f)
        val pdop = sqrt(h2 + v2).toFloat().coerceIn(0.5f, 99.9f)
        return Triple(hdop, vdop, pdop)
    }

    private fun invert4x4(m: Array<DoubleArray>): Array<DoubleArray>? {
        val aug = Array(4) { r ->
            DoubleArray(8) { c ->
                if (c < 4) m[r][c] else if (c - 4 == r) 1.0 else 0.0
            }
        }
        for (col in 0 until 4) {
            var pivotRow = col
            var maxVal = abs(aug[col][col])
            for (r in col + 1 until 4) {
                if (abs(aug[r][col]) > maxVal) {
                    maxVal = abs(aug[r][col])
                    pivotRow = r
                }
            }
            if (maxVal < 1e-9) return null
            if (pivotRow != col) {
                val tmp = aug[col]
                aug[col] = aug[pivotRow]
                aug[pivotRow] = tmp
            }
            val piv = aug[col][col]
            for (c in 0 until 8) aug[col][c] /= piv
            for (r in 0 until 4) {
                if (r == col) continue
                val factor = aug[r][col]
                for (c in 0 until 8) {
                    aug[r][c] -= factor * aug[col][c]
                }
            }
        }
        return Array(4) { r -> DoubleArray(4) { c -> aug[r][c + 4] } }
    }
}
