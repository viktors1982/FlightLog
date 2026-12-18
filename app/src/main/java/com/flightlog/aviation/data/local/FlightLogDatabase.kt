package com.flightlog.aviation.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        FlightEntity::class,
        FlightPointEntity::class,
        FlightNoteEntity::class
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class FlightLogDatabase : RoomDatabase() {
    abstract fun flightDao(): FlightDao
    abstract fun flightNoteDao(): FlightNoteDao

    companion object {
        @Volatile
        private var instance: FlightLogDatabase? = null

        fun getInstance(context: Context): FlightLogDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    FlightLogDatabase::class.java,
                    "flightlog.db"
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .build()
                    .also { instance = it }
            }
    }
}
