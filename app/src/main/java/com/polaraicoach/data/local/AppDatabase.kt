package com.polaraicoach.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        ActivityEntity::class, SleepEntity::class, RechargeEntity::class, HeartRateDayEntity::class,
        ExerciseEntity::class, CardioLoadEntity::class, AvailabilityEntity::class, SyncLogEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun healthDao(): HealthDao

    companion object {
        const val NAME = "polar_ai_coach.db"

        /** Whole database file encrypted with SQLCipher (AES-256); passphrase is Keystore-protected. */
        fun create(context: Context, passphrase: ByteArray): AppDatabase {
            System.loadLibrary("sqlcipher")
            return Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .openHelperFactory(SupportOpenHelperFactory(passphrase))
                .fallbackToDestructiveMigration()
                .build()
        }
    }
}
