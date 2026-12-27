package com.infinitealarm.app.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.infinitealarm.app.data.AlarmEntity
import com.infinitealarm.app.data.AlarmPreferences
import com.infinitealarm.app.data.AlarmRepository
import com.infinitealarm.app.engine.DayOfWeekMask
import kotlinx.coroutines.launch
import java.time.LocalTime

private val PRESET_INTERVALS = listOf(5, 10, 15, 30)

internal fun generateBulkAlarmTimes(
    from: LocalTime,
    to: LocalTime,
    intervalMinutes: Int
): List<LocalTime> {
    if (intervalMinutes < 1) return emptyList()
    val startMin = from.hour * 60 + from.minute
    val endMin = to.hour * 60 + to.minute
    val spanMin = if (endMin >= startMin) {
        endMin - startMin
    } else {
        (1440 - startMin) + endMin
    }
    val result = mutableListOf<LocalTime>()
    var offset = 0
    while (offset <= spanMin) {
        val total = (startMin + offset) % 1440
        result.add(LocalTime.of(total / 60, total % 60))
        offset += intervalMinutes
    }
    return result
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BulkGeneratorSheet(
    repository: AlarmRepository,
    alarmPreferences: AlarmPreferences,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val is24Hour = rememberIs24HourFormat()
    val existingGroups by repository.observeDistinctGroups().collectAsState(initial = emptyList())

    var fromTime by remember { mutableStateOf(LocalTime.of(7, 0)) }
    var toTime by remember { mutableStateOf(LocalTime.of(8, 0)) }
    var intervalMinutes by remember { mutableIntStateOf(10) }
    var customIntervalText by remember { mutableStateOf("") }
    var groupName by remember { mutableStateOf("General") }
    var label by remember { mutableStateOf("") }
    var repeatDaysMask by remember { mutableIntStateOf(DayOfWeekMask.NONE) }
    var ringtoneUri by remember(alarmPreferences) { mutableStateOf(alarmPreferences.defaultRingtoneUri) }
    var vibrate by remember { mutableStateOf(true) }
    var autoDeleteAfterRing by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            ringtoneUri = AlarmPreferences.extractPickedRingtoneUri(result.data)?.toString()
        }
    }

    val ringtoneTitle = remember(ringtoneUri) {
        AlarmPreferences.resolveRingtoneTitle(context, ringtoneUri)
    }

    var showFromPicker by remember { mutableStateOf(false) }
    var showToPicker by remember { mutableStateOf(false) }

    val effectiveInterval = customIntervalText.toIntOrNull()?.takeIf { it in 1..720 } ?: intervalMinutes
    val previewTimes = remember(fromTime, toTime, effectiveInterval) {
        generateBulkAlarmTimes(fromTime, toTime, effectiveInterval)
    }
    val isOvernight = toTime.isBefore(fromTime)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Bulk Alarm Generator") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TimeSelectorCard(
                    title = "From",
                    time = fromTime,
                    is24Hour = is24Hour,
                    onClick = { showFromPicker = true },
                    modifier = Modifier.weight(1f)
                )
                TimeSelectorCard(
                    title = "To",
                    time = toTime,
                    is24Hour = is24Hour,
                    onClick = { showToPicker = true },
                    modifier = Modifier.weight(1f)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Interval (minutes)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PRESET_INTERVALS.forEach { preset ->
                        FilterChip(
                            selected = customIntervalText.isBlank() && intervalMinutes == preset,
                            onClick = {
                                intervalMinutes = preset
                                customIntervalText = ""
                            },
                            label = { Text("${preset}m") }
                        )
                    }
                }
                OutlinedTextField(
                    value = customIntervalText,
                    onValueChange = { input ->
                        val digits = input.filter { it.isDigit() }.take(3)
                        customIntervalText = digits
                    },
                    label = { Text("Custom interval (1–720 min)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Will create ${previewTimes.size} alarm${if (previewTimes.size == 1) "" else "s"}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        if (isOvernight) {
                            Icon(
                                imageVector = Icons.Default.NightsStay,
                                contentDescription = "Overnight wrap",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Overnight",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    if (previewTimes.isNotEmpty()) {
                        val previewSummary = if (previewTimes.size <= 5) {
                            previewTimes.joinToString(", ") { formatTime(it, is24Hour) }
                        } else {
                            val head = previewTimes.take(4).joinToString(", ") { formatTime(it, is24Hour) }
                            val tail = formatTime(previewTimes.last(), is24Hour)
                            "$head … $tail"
                        }
                        Text(
                            text = previewSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it },
                    label = { Text("Group Name") },
                    placeholder = { Text("e.g. Morning Office, Evening Standup") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (existingGroups.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(existingGroups, key = { it }) { existing ->
                            SuggestionChip(
                                onClick = { groupName = existing },
                                label = { Text(existing) }
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text("Label (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            RepeatDaysSelector(
                repeatDaysMask = repeatDaysMask,
                onMaskChange = { repeatDaysMask = it }
            )

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        ringtonePickerLauncher.launch(
                            AlarmPreferences.createAlarmRingtonePickerIntent(ringtoneUri)
                        )
                    },
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Alarm Sound",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = ringtoneTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!ringtoneUri.isNullOrBlank()) {
                        TextButton(onClick = { ringtoneUri = null }) {
                            Text("Reset")
                        }
                    }
                }
            }

            ToggleRow(
                title = "Vibrate",
                subtitle = "Vibrate when alarm rings",
                checked = vibrate,
                onCheckedChange = { vibrate = it }
            )

            ToggleRow(
                title = "Auto-delete after ring",
                subtitle = "Remove one-time alarms automatically once they fire",
                checked = autoDeleteAfterRing,
                onCheckedChange = { autoDeleteAfterRing = it }
            )

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = {
                    if (isSaving || previewTimes.isEmpty()) return@Button
                    isSaving = true
                    val normalizedGroup = groupName.trim().ifBlank { "General" }
                    val normalizedLabel = label.trim()
                    val now = System.currentTimeMillis()
                    val alarmsToInsert = previewTimes.mapIndexed { index, time ->
                        AlarmEntity(
                            hour = time.hour,
                            minute = time.minute,
                            label = normalizedLabel,
                            groupName = normalizedGroup,
                            isEnabled = true,
                            repeatDaysMask = repeatDaysMask,
                            vibrate = vibrate,
                            ringtoneUri = ringtoneUri,
                            autoDeleteAfterRing = autoDeleteAfterRing,
                            createdAt = now + index
                        )
                    }
                    scope.launch {
                        repository.insertAlarms(alarmsToInsert)
                        onNavigateBack()
                    }
                },
                enabled = !isSaving && previewTimes.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(
                    text = if (isSaving) {
                        "Generating..."
                    } else {
                        "Generate ${previewTimes.size} Alarm${if (previewTimes.size == 1) "" else "s"}"
                    }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showFromPicker) {
        TimePickerDialog(
            title = "Select From Time",
            initialTime = fromTime,
            onDismiss = { showFromPicker = false },
            onConfirm = { picked ->
                fromTime = picked
                showFromPicker = false
            }
        )
    }

    if (showToPicker) {
        TimePickerDialog(
            title = "Select To Time",
            initialTime = toTime,
            onDismiss = { showToPicker = false },
            onConfirm = { picked ->
                toTime = picked
                showToPicker = false
            }
        )
    }
}

@Composable
private fun TimeSelectorCard(
    title: String,
    time: LocalTime,
    is24Hour: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.AccessTime,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = formatTime(time, is24Hour),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimePickerDialog(
    title: String,
    initialTime: LocalTime,
    onDismiss: () -> Unit,
    onConfirm: (LocalTime) -> Unit
) {
    val context = LocalContext.current
    val pickerState = rememberTimePickerState(
        initialHour = initialTime.hour,
        initialMinute = initialTime.minute,
        is24Hour = isSystem24Hour(context)
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            TimePicker(state = pickerState)
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(LocalTime.of(pickerState.hour, pickerState.minute))
                }
            ) {
                Text("OK")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
internal fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
