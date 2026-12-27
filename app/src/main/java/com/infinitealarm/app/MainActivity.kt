package com.infinitealarm.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.infinitealarm.app.ui.InfiniteAlarmNavHost
import com.infinitealarm.app.ui.theme.InfiniteAlarmTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContainer = (application as InfiniteAlarmApp).container
        setContent {
            InfiniteAlarmTheme {
                InfiniteAlarmNavHost(appContainer = appContainer)
            }
        }
    }
}
