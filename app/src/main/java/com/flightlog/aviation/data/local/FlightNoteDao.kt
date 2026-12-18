package com.flightlog.aviation.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FlightNoteDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: FlightNoteEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotes(notes: List<FlightNoteEntity>)

    @Delete
    suspend fun deleteNote(note: FlightNoteEntity)

    @Query("SELECT * FROM flight_notes WHERE flightId = :flightId ORDER BY timestampMs ASC")
    fun observeNotesForFlight(flightId: Long): Flow<List<FlightNoteEntity>>

    @Query("SELECT * FROM flight_notes WHERE flightId = :flightId ORDER BY timestampMs ASC")
    suspend fun getNotesForFlight(flightId: Long): List<FlightNoteEntity>

    @Query("SELECT * FROM flight_notes ORDER BY timestampMs DESC LIMIT 200")
    fun observeRecentNotes(): Flow<List<FlightNoteEntity>>
}
