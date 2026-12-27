package com.infinitealarm.app

import android.app.Application
import android.content.Context
import android.os.UserManager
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
    private val storageContext: Context = prepareDeviceProtectedStorage(appContext)

    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: AlarmDatabase by lazy {
        AlarmDatabase.create(storageContext)
    }

    val alarmPreferences: AlarmPreferences by lazy {
        AlarmPreferences(storageContext)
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

    companion object {
        private const val MIGRATION_PREFS = "direct_boot_migration_meta"
        private const val KEY_MIGRATED_V1 = "migrated_to_device_protected_v1"

        private fun prepareDeviceProtectedStorage(ceContext: Context): Context {
            val deContext = ceContext.createDeviceProtectedStorageContext()
            val userManager = ceContext.getSystemService(Context.USER_SERVICE) as? UserManager
            if (userManager?.isUserUnlocked != true) {
                return deContext
            }

            val metaPrefs = deContext.getSharedPreferences(MIGRATION_PREFS, Context.MODE_PRIVATE)
            if (metaPrefs.getBoolean(KEY_MIGRATED_V1, false)) {
                return deContext
            }

            runCatching {
                val ceDbExists = ceContext.getDatabasePath(AlarmDatabase.DB_NAME).exists()
                val deDbExists = deContext.getDatabasePath(AlarmDatabase.DB_NAME).exists()
                if (ceDbExists && !deDbExists) {
                    deContext.moveDatabaseFrom(ceContext, AlarmDatabase.DB_NAME)
                }
                deContext.moveSharedPreferencesFrom(ceContext, AlarmPreferences.PREFS_NAME)
                metaPrefs.edit().putBoolean(KEY_MIGRATED_V1, true).apply()
            }

            return deContext
        }
    }
}
