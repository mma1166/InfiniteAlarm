package com.infinitealarm.app.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.infinitealarm.app.InfiniteAlarmApp
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pendingResult = goAsync()
        val app = context.applicationContext as InfiniteAlarmApp

        app.container.appScope.launch {
            try {
                when (action) {
                    ACTION_ALARM_TRIGGER -> handleAlarmTrigger(context, intent)
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_LOCKED_BOOT_COMPLETED,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED,
                    Intent.ACTION_MY_PACKAGE_REPLACED,
                    ACTION_SCHEDULE_EXACT_ALARM_CHANGED -> handleReschedule(context)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun handleReschedule(context: Context) {
        runCatching {
            val app = context.applicationContext as InfiniteAlarmApp
            app.container.alarmScheduler.scheduleNext()
        }
    }

    private suspend fun handleAlarmTrigger(context: Context, intent: Intent) {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "InfiniteAlarm:AlarmReceiverWakeLock"
        )
        wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS)

        try {
            val app = context.applicationContext as InfiniteAlarmApp
            val container = app.container
            val alarmDao = container.database.alarmDao()
            val exceptDateDao = container.database.exceptDateDao()

            val nowMillis = System.currentTimeMillis()
            val triggerMillis = intent.getLongExtra(EXTRA_TRIGGER_MILLIS, nowMillis)
            val passedIds = intent.getLongArrayExtra(EXTRA_ALARM_IDS)?.toList().orEmpty()

            val triggerZdt = ZonedDateTime.ofInstant(
                Instant.ofEpochMilli(triggerMillis),
                ZoneId.systemDefault()
            )
            val nowZdt = ZonedDateTime.ofInstant(
                Instant.ofEpochMilli(nowMillis),
                ZoneId.systemDefault()
            )

            val enabledAlarms = alarmDao.getEnabledAlarms()
            val allExceptDates = exceptDateDao.getAll()

            val triggeredByIds = if (passedIds.isNotEmpty()) {
                enabledAlarms.filter { it.id in passedIds }
            } else {
                emptyList()
            }

            val triggeredByWindowOrMinute = enabledAlarms.filter { alarm ->
                if (alarm.id in passedIds) return@filter false
                val snooze = alarm.snoozeUntilMillis
                val matchesSnoozeWindow = snooze != null &&
                    snooze <= nowMillis + SNOOZE_WINDOW_FUTURE_MS &&
                    snooze >= nowMillis - SNOOZE_WINDOW_PAST_MS

                if (matchesSnoozeWindow) {
                    true
                } else {
                    val exceptDates = NextTriggerCalculator.resolveExceptDatesForAlarm(alarm, allExceptDates)
                    val matchesTriggerTime = alarm.hour == triggerZdt.hour &&
                        alarm.minute == triggerZdt.minute &&
                        triggerZdt.toLocalDate() !in exceptDates &&
                        (alarm.repeatDaysMask == 0 ||
                            (alarm.repeatDaysMask and NextTriggerCalculator.dayOfWeekToBit(triggerZdt.dayOfWeek)) != 0)
                    val matchesNowTime = alarm.hour == nowZdt.hour &&
                        alarm.minute == nowZdt.minute &&
                        nowZdt.toLocalDate() !in exceptDates &&
                        (alarm.repeatDaysMask == 0 ||
                            (alarm.repeatDaysMask and NextTriggerCalculator.dayOfWeekToBit(nowZdt.dayOfWeek)) != 0)
                    matchesTriggerTime || matchesNowTime
                }
            }

            val triggeredAlarms = (triggeredByIds + triggeredByWindowOrMinute).distinctBy { it.id }

            if (triggeredAlarms.isEmpty()) {
                container.alarmScheduler.scheduleNext()
                return
            }

            val snoozedIds = triggeredAlarms.filter { it.snoozeUntilMillis != null }.map { it.id }
            if (snoozedIds.isNotEmpty()) {
                alarmDao.updateSnoozeByIds(snoozedIds, null)
            }

            container.alarmScheduler.scheduleNext(ZonedDateTime.now().plusSeconds(1))

            val activeIds = triggeredAlarms.map { it.id }.toLongArray()
            val combinedLabel = triggeredAlarms
                .map { it.label.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString(" • ")
                .ifEmpty { "Alarm" }

            val shouldVibrate = triggeredAlarms.any { it.vibrate }
            val ringtoneUri = triggeredAlarms.firstNotNullOfOrNull { it.ringtoneUri }

            val serviceIntent = Intent(context, AlarmRingService::class.java).apply {
                action = AlarmRingService.ACTION_START
                putExtra(AlarmRingService.EXTRA_ALARM_IDS, activeIds)
                putExtra(AlarmRingService.EXTRA_LABEL, combinedLabel)
                putExtra(AlarmRingService.EXTRA_VIBRATE, shouldVibrate)
                putExtra(AlarmRingService.EXTRA_RINGTONE_URI, ringtoneUri)
            }
            ContextCompat.startForegroundService(context, serviceIntent)
        } finally {
            if (wakeLock.isHeld) {
                wakeLock.release()
            }
        }
    }

    companion object {
        const val ACTION_ALARM_TRIGGER = "com.infinitealarm.app.action.ALARM_TRIGGER"
        const val EXTRA_TRIGGER_MILLIS = "extra_trigger_millis"
        const val EXTRA_ALARM_IDS = "extra_alarm_ids"
        private const val ACTION_SCHEDULE_EXACT_ALARM_CHANGED =
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
        private const val WAKE_LOCK_TIMEOUT_MS = 10_000L
        private const val SNOOZE_WINDOW_FUTURE_MS = 60_000L
        private const val SNOOZE_WINDOW_PAST_MS = 5 * 60_000L
    }
}
