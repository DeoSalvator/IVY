package com.salva.ivy.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [WorkAlertEntity::class, SenderEntity::class, FeedbackEntity::class, WatchedContactEntity::class],
    version = 2,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun workAlertDao(): WorkAlertDao
    abstract fun senderDao(): SenderDao
    abstract fun feedbackDao(): FeedbackDao
    abstract fun watchedDao(): WatchedContactDao

    companion object {
        // v1 -> v2: v1 shipped only as a test build with no stored alerts, so it starts fresh.
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "ivy.db"
            ).fallbackToDestructiveMigrationFrom(1).build().also { instance = it }
        }
    }
}
