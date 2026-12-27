package com.infinitealarm.app.ui

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import com.infinitealarm.app.data.AlarmEntity
import com.infinitealarm.app.data.AlarmRepository
import com.infinitealarm.app.data.ExceptDateEntity
import com.infinitealarm.app.engine.NextTriggerCalculator
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DAY_ITEMS = listOf(
    "M" to NextTriggerCalculator.MONDAY,
    "T" to NextTriggerCalculator.TUESDAY,
    "W" to NextTriggerCalculator.WEDNESDAY,
    "T" to NextTriggerCalculator.THURSDAY,
    "F" to NextTriggerCalculator.FRIDAY,
    "S" to NextTriggerCalculator.SATURDAY,
    "S" to NextTriggerCalculator.SUNDAY
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmEditorScreen(
    alarmId: Long,
    repository: AlarmRepository,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val is24Hour = rememberIs24HourFormat()
    val scope = rememberCoroutineScope()
    val isEditMode = alarmId > 0L

    val existingGroups by repository.observeDistinctGroups().collectAsState(initial = emptyList())
    val savedExceptDates by remember(alarmId) {
        if (isEditMode) {
            repository.observeExceptDatesByScope(ExceptDateEntity.SCOPE_ALARM, alarmId.toString())
        } else {
            flowOf(emptyList())
        }
    }.collectAsState(initial = emptyList())

    var loadedAlarm by remember { mutableStateOf<AlarmEntity?>(null) }
    var selectedTime by remember { mutableStateOf(LocalTime.of(7, 0)) }
    var label by remember { mutableStateOf("") }
    var groupName by remember { mutableStateOf("General") }
    var repeatDaysMask by remember { mutableIntStateOf(0) }
    var vibrate by remember { mutableStateOf(true) }
    var ringtoneUri by remember { mutableStateOf<String?>(null) }
    var autoDeleteAfterRing by remember { mutableStateOf(false) }
    var pendingExceptDates by remember { mutableStateOf<List<Pair<LocalDate, String>>>(emptyList()) }

    var showTimePicker by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var pendingPickedDate by remember { mutableStateOf<LocalDate?>(null) }
    var skipDateReason by remember { mutableStateOf("") }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(alarmId) {
        if (isEditMode) {
            val existing = repository.getAlarmById(alarmId)
            if (existing != null) {
                loadedAlarm = existing
                selectedTime = LocalTime.of(existing.hour, existing.minute)
                label = existing.label
                groupName = existing.groupName
                repeatDaysMask = existing.repeatDaysMask
                vibrate = existing.vibrate
                ringtoneUri = existing.ringtoneUri
                autoDeleteAfterRing = existing.autoDeleteAfterRing
            }
        }
    }

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val pickedUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            ringtoneUri = pickedUri?.toString()
        }
    }

    val ringtoneTitle = remember(ringtoneUri) {
        if (ringtoneUri.isNullOrBlank()) {
            "System default alarm sound"
        } else {
            runCatching {
                RingtoneManager.getRingtone(context, Uri.parse(ringtoneUri))?.getTitle(context)
            }.getOrNull() ?: "Custom alarm sound"
        }
    }

    fun saveAlarm() {
        if (isSaving) return
        isSaving = true
        val normalizedGroup = groupName.trim().ifBlank { "General" }
        val normalizedLabel = label.trim()
        scope.launch {
            if (isEditMode) {
                val base = loadedAlarm
                if (base != null) {
                    repository.updateAlarm(
                        base.copy(
                            hour = selectedTime.hour,
                            minute = selectedTime.minute,
                            label = normalizedLabel,
                            groupName = normalizedGroup,
                            repeatDaysMask = repeatDaysMask,
                            vibrate = vibrate,
                            ringtoneUri = ringtoneUri,
                            autoDeleteAfterRing = autoDeleteAfterRing,
                            snoozeUntilMillis = null
                        )
                    )
                }
            } else {
                val newId = repository.insertAlarm(
                    AlarmEntity(
                        hour = selectedTime.hour,
                        minute = selectedTime.minute,
                        label = normalizedLabel,
                        groupName = normalizedGroup,
                        isEnabled = true,
                        repeatDaysMask = repeatDaysMask,
                        vibrate = vibrate,
                        ringtoneUri = ringtoneUri,
                        autoDeleteAfterRing = autoDeleteAfterRing
                    )
                )
                if (pendingExceptDates.isNotEmpty()) {
                    repository.addExceptDates(
                        pendingExceptDates.map { (date, reason) ->
                            ExceptDateEntity(
                                dateEpochDay = date.toEpochDay(),
                                reason = reason,
                                scopeType = ExceptDateEntity.SCOPE_ALARM,
                                scopeTarget = newId.toString()
                            )
                        }
                    )
                }
            }
            onNavigateBack()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(if (isEditMode) "Edit Alarm" else "New Alarm") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    if (isEditMode) {
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete alarm",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    TextButton(
                        onClick = { saveAlarm() },
                        enabled = !isSaving
                    ) {
                        Text("Save", fontWeight = FontWeight.SemiBold)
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
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showTimePicker = true },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Alarm Time",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                        Text(
                            text = formatTime(selectedTime, is24Hour),
                            style = MaterialTheme.typography.displayMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.AccessTime,
                        contentDescription = "Pick time",
                        modifier = Modifier.size(32.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text("Label") },
                placeholder = { Text("Optional alarm label") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it },
                    label = { Text("Group Name") },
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

            RepeatDaysSelector(
                repeatDaysMask = repeatDaysMask,
                onMaskChange = { repeatDaysMask = it }
            )

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                            putExtra(
                                RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                                ringtoneUri?.let { Uri.parse(it) }
                                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                            )
                        }
                        ringtonePickerLauncher.launch(intent)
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
                subtitle = "Remove one-time alarm automatically once it fires",
                checked = autoDeleteAfterRing,
                onCheckedChange = { autoDeleteAfterRing = it }
            )

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Per-Alarm Skip Dates",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Dates when only this alarm will be skipped",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(onClick = { showDatePicker = true }) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add")
                    }
                }

                val dateFormatter = remember {
                    DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.getDefault())
                }
                if (isEditMode) {
                    if (savedExceptDates.isEmpty()) {
                        Text(
                            text = "No skip dates set for this alarm.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        savedExceptDates.forEach { entry ->
                            val date = LocalDate.ofEpochDay(entry.dateEpochDay)
                            SkipDateRow(
                                dateText = date.format(dateFormatter),
                                reason = entry.reason,
                                onDelete = {
                                    scope.launch { repository.deleteExceptDate(entry.id) }
                                }
                            )
                        }
                    }
                } else {
                    if (pendingExceptDates.isEmpty()) {
                        Text(
                            text = "No skip dates set for this alarm.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        pendingExceptDates.forEachIndexed { idx, (date, reason) ->
                            SkipDateRow(
                                dateText = date.format(dateFormatter),
                                reason = reason,
                                onDelete = {
                                    pendingExceptDates = pendingExceptDates.filterIndexed { i, _ -> i != idx }
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = { saveAlarm() },
                enabled = !isSaving,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(if (isEditMode) "Save Changes" else "Create Alarm")
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showTimePicker) {
        TimePickerDialog(
            title = "Select Alarm Time",
            initialTime = selectedTime,
            onDismiss = { showTimePicker = false },
            onConfirm = { picked ->
                selectedTime = picked
                showTimePicker = false
            }
        )
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val millis = datePickerState.selectedDateMillis
                        if (millis != null) {
                            pendingPickedDate = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                            skipDateReason = ""
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("Next")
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

    val pickedDate = pendingPickedDate
    if (pickedDate != null) {
        AlertDialog(
            onDismissRequest = { pendingPickedDate = null },
            title = { Text("Skip Date Reason") },
            text = {
                OutlinedTextField(
                    value = skipDateReason,
                    onValueChange = { skipDateReason = it },
                    label = { Text("Reason (optional)") },
                    placeholder = { Text("e.g. Day off") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val reason = skipDateReason.trim()
                        if (isEditMode) {
                            scope.launch {
                                repository.addExceptDate(
                                    ExceptDateEntity(
                                        dateEpochDay = pickedDate.toEpochDay(),
                                        reason = reason,
                                        scopeType = ExceptDateEntity.SCOPE_ALARM,
                                        scopeTarget = alarmId.toString()
                                    )
                                )
                            }
                        } else {
                            if (pendingExceptDates.none { it.first == pickedDate }) {
                                pendingExceptDates = (pendingExceptDates + (pickedDate to reason))
                                    .sortedBy { it.first }
                            }
                        }
                        pendingPickedDate = null
                    }
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingPickedDate = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete alarm?") },
            text = { Text("This will permanently remove this alarm.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        scope.launch {
                            repository.deleteAlarm(alarmId)
                            onNavigateBack()
                        }
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
internal fun RepeatDaysSelector(
    repeatDaysMask: Int,
    onMaskChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Repeat (${formatRepeatDays(repeatDaysMask)})",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = repeatDaysMask == 0,
                onClick = { onMaskChange(0) },
                label = { Text("Once") }
            )
            FilterChip(
                selected = repeatDaysMask == NextTriggerCalculator.WEEKDAYS_MASK,
                onClick = { onMaskChange(NextTriggerCalculator.WEEKDAYS_MASK) },
                label = { Text("Weekdays") }
            )
            FilterChip(
                selected = repeatDaysMask == NextTriggerCalculator.WEEKENDS_MASK,
                onClick = { onMaskChange(NextTriggerCalculator.WEEKENDS_MASK) },
                label = { Text("Weekends") }
            )
            FilterChip(
                selected = repeatDaysMask == NextTriggerCalculator.EVERY_DAY_MASK,
                onClick = { onMaskChange(NextTriggerCalculator.EVERY_DAY_MASK) },
                label = { Text("Daily") }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            DAY_ITEMS.forEach { (shortLabel, bit) ->
                val isSelected = (repeatDaysMask and bit) != 0
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        onMaskChange(if (isSelected) repeatDaysMask and bit.inv() else repeatDaysMask or bit)
                    },
                    label = { Text(shortLabel) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SkipDateRow(
    dateText: String,
    reason: String,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = dateText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                if (reason.isNotBlank()) {
                    Text(
                        text = reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Remove skip date",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
