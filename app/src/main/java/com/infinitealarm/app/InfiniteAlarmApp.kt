package com.infinitealarm.app

import android.app.Application
import android.content.Context
import com.infinitealarm.app.data.AlarmDatabase
import com.infinitealarm.app.data.AlarmPreferences
import com.infinitealarm.app.data.AlarmRepository
import com.infinitealarm.app.engine.AlarmScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class InfiniteAlarmApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: AlarmDatabase by lazy {
        AlarmDatabase.create(appContext)
    }

    val alarmPreferences: AlarmPreferences by lazy {
        AlarmPreferences(appContext)
    }

    val alarmScheduler: AlarmScheduler by lazy {
        AlarmScheduler(
            context = appContext,
            alarmDao = database.alarmDao(),
            exceptDateDao = database.exceptDateDao(),
            alarmPreferences = alarmPreferences
        )
    }

    val alarmRepository: AlarmRepository by lazy {
        AlarmRepository(
            alarmDao = database.alarmDao(),
            exceptDateDao = database.exceptDateDao(),
            alarmScheduler = alarmScheduler
        )
    }
}
