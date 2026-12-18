package com.flightlog.aviation.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.flightlog.aviation.data.model.FlightNoteCategory

@Entity(
    tableName = "flight_notes",
    foreignKeys = [
        ForeignKey(
            entity = FlightEntity::class,
            parentColumns = ["id"],
            childColumns = ["flightId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["flightId", "timestampMs"])]
)
data class FlightNoteEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val flightId: Long,
    val timestampMs: Long,
    val lat: Double,
    val lon: Double,
    val altitudeM: Double,
    val speedMps: Float,
    val category: FlightNoteCategory,
    val title: String,
    val description: String = "",
    val nearestCity: String = ""
)
