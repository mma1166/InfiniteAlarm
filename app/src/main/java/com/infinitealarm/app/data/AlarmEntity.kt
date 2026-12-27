package com.infinitealarm.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "alarms")
data class AlarmEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val hour: Int,
    val minute: Int,
    val label: String = "",
    val groupName: String = "General",
    val isEnabled: Boolean = true,
    val repeatDaysMask: Int = 0,
    val snoozeUntilMillis: Long? = null,
    val vibrate: Boolean = true,
    val ringtoneUri: String? = null,
    val autoDeleteAfterRing: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val oneTimeTriggerMillis: Long? = null
)
