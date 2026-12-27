package com.infinitealarm.app.data

import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UniversalSnoozeState(
    val triggerMillis: Long,
    val label: String,
    val ringtoneUri: String?,
    val vibrate: Boolean
)

class AlarmPreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val universalSnoozeFlow = MutableStateFlow(readUniversalSnoozeFromPrefs())

    var defaultRingtoneUri: String?
        get() = prefs.getString(KEY_DEFAULT_RINGTONE_URI, null)?.takeIf { it.isNotBlank() }
        set(value) {
            val normalized = value?.takeIf { it.isNotBlank() }
            prefs.edit().apply {
                if (normalized == null) {
                    remove(KEY_DEFAULT_RINGTONE_URI)
                } else {
                    putString(KEY_DEFAULT_RINGTONE_URI, normalized)
                }
            }.apply()
        }

    fun observeUniversalSnooze(): StateFlow<UniversalSnoozeState?> = universalSnoozeFlow.asStateFlow()

    fun getUniversalSnooze(): UniversalSnoozeState? {
        val current = readUniversalSnoozeFromPrefs()
        universalSnoozeFlow.value = current
        return current
    }

    fun saveUniversalSnooze(state: UniversalSnoozeState) {
        prefs.edit()
            .putLong(KEY_SNOOZE_TRIGGER_MILLIS, state.triggerMillis)
            .putString(KEY_SNOOZE_LABEL, state.label)
            .putString(KEY_SNOOZE_RINGTONE_URI, state.ringtoneUri)
            .putBoolean(KEY_SNOOZE_VIBRATE, state.vibrate)
            .apply()
        universalSnoozeFlow.value = state
    }

    fun clearUniversalSnooze() {
        prefs.edit()
            .remove(KEY_SNOOZE_TRIGGER_MILLIS)
            .remove(KEY_SNOOZE_LABEL)
            .remove(KEY_SNOOZE_RINGTONE_URI)
            .remove(KEY_SNOOZE_VIBRATE)
            .apply()
        universalSnoozeFlow.value = null
    }

    private fun readUniversalSnoozeFromPrefs(): UniversalSnoozeState? {
        val triggerMillis = prefs.getLong(KEY_SNOOZE_TRIGGER_MILLIS, -1L)
        if (triggerMillis <= 0L) return null
        return UniversalSnoozeState(
            triggerMillis = triggerMillis,
            label = prefs.getString(KEY_SNOOZE_LABEL, null)?.ifBlank { "Alarm" } ?: "Alarm",
            ringtoneUri = prefs.getString(KEY_SNOOZE_RINGTONE_URI, null)?.takeIf { it.isNotBlank() },
            vibrate = prefs.getBoolean(KEY_SNOOZE_VIBRATE, true)
        )
    }

    companion object {
        private const val PREFS_NAME = "infinite_alarm_prefs"
        private const val KEY_DEFAULT_RINGTONE_URI = "default_ringtone_uri"
        private const val KEY_SNOOZE_TRIGGER_MILLIS = "universal_snooze_trigger_millis"
        private const val KEY_SNOOZE_LABEL = "universal_snooze_label"
        private const val KEY_SNOOZE_RINGTONE_URI = "universal_snooze_ringtone_uri"
        private const val KEY_SNOOZE_VIBRATE = "universal_snooze_vibrate"

        fun resolveRingtoneTitle(context: Context, uriString: String?): String {
            if (uriString.isNullOrBlank()) {
                return "System default alarm sound"
            }
            return runCatching {
                RingtoneManager.getRingtone(context, Uri.parse(uriString))?.getTitle(context)
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Custom alarm sound"
        }

        fun createAlarmRingtonePickerIntent(currentUri: String?): Intent {
            val existingUri = currentUri?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            return Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existingUri)
            }
        }

        fun extractPickedRingtoneUri(data: Intent?): Uri? {
            if (data == null) return null
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
        }
    }
}
