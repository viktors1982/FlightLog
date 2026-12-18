package com.flightlog.aviation.data.repository

import com.flightlog.aviation.data.local.FlightDao
import com.flightlog.aviation.data.local.FlightEntity
import com.flightlog.aviation.data.local.FlightNoteDao
import com.flightlog.aviation.data.local.FlightNoteEntity
import com.flightlog.aviation.data.local.FlightPointEntity
import com.flightlog.aviation.data.model.Airport
import com.flightlog.aviation.data.model.CabinClass
import com.flightlog.aviation.domain.AircraftCatalog
import com.flightlog.aviation.domain.AviationCarbonEngine
import com.flightlog.aviation.domain.AviationGeoMath
import com.flightlog.aviation.domain.CosmicRadiationEngine
import com.flightlog.aviation.domain.ImportedFlightBundle
import com.flightlog.aviation.domain.JetLagPlannerEngine
import kotlinx.coroutines.flow.Flow
import kotlin.math.roundToInt

class FlightLogRepository(
    private val flightDao: FlightDao,
    private val noteDao: FlightNoteDao
) {
    fun observeAllFlights(): Flow<List<FlightEntity>> = flightDao.observeAllFlights()

    fun observeFlight(flightId: Long): Flow<FlightEntity?> = flightDao.observeFlight(flightId)

    fun observePointsForFlight(flightId: Long): Flow<List<FlightPointEntity>> =
        flightDao.observePointsForFlight(flightId)

    fun observeNotesForFlight(flightId: Long): Flow<List<FlightNoteEntity>> =
        noteDao.observeNotesForFlight(flightId)

    fun observeRecentNotes(): Flow<List<FlightNoteEntity>> = noteDao.observeRecentNotes()

    suspend fun getAllFlightsOnce(): List<FlightEntity> = flightDao.getAllFlightsOnce()

    suspend fun getFlightById(flightId: Long): FlightEntity? = flightDao.getFlightById(flightId)

    suspend fun getActiveFlight(): FlightEntity? = flightDao.getActiveFlight()

    suspend fun getPointsForFlight(flightId: Long): List<FlightPointEntity> =
        flightDao.getPointsForFlight(flightId)

    suspend fun getPointCount(flightId: Long): Int = flightDao.getPointCount(flightId)

    suspend fun getNotesForFlight(flightId: Long): List<FlightNoteEntity> =
        noteDao.getNotesForFlight(flightId)

    suspend fun createActiveFlight(
        origin: Airport?,
        destination: Airport?,
        flightNumber: String,
        airline: String,
        aircraftCode: String,
        seatNumber: String,
        cabinClass: CabinClass,
        isSimulated: Boolean
    ): FlightEntity {
        flightDao.clearAllActiveFlags()
        val now = System.currentTimeMillis()
        val aircraft = AircraftCatalog.findByCode(aircraftCode)
        val gcDistM = if (origin != null && destination != null) {
            AviationGeoMath.distanceMeters(origin.lat, origin.lon, destination.lat, destination.lon)
        } else 0.0
        val estDurMin = if (gcDistM > 1000.0) {
            ((gcDistM / (aircraft.cruiseSpeedKts / AviationGeoMath.KTS_PER_MPS)) / 60.0 + 25.0).roundToInt()
        } else 0
        val carbon = AviationCarbonEngine.calculate(gcDistM / 1000.0, aircraft, cabinClass)
        val tzDelta = if (origin != null && destination != null) {
            JetLagPlannerEngine.shortestTimezoneDelta(origin.approxUtcOffsetHours, destination.approxUtcOffsetHours)
        } else 0.0

        val title = buildString {
            if (isSimulated) append("[SIM] ")
            if (origin != null && destination != null) {
                append("${origin.iata} → ${destination.iata}")
            } else {
                append("Live Flight")
            }
            if (flightNumber.isNotBlank()) append(" · ${flightNumber.uppercase()}")
        }

        val entity = FlightEntity(
            title = title,
            flightNumber = flightNumber.trim().uppercase(),
            airline = airline.trim(),
            aircraftCode = aircraft.code,
            seatNumber = seatNumber.trim().uppercase(),
            cabinClass = cabinClass,
            originIata = origin?.iata ?: "",
            originName = origin?.city?.ifBlank { origin.name } ?: "",
            originCountry = origin?.countryCode ?: "",
            originContinent = origin?.continentCode ?: "",
            originLat = origin?.lat,
            originLon = origin?.lon,
            originElevFt = origin?.elevationFt ?: 0,
            destIata = destination?.iata ?: "",
            destName = destination?.city?.ifBlank { destination.name } ?: "",
            destCountry = destination?.countryCode ?: "",
            destContinent = destination?.continentCode ?: "",
            destLat = destination?.lat,
            destLon = destination?.lon,
            destElevFt = destination?.elevationFt ?: 0,
            startTimeMs = now,
            endTimeMs = null,
            scheduledDurationMin = estDurMin,
            distanceFlownM = 0.0,
            greatCircleDistanceM = gcDistM,
            co2KgIcao = carbon.co2KgIcaoDirect,
            co2eKgRfi = carbon.co2eKgRfi,
            timezoneDeltaHours = tzDelta,
            isSimulated = isSimulated,
            isManualLog = false,
            isActive = true
        )
        val id = flightDao.insertFlight(entity)
        return entity.copy(id = id)
    }

    /** Logs a completed past flight manually into the personal Flight Passport without requiring GPS */
    suspend fun logManualFlight(
        origin: Airport,
        destination: Airport,
        flightNumber: String,
        airline: String,
        aircraftCode: String,
        seatNumber: String,
        cabinClass: CabinClass,
        startTimeMs: Long,
        notes: String
    ): Long {
        val aircraft = AircraftCatalog.findByCode(aircraftCode)
        val gcDistM = AviationGeoMath.distanceMeters(origin.lat, origin.lon, destination.lat, destination.lon)
        val estDurMin = ((gcDistM / (aircraft.cruiseSpeedKts / AviationGeoMath.KTS_PER_MPS)) / 60.0 + 25.0)
            .roundToInt()
            .coerceAtLeast(25)
        val endMs = startTimeMs + estDurMin * 60_000L
        val cruiseAltM = (aircraft.ceilingFt - 4_000).coerceAtLeast(10_000) / AviationGeoMath.FEET_PER_METER
        val rad = CosmicRadiationEngine.estimateRouteDose(
            origin.lat, origin.lon, destination.lat, destination.lon, cruiseAltM, aircraft.cruiseSpeedKts
        )
        val carbon = AviationCarbonEngine.calculate(gcDistM / 1000.0, aircraft, cabinClass)
        val tzDelta = JetLagPlannerEngine.shortestTimezoneDelta(origin.approxUtcOffsetHours, destination.approxUtcOffsetHours)
        val title = buildString {
            append("${origin.iata} → ${destination.iata}")
            if (flightNumber.isNotBlank()) append(" · ${flightNumber.uppercase()}")
        }
        val entity = FlightEntity(
            title = title,
            flightNumber = flightNumber.trim().uppercase(),
            airline = airline.trim(),
            aircraftCode = aircraft.code,
            seatNumber = seatNumber.trim().uppercase(),
            cabinClass = cabinClass,
            originIata = origin.iata,
            originName = origin.city.ifBlank { origin.name },
            originCountry = origin.countryCode,
            originContinent = origin.continentCode,
            originLat = origin.lat,
            originLon = origin.lon,
            originElevFt = origin.elevationFt,
            destIata = destination.iata,
            destName = destination.city.ifBlank { destination.name },
            destCountry = destination.countryCode,
            destContinent = destination.continentCode,
            destLat = destination.lat,
            destLon = destination.lon,
            destElevFt = destination.elevationFt,
            startTimeMs = startTimeMs,
            endTimeMs = endMs,
            scheduledDurationMin = estDurMin,
            distanceFlownM = gcDistM,
            greatCircleDistanceM = gcDistM,
            maxAltitudeM = cruiseAltM,
            maxSpeedMps = (aircraft.cruiseSpeedKts / AviationGeoMath.KTS_PER_MPS).toFloat(),
            avgSpeedMps = (gcDistM / (estDurMin * 60.0)).toFloat(),
            maxCabinAltitudeM = aircraft.typicalCabinAltFt / AviationGeoMath.FEET_PER_METER,
            cosmicDoseMicroSv = rad.totalDoseMicroSv,
            co2KgIcao = carbon.co2KgIcaoDirect,
            co2eKgRfi = carbon.co2eKgRfi,
            timezoneDeltaHours = tzDelta,
            isSimulated = false,
            isManualLog = true,
            isActive = false,
            pointCount = 0,
            notes = notes.trim()
        )
        return flightDao.insertFlight(entity)
    }

    suspend fun updateFlight(flight: FlightEntity) = flightDao.updateFlight(flight)

    suspend fun insertPoint(point: FlightPointEntity): Long = flightDao.insertPoint(point)

    suspend fun insertNote(note: FlightNoteEntity): Long = noteDao.insertNote(note)

    suspend fun deleteNote(note: FlightNoteEntity) = noteDao.deleteNote(note)

    suspend fun deleteFlightById(flightId: Long) = flightDao.deleteFlightById(flightId)

    suspend fun saveImportedBundles(bundles: List<ImportedFlightBundle>): Int {
        var count = 0
        for (bundle in bundles) {
            val id = flightDao.insertFlight(bundle.flight.copy(id = 0L, isActive = false))
            if (bundle.points.isNotEmpty()) {
                flightDao.insertPoints(bundle.points.map { it.copy(id = 0L, flightId = id) })
            }
            if (bundle.notes.isNotEmpty()) {
                noteDao.insertNotes(bundle.notes.map { it.copy(id = 0L, flightId = id) })
            }
            count++
        }
        return count
    }
}
