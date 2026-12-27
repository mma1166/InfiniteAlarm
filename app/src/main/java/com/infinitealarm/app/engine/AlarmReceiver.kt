package com.infinitealarm.app.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.infinitealarm.app.InfiniteAlarmApp
import com.infinitealarm.app.data.ExceptDateEntity
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pendingResult = goAsync()
        val app = context.applicationContext as InfiniteAlarmApp

        app.container.appScope.launch {
            try {
                when (action) {
                    ACTION_ALARM_TRIGGER -> handleAlarmTrigger(context, intent)
                    ACTION_CANCEL_SNOOZE -> app.container.alarmScheduler.cancelUniversalSnooze()
                    ACTION_SHOW_UPCOMING -> handleShowUpcoming(context, intent)
                    ACTION_SKIP_UPCOMING -> handleSkipUpcoming(context, intent)
                    ACTION_SKIP_UPCOMING_GROUP -> handleSkipUpcomingGroup(context, intent)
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
            app.container.alarmScheduler.rescheduleUniversalSnoozeIfActive()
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

            if (intent.getBooleanExtra(EXTRA_IS_SNOOZE, false)) {
                val savedSnooze = container.alarmPreferences.getUniversalSnooze()
                container.alarmPreferences.clearUniversalSnooze()
                container.alarmScheduler.cancelSnoozeNotification()

                val label = savedSnooze?.label?.takeIf { it.isNotBlank() }
                    ?: intent.getStringExtra(EXTRA_LABEL)?.takeIf { it.isNotBlank() }
                    ?: "Alarm"
                val ringtoneUri = savedSnooze?.ringtoneUri
                    ?: intent.getStringExtra(EXTRA_RINGTONE_URI)
                val vibrate = savedSnooze?.vibrate
                    ?: intent.getBooleanExtra(EXTRA_VIBRATE, true)

                startRingService(
                    context = context,
                    label = label,
                    vibrate = vibrate,
                    ringtoneUri = ringtoneUri
                )
                return
            }

            val alarmDao = container.database.alarmDao()
            val exceptDateDao = container.database.exceptDateDao()
            container.alarmScheduler.cancelUpcomingNotification()

            val nowMillis = System.currentTimeMillis()
            val triggerMillis = intent.getLongExtra(EXTRA_TRIGGER_MILLIS, nowMillis)

            if (nowMillis - triggerMillis > STALE_TRIGGER_THRESHOLD_MS) {
                container.alarmScheduler.scheduleNext(nowOverride = nowMillis + 1L)
                return
            }

            val triggerZdt = ZonedDateTime.ofInstant(
                Instant.ofEpochMilli(triggerMillis),
                ZoneId.systemDefault()
            )
            val triggerDate = triggerZdt.toLocalDate()

            val enabledAlarms = alarmDao.getEnabledAlarms()
            val allExceptDates = exceptDateDao.getAll()
            val passedIds = intent.getLongArrayExtra(EXTRA_ALARM_IDS)?.toSet().orEmpty()

            val candidateAlarms = if (passedIds.isNotEmpty()) {
                enabledAlarms.filter { it.id in passedIds }
            } else {
                val fallbackNow = ZonedDateTime.ofInstant(
                    Instant.ofEpochMilli(nowMillis - FALLBACK_WINDOW_MS),
                    ZoneId.systemDefault()
                )
                enabledAlarms.filter { alarm ->
                    val exceptDates = NextTriggerCalculator.resolveExceptDatesForAlarm(alarm, allExceptDates)
                    val computed = NextTriggerCalculator.calculateNextTriggerMillis(alarm, exceptDates, fallbackNow)
                    computed != null && abs(computed - nowMillis) <= FALLBACK_WINDOW_MS
                }
            }

            val validAlarms = candidateAlarms.filter { alarm ->
                if (!alarm.isEnabled) return@filter false
                val exceptDates = NextTriggerCalculator.resolveExceptDatesForAlarm(alarm, allExceptDates)
                if (triggerDate in exceptDates) return@filter false
                if (alarm.repeatDaysMask != DayOfWeekMask.NONE &&
                    !DayOfWeekMask.matches(alarm.repeatDaysMask, triggerDate.dayOfWeek)
                ) {
                    return@filter false
                }
                true
            }

            if (validAlarms.isEmpty()) {
                container.alarmScheduler.scheduleNext(
                    nowOverride = maxOf(System.currentTimeMillis(), triggerMillis) + 1L
                )
                return
            }

            for (alarm in validAlarms) {
                if (alarm.repeatDaysMask == DayOfWeekMask.NONE) {
                    if (alarm.autoDeleteAfterRing) {
                        alarmDao.deleteById(alarm.id)
                        exceptDateDao.deleteForAlarm(alarm.id.toString())
                    } else {
                        alarmDao.update(
                            alarm.copy(
                                isEnabled = false,
                                snoozeUntilMillis = null,
                                oneTimeTriggerMillis = null
                            )
                        )
                    }
                }
            }

            val combinedLabel = validAlarms
                .map { it.label.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString(" • ")
                .ifEmpty { "Alarm" }
            val shouldVibrate = validAlarms.any { it.vibrate }
            val ringtoneUri = validAlarms.firstNotNullOfOrNull { it.ringtoneUri }

            startRingService(
                context = context,
                label = combinedLabel,
                vibrate = shouldVibrate,
                ringtoneUri = ringtoneUri
            )

            container.alarmScheduler.scheduleNext(
                nowOverride = maxOf(System.currentTimeMillis(), triggerMillis) + 1L
            )
        } finally {
            if (wakeLock.isHeld) {
                wakeLock.release()
            }
        }
    }

    private suspend fun handleShowUpcoming(context: Context, intent: Intent) {
        val app = context.applicationContext as InfiniteAlarmApp
        val container = app.container
        val passedIds = intent.getLongArrayExtra(EXTRA_ALARM_IDS)?.toSet().orEmpty()
        val triggerMillis = intent.getLongExtra(EXTRA_TRIGGER_MILLIS, -1L)

        if (passedIds.isEmpty() || triggerMillis <= System.currentTimeMillis()) {
            container.alarmScheduler.cancelUpcomingNotification()
            return
        }

        val now = ZonedDateTime.now()
        val enabledAlarms = container.database.alarmDao().getEnabledAlarms()
        val allExceptDates = container.database.exceptDateDao().getAll()

        val matchingAlarms = enabledAlarms.filter { alarm ->
            if (alarm.id !in passedIds) return@filter false
            val exceptDates = NextTriggerCalculator.resolveExceptDatesForAlarm(alarm, allExceptDates)
            NextTriggerCalculator.calculateNextTriggerMillis(alarm, exceptDates, now) == triggerMillis
        }

        if (matchingAlarms.isNotEmpty()) {
            container.alarmScheduler.showUpcomingAlarmNotification(matchingAlarms, triggerMillis)
        } else {
            container.alarmScheduler.cancelUpcomingNotification()
        }
    }

    private suspend fun handleSkipUpcoming(context: Context, intent: Intent) {
        val app = context.applicationContext as InfiniteAlarmApp
        val container = app.container
        val alarmDao = container.database.alarmDao()
        val exceptDateDao = container.database.exceptDateDao()

        val passedIds = intent.getLongArrayExtra(EXTRA_ALARM_IDS)?.toList().orEmpty()
        val triggerMillis = intent.getLongExtra(EXTRA_TRIGGER_MILLIS, System.currentTimeMillis())
        val triggerDate = ZonedDateTime.ofInstant(
            Instant.ofEpochMilli(triggerMillis),
            ZoneId.systemDefault()
        ).toLocalDate()

        if (passedIds.isNotEmpty()) {
            val alarms = alarmDao.getByIds(passedIds)
            for (alarm in alarms) {
                if (alarm.repeatDaysMask != DayOfWeekMask.NONE) {
                    exceptDateDao.insert(
                        ExceptDateEntity(
                            dateEpochDay = triggerDate.toEpochDay(),
                            reason = "Skipped",
                            scopeType = ExceptDateEntity.SCOPE_ALARM,
                            scopeTarget = alarm.id.toString()
                        )
                    )
                } else {
                    if (alarm.autoDeleteAfterRing) {
                        alarmDao.deleteById(alarm.id)
                        exceptDateDao.deleteForAlarm(alarm.id.toString())
                    } else {
                        alarmDao.update(
                            alarm.copy(
                                isEnabled = false,
                                snoozeUntilMillis = null,
                                oneTimeTriggerMillis = null
                            )
                        )
                    }
                }
            }
        }

        container.alarmScheduler.cancelUpcomingNotification()
        container.alarmScheduler.scheduleNext()
    }

    private suspend fun handleSkipUpcomingGroup(context: Context, intent: Intent) {
        val app = context.applicationContext as InfiniteAlarmApp
        val container = app.container
        val alarmDao = container.database.alarmDao()
        val exceptDateDao = container.database.exceptDateDao()

        val groupName = intent.getStringExtra(EXTRA_GROUP_NAME)?.trim().orEmpty()
        val triggerMillis = intent.getLongExtra(EXTRA_TRIGGER_MILLIS, System.currentTimeMillis())

        if (groupName.isNotEmpty()) {
            val zone = ZoneId.systemDefault()
            val now = ZonedDateTime.now(zone)
            val triggerDate = ZonedDateTime.ofInstant(
                Instant.ofEpochMilli(triggerMillis),
                zone
            ).toLocalDate()

            val groupAlarms = alarmDao.getEnabledAlarms()
                .filter { it.groupName.trim() == groupName }
            val allExceptDates = exceptDateDao.getAll()

            val hasRepeatingInGroup = groupAlarms.any { it.repeatDaysMask != DayOfWeekMask.NONE }

            for (alarm in groupAlarms) {
                if (alarm.repeatDaysMask == DayOfWeekMask.NONE) {
                    val exceptDates = NextTriggerCalculator.resolveExceptDatesForAlarm(alarm, allExceptDates)
                    val nextMillis = NextTriggerCalculator.calculateNextTriggerMillis(alarm, exceptDates, now)
                    val nextDate = nextMillis?.let {
                        ZonedDateTime.ofInstant(Instant.ofEpochMilli(it), zone).toLocalDate()
                    }
                    if (nextDate == triggerDate) {
                        if (alarm.autoDeleteAfterRing) {
                            alarmDao.deleteById(alarm.id)
                            exceptDateDao.deleteForAlarm(alarm.id.toString())
                        } else {
                            alarmDao.update(
                                alarm.copy(
                                    isEnabled = false,
                                    snoozeUntilMillis = null,
                                    oneTimeTriggerMillis = null
                                )
                            )
                        }
                    }
                }
            }

            if (hasRepeatingInGroup) {
                exceptDateDao.insert(
                    ExceptDateEntity(
                        dateEpochDay = triggerDate.toEpochDay(),
                        reason = "Skipped group",
                        scopeType = ExceptDateEntity.SCOPE_GROUP,
                        scopeTarget = groupName
                    )
                )
            }
        }

        container.alarmScheduler.cancelUpcomingNotification()
        container.alarmScheduler.scheduleNext()
    }

    private fun startRingService(
        context: Context,
        label: String,
        vibrate: Boolean,
        ringtoneUri: String?
    ) {
        val serviceIntent = Intent(context, AlarmRingService::class.java).apply {
            action = AlarmRingService.ACTION_START
            putExtra(AlarmRingService.EXTRA_LABEL, label)
            putExtra(AlarmRingService.EXTRA_VIBRATE, vibrate)
            putExtra(AlarmRingService.EXTRA_RINGTONE_URI, ringtoneUri)
        }
        ContextCompat.startForegroundService(context, serviceIntent)
    }

    companion object {
        const val ACTION_ALARM_TRIGGER = "com.infinitealarm.app.action.ALARM_TRIGGER"
        const val ACTION_CANCEL_SNOOZE = "com.infinitealarm.app.action.CANCEL_SNOOZE"
        const val ACTION_SHOW_UPCOMING = "com.infinitealarm.app.action.SHOW_UPCOMING"
        const val ACTION_SKIP_UPCOMING = "com.infinitealarm.app.action.SKIP_UPCOMING"
        const val ACTION_SKIP_UPCOMING_GROUP = "com.infinitealarm.app.action.SKIP_UPCOMING_GROUP"
        const val EXTRA_TRIGGER_MILLIS = "extra_trigger_millis"
        const val EXTRA_ALARM_IDS = "extra_alarm_ids"
        const val EXTRA_IS_SNOOZE = "extra_is_snooze"
        const val EXTRA_LABEL = "extra_label"
        const val EXTRA_GROUP_NAME = "extra_group_name"
        const val EXTRA_RINGTONE_URI = "extra_ringtone_uri"
        const val EXTRA_VIBRATE = "extra_vibrate"

        private const val ACTION_SCHEDULE_EXACT_ALARM_CHANGED =
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
        private const val WAKE_LOCK_TIMEOUT_MS = 10_000L
        private const val STALE_TRIGGER_THRESHOLD_MS = 10 * 60_000L
        private const val FALLBACK_WINDOW_MS = 60_000L
    }
}
