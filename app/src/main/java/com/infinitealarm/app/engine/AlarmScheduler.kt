package com.infinitealarm.app.engine

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.infinitealarm.app.MainActivity
import com.infinitealarm.app.data.AlarmDao
import com.infinitealarm.app.data.AlarmPreferences
import com.infinitealarm.app.data.ExceptDateDao
import com.infinitealarm.app.data.UniversalSnoozeState
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class AlarmScheduler(
    private val context: Context,
    private val alarmDao: AlarmDao,
    private val exceptDateDao: ExceptDateDao,
    private val alarmPreferences: AlarmPreferences
) {

    private val alarmManager: AlarmManager =
        context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    suspend fun scheduleNext(nowOverride: Long? = null): NextTriggerBatch? {
        val now = if (nowOverride != null) {
            ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowOverride), ZoneId.systemDefault())
        } else {
            ZonedDateTime.now()
        }

        val enabledAlarms = alarmDao.getEnabledAlarms()
        val allExceptDates = exceptDateDao.getAll()
        val batch = NextTriggerCalculator.findEarliestNextTrigger(
            alarms = enabledAlarms,
            allExceptDates = allExceptDates,
            now = now
        )

        if (batch == null) {
            cancelScheduled()
            return null
        }

        if (!canScheduleExactAlarms()) {
            return null
        }

        val alarmPendingIntent = buildMainPendingIntent(batch)
        val showIntent = buildShowIntent()

        try {
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(batch.triggerMillis, showIntent),
                alarmPendingIntent
            )
        } catch (_: SecurityException) {
            return null
        }

        return batch
    }

    fun cancelScheduled() {
        val alarmPendingIntent = buildMainPendingIntent(batch = null)
        alarmManager.cancel(alarmPendingIntent)
        alarmPendingIntent.cancel()
    }

    fun scheduleUniversalSnooze(
        label: String,
        ringtoneUri: String?,
        vibrate: Boolean,
        snoozeMinutes: Int = DEFAULT_SNOOZE_MINUTES
    ): Long? {
        val normalizedLabel = label.trim().ifEmpty { "Alarm" }
        val snoozeTriggerMillis = System.currentTimeMillis() + snoozeMinutes * 60_000L
        val state = UniversalSnoozeState(
            triggerMillis = snoozeTriggerMillis,
            label = normalizedLabel,
            ringtoneUri = ringtoneUri?.takeIf { it.isNotBlank() },
            vibrate = vibrate
        )
        alarmPreferences.saveUniversalSnooze(state)
        return registerUniversalSnoozeSlot(state)
    }

    fun rescheduleUniversalSnoozeIfActive(): Long? {
        val saved = alarmPreferences.getUniversalSnooze() ?: return null
        if (saved.triggerMillis <= System.currentTimeMillis()) {
            cancelUniversalSnooze()
            return null
        }
        return registerUniversalSnoozeSlot(saved)
    }

    fun cancelUniversalSnooze() {
        alarmPreferences.clearUniversalSnooze()
        val snoozePendingIntent = buildSnoozePendingIntent(state = null)
        alarmManager.cancel(snoozePendingIntent)
        snoozePendingIntent.cancel()
    }

    private fun registerUniversalSnoozeSlot(state: UniversalSnoozeState): Long? {
        if (!canScheduleExactAlarms()) {
            return null
        }
        val snoozePendingIntent = buildSnoozePendingIntent(state)
        val showIntent = buildShowIntent()
        return try {
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(state.triggerMillis, showIntent),
                snoozePendingIntent
            )
            state.triggerMillis
        } catch (_: SecurityException) {
            null
        }
    }

    private fun canScheduleExactAlarms(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    private fun buildMainPendingIntent(batch: NextTriggerBatch?): PendingIntent {
        val triggerIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_ALARM_TRIGGER
            putExtra(AlarmReceiver.EXTRA_IS_SNOOZE, false)
            if (batch != null) {
                putExtra(AlarmReceiver.EXTRA_TRIGGER_MILLIS, batch.triggerMillis)
                putExtra(AlarmReceiver.EXTRA_ALARM_IDS, batch.alarmIds.toLongArray())
            }
        }
        return PendingIntent.getBroadcast(
            context,
            MAIN_REQUEST_CODE,
            triggerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildSnoozePendingIntent(state: UniversalSnoozeState?): PendingIntent {
        val triggerIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_ALARM_TRIGGER
            putExtra(AlarmReceiver.EXTRA_IS_SNOOZE, true)
            if (state != null) {
                putExtra(AlarmReceiver.EXTRA_TRIGGER_MILLIS, state.triggerMillis)
                putExtra(AlarmReceiver.EXTRA_LABEL, state.label)
                putExtra(AlarmReceiver.EXTRA_RINGTONE_URI, state.ringtoneUri)
                putExtra(AlarmReceiver.EXTRA_VIBRATE, state.vibrate)
            }
        }
        return PendingIntent.getBroadcast(
            context,
            SNOOZE_REQUEST_CODE,
            triggerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildShowIntent(): PendingIntent {
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            REQUEST_CODE_SHOW,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val MAIN_REQUEST_CODE = 1001
        const val SNOOZE_REQUEST_CODE = 1002
        const val DEFAULT_SNOOZE_MINUTES = 5
        private const val REQUEST_CODE_SHOW = 1003
    }
}
