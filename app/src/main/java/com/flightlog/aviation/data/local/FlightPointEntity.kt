package com.flightlog.aviation.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.flightlog.aviation.data.model.FlightPhase

@Entity(
    tableName = "flight_points",
    foreignKeys = [
        ForeignKey(
            entity = FlightEntity::class,
            parentColumns = ["id"],
            childColumns = ["flightId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["flightId", "timestampMs"])
    ]
)
data class FlightPointEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val flightId: Long,
    val timestampMs: Long,
    val lat: Double,
    val lon: Double,
    val altitudeM: Double,
    val speedMps: Float,
    val bearingDeg: Float,
    val verticalSpeedMps: Float,
    val accuracyM: Float,
    val cabinPressureHpa: Double?,
    val cabinAltitudeM: Double?,
    val verticalG: Float,
    val phase: FlightPhase,
    val isEstimated: Boolean = false
)
