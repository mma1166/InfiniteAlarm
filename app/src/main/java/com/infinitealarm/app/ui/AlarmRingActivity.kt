package com.infinitealarm.app.ui

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.infinitealarm.app.engine.AlarmRingService
import com.infinitealarm.app.ui.theme.InfiniteAlarmTheme
import kotlinx.coroutines.delay
import java.time.LocalTime

class AlarmRingActivity : ComponentActivity() {

    private var alarmLabel by mutableStateOf("Alarm")
    private var alarmRingtoneUri: String? = null
    private var alarmVibrate: Boolean = true
    private var isProcessingAction by mutableStateOf(false)

    private val stopReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureLockScreenWindow()
        enableEdgeToEdge()
        readIntentExtras(intent)

        ContextCompat.registerReceiver(
            this,
            stopReceiver,
            IntentFilter(AlarmRingService.ACTION_ALARM_STOPPED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        setContent {
            InfiniteAlarmTheme {
                AlarmRingScreen(
                    label = alarmLabel,
                    isProcessingAction = isProcessingAction,
                    onDismiss = ::dismissAlarm,
                    onSnooze = ::snoozeAlarm
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntentExtras(intent)
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(stopReceiver) }
        super.onDestroy()
    }

    private fun readIntentExtras(intent: Intent?) {
        alarmLabel = intent?.getStringExtra(AlarmRingService.EXTRA_LABEL)
            ?.takeIf { it.isNotBlank() } ?: "Alarm"
        alarmRingtoneUri = intent?.getStringExtra(AlarmRingService.EXTRA_RINGTONE_URI)
        alarmVibrate = intent?.getBooleanExtra(AlarmRingService.EXTRA_VIBRATE, true) ?: true
        isProcessingAction = false
    }

    private fun configureLockScreenWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        keyguardManager.requestDismissKeyguard(this, null)
    }

    private fun dismissAlarm() {
        if (isProcessingAction) return
        isProcessingAction = true
        startService(
            Intent(this, AlarmRingService::class.java).apply {
                action = AlarmRingService.ACTION_DISMISS
            }
        )
        finish()
    }

    private fun snoozeAlarm() {
        if (isProcessingAction) return
        isProcessingAction = true
        startService(
            Intent(this, AlarmRingService::class.java).apply {
                action = AlarmRingService.ACTION_SNOOZE
                putExtra(AlarmRingService.EXTRA_LABEL, alarmLabel)
                putExtra(AlarmRingService.EXTRA_RINGTONE_URI, alarmRingtoneUri)
                putExtra(AlarmRingService.EXTRA_VIBRATE, alarmVibrate)
                putExtra(
                    AlarmRingService.EXTRA_SNOOZE_MINUTES,
                    AlarmRingService.DEFAULT_SNOOZE_MINUTES
                )
            }
        )
        finish()
    }
}

@Composable
private fun AlarmRingScreen(
    label: String,
    isProcessingAction: Boolean,
    onDismiss: () -> Unit,
    onSnooze: () -> Unit
) {
    val is24Hour = rememberIs24HourFormat()
    var currentTimeText by remember(is24Hour) {
        mutableStateOf(formatTime(LocalTime.now(), is24Hour))
    }

    LaunchedEffect(is24Hour) {
        while (true) {
            currentTimeText = formatTime(LocalTime.now(), is24Hour)
            delay(1_000L)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 32.dp, vertical = 48.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 48.dp)
            ) {
                Text(
                    text = currentTimeText,
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Button(
                    onClick = onDismiss,
                    enabled = !isProcessingAction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                ) {
                    Text(
                        text = "Dismiss",
                        style = MaterialTheme.typography.titleLarge
                    )
                }

                OutlinedButton(
                    onClick = onSnooze,
                    enabled = !isProcessingAction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                ) {
                    Text(
                        text = "Snooze (${AlarmRingService.DEFAULT_SNOOZE_MINUTES} min)",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    }
}
