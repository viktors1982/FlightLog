package com.flightlog.aviation.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.flightlog.aviation.data.model.CabinClass

@Entity(tableName = "flights")
data class FlightEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val flightNumber: String = "",
    val airline: String = "",
    val aircraftCode: String = "A223",
    val seatNumber: String = "",
    val cabinClass: CabinClass = CabinClass.ECONOMY,

    val originIata: String = "",
    val originName: String = "",
    val originCountry: String = "",
    val originContinent: String = "",
    val originLat: Double? = null,
    val originLon: Double? = null,
    val originElevFt: Int = 0,

    val destIata: String = "",
    val destName: String = "",
    val destCountry: String = "",
    val destContinent: String = "",
    val destLat: Double? = null,
    val destLon: Double? = null,
    val destElevFt: Int = 0,

    val startTimeMs: Long,
    val endTimeMs: Long? = null,
    val scheduledDurationMin: Int = 0,

    val distanceFlownM: Double = 0.0,
    val greatCircleDistanceM: Double = 0.0,
    val maxAltitudeM: Double = 0.0,
    val maxSpeedMps: Float = 0f,
    val avgSpeedMps: Float = 0f,

    val maxCabinAltitudeM: Double = 0.0,
    val minCabinPressureHpa: Double = 0.0,
    val maxTurbulenceG: Float = 1.0f,
    val minTurbulenceG: Float = 1.0f,
    val peakTakeoffG: Float = 0f,
    val peakLandingG: Float = 0f,
    val landingScore: Int? = null,

    val cosmicDoseMicroSv: Double = 0.0,
    val co2KgIcao: Double = 0.0,
    val co2eKgRfi: Double = 0.0,
    val timezoneDeltaHours: Double = 0.0,

    val isSimulated: Boolean = false,
    val isManualLog: Boolean = false,
    val isActive: Boolean = false,
    val pointCount: Int = 0,
    val notes: String = ""
)
