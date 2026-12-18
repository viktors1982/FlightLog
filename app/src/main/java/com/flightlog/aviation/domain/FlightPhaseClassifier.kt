package com.flightlog.aviation.domain

import com.flightlog.aviation.data.model.FlightPhase

/**
 * 8-phase aviation flight state machine fusing ground speed, vertical speed, altitude AGL,
 * and longitudinal takeoff acceleration with state memory so landing transitions are distinguished
 * from pre-departure taxi.
 */
class FlightPhaseClassifier {
    private var currentPhase: FlightPhase = FlightPhase.PARKED
    private var hasBeenAirborne: Boolean = false

    fun reset() {
        currentPhase = FlightPhase.PARKED
        hasBeenAirborne = false
    }

    fun restoreState(phase: FlightPhase, airborne: Boolean) {
        currentPhase = phase
        hasBeenAirborne = airborne
    }

    fun hasBeenAirborne(): Boolean = hasBeenAirborne

    fun current(): FlightPhase = currentPhase

    fun classify(
        groundSpeedKts: Double,
        altitudeFt: Double,
        verticalSpeedFpm: Double,
        originElevationFt: Int = 0,
        destElevationFt: Int = 0,
        longitudinalG: Float = 0f,
        distanceRemainingNm: Double? = null
    ): FlightPhase {
        val refElevFt = if (hasBeenAirborne && distanceRemainingNm != null && distanceRemainingNm < 40.0) {
            destElevationFt.toDouble()
        } else {
            originElevationFt.toDouble()
        }
        val aglFt = (altitudeFt - refElevFt).coerceAtLeast(0.0)

        if (aglFt > 500.0 && groundSpeedKts > 110.0) {
            hasBeenAirborne = true
        }

        val next = when {
            // Ground states
            aglFt < 250.0 && groundSpeedKts < 4.0 -> {
                if (hasBeenAirborne) FlightPhase.LANDED else FlightPhase.PARKED
            }
            aglFt < 250.0 && groundSpeedKts < 45.0 -> {
                if (hasBeenAirborne) FlightPhase.LANDED else FlightPhase.TAXI
            }
            !hasBeenAirborne && aglFt < 400.0 && (groundSpeedKts >= 45.0 || longitudinalG >= 0.18f) -> {
                FlightPhase.TAKEOFF
            }
            // Airborne states
            verticalSpeedFpm >= 350.0 && altitudeFt < 38_000.0 -> {
                if (!hasBeenAirborne && aglFt < 1_500.0) FlightPhase.TAKEOFF else FlightPhase.CLIMB
            }
            verticalSpeedFpm <= -300.0 -> {
                if (aglFt < 4_000.0 || (distanceRemainingNm != null && distanceRemainingNm < 18.0)) {
                    FlightPhase.APPROACH
                } else {
                    FlightPhase.DESCENT
                }
            }
            aglFt < 2_500.0 && hasBeenAirborne && groundSpeedKts < 175.0 -> {
                FlightPhase.APPROACH
            }
            altitudeFt >= 10_000.0 && kotlin.math.abs(verticalSpeedFpm) < 350.0 -> {
                FlightPhase.CRUISE
            }
            hasBeenAirborne && aglFt >= 250.0 -> {
                if (verticalSpeedFpm > 120.0) FlightPhase.CLIMB
                else if (verticalSpeedFpm < -120.0) FlightPhase.DESCENT
                else FlightPhase.CRUISE
            }
            else -> currentPhase
        }

        currentPhase = next
        return next
    }
}
