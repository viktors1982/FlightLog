package com.flightlog.aviation.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface FlightDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFlight(flight: FlightEntity): Long

    @Update
    suspend fun updateFlight(flight: FlightEntity)

    @Delete
    suspend fun deleteFlight(flight: FlightEntity)

    @Query("DELETE FROM flights WHERE id = :flightId")
    suspend fun deleteFlightById(flightId: Long)

    @Query("SELECT * FROM flights ORDER BY startTimeMs DESC")
    fun observeAllFlights(): Flow<List<FlightEntity>>

    @Query("SELECT * FROM flights ORDER BY startTimeMs DESC")
    suspend fun getAllFlightsOnce(): List<FlightEntity>

    @Query("SELECT * FROM flights WHERE id = :flightId")
    fun observeFlight(flightId: Long): Flow<FlightEntity?>

    @Query("SELECT * FROM flights WHERE id = :flightId")
    suspend fun getFlightById(flightId: Long): FlightEntity?

    @Query("SELECT * FROM flights WHERE isActive = 1 ORDER BY startTimeMs DESC LIMIT 1")
    suspend fun getActiveFlight(): FlightEntity?

    @Query("UPDATE flights SET isActive = 0 WHERE isActive = 1")
    suspend fun clearAllActiveFlags()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPoint(point: FlightPointEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPoints(points: List<FlightPointEntity>)

    @Query("SELECT * FROM flight_points WHERE flightId = :flightId ORDER BY timestampMs ASC")
    fun observePointsForFlight(flightId: Long): Flow<List<FlightPointEntity>>

    @Query("SELECT * FROM flight_points WHERE flightId = :flightId ORDER BY timestampMs ASC")
    suspend fun getPointsForFlight(flightId: Long): List<FlightPointEntity>

    @Query("SELECT COUNT(*) FROM flight_points WHERE flightId = :flightId")
    suspend fun getPointCount(flightId: Long): Int

    @Query("DELETE FROM flight_points WHERE flightId = :flightId")
    suspend fun deletePointsForFlight(flightId: Long)
}
