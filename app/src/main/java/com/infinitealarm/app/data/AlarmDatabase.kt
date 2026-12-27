package com.infinitealarm.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [AlarmEntity::class, ExceptDateEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AlarmDatabase : RoomDatabase() {

    abstract fun alarmDao(): AlarmDao
    abstract fun exceptDateDao(): ExceptDateDao

    companion object {
        private const val DB_NAME = "infinite_alarm.db"

        fun create(context: Context): AlarmDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AlarmDatabase::class.java,
                DB_NAME
            ).build()
    }
}
