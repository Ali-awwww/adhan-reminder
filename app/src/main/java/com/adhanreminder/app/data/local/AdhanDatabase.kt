package com.adhanreminder.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [MonthSchedule::class, PrayerDay::class, ScheduledAlarm::class, AlarmLogEntry::class],
    version = 2,
    exportSchema = true,
)
@TypeConverters(RoomConverters::class)
abstract class AdhanDatabase : RoomDatabase() {
    abstract fun monthScheduleDao(): MonthScheduleDao
    abstract fun prayerDayDao(): PrayerDayDao
    abstract fun scheduledAlarmDao(): ScheduledAlarmDao
    abstract fun alarmLogDao(): AlarmLogDao

    companion object {
        @Volatile private var INSTANCE: AdhanDatabase? = null

        fun getInstance(context: Context): AdhanDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AdhanDatabase::class.java,
                    "adhan_reminder.db",
                ).apply {
                    if (com.adhanreminder.app.BuildConfig.DEBUG) {
                        fallbackToDestructiveMigration(dropAllTables = true)
                    }
                    addMigrations(*DatabaseMigrations.all())
                }.build().also { INSTANCE = it }
            }
    }
}

object DatabaseMigrations {
    // الإصدار 2 يضيف جدول «سجلّ المنبهات» فقط — لا مساس بالجداول القائمة،
    // ولا حذف مدمّر في الإصدار (الحذف المدمّر مقصور على DEBUG في الأعلى).
    fun all(): Array<Migration> = arrayOf(MIGRATION_1_2)

    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS `alarm_log` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`prayerKey` TEXT NOT NULL, " +
                    "`gregorianDate` TEXT NOT NULL, " +
                    "`triggerAtMillis` INTEGER NOT NULL, " +
                    "`requestCode` INTEGER NOT NULL, " +
                    "`outcome` TEXT NOT NULL, " +
                    "`recordedAtMillis` INTEGER NOT NULL)",
            )
            database.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_alarm_log_requestCode_triggerAtMillis` " +
                    "ON `alarm_log` (`requestCode`, `triggerAtMillis`)",
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_alarm_log_triggerAtMillis` " +
                    "ON `alarm_log` (`triggerAtMillis`)",
            )
        }
    }
}
