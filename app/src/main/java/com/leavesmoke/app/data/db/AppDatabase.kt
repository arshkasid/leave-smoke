package com.leavesmoke.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        Craving::class, Slip::class, JournalEntry::class, JournalEntryFts::class,
        NrtDose::class, UnlockedAchievement::class, CoachMessage::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun cravingDao(): CravingDao
    abstract fun slipDao(): SlipDao
    abstract fun journalDao(): JournalDao
    abstract fun nrtDao(): NrtDao
    abstract fun achievementDao(): AchievementDao
    abstract fun coachDao(): CoachDao

    companion object {
        const val NAME = "leavesmoke.db"

        /** Opens the database encrypted with SQLCipher. The key lives in Android Keystore. */
        fun create(context: Context): AppDatabase {
            System.loadLibrary("sqlcipher")
            val passphrase = DatabaseKey.getOrCreate(context)
            return Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .openHelperFactory(SupportOpenHelperFactory(passphrase))
                .build()
        }
    }
}
