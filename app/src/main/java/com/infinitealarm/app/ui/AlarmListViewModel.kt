package com.infinitealarm.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.infinitealarm.app.data.AlarmEntity
import com.infinitealarm.app.data.AlarmPreferences
import com.infinitealarm.app.data.AlarmRepository
import com.infinitealarm.app.engine.NextTriggerCalculator
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

data class AlarmListUiState(
    val alarms: List<AlarmEntity> = emptyList(),
    val totalAlarmCount: Int = 0,
    val enabledAlarmCount: Int = 0,
    val groups: List<String> = emptyList(),
    val selectedGroup: String? = null,
    val isSelectionMode: Boolean = false,
    val selectedIds: Set<Long> = emptySet(),
    val nextTriggerMillis: Long? = null,
    val nextTriggerLabels: List<String> = emptyList(),
    val isNextTriggerSnooze: Boolean = false,
    val nowMillis: Long = System.currentTimeMillis()
)

class AlarmListViewModel(
    private val repository: AlarmRepository,
    private val alarmPreferences: AlarmPreferences
) : ViewModel() {

    private val selectedGroupFlow = MutableStateFlow<String?>(null)
    private val selectionModeFlow = MutableStateFlow(false)
    private val selectedIdsFlow = MutableStateFlow<Set<Long>>(emptySet())
    private val refreshTriggerFlow = MutableStateFlow(0L)
    private val allAlarmsCache = MutableStateFlow<List<AlarmEntity>>(emptyList())

    private val tickerFlow: Flow<Unit> = flow {
        while (true) {
            emit(Unit)
            delay(15_000L)
        }
    }

    private data class FilterSelectionState(
        val selectedGroup: String?,
        val isSelectionMode: Boolean,
        val selectedIds: Set<Long>,
        val refreshCount: Long,
        val tick: Unit
    )

    private val filterSelectionFlow = combine(
        selectedGroupFlow,
        selectionModeFlow,
        selectedIdsFlow,
        refreshTriggerFlow,
        tickerFlow
    ) { group, selectionMode, selectedIds, refreshCount, tick ->
        FilterSelectionState(
            selectedGroup = group,
            isSelectionMode = selectionMode,
            selectedIds = selectedIds,
            refreshCount = refreshCount,
            tick = tick
        )
    }

    val uiState: StateFlow<AlarmListUiState> = combine(
        repository.observeAllAlarms(),
        repository.observeDistinctGroups(),
        repository.observeAllExceptDates(),
        alarmPreferences.observeUniversalSnooze(),
        filterSelectionFlow
    ) { allAlarms, groups, allExceptDates, _, state ->
        allAlarmsCache.value = allAlarms

        val activeGroup = state.selectedGroup?.takeIf { it in groups }
        val filteredAlarms = if (activeGroup == null) {
            allAlarms
        } else {
            allAlarms.filter { it.groupName == activeGroup }
        }

        val validAlarmIds = allAlarms.mapTo(HashSet()) { it.id }
        val validSelectedIds = state.selectedIds.intersect(validAlarmIds)

        val now = ZonedDateTime.now()
        val nowMillis = now.toInstant().toEpochMilli()
        val nextBatch = NextTriggerCalculator.findEarliestNextTrigger(
            alarms = allAlarms,
            allExceptDates = allExceptDates,
            now = now
        )?.takeIf { it.triggerMillis > nowMillis }
        val regularTriggerMillis = nextBatch?.triggerMillis
        val regularLabels = if (nextBatch != null) {
            val alarmMap = allAlarms.associateBy { it.id }
            nextBatch.alarmIds.mapNotNull { id ->
                val alarm = alarmMap[id] ?: return@mapNotNull null
                alarm.label.ifBlank { alarm.groupName }
            }.distinct()
        } else {
            emptyList()
        }

        val activeSnooze = alarmPreferences.getUniversalSnooze()
            ?.takeIf { it.triggerMillis > nowMillis }
        val isSnoozeNext = activeSnooze != null &&
            (regularTriggerMillis == null || activeSnooze.triggerMillis <= regularTriggerMillis)

        val effectiveNextMillis = if (isSnoozeNext) activeSnooze!!.triggerMillis else regularTriggerMillis
        val effectiveNextLabels = if (isSnoozeNext) listOf(activeSnooze!!.label) else regularLabels

        AlarmListUiState(
            alarms = filteredAlarms,
            totalAlarmCount = allAlarms.size,
            enabledAlarmCount = allAlarms.count { it.isEnabled },
            groups = groups,
            selectedGroup = activeGroup,
            isSelectionMode = state.isSelectionMode,
            selectedIds = validSelectedIds,
            nextTriggerMillis = effectiveNextMillis,
            nextTriggerLabels = effectiveNextLabels,
            isNextTriggerSnooze = isSnoozeNext,
            nowMillis = nowMillis
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AlarmListUiState()
    )

    fun refreshNow() {
        refreshTriggerFlow.update { it + 1L }
    }

    fun selectGroupFilter(group: String?) {
        selectedGroupFlow.value = group
    }

    fun toggleAlarmEnabled(alarm: AlarmEntity, enabled: Boolean) {
        viewModelScope.launch {
            repository.setAlarmsEnabled(listOf(alarm.id), enabled)
        }
    }

    fun enterSelectionMode(initialAlarmId: Long? = null) {
        selectionModeFlow.value = true
        if (initialAlarmId != null) {
            selectedIdsFlow.update { it + initialAlarmId }
        }
    }

    fun toggleAlarmSelection(alarmId: Long) {
        selectedIdsFlow.update { current ->
            if (alarmId in current) current - alarmId else current + alarmId
        }
    }

    fun selectAllVisible() {
        val visibleIds = uiState.value.alarms.mapTo(HashSet()) { it.id }
        if (visibleIds.isEmpty()) return
        selectedIdsFlow.update { current ->
            if (visibleIds.all { it in current }) {
                current - visibleIds
            } else {
                current + visibleIds
            }
        }
    }

    fun selectGroupAlarms(groupName: String) {
        val groupIds = allAlarmsCache.value
            .filter { it.groupName == groupName }
            .mapTo(HashSet()) { it.id }
        if (groupIds.isEmpty()) return
        selectionModeFlow.value = true
        selectedIdsFlow.update { it + groupIds }
    }

    fun exitSelectionMode() {
        selectionModeFlow.value = false
        selectedIdsFlow.value = emptySet()
    }

    fun enableSelected() {
        val ids = uiState.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            repository.setAlarmsEnabled(ids, true)
            exitSelectionMode()
        }
    }

    fun disableSelected() {
        val ids = uiState.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            repository.setAlarmsEnabled(ids, false)
            exitSelectionMode()
        }
    }

    fun deleteSelected() {
        val ids = uiState.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            repository.deleteAlarms(ids)
            exitSelectionMode()
        }
    }

    companion object {
        fun provideFactory(
            repository: AlarmRepository,
            alarmPreferences: AlarmPreferences
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(AlarmListViewModel::class.java)) {
                        return AlarmListViewModel(repository, alarmPreferences) as T
                    }
                    throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
    }
}
