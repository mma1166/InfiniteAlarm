package com.infinitealarm.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AlarmOff
import androidx.compose.material.icons.filled.AlarmOn
import androidx.compose.material.icons.filled.AutoAwesomeMotion
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.infinitealarm.app.data.AlarmEntity
import com.infinitealarm.app.engine.NextTriggerCalculator
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmListScreen(
    viewModel: AlarmListViewModel,
    onNavigateToBulkGenerator: () -> Unit,
    onNavigateToSingleEditor: (Long) -> Unit,
    onNavigateToSetup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val permissionStatus = rememberPermissionStatus()
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var showGroupSelectMenu by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            if (uiState.isSelectionMode) {
                TopAppBar(
                    title = {
                        Text(
                            text = "${uiState.selectedIds.size} selected",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { viewModel.exitSelectionMode() }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Exit selection mode"
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { viewModel.selectAllVisible() }) {
                            Icon(
                                imageVector = Icons.Default.SelectAll,
                                contentDescription = "Select all"
                            )
                        }
                        if (uiState.groups.isNotEmpty()) {
                            Box {
                                IconButton(
                                    onClick = {
                                        val activeGroup = uiState.selectedGroup
                                        if (activeGroup != null) {
                                            viewModel.selectGroupAlarms(activeGroup)
                                        } else if (uiState.groups.size == 1) {
                                            viewModel.selectGroupAlarms(uiState.groups.first())
                                        } else {
                                            showGroupSelectMenu = true
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.FolderOpen,
                                        contentDescription = "Select group"
                                    )
                                }
                                DropdownMenu(
                                    expanded = showGroupSelectMenu,
                                    onDismissRequest = { showGroupSelectMenu = false }
                                ) {
                                    uiState.groups.forEach { groupName ->
                                        DropdownMenuItem(
                                            text = { Text("Select \"$groupName\"") },
                                            onClick = {
                                                showGroupSelectMenu = false
                                                viewModel.selectGroupAlarms(groupName)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        titleContentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "InfiniteAlarm",
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${uiState.enabledAlarmCount} active of ${uiState.totalAlarmCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        if (uiState.totalAlarmCount > 0) {
                            IconButton(onClick = { viewModel.enterSelectionMode() }) {
                                Icon(
                                    imageVector = Icons.Default.Checklist,
                                    contentDescription = "Select multiple alarms"
                                )
                            }
                        }
                    }
                )
            }
        },
        bottomBar = {
            if (uiState.isSelectionMode) {
                BulkSelectionActionBar(
                    hasSelection = uiState.selectedIds.isNotEmpty(),
                    onEnableSelected = { viewModel.enableSelected() },
                    onDisableSelected = { viewModel.disableSelected() },
                    onDeleteSelected = { showDeleteConfirmDialog = true }
                )
            }
        },
        floatingActionButton = {
            if (!uiState.isSelectionMode) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SmallFloatingActionButton(
                        onClick = { onNavigateToSingleEditor(-1L) },
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Add single alarm"
                        )
                    }
                    ExtendedFloatingActionButton(
                        onClick = onNavigateToBulkGenerator,
                        icon = {
                            Icon(
                                imageVector = Icons.Default.AutoAwesomeMotion,
                                contentDescription = null
                            )
                        },
                        text = { Text("Bulk Generate") }
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (permissionStatus.hasMissingCriticalPermissions) {
                MissingPermissionsWarningBanner(
                    missingCount = permissionStatus.missingCount,
                    onClick = onNavigateToSetup,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp)
                )
            }

            NextAlarmCountdownBanner(
                nextTriggerMillis = uiState.nextTriggerMillis,
                nextTriggerLabels = uiState.nextTriggerLabels,
                nowMillis = uiState.nowMillis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )

            if (uiState.groups.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(key = "__ALL__") {
                        FilterChip(
                            selected = uiState.selectedGroup == null,
                            onClick = { viewModel.selectGroupFilter(null) },
                            label = { Text("All (${uiState.totalAlarmCount})") }
                        )
                    }
                    items(uiState.groups, key = { it }) { group ->
                        FilterChip(
                            selected = uiState.selectedGroup == group,
                            onClick = { viewModel.selectGroupFilter(group) },
                            label = { Text(group) }
                        )
                    }
                }
            }

            if (uiState.alarms.isEmpty()) {
                EmptyAlarmsState(
                    isFiltered = uiState.selectedGroup != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 120.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(uiState.alarms, key = { it.id }) { alarm ->
                        val isSelected = alarm.id in uiState.selectedIds
                        AlarmItemCard(
                            alarm = alarm,
                            isSelectionMode = uiState.isSelectionMode,
                            isSelected = isSelected,
                            nowMillis = uiState.nowMillis,
                            onClick = {
                                if (uiState.isSelectionMode) {
                                    viewModel.toggleAlarmSelection(alarm.id)
                                } else {
                                    onNavigateToSingleEditor(alarm.id)
                                }
                            },
                            onLongClick = {
                                if (!uiState.isSelectionMode) {
                                    viewModel.enterSelectionMode(alarm.id)
                                } else {
                                    viewModel.toggleAlarmSelection(alarm.id)
                                }
                            },
                            onToggleEnabled = { enabled ->
                                viewModel.toggleAlarmEnabled(alarm, enabled)
                            }
                        )
                    }
                }
            }
        }
    }

    if (showDeleteConfirmDialog) {
        val count = uiState.selectedIds.size
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = { Text("Delete $count alarm${if (count == 1) "" else "s"}?") },
            text = { Text("This action cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirmDialog = false
                        viewModel.deleteSelected()
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun MissingPermissionsWarningBanner(
    missingCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Alarms may not ring reliably",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = "$missingCount permission${if (missingCount == 1) "" else "s"} missing • Tap to open Setup",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = "Go to Setup",
                tint = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}

@Composable
private fun NextAlarmCountdownBanner(
    nextTriggerMillis: Long?,
    nextTriggerLabels: List<String>,
    nowMillis: Long,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (nextTriggerMillis != null) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (nextTriggerMillis != null) Icons.Default.Alarm else Icons.Default.AlarmOff,
                contentDescription = null,
                tint = if (nextTriggerMillis != null) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                if (nextTriggerMillis != null) {
                    val countdown = formatCountdown(nextTriggerMillis - nowMillis)
                    val formattedTarget = formatTriggerDateTime(nextTriggerMillis)
                    Text(
                        text = "Next alarm in $countdown",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    val labelSuffix = if (nextTriggerLabels.isNotEmpty()) {
                        " • " + nextTriggerLabels.joinToString(", ")
                    } else {
                        ""
                    }
                    Text(
                        text = "$formattedTarget$labelSuffix",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Text(
                        text = "No upcoming alarms",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Enable an alarm or generate a schedule below",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlarmItemCard(
    alarm: AlarmEntity,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    nowMillis: Long,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit
) {
    val containerColor = when {
        isSelected -> MaterialTheme.colorScheme.secondaryContainer
        alarm.isEnabled -> MaterialTheme.colorScheme.surfaceContainerLow
        else -> MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val textAlpha = if (alarm.isEnabled || isSelected) 1f else 0.55f

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = formatAlarmTime(alarm.hour, alarm.minute),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = textAlpha)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = textAlpha)
                    ) {
                        Text(
                            text = alarm.groupName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (alarm.label.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = alarm.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = textAlpha),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
                val metaParts = buildList {
                    add(formatRepeatDays(alarm.repeatDaysMask))
                    if (alarm.autoDeleteAfterRing) add("Auto-delete")
                    val snoozeUntil = alarm.snoozeUntilMillis
                    if (snoozeUntil != null && snoozeUntil > nowMillis) {
                        add("Snoozed until ${formatTriggerTimeOnly(snoozeUntil)}")
                    }
                }
                Text(
                    text = metaParts.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = textAlpha),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            if (isSelectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onClick() }
                )
            } else {
                Switch(
                    checked = alarm.isEnabled,
                    onCheckedChange = onToggleEnabled
                )
            }
        }
    }
}

@Composable
private fun BulkSelectionActionBar(
    hasSelection: Boolean,
    onEnableSelected: () -> Unit,
    onDisableSelected: () -> Unit,
    onDeleteSelected: () -> Unit
) {
    Surface(
        tonalElevation = 6.dp,
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = onEnableSelected,
                enabled = hasSelection
            ) {
                Icon(
                    imageVector = Icons.Default.AlarmOn,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Enable")
            }
            TextButton(
                onClick = onDisableSelected,
                enabled = hasSelection
            ) {
                Icon(
                    imageVector = Icons.Default.AlarmOff,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Disable")
            }
            TextButton(
                onClick = onDeleteSelected,
                enabled = hasSelection
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = null,
                    tint = if (hasSelection) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Delete",
                    color = if (hasSelection) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                )
            }
        }
    }
}

@Composable
private fun EmptyAlarmsState(
    isFiltered: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.Alarm,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = if (isFiltered) "No alarms in this group" else "No alarms yet",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (isFiltered) {
                "Select another group or tap Bulk Generate to add alarms."
            } else {
                "Tap + for a single alarm or Bulk Generate to create an interval schedule."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
        )
    }
}

internal fun formatAlarmTime(hour: Int, minute: Int): String =
    LocalTime.of(hour, minute).format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()))

internal fun formatRepeatDays(mask: Int): String = when (mask) {
    0 -> "One-time"
    NextTriggerCalculator.EVERY_DAY_MASK -> "Every day"
    NextTriggerCalculator.WEEKDAYS_MASK -> "Weekdays"
    NextTriggerCalculator.WEEKENDS_MASK -> "Weekends"
    else -> buildList {
        if ((mask and NextTriggerCalculator.MONDAY) != 0) add("Mon")
        if ((mask and NextTriggerCalculator.TUESDAY) != 0) add("Tue")
        if ((mask and NextTriggerCalculator.WEDNESDAY) != 0) add("Wed")
        if ((mask and NextTriggerCalculator.THURSDAY) != 0) add("Thu")
        if ((mask and NextTriggerCalculator.FRIDAY) != 0) add("Fri")
        if ((mask and NextTriggerCalculator.SATURDAY) != 0) add("Sat")
        if ((mask and NextTriggerCalculator.SUNDAY) != 0) add("Sun")
    }.joinToString(", ")
}

private fun formatCountdown(deltaMillis: Long): String {
    if (deltaMillis <= 60_000L) return "less than 1 min"
    val totalMinutes = (deltaMillis + 59_999L) / 60_000L
    val days = totalMinutes / (24 * 60)
    val hours = (totalMinutes % (24 * 60)) / 60
    val minutes = totalMinutes % 60
    return buildString {
        if (days > 0) append("${days}d ")
        if (hours > 0 || days > 0) append("${hours}h ")
        append("${minutes}m")
    }.trim()
}

private fun formatTriggerDateTime(triggerMillis: Long): String {
    val zdt = Instant.ofEpochMilli(triggerMillis).atZone(ZoneId.systemDefault())
    val formatter = DateTimeFormatter.ofPattern("EEE, MMM d • HH:mm", Locale.getDefault())
    return zdt.format(formatter)
}

private fun formatTriggerTimeOnly(triggerMillis: Long): String {
    val zdt = Instant.ofEpochMilli(triggerMillis).atZone(ZoneId.systemDefault())
    return zdt.format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()))
}
