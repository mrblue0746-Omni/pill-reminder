package com.example.pillreminder.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [Pill::class, DoseLog::class], version = 5, exportSchema = false)
abstract class PillDatabase : RoomDatabase() {
    abstract fun pillDao(): PillDao

    companion object {
        @Volatile
        private var INSTANCE: PillDatabase? = null

        /** Adds multi-time schedules without dropping existing medicines or dose history. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pills ADD COLUMN timesCsv TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE dose_logs ADD COLUMN slotKey TEXT NOT NULL DEFAULT '08:00'")
                db.execSQL(
                    """
                    UPDATE dose_logs SET slotKey = CASE
                        WHEN (SELECT asNeeded FROM pills WHERE pills.id = dose_logs.pillId) = 1 THEN 'asneeded'
                        ELSE COALESCE(
                            (SELECT printf('%02d:%02d', hour, minute) FROM pills WHERE pills.id = dose_logs.pillId),
                            '08:00'
                        )
                    END
                    """.trimIndent()
                )
                db.execSQL("DROP INDEX IF EXISTS index_dose_logs_pillId_dateKey")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_dose_logs_pillId_dateKey_slotKey " +
                        "ON dose_logs(pillId, dateKey, slotKey)"
                )
            }
        }

        fun getDatabase(context: Context): PillDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    PillDatabase::class.java,
                    "pill_database"
                )
                    .addMigrations(MIGRATION_4_5)
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
