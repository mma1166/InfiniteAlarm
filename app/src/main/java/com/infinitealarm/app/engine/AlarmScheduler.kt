package com.infinitealarm.app.engine

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.infinitealarm.app.MainActivity
import com.infinitealarm.app.R
import com.infinitealarm.app.data.AlarmDao
import com.infinitealarm.app.data.AlarmEntity
import com.infinitealarm.app.data.AlarmPreferences
import com.infinitealarm.app.data.ExceptDateDao
import com.infinitealarm.app.data.UniversalSnoozeState
import com.infinitealarm.app.ui.formatTime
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

        val nowMillis = now.toInstant().toEpochMilli()
        val rawEnabledAlarms = alarmDao.getEnabledAlarms()
        val allExceptDates = exceptDateDao.getAll()

        val activeEnabledAlarms = mutableListOf<AlarmEntity>()
        for (alarm in rawEnabledAlarms) {
            if (NextTriggerCalculator.isExpiredOneTimeAlarm(alarm, nowMillis)) {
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
            } else if (alarm.repeatDaysMask == DayOfWeekMask.NONE && alarm.oneTimeTriggerMillis == null) {
                val exceptDates = NextTriggerCalculator.resolveExceptDatesForAlarm(alarm, allExceptDates)
                val computedTrigger = NextTriggerCalculator.calculateNextTriggerMillis(alarm, exceptDates, now)
                if (computedTrigger != null) {
                    val backfilled = alarm.copy(oneTimeTriggerMillis = computedTrigger)
                    alarmDao.update(backfilled)
                    activeEnabledAlarms.add(backfilled)
                } else {
                    activeEnabledAlarms.add(alarm)
                }
            } else {
                activeEnabledAlarms.add(alarm)
            }
        }

        val batch = NextTriggerCalculator.findEarliestNextTrigger(
            alarms = activeEnabledAlarms,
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

        val upcomingTriggerMillis = batch.triggerMillis - UPCOMING_LEAD_TIME_MS
        val batchAlarms = activeEnabledAlarms.filter { it.id in batch.alarmIds }
        if (upcomingTriggerMillis <= nowMillis) {
            cancelUpcomingSlot()
            showUpcomingAlarmNotification(batchAlarms, batch.triggerMillis)
        } else {
            cancelUpcomingNotification()
            scheduleUpcomingSlot(batch, upcomingTriggerMillis)
        }

        return batch
    }

    fun cancelScheduled() {
        val alarmPendingIntent = buildMainPendingIntent(batch = null)
        alarmManager.cancel(alarmPendingIntent)
        alarmPendingIntent.cancel()
        cancelUpcomingSlot()
        cancelUpcomingNotification()
    }

    private fun scheduleUpcomingSlot(batch: NextTriggerBatch, upcomingTriggerMillis: Long) {
        if (!canScheduleExactAlarms()) return
        val upcomingPendingIntent = buildUpcomingPendingIntent(batch)
        try {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                upcomingTriggerMillis,
                upcomingPendingIntent
            )
        } catch (_: SecurityException) {
            return
        }
    }

    fun cancelUpcomingSlot() {
        val upcomingPendingIntent = buildUpcomingPendingIntent(batch = null)
        alarmManager.cancel(upcomingPendingIntent)
        upcomingPendingIntent.cancel()
    }

    fun cancelUpcomingNotification() {
        NotificationManagerCompat.from(context).cancel(UPCOMING_NOTIFICATION_ID)
    }

    @SuppressLint("MissingPermission")
    fun showUpcomingAlarmNotification(alarms: List<AlarmEntity>, triggerMillis: Long) {
        if (alarms.isEmpty()) {
            cancelUpcomingNotification()
            return
        }
        if (!hasPostNotificationsPermission()) return

        ensureUpcomingNotificationChannel()

        val combinedLabel = alarms
            .map { it.label.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" • ")
        val title = if (combinedLabel.isNotEmpty()) "Upcoming: $combinedLabel" else "Upcoming alarm"

        val formattedTime = formatTime(context, triggerMillis)
        val groupName = alarms
            .firstOrNull { it.groupName.isNotBlank() }
            ?.groupName
            ?.trim()
        val contentText = if (!groupName.isNullOrEmpty()) {
            "$formattedTime • $groupName"
        } else {
            formattedTime
        }

        val builder = NotificationCompat.Builder(context, UPCOMING_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(buildShowIntent())
            .addAction(
                0,
                "Skip",
                buildSkipUpcomingPendingIntent(
                    alarmIds = alarms.map { it.id }.toLongArray(),
                    triggerMillis = triggerMillis
                )
            )

        if (!groupName.isNullOrEmpty()) {
            builder.addAction(
                0,
                "Skip Group Today",
                buildSkipUpcomingGroupPendingIntent(
                    groupName = groupName,
                    triggerMillis = triggerMillis
                )
            )
        }

        runCatching {
            NotificationManagerCompat.from(context).notify(UPCOMING_NOTIFICATION_ID, builder.build())
        }
    }

    private fun ensureUpcomingNotificationChannel() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(UPCOMING_CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            UPCOMING_CHANNEL_ID,
            "Upcoming Alarm",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Silent notice 30 minutes before an upcoming alarm"
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    fun scheduleUniversalSnooze(
        label: String,
        ringtoneUri: String?,
        vibrate: Boolean,
        snoozeMinutes: Int = DEFAULT_SNOOZE_MINUTES
    ): Long? {
        val normalizedLabel = label.trim()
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
        cancelSnoozeNotification()
    }

    fun cancelSnoozeNotification() {
        NotificationManagerCompat.from(context).cancel(SNOOZE_NOTIFICATION_ID)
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
            postSnoozeCountdownNotification(state)
            state.triggerMillis
        } catch (_: SecurityException) {
            null
        }
    }

    private fun ensureSnoozeNotificationChannel() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(SNOOZE_CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            SNOOZE_CHANNEL_ID,
            "Snoozed Alarm",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Live countdown while an alarm is snoozed"
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    @SuppressLint("MissingPermission")
    private fun postSnoozeCountdownNotification(state: UniversalSnoozeState) {
        if (!hasPostNotificationsPermission()) return

        ensureSnoozeNotificationChannel()

        val title = if (state.label.isNotBlank()) "Snoozed: ${state.label}" else "Alarm snoozed"
        val notification = NotificationCompat.Builder(context, SNOOZE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText("Rings at ${formatTime(context, state.triggerMillis)}")
            .setWhen(state.triggerMillis)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(buildShowIntent())
            .addAction(0, "Dismiss", buildCancelSnoozePendingIntent())
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(SNOOZE_NOTIFICATION_ID, notification)
        }
    }

    private fun hasPostNotificationsPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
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

    private fun buildUpcomingPendingIntent(batch: NextTriggerBatch?): PendingIntent {
        val upcomingIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_SHOW_UPCOMING
            if (batch != null) {
                putExtra(AlarmReceiver.EXTRA_TRIGGER_MILLIS, batch.triggerMillis)
                putExtra(AlarmReceiver.EXTRA_ALARM_IDS, batch.alarmIds.toLongArray())
            }
        }
        return PendingIntent.getBroadcast(
            context,
            UPCOMING_REQUEST_CODE,
            upcomingIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildSkipUpcomingPendingIntent(
        alarmIds: LongArray,
        triggerMillis: Long
    ): PendingIntent {
        val skipIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_SKIP_UPCOMING
            putExtra(AlarmReceiver.EXTRA_ALARM_IDS, alarmIds)
            putExtra(AlarmReceiver.EXTRA_TRIGGER_MILLIS, triggerMillis)
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_SKIP_UPCOMING,
            skipIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildSkipUpcomingGroupPendingIntent(
        groupName: String,
        triggerMillis: Long
    ): PendingIntent {
        val skipGroupIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_SKIP_UPCOMING_GROUP
            putExtra(AlarmReceiver.EXTRA_GROUP_NAME, groupName)
            putExtra(AlarmReceiver.EXTRA_TRIGGER_MILLIS, triggerMillis)
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_SKIP_UPCOMING_GROUP,
            skipGroupIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildCancelSnoozePendingIntent(): PendingIntent {
        val cancelIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_CANCEL_SNOOZE
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_CANCEL_SNOOZE,
            cancelIntent,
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
        const val UPCOMING_REQUEST_CODE = 1003
        const val DEFAULT_SNOOZE_MINUTES = 5
        const val UPCOMING_LEAD_TIME_MS = 30 * 60_000L
        const val SNOOZE_CHANNEL_ID = "infinite_alarm_snooze_v1"
        const val SNOOZE_NOTIFICATION_ID = 2002
        const val UPCOMING_CHANNEL_ID = "infinite_alarm_upcoming_v1"
        const val UPCOMING_NOTIFICATION_ID = 2003

        private const val REQUEST_CODE_CANCEL_SNOOZE = 1004
        private const val REQUEST_CODE_SKIP_UPCOMING = 1005
        private const val REQUEST_CODE_SKIP_UPCOMING_GROUP = 1006
        private const val REQUEST_CODE_SHOW = 1010
    }
}
