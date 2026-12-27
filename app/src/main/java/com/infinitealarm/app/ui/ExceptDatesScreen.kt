package com.infinitealarm.app.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.infinitealarm.app.data.AlarmRepository
import com.infinitealarm.app.data.ExceptDateEntity
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val EXCEPT_DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.getDefault())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExceptDatesScreen(
    repository: AlarmRepository,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val allExceptDates by repository.observeAllExceptDates().collectAsState(initial = emptyList())
    val groups by repository.observeDistinctGroups().collectAsState(initial = emptyList())

    val todayEpochDay = remember { LocalDate.now().toEpochDay() }
    val pastDatesCount = remember(allExceptDates, todayEpochDay) {
        allExceptDates.count { it.dateEpochDay < todayEpochDay }
    }

    var selectedScopeFilter by remember { mutableStateOf<String?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showClearPastDialog by remember { mutableStateOf(false) }

    val filteredDates = remember(allExceptDates, selectedScopeFilter) {
        val filter = selectedScopeFilter
        if (filter == null) allExceptDates else allExceptDates.filter { it.scopeType == filter }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Except Dates",
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${allExceptDates.size} skip date${if (allExceptDates.size == 1) "" else "s"} configured",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (pastDatesCount > 0) {
                        TextButton(onClick = { showClearPastDialog = true }) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Clear Past ($pastDatesCount)")
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
                icon = {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null
                    )
                },
                text = { Text("Add Except Date") }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (allExceptDates.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(key = "ALL") {
                        FilterChip(
                            selected = selectedScopeFilter == null,
                            onClick = { selectedScopeFilter = null },
                            label = { Text("All (${allExceptDates.size})") }
                        )
                    }
                    item(key = ExceptDateEntity.SCOPE_GLOBAL) {
                        val globalCount = allExceptDates.count { it.scopeType == ExceptDateEntity.SCOPE_GLOBAL }
                        FilterChip(
                            selected = selectedScopeFilter == ExceptDateEntity.SCOPE_GLOBAL,
                            onClick = { selectedScopeFilter = ExceptDateEntity.SCOPE_GLOBAL },
                            label = { Text("Global ($globalCount)") }
                        )
                    }
                    item(key = ExceptDateEntity.SCOPE_GROUP) {
                        val groupCount = allExceptDates.count { it.scopeType == ExceptDateEntity.SCOPE_GROUP }
                        FilterChip(
                            selected = selectedScopeFilter == ExceptDateEntity.SCOPE_GROUP,
                            onClick = { selectedScopeFilter = ExceptDateEntity.SCOPE_GROUP },
                            label = { Text("Group ($groupCount)") }
                        )
                    }
                }
            }

            if (filteredDates.isEmpty()) {
                EmptyExceptDatesState(
                    isFiltered = selectedScopeFilter != null,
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
                        bottom = 96.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredDates, key = { it.id }) { item ->
                        ExceptDateCard(
                            exceptDate = item,
                            todayEpochDay = todayEpochDay,
                            onDelete = {
                                scope.launch {
                                    repository.deleteExceptDate(item.id)
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddExceptDateDialog(
            existingGroups = groups,
            onDismiss = { showAddDialog = false },
            onSave = { entity, keepAdding ->
                scope.launch {
                    repository.addExceptDate(entity)
                    val dateText = LocalDate.ofEpochDay(entity.dateEpochDay).format(EXCEPT_DATE_FORMATTER)
                    if (!keepAdding) {
                        showAddDialog = false
                    }
                    snackbarHostState.showSnackbar("Added skip date: $dateText")
                }
            }
        )
    }

    if (showClearPastDialog) {
        AlertDialog(
            onDismissRequest = { showClearPastDialog = false },
            title = { Text("Clear $pastDatesCount past date${if (pastDatesCount == 1) "" else "s"}?") },
            text = { Text("All except dates earlier than today will be permanently removed.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearPastDialog = false
                        scope.launch {
                            val removed = repository.clearPastExceptDates(LocalDate.now().toEpochDay())
                            snackbarHostState.showSnackbar(
                                "Cleared $removed past date${if (removed == 1) "" else "s"}"
                            )
                        }
                    }
                ) {
                    Text("Clear", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearPastDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ExceptDateCard(
    exceptDate: ExceptDateEntity,
    todayEpochDay: Long,
    onDelete: () -> Unit
) {
    val date = remember(exceptDate.dateEpochDay) { LocalDate.ofEpochDay(exceptDate.dateEpochDay) }
    val isPast = exceptDate.dateEpochDay < todayEpochDay
    val isToday = exceptDate.dateEpochDay == todayEpochDay
    val alpha = if (isPast) 0.55f else 1f

    val scopeLabel = when (exceptDate.scopeType) {
        ExceptDateEntity.SCOPE_GLOBAL -> "Global"
        ExceptDateEntity.SCOPE_GROUP -> "Group: ${exceptDate.scopeTarget.orEmpty()}"
        ExceptDateEntity.SCOPE_ALARM -> "Alarm #${exceptDate.scopeTarget.orEmpty()}"
        else -> exceptDate.scopeType
    }

    val badgeContainer = when (exceptDate.scopeType) {
        ExceptDateEntity.SCOPE_GLOBAL -> MaterialTheme.colorScheme.primaryContainer
        ExceptDateEntity.SCOPE_GROUP -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val badgeContent = when (exceptDate.scopeType) {
        ExceptDateEntity.SCOPE_GLOBAL -> MaterialTheme.colorScheme.onPrimaryContainer
        ExceptDateEntity.SCOPE_GROUP -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isPast) {
                MaterialTheme.colorScheme.surfaceContainerLowest
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = date.format(EXCEPT_DATE_FORMATTER),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)
                    )
                    if (isToday) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Text(
                                text = "Today",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    } else if (isPast) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "Past",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = badgeContainer.copy(alpha = alpha)
                    ) {
                        Text(
                            text = scopeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeContent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (exceptDate.reason.isNotBlank()) {
                        Text(
                            text = exceptDate.reason,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete except date",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddExceptDateDialog(
    existingGroups: List<String>,
    onDismiss: () -> Unit,
    onSave: (entity: ExceptDateEntity, keepAdding: Boolean) -> Unit
) {
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var reason by remember { mutableStateOf("") }
    var isGlobalScope by remember { mutableStateOf(true) }
    var selectedGroup by remember { mutableStateOf(existingGroups.firstOrNull() ?: "General") }
    var showDatePicker by remember { mutableStateOf(false) }
    var addedCount by remember { mutableStateOf(0) }

    val canSave = isGlobalScope || selectedGroup.isNotBlank()

    fun buildEntity(): ExceptDateEntity = ExceptDateEntity(
        dateEpochDay = selectedDate.toEpochDay(),
        reason = reason.trim(),
        scopeType = if (isGlobalScope) ExceptDateEntity.SCOPE_GLOBAL else ExceptDateEntity.SCOPE_GROUP,
        scopeTarget = if (isGlobalScope) null else selectedGroup.trim()
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Add Except Date")
                if (addedCount > 0) {
                    Text(
                        text = "$addedCount saved in this session",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CalendarMonth,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(selectedDate.format(EXCEPT_DATE_FORMATTER))
                }

                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason (optional)") },
                    placeholder = { Text("e.g. Christmas, Company Holiday") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Scope",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = isGlobalScope,
                        onClick = { isGlobalScope = true },
                        label = { Text("Global (All Alarms)") }
                    )
                    FilterChip(
                        selected = !isGlobalScope,
                        onClick = { isGlobalScope = false },
                        label = { Text("Group") }
                    )
                }

                if (!isGlobalScope) {
                    OutlinedTextField(
                        value = selectedGroup,
                        onValueChange = { selectedGroup = it },
                        label = { Text("Group Name") },
                        placeholder = { Text("e.g. Morning Office") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (existingGroups.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(existingGroups, key = { it }) { group ->
                                FilterChip(
                                    selected = selectedGroup == group,
                                    onClick = { selectedGroup = group },
                                    label = { Text(group) }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    enabled = canSave,
                    onClick = {
                        onSave(buildEntity(), true)
                        addedCount += 1
                        selectedDate = selectedDate.plusDays(1)
                        reason = ""
                        showDatePicker = true
                    }
                ) {
                    Text("Save & Add Another")
                }
                Button(
                    enabled = canSave,
                    onClick = { onSave(buildEntity(), false) }
                ) {
                    Text("Save")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (addedCount > 0) "Done" else "Cancel")
            }
        }
    )

    if (showDatePicker) {
        val initialMillis = remember(selectedDate) {
            selectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            selectedDate = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
private fun EmptyExceptDatesState(
    isFiltered: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.EventBusy,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = if (isFiltered) "No except dates in this scope" else "No except dates yet",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Add unlimited global holidays or group skip dates so alarms automatically skip them.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
        )
    }
}
