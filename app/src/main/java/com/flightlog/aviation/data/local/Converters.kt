package com.flightlog.aviation.data.local

import androidx.room.TypeConverter
import com.flightlog.aviation.data.model.CabinClass
import com.flightlog.aviation.data.model.FlightNoteCategory
import com.flightlog.aviation.data.model.FlightPhase

class Converters {
    @TypeConverter
    fun fromCabinClass(value: CabinClass): String = value.name

    @TypeConverter
    fun toCabinClass(value: String): CabinClass =
        runCatching { CabinClass.valueOf(value) }.getOrDefault(CabinClass.ECONOMY)

    @TypeConverter
    fun fromFlightPhase(value: FlightPhase): String = value.name

    @TypeConverter
    fun toFlightPhase(value: String): FlightPhase =
        runCatching { FlightPhase.valueOf(value) }.getOrDefault(FlightPhase.PARKED)

    @TypeConverter
    fun fromNoteCategory(value: FlightNoteCategory): String = value.name

    @TypeConverter
    fun toNoteCategory(value: String): FlightNoteCategory =
        runCatching { FlightNoteCategory.valueOf(value) }.getOrDefault(FlightNoteCategory.LANDMARK)
}
