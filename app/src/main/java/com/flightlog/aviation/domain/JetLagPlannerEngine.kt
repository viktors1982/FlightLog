package com.flightlog.aviation.domain

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

enum class JetLagDirection {
    NONE,
    EASTWARD_ADVANCE,
    WESTWARD_DELAY
}

enum class JetLagSeverity {
    NONE,
    MILD,
    MODERATE,
    SEVERE
}

data class JetLagPlan(
    val timezoneShiftHours: Double,
    val direction: JetLagDirection,
    val severity: JetLagSeverity,
    val estimatedRecoveryDays: Int,
    val lightSeekWindow: String,
    val lightAvoidWindow: String,
    val melatoninGuidance: String,
    val caffeineCutoffAdvice: String,
    val shortTripAdvice: String
)

/**
 * Aviation medicine circadian phase-shift & jet lag recovery planner.
 * Models human endogenous circadian period tau ~ 24.2h:
 * - Westward phase delay (~1.5 time zones/day adaptation) is faster than
 * - Eastward phase advance (~1.0 time zone/day adaptation).
 */
object JetLagPlannerEngine {

    fun shortestTimezoneDelta(originUtcOffsetHours: Double, destUtcOffsetHours: Double): Double {
        var delta = destUtcOffsetHours - originUtcOffsetHours
        while (delta > 12.0) delta -= 24.0
        while (delta < -12.0) delta += 24.0
        return delta
    }

    fun buildPlan(originUtcOffsetHours: Double, destUtcOffsetHours: Double): JetLagPlan {
        val delta = shortestTimezoneDelta(originUtcOffsetHours, destUtcOffsetHours)
        val absDelta = abs(delta)

        val direction = when {
            absDelta < 1.5 -> JetLagDirection.NONE
            delta > 0.0 -> JetLagDirection.EASTWARD_ADVANCE
            else -> JetLagDirection.WESTWARD_DELAY
        }

        val severity = when {
            absDelta < 2.0 -> JetLagSeverity.NONE
            absDelta < 4.5 -> JetLagSeverity.MILD
            absDelta < 7.5 -> JetLagSeverity.MODERATE
            else -> JetLagSeverity.SEVERE
        }

        val recoveryDays = when (direction) {
            JetLagDirection.NONE -> 0
            // Eastward phase advance is ~50% harder (~1.0 tz/day)
            JetLagDirection.EASTWARD_ADVANCE -> ceil(absDelta / 1.0).roundToInt()
            // Westward phase delay aligns with natural 24.2h drift (~1.5 tz/day)
            JetLagDirection.WESTWARD_DELAY -> ceil(absDelta / 1.5).roundToInt()
        }

        return when (direction) {
            JetLagDirection.NONE -> JetLagPlan(
                timezoneShiftHours = delta,
                direction = direction,
                severity = severity,
                estimatedRecoveryDays = 0,
                lightSeekWindow = "Normal local daylight",
                lightAvoidWindow = "Avoid bright screens 1h before sleep",
                melatoninGuidance = "Not needed for minimal timezone change",
                caffeineCutoffAdvice = "Stop caffeine 6h before local bedtime",
                shortTripAdvice = "No circadian reset required."
            )

            JetLagDirection.EASTWARD_ADVANCE -> JetLagPlan(
                timezoneShiftHours = delta,
                direction = direction,
                severity = severity,
                estimatedRecoveryDays = recoveryDays,
                lightSeekWindow = "Morning bright sunlight (07:00–11:00 destination time) to advance circadian clock",
                lightAvoidWindow = "Wear sunglasses / dim screens late evening (after 20:00 destination time)",
                melatoninGuidance = "Optional 0.5–3 mg melatonin 1–2h before target destination bedtime for first 2–3 nights",
                caffeineCutoffAdvice = "Use morning caffeine upon arrival; strict cutoff 8h before destination bedtime",
                shortTripAdvice = if (absDelta >= 4.0) {
                    "For trips under 48h, consider staying close to origin sleep schedule to avoid double shift."
                } else {
                    "Shift meals and sleep to destination clock immediately upon boarding."
                }
            )

            JetLagDirection.WESTWARD_DELAY -> JetLagPlan(
                timezoneShiftHours = delta,
                direction = direction,
                severity = severity,
                estimatedRecoveryDays = recoveryDays,
                lightSeekWindow = "Afternoon & early evening daylight (15:00–20:00 destination time) to delay sleep phase",
                lightAvoidWindow = "Dim light / sunglasses in very early morning (before 08:00 destination time)",
                melatoninGuidance = "Light exposure is primary; optional low-dose melatonin at destination bedtime if waking early",
                caffeineCutoffAdvice = "Moderate early afternoon caffeine helps stay awake until local night; stop 6h before sleep",
                shortTripAdvice = if (absDelta >= 5.0) {
                    "Stay awake until at least 21:00 local time on Day 1; keep any survival nap <= 25 min."
                } else {
                    "Westward delay adapts ~50% faster — aim directly for local evening bedtime."
                }
            )
        }
    }
}
