package com.flightlog.aviation.service

import com.flightlog.aviation.data.model.LiveFlightTelemetry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object LiveFlightTelemetryBus {
    private val _telemetry = MutableStateFlow(LiveFlightTelemetry())
    val telemetry: StateFlow<LiveFlightTelemetry> = _telemetry.asStateFlow()

    fun update(transform: (LiveFlightTelemetry) -> LiveFlightTelemetry) {
        _telemetry.update(transform)
    }

    fun set(state: LiveFlightTelemetry) {
        _telemetry.value = state
    }

    fun reset() {
        _telemetry.value = LiveFlightTelemetry()
    }
}
