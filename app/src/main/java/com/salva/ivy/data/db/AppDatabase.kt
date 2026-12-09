package com.salva.ivy.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [WorkAlertEntity::class, SenderEntity::class, FeedbackEntity::class, WatchedContactEntity::class],
    version = 3,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun workAlertDao(): WorkAlertDao
    abstract fun senderDao(): SenderDao
    abstract fun feedbackDao(): FeedbackDao
    abstract fun watchedDao(): WatchedContactDao

    companion object {
        /** v2 -> v3: money tracking on shifts, per-person alert rules. Keeps all existing shifts and people. */
        val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE work_alerts ADD COLUMN rate REAL")
                db.execSQL("ALTER TABLE work_alerts ADD COLUMN paid INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE work_alerts ADD COLUMN confirmedAtMillis INTEGER")
                db.execSQL("ALTER TABLE work_alerts ADD COLUMN calendarAdded INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE watched_contacts ADD COLUMN priority INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE watched_contacts ADD COLUMN volume INTEGER NOT NULL DEFAULT 90")
                db.execSQL("ALTER TABLE watched_contacts ADD COLUMN sound INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE watched_contacts ADD COLUMN rate REAL")
            }
        }

        // v1 -> v2: v1 shipped only as a test build with no stored alerts, so it starts fresh.
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "ivy.db"
            ).addMigrations(MIGRATION_2_3).fallbackToDestructiveMigrationFrom(1).build().also { instance = it }
        }
    }
}
