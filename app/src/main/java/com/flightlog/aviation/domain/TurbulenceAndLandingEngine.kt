package com.flightlog.aviation.domain

import com.flightlog.aviation.data.model.FlightPhase
import com.flightlog.aviation.data.model.TurbulenceLevel
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class TurbulenceSnapshot(
    val currentVerticalG: Float,
    val rmsDeltaG: Float,
    val level: TurbulenceLevel,
    val minG: Float,
    val maxG: Float,
    val peakTakeoffG: Float,
    val peakLandingG: Float,
    val landingScore: Int?,
    val recentGHistory: List<Float>
)

/**
 * In-flight accelerometer vertical load-factor (nz) turbulence meter and
 * takeoff/touchdown "Butter Landing Scorer" (0-100).
 *
 * Uses rolling gravity baseline estimation so it works regardless of phone tilt orientation
 * on the tray table or seat pocket.
 */
class TurbulenceAndLandingEngine {
    private val recentDeviations = ArrayDeque<Float>()
    private val gHistory = ArrayDeque<Float>()
    private var gravityBaseline = 9.80665f
    private var minG = 1.0f
    private var maxG = 1.0f
    private var peakTakeoffG = 0f
    private var peakLandingG = 0f
    private var landingScore: Int? = null
    private var touchdownWindowStartMs = 0L

    fun reset() {
        recentDeviations.clear()
        gHistory.clear()
        gravityBaseline = 9.80665f
        minG = 1.0f
        maxG = 1.0f
        peakTakeoffG = 0f
        peakLandingG = 0f
        landingScore = null
        touchdownWindowStartMs = 0L
    }

    /** Restores previously persisted flight G-load & landing extrema after process-death recovery */
    fun restoreState(
        minG: Float,
        maxG: Float,
        peakTakeoffG: Float,
        peakLandingG: Float,
        landingScore: Int?
    ) {
        this.minG = if (minG in 0.1f..1.0f) minG else 1.0f
        this.maxG = if (maxG in 1.0f..3.5f) maxG else 1.0f
        this.peakTakeoffG = peakTakeoffG.coerceAtLeast(0f)
        this.peakLandingG = peakLandingG.coerceAtLeast(0f)
        this.landingScore = landingScore
    }

    fun processAccelSample(
        ax: Float,
        ay: Float,
        az: Float,
        phase: FlightPhase,
        verticalSpeedFpm: Double,
        timestampMs: Long,
        aglFt: Double? = null
    ): TurbulenceSnapshot {
        val mag = sqrt(ax * ax + ay * ay + az * az)
        // Slow low-pass baseline (~1g) adapts cleanly to sensor calibration bias
        gravityBaseline = gravityBaseline * 0.985f + mag.coerceIn(7.5f, 12.5f) * 0.015f
        val loadG = (mag / gravityBaseline.coerceAtLeast(8.0f)).coerceIn(0.1f, 3.5f)
        val deltaG = loadG - 1.0f

        recentDeviations.addLast(deltaG)
        if (recentDeviations.size > 40) recentDeviations.removeFirst()

        gHistory.addLast(loadG)
        if (gHistory.size > 60) gHistory.removeFirst()

        if (phase != FlightPhase.PARKED) {
            if (loadG < minG) minG = loadG
            if (loadG > maxG) maxG = loadG
        }

        // Takeoff longitudinal acceleration tracking
        if (phase == FlightPhase.TAKEOFF) {
            val horizG = abs(deltaG)
            if (horizG > peakTakeoffG && horizG < 0.85f) {
                peakTakeoffG = horizG
            }
        }

        // Touchdown impact peak & landing score only near runway altitude (not 3,500 ft approach turbulence!)
        val nearRunway = phase == FlightPhase.LANDED ||
            (phase == FlightPhase.APPROACH && (aglFt == null || aglFt <= 450.0))
        if (nearRunway && loadG >= 1.08f) {
            val withinActiveTouchdown = touchdownWindowStartMs == 0L ||
                (timestampMs - touchdownWindowStartMs) in 0L..TOUCHDOWN_CAPTURE_WINDOW_MS
            if (withinActiveTouchdown && loadG > peakLandingG) {
                if (touchdownWindowStartMs == 0L) touchdownWindowStartMs = timestampMs
                peakLandingG = loadG
                landingScore = computeLandingScore(loadG, abs(verticalSpeedFpm))
            }
        }

        val rms = if (recentDeviations.isNotEmpty()) {
            var sumSq = 0.0
            for (d in recentDeviations) sumSq += d * d
            sqrt(sumSq / recentDeviations.size).toFloat()
        } else 0f

        val level = classifyTurbulence(rms)

        return TurbulenceSnapshot(
            currentVerticalG = loadG,
            rmsDeltaG = rms,
            level = level,
            minG = minG,
            maxG = maxG,
            peakTakeoffG = peakTakeoffG,
            peakLandingG = peakLandingG,
            landingScore = landingScore,
            recentGHistory = gHistory.toList()
        )
    }

    /** Direct injection helper for Flight Simulator mode */
    fun processSimulatedLoadG(
        loadG: Float,
        phase: FlightPhase,
        verticalSpeedFpm: Double,
        takeoffHorizG: Float,
        timestampMs: Long,
        aglFt: Double? = null
    ): TurbulenceSnapshot {
        val clamped = loadG.coerceIn(0.2f, 3.0f)
        val deltaG = clamped - 1.0f
        recentDeviations.addLast(deltaG)
        if (recentDeviations.size > 40) recentDeviations.removeFirst()
        gHistory.addLast(clamped)
        if (gHistory.size > 60) gHistory.removeFirst()

        if (phase != FlightPhase.PARKED) {
            if (clamped < minG) minG = clamped
            if (clamped > maxG) maxG = clamped
        }
        if (phase == FlightPhase.TAKEOFF && takeoffHorizG > peakTakeoffG) {
            peakTakeoffG = takeoffHorizG
        }
        val nearRunway = phase == FlightPhase.LANDED ||
            (phase == FlightPhase.APPROACH && (aglFt == null || aglFt <= 450.0))
        if (nearRunway && clamped >= 1.10f && clamped > peakLandingG) {
            if (touchdownWindowStartMs == 0L) touchdownWindowStartMs = timestampMs
            peakLandingG = clamped
            landingScore = computeLandingScore(clamped, abs(verticalSpeedFpm))
        }

        val rms = if (recentDeviations.isNotEmpty()) {
            var sumSq = 0.0
            for (d in recentDeviations) sumSq += d * d
            sqrt(sumSq / recentDeviations.size).toFloat()
        } else 0f

        return TurbulenceSnapshot(
            currentVerticalG = clamped,
            rmsDeltaG = rms,
            level = classifyTurbulence(rms),
            minG = minG,
            maxG = maxG,
            peakTakeoffG = peakTakeoffG,
            peakLandingG = peakLandingG,
            landingScore = landingScore,
            recentGHistory = gHistory.toList()
        )
    }

    companion object {
        private const val TOUCHDOWN_CAPTURE_WINDOW_MS = 3_500L

        /**
         * EDR-inspired commercial passenger RMS vertical acceleration bands:
         * Smooth < 0.05g, Light 0.05..0.14g, Moderate 0.14..0.28g, Severe >= 0.28g.
         */
        fun classifyTurbulence(rmsDeltaG: Float): TurbulenceLevel = when {
            rmsDeltaG < 0.05f -> TurbulenceLevel.SMOOTH
            rmsDeltaG < 0.14f -> TurbulenceLevel.LIGHT
            rmsDeltaG < 0.28f -> TurbulenceLevel.MODERATE
            else -> TurbulenceLevel.SEVERE
        }

        /**
         * Scores landing smoothness 0-100 based on peak touchdown vertical load factor (nz)
         * and touchdown sink rate (fpm):
         * <= 1.15g = Butter (90-100), 1.15-1.35g = Smooth (75-89),
         * 1.35-1.65g = Firm (50-74), > 1.65g = Hard (<50).
         */
        fun computeLandingScore(peakLandingG: Float, sinkRateFpm: Double): Int {
            val gExcess = (peakLandingG - 1.05f).coerceAtLeast(0f)
            val gPenalty = gExcess * 70f
            val fpmPenalty = ((sinkRateFpm - 120.0).coerceAtLeast(0.0) * 0.05).toFloat()
            return (100f - gPenalty - fpmPenalty).roundToInt().coerceIn(5, 100)
        }

        fun landingGradeLabel(score: Int): String = when {
            score >= 90 -> "Butter"
            score >= 75 -> "Smooth"
            score >= 55 -> "Firm"
            else -> "Hard"
        }
    }
}
