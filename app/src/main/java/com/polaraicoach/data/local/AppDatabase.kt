package com.polaraicoach.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        ActivityEntity::class, SleepEntity::class, RechargeEntity::class, HeartRateDayEntity::class,
        ExerciseEntity::class, CardioLoadEntity::class, AvailabilityEntity::class, SyncLogEntity::class,
        AlertnessEntity::class, BedtimeEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun healthDao(): HealthDao

    companion object {
        const val NAME = "polar_ai_coach.db"

        /** v2: SleepWise tables. Keeps all previously synced data. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sleepwise_alertness` (`periodStart` TEXT NOT NULL, `sourceId` TEXT NOT NULL, " +
                        "`date` TEXT NOT NULL, `periodEnd` TEXT, `sleepStart` TEXT, `sleepEnd` TEXT, `grade` REAL, " +
                        "`gradeClassification` TEXT, `sleepInertia` TEXT, `resultType` TEXT, `hourly` TEXT NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`periodStart`, `sourceId`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sleepwise_bedtime` (`periodStart` TEXT NOT NULL, `sourceId` TEXT NOT NULL, " +
                        "`date` TEXT NOT NULL, `periodEnd` TEXT, `preferredStart` TEXT, `preferredEnd` TEXT, `gateStart` TEXT, " +
                        "`gateEnd` TEXT, `quality` TEXT, `resultType` TEXT, `updatedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`periodStart`, `sourceId`))",
                )
            }
        }

        /** Whole database file encrypted with SQLCipher (AES-256); passphrase is Keystore-protected. */
        fun create(context: Context, passphrase: ByteArray): AppDatabase {
            System.loadLibrary("sqlcipher")
            return Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .openHelperFactory(SupportOpenHelperFactory(passphrase))
                .addMigrations(MIGRATION_1_2)
                .fallbackToDestructiveMigration()
                .build()
        }
    }
}
