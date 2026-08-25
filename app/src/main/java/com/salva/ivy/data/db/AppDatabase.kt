package com.salva.ivy.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [WorkAlertEntity::class, SenderEntity::class, FeedbackEntity::class],
    version = 1,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun workAlertDao(): WorkAlertDao
    abstract fun senderDao(): SenderDao
    abstract fun feedbackDao(): FeedbackDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "ivy.db"
            ).build().also { instance = it }
        }
    }
}
