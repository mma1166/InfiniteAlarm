package com.infinitealarm.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "except_dates",
    indices = [
        Index(
            value = ["dateEpochDay", "scopeType", "scopeTarget"],
            unique = true
        )
    ]
)
data class ExceptDateEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val dateEpochDay: Long,
    val reason: String = "",
    val scopeType: String,
    val scopeTarget: String? = null
) {
    companion object {
        const val SCOPE_GLOBAL = "GLOBAL"
        const val SCOPE_GROUP = "GROUP"
        const val SCOPE_ALARM = "ALARM"
    }
}
