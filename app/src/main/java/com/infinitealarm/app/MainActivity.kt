package com.infinitealarm.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.infinitealarm.app.ui.InfiniteAlarmNavHost
import com.infinitealarm.app.ui.theme.InfiniteAlarmTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var appContainer: AppContainer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        appContainer = (application as InfiniteAlarmApp).container
        setContent {
            InfiniteAlarmTheme {
                InfiniteAlarmNavHost(appContainer = appContainer)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch(Dispatchers.IO) {
            appContainer.alarmScheduler.scheduleNext()
            appContainer.alarmScheduler.rescheduleUniversalSnoozeIfActive()
        }
    }
}
