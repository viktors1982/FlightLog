package com.flightlog.aviation.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.flightlog.aviation.R
import com.flightlog.aviation.data.model.CabinClass

class FlightLogTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
    }

    override fun onClick() {
        super.onClick()
        val snap = LiveFlightTelemetryBus.telemetry.value
        val wasRecording = snap.isRecording
        if (wasRecording) {
            FlightTrackerService.stop(this)
        } else {
            FlightTrackerService.startLive(
                context = this,
                originIata = null,
                destIata = null,
                flightNumber = "",
                airline = "",
                aircraftCode = "A223",
                seat = "",
                cabinClass = CabinClass.ECONOMY
            )
        }
        qsTile?.let { tile ->
            tile.state = if (wasRecording) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
            tile.label = if (wasRecording) getString(R.string.app_name) else "FL${snap.flightLevel}"
            tile.updateTile()
        }
    }

    private fun syncTileState() {
        val tile = qsTile ?: return
        val snap = LiveFlightTelemetryBus.telemetry.value
        tile.state = if (snap.isRecording) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = if (snap.isRecording) {
            snap.originAirport?.let { o ->
                snap.destinationAirport?.let { d -> "${o.iata}→${d.iata} FL${snap.flightLevel}" }
            } ?: "FL${snap.flightLevel}"
        } else {
            getString(R.string.app_name)
        }
        tile.updateTile()
    }
}
