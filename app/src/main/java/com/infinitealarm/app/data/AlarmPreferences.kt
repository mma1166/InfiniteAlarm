package com.infinitealarm.app.data

import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build

class AlarmPreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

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

    companion object {
        private const val PREFS_NAME = "infinite_alarm_prefs"
        private const val KEY_DEFAULT_RINGTONE_URI = "default_ringtone_uri"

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
