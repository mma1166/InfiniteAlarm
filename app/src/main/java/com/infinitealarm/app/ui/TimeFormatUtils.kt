package com.infinitealarm.app.ui

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun isSystem24Hour(context: Context): Boolean = DateFormat.is24HourFormat(context)

@Composable
fun rememberIs24HourFormat(): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var is24Hour by remember(context) { mutableStateOf(DateFormat.is24HourFormat(context)) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                is24Hour = DateFormat.is24HourFormat(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    return is24Hour
}

fun formatTime(hour: Int, minute: Int, is24Hour: Boolean): String =
    formatTime(LocalTime.of(hour, minute), is24Hour)

fun formatTime(time: LocalTime, is24Hour: Boolean): String {
    val pattern = if (is24Hour) "HH:mm" else "h:mm a"
    return time.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
}

fun formatTime(context: Context, hour: Int, minute: Int): String =
    formatTime(hour, minute, isSystem24Hour(context))

fun formatTime(context: Context, time: LocalTime): String =
    formatTime(time, isSystem24Hour(context))

fun formatTime(context: Context, triggerMillis: Long): String =
    formatTriggerTimeOnly(triggerMillis, isSystem24Hour(context))

fun formatTriggerDateTime(triggerMillis: Long, is24Hour: Boolean): String {
    val zdt = Instant.ofEpochMilli(triggerMillis).atZone(ZoneId.systemDefault())
    val timePattern = if (is24Hour) "HH:mm" else "h:mm a"
    return zdt.format(DateTimeFormatter.ofPattern("EEE, MMM d • $timePattern", Locale.getDefault()))
}

fun formatTriggerTimeOnly(triggerMillis: Long, is24Hour: Boolean): String {
    val zdt = Instant.ofEpochMilli(triggerMillis).atZone(ZoneId.systemDefault())
    return formatTime(zdt.toLocalTime(), is24Hour)
}
