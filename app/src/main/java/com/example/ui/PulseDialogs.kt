package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppShadePreference
import com.example.data.PulseNotificationItem
import com.example.data.ShadeMode
import com.example.data.SupportedApp
import com.example.data.local.CalmVisualPrefs
import com.example.data.local.HomeEntry
import com.example.data.local.HomeSectionId
import com.example.data.local.HomeSectionPrefs
import com.example.ui.theme.LocalNephoPalette
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun ComposeCaptureDialog(
    onDismiss: () -> Unit,
    onSubmit: (SupportedApp, String, String) -> Unit
) {
    var selectedApp by rememberSaveable { mutableStateOf(SupportedApp.OUTLOOK) }
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Capture Message to Hub",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SupportedApp.filterableApps.forEach { app ->
                        FilterChip(
                            selected = selectedApp == app,
                            onClick = { selectedApp = app },
                            label = { Text(app.displayName) }
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Sender / Subject") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("capture_title_input")
                )

                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Message body (URLs auto-extracted)") },
                    minLines = 3,
                    maxLines = 5,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("capture_body_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmit(selectedApp, title, body)
                    onDismiss()
                },
                enabled = title.isNotBlank() || body.isNotBlank(),
                modifier = Modifier.testTag("confirm_capture_button")
            ) {
                Text("Add to Feed")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetReminderDialog(
    item: PulseNotificationItem,
    onDismiss: () -> Unit,
    onSchedule: (triggerAtMillis: Long, note: String?) -> Unit,
    onClearReminder: () -> Unit
) {
    val palette = LocalNephoPalette.current
    val initialCal = remember(item.key, item.reminderAt) {
        Calendar.getInstance().apply {
            if (item.reminderAt != null && item.reminderAt > System.currentTimeMillis()) {
                timeInMillis = item.reminderAt
            } else {
                add(Calendar.MINUTE, 30)
            }
        }
    }
    val todayCal = remember { Calendar.getInstance() }
    val initialDayOffset = remember(initialCal) {
        if (initialCal.get(Calendar.DAY_OF_YEAR) != todayCal.get(Calendar.DAY_OF_YEAR) ||
            initialCal.get(Calendar.YEAR) != todayCal.get(Calendar.YEAR)
        ) 1 else 0
    }

    var dayOffset by remember { mutableIntStateOf(initialDayOffset) }
    var note by remember(item.key) { mutableStateOf(item.reminderNote.orEmpty()) }
    var selectedPresetMinutes by remember { mutableStateOf<Int?>(null) }

    val timeState = rememberTimePickerState(
        initialHour = initialCal.get(Calendar.HOUR_OF_DAY),
        initialMinute = initialCal.get(Calendar.MINUTE),
        is24Hour = true
    )

    val fmt = remember { SimpleDateFormat("EEE, MMM d • HH:mm", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Set Message Reminder",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${item.appLabel} • ${item.title}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2
                )

                if (item.reminderAt != null) {
                    Text(
                        text = "Current: ${fmt.format(Date(item.reminderAt))}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Text(
                    text = "Quick presets",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        15 to "+15 min",
                        60 to "+1 hour",
                        180 to "+3 hours"
                    ).forEach { (mins, label) ->
                        FilterChip(
                            selected = selectedPresetMinutes == mins,
                            onClick = {
                                selectedPresetMinutes = mins
                                val target = System.currentTimeMillis() + mins * 60_000L
                                onSchedule(target, note.trim().takeIf { it.isNotEmpty() })
                                onDismiss()
                            },
                            label = { Text(label) },
                            modifier = Modifier.testTag("reminder_preset_$mins")
                        )
                    }
                    FilterChip(
                        selected = false,
                        onClick = {
                            val cal = Calendar.getInstance().apply {
                                add(Calendar.DAY_OF_YEAR, 1)
                                set(Calendar.HOUR_OF_DAY, 9)
                                set(Calendar.MINUTE, 0)
                                set(Calendar.SECOND, 0)
                                set(Calendar.MILLISECOND, 0)
                            }
                            onSchedule(cal.timeInMillis, note.trim().takeIf { it.isNotEmpty() })
                            onDismiss()
                        },
                        label = { Text("Tomorrow 09:00") },
                        modifier = Modifier.testTag("reminder_preset_tomorrow")
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = dayOffset == 0,
                        onClick = { dayOffset = 0 },
                        label = { Text("Today") },
                        modifier = Modifier.testTag("reminder_day_today")
                    )
                    FilterChip(
                        selected = dayOffset == 1,
                        onClick = { dayOffset = 1 },
                        label = { Text("Tomorrow") },
                        modifier = Modifier.testTag("reminder_day_tomorrow")
                    )
                }

                TimeInput(
                    state = timeState,
                    modifier = Modifier.testTag("reminder_time_input")
                )

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Reminder note (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reminder_note_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cal = Calendar.getInstance().apply {
                        if (dayOffset > 0) add(Calendar.DAY_OF_YEAR, dayOffset)
                        set(Calendar.HOUR_OF_DAY, timeState.hour)
                        set(Calendar.MINUTE, timeState.minute)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    if (cal.timeInMillis <= System.currentTimeMillis()) {
                        cal.add(Calendar.DAY_OF_YEAR, 1)
                    }
                    onSchedule(cal.timeInMillis, note.trim().takeIf { it.isNotEmpty() })
                    onDismiss()
                },
                modifier = Modifier.testTag("confirm_reminder_button")
            ) {
                Text("Save Reminder")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (item.reminderAt != null) {
                    TextButton(
                        onClick = {
                            onClearReminder()
                            onDismiss()
                        },
                        modifier = Modifier.testTag("clear_reminder_button")
                    ) {
                        Text("Clear", color = palette.crimson)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}

@Composable
fun ShadePreferencesDialog(
    defaultShadeMode: ShadeMode,
    appPreferences: List<AppShadePreference>,
    hasNotificationPermission: Boolean,
    onSetDefaultShadeMode: (ShadeMode) -> Unit,
    onSetAppOptedIn: (String, Boolean) -> Unit,
    onSetAppShadeMode: (String, ShadeMode) -> Unit,
    onOpenSystemNotificationSettings: (String) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onDismiss: () -> Unit,
    onSetAppPriority: (String, Boolean) -> Unit = { _, _ -> }
) {
    val palette = LocalNephoPalette.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var priorityOnly by rememberSaveable { mutableStateOf(false) }

    val priorityCount = remember(appPreferences) { appPreferences.count { it.isPriorityApp } }
    val displayedApps = remember(appPreferences, searchQuery, priorityOnly) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        appPreferences.filter { pref ->
            val matchesPriority = !priorityOnly || pref.isPriorityApp
            val matchesQuery = q.isEmpty() ||
                pref.appLabel.lowercase(Locale.ROOT).contains(q) ||
                pref.packageName.lowercase(Locale.ROOT).contains(q)
            matchesPriority && matchesQuery
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.shade_prefs_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.shade_prefs_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.shade_prefs_choices),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.shade_prefs_quiet_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.shade_prefs_android_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!hasNotificationPermission) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.shade_prefs_allow_alerts),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            TextButton(
                                onClick = onRequestNotificationPermission,
                                modifier = Modifier.testTag("dialog_allow_shade_alerts_button")
                            ) {
                                Text("Allow")
                            }
                        }
                    }
                }

                ShadeModeRow(
                    title = stringResource(R.string.shade_prefs_default_title),
                    subtitle = stringResource(R.string.shade_prefs_default_subtitle),
                    isOptedIn = true,
                    showOptInSwitch = false,
                    onToggleOptedIn = {},
                    selectedMode = defaultShadeMode,
                    tagPrefix = "default",
                    allowBlock = false,
                    onSelectMode = onSetDefaultShadeMode,
                    onOpenSystemSettings = null
                )

                HorizontalDivider(color = palette.border)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        placeholder = {
                            Text(
                                text = stringResource(R.string.shade_prefs_search_hint),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("shade_prefs_clear_search_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = stringResource(R.string.shade_prefs_clear_search_desc),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.emerald,
                            unfocusedBorderColor = palette.border
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("shade_prefs_search_input")
                    )

                    if (priorityCount > 0 || priorityOnly) {
                        FilterChip(
                            selected = priorityOnly,
                            onClick = { priorityOnly = !priorityOnly },
                            label = {
                                Text(
                                    text = stringResource(R.string.shade_prefs_filter_priority_only, priorityCount),
                                    maxLines = 1
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Shield,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.emerald.copy(alpha = 0.22f),
                                selectedLabelColor = palette.emerald,
                                selectedLeadingIconColor = palette.emerald
                            ),
                            modifier = Modifier.testTag("shade_prefs_priority_filter_chip")
                        )
                    }
                }

                if (displayedApps.isEmpty()) {
                    Text(
                        text = stringResource(R.string.shade_prefs_no_matching_apps, searchQuery.trim()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(vertical = 10.dp)
                            .testTag("shade_prefs_empty_search")
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                            .testTag("shade_prefs_app_list"),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(items = displayedApps, key = { it.packageName }) { pref ->
                            ShadeModeRow(
                                title = pref.appLabel,
                                subtitle = stringResource(
                                    if (pref.isOptedIn) R.string.shade_prefs_managed
                                    else R.string.shade_prefs_unmanaged
                                ),
                                isOptedIn = pref.isOptedIn,
                                showOptInSwitch = true,
                                onToggleOptedIn = { optedIn -> onSetAppOptedIn(pref.packageName, optedIn) },
                                selectedMode = pref.shadeMode,
                                tagPrefix = pref.packageName,
                                allowBlock = true,
                                onSelectMode = { mode -> onSetAppShadeMode(pref.packageName, mode) },
                                onOpenSystemSettings = { onOpenSystemNotificationSettings(pref.packageName) },
                                isPriorityApp = pref.isPriorityApp,
                                onTogglePriority = { isPriority -> onSetAppPriority(pref.packageName, isPriority) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.testTag("close_shade_prefs_button")
            ) {
                Text("Done")
            }
        }
    )
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun ShadeModeRow(
    title: String,
    subtitle: String,
    isOptedIn: Boolean,
    showOptInSwitch: Boolean,
    onToggleOptedIn: (Boolean) -> Unit,
    selectedMode: ShadeMode,
    tagPrefix: String,
    allowBlock: Boolean,
    onSelectMode: (ShadeMode) -> Unit,
    onOpenSystemSettings: (() -> Unit)?,
    isPriorityApp: Boolean = false,
    onTogglePriority: ((Boolean) -> Unit)? = null
) {
    val palette = LocalNephoPalette.current
    val manageSwitchDescription = stringResource(R.string.shade_prefs_manage_switch, title)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (isPriorityApp) {
                        Icon(
                            imageVector = Icons.Filled.Shield,
                            contentDescription = null,
                            tint = palette.emerald,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (isPriorityApp) palette.emerald else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onOpenSystemSettings != null) {
                IconButton(
                    onClick = onOpenSystemSettings,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .semantics { contentDescription = "Open system notification settings for $title" }
                        .testTag("system_settings_$tagPrefix")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (showOptInSwitch) {
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = isOptedIn,
                    onCheckedChange = onToggleOptedIn,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = palette.surface,
                        checkedTrackColor = palette.accent
                    ),
                    modifier = Modifier
                        .semantics { contentDescription = manageSwitchDescription }
                        .testTag("opt_in_switch_$tagPrefix")
                )
            }
        }

        if (isOptedIn) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (onTogglePriority != null) {
                    FilterChip(
                        selected = isPriorityApp,
                        onClick = { onTogglePriority(!isPriorityApp) },
                        label = { Text(stringResource(R.string.shade_prefs_priority_chip)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        modifier = Modifier.testTag("shade_priority_$tagPrefix"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.emerald.copy(alpha = 0.22f),
                            selectedLabelColor = palette.emerald,
                            selectedLeadingIconColor = palette.emerald
                        )
                    )
                }
                ShadeModeChip(
                    label = stringResource(R.string.shade_prefs_silent_chip),
                    mode = ShadeMode.SILENT,
                    selectedMode = selectedMode,
                    tag = "shade_silent_$tagPrefix",
                    onSelectMode = onSelectMode
                )
                ShadeModeChip(
                    label = stringResource(R.string.shade_prefs_alert_chip),
                    mode = ShadeMode.NEPHO_ALERT,
                    selectedMode = selectedMode,
                    tag = "shade_alert_$tagPrefix",
                    onSelectMode = onSelectMode
                )
                if (allowBlock) {
                    ShadeModeChip(
                        label = stringResource(R.string.shade_prefs_blocked_chip),
                        mode = ShadeMode.BLOCKED,
                        selectedMode = selectedMode,
                        tag = "shade_blocked_$tagPrefix",
                        onSelectMode = onSelectMode
                    )
                }
            }
            Text(
                text = stringResource(
                    when {
                        isPriorityApp -> R.string.shade_prefs_priority_active_desc
                        selectedMode == ShadeMode.BLOCKED -> R.string.shade_prefs_mode_block
                        selectedMode == ShadeMode.NEPHO_ALERT -> R.string.shade_prefs_mode_alert
                        else -> R.string.shade_prefs_mode_quiet
                    }
                ),
                style = MaterialTheme.typography.bodySmall,
                color = if (isPriorityApp) palette.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(
                    when {
                        isPriorityApp -> "priority_app_label_$tagPrefix"
                        selectedMode == ShadeMode.BLOCKED -> "blocked_label_$tagPrefix"
                        else -> "mode_description_$tagPrefix"
                    }
                )
            )
        } else {
            if (onTogglePriority != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = isPriorityApp,
                        onClick = { onTogglePriority(!isPriorityApp) },
                        label = { Text(stringResource(R.string.shade_prefs_priority_chip)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        modifier = Modifier.testTag("shade_priority_$tagPrefix"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.emerald.copy(alpha = 0.22f),
                            selectedLabelColor = palette.emerald,
                            selectedLeadingIconColor = palette.emerald
                        )
                    )
                }
            }
            Text(
                text = if (isPriorityApp) {
                    stringResource(R.string.shade_prefs_priority_opted_out_desc)
                } else {
                    stringResource(R.string.shade_prefs_mode_unmanaged)
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (isPriorityApp) palette.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("opted_out_label_$tagPrefix")
            )
        }
    }
}

@Composable
private fun ShadeModeChip(
    label: String,
    mode: ShadeMode,
    selectedMode: ShadeMode,
    tag: String,
    onSelectMode: (ShadeMode) -> Unit
) {
    val palette = LocalNephoPalette.current
    val selected = selectedMode == mode
    val highlight = if (mode == ShadeMode.BLOCKED) palette.crimson else palette.accent

    FilterChip(
        selected = selected,
        onClick = { onSelectMode(mode) },
        label = { Text(label) },
        leadingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    modifier = Modifier
                        .size(FilterChipDefaults.IconSize)
                        .testTag("${tag}_selected")
                )
            }
        } else {
            null
        },
        modifier = Modifier.testTag(tag),
        border = BorderStroke(1.dp, if (selected) highlight else palette.border),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = highlight,
            selectedLabelColor = palette.surface,
            selectedLeadingIconColor = palette.surface
        )
    )
}

@Composable
fun HomeSectionsDialog(
    sections: HomeSectionPrefs,
    onSetSections: (HomeSectionPrefs) -> Unit,
    onDismiss: () -> Unit,
    calmPrefs: CalmVisualPrefs = CalmVisualPrefs(),
    onSetCalmPrefs: (CalmVisualPrefs) -> Unit = {},
    onResetLayout: (() -> Unit)? = null,
    onRemoveWidget: (Int) -> Unit = {},
    gesturePrefs: com.example.data.GesturePrefs = com.example.data.GesturePrefs(),
    onSetGestureAction: (com.example.data.HomeGesture, com.example.data.GestureAction, String?) -> Unit = { _, _, _ -> },
    installedApps: List<com.example.launcher.LauncherAppInfo> = emptyList()
) {
    val palette = LocalNephoPalette.current
    val orderedSections = sections.normalizedEntries
    val context = androidx.compose.ui.platform.LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.action_home_layout_and_calm),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(R.string.home_layout_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 2.dp)
                )

                orderedSections.forEachIndexed { index, entry ->
                    if (entry is HomeEntry.Widget) {
                        val widgetLabel = remember(entry.widgetId) {
                            com.example.launcher.HostedWidgets.manager(context)
                                .getAppWidgetInfo(entry.widgetId)
                                ?.loadLabel(context.packageManager)
                        } ?: stringResource(R.string.widget_unavailable)
                        HomeWidgetOrderRow(
                            label = widgetLabel,
                            idKey = "widget_${entry.widgetId}",
                            canMoveUp = index > 0,
                            canMoveDown = index < orderedSections.lastIndex,
                            onMoveUp = { onSetSections(sections.moveEntry(entry.key, -1)) },
                            onMoveDown = { onSetSections(sections.moveEntry(entry.key, 1)) },
                            onRemove = { onRemoveWidget(entry.widgetId) }
                        )
                        return@forEachIndexed
                    }
                    val sectionId = (entry as HomeEntry.Section).id
                    val label = when (sectionId) {
                        HomeSectionId.CLOCK -> stringResource(R.string.home_section_clock)
                        HomeSectionId.MUSIC -> stringResource(R.string.home_section_music)
                        HomeSectionId.CALENDAR -> stringResource(R.string.home_section_calendar)
                        HomeSectionId.TASKS -> stringResource(R.string.home_section_tasks)
                        HomeSectionId.INBOX -> stringResource(R.string.home_section_inbox)
                        HomeSectionId.APPS -> stringResource(R.string.home_section_app_drawer)
                    }
                    val toggleTag = when (sectionId) {
                        HomeSectionId.CLOCK -> "home_section_toggle_clock"
                        HomeSectionId.MUSIC -> "home_section_toggle_music"
                        HomeSectionId.CALENDAR -> "home_section_toggle_calendar"
                        HomeSectionId.TASKS -> "home_section_toggle_tasks"
                        HomeSectionId.INBOX -> "home_section_toggle_inbox"
                        HomeSectionId.APPS -> "home_section_toggle_app_drawer"
                    }
                    val idKey = sectionId.name.lowercase()
                    val isVisible = sections.isVisible(sectionId)
                    val isMinimized = sections.isMinimized(sectionId)

                    HomeSectionOrderRow(
                        label = label,
                        visible = isVisible,
                        minimized = isMinimized,
                        canMoveUp = index > 0,
                        canMoveDown = index < orderedSections.lastIndex,
                        toggleTag = toggleTag,
                        idKey = idKey,
                        onToggleVisible = { onSetSections(sections.withVisibility(sectionId, it)) },
                        onToggleMinimized = { onSetSections(sections.toggleMinimized(sectionId)) },
                        onMoveUp = { onSetSections(sections.moveSection(sectionId, -1)) },
                        onMoveDown = { onSetSections(sections.moveSection(sectionId, 1)) }
                    )
                }

                HomeSectionToggleRow(
                    label = stringResource(R.string.home_section_quotes),
                    checked = sections.showQuotes,
                    testTag = "home_section_toggle_quotes",
                    onCheckedChange = { onSetSections(sections.copy(showQuotes = it)) }
                )

                HomeSectionToggleRow(
                    label = stringResource(R.string.home_section_dock),
                    checked = sections.showShortcutDock,
                    testTag = "home_section_toggle_dock",
                    onCheckedChange = { onSetSections(sections.copy(showShortcutDock = it)) }
                )

                HorizontalDivider(
                    color = palette.border,
                    modifier = Modifier.padding(vertical = 4.dp)
                )

                Text(
                    text = stringResource(R.string.calm_section_title),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.accent
                )

                HorizontalDivider(
                    color = palette.border,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
                Text(
                    text = stringResource(R.string.gestures_section_title),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.accent
                )
                com.example.data.HomeGesture.values().forEach { gesture ->
                    GestureActionRow(
                        gesture = gesture,
                        action = gesturePrefs.actionFor(gesture),
                        appLabel = gesturePrefs.packageFor(gesture)?.let { pkg ->
                            installedApps.firstOrNull { it.packageName == pkg }?.label ?: pkg
                        },
                        apps = installedApps,
                        onSelect = { action, pkg -> onSetGestureAction(gesture, action, pkg) }
                    )
                }
                HorizontalDivider(
                    color = palette.border,
                    modifier = Modifier.padding(vertical = 4.dp)
                )

                CalmToggleRow(
                    title = stringResource(R.string.game_boy_mode_label),
                    description = stringResource(R.string.game_boy_mode_desc),
                    checked = calmPrefs.gameBoyMode,
                    testTag = "toggle_game_boy_mode",
                    onCheckedChange = {
                        onSetCalmPrefs(calmPrefs.copy(gameBoyMode = it))
                    }
                )
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(
                        text = stringResource(R.string.album_art_color_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.album_art_color_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = calmPrefs.albumArtColor,
                        onValueChange = { onSetCalmPrefs(calmPrefs.copy(albumArtColor = it)) },
                        valueRange = 0f..1f,
                        modifier = Modifier.testTag("slider_album_art_color")
                    )
                }
                if (calmPrefs.gameBoyMode) {
                    GameBoyColorSlider(
                        label = stringResource(R.string.game_boy_bg_color_label),
                        value = calmPrefs.gameBoyBgColor,
                        saturation = 0.55f,
                        testTag = "slider_game_boy_bg_color",
                        onChange = { onSetCalmPrefs(calmPrefs.copy(gameBoyBgColor = it)) }
                    )
                    GameBoyColorSlider(
                        label = stringResource(R.string.game_boy_ink_color_label),
                        value = calmPrefs.gameBoyInkColor,
                        saturation = 1f,
                        testTag = "slider_game_boy_ink_color",
                        onChange = { onSetCalmPrefs(calmPrefs.copy(gameBoyInkColor = it)) }
                    )
                    TextButton(
                        onClick = {
                            onSetCalmPrefs(calmPrefs.copy(gameBoyBgColor = -1f, gameBoyInkColor = -1f))
                        },
                        modifier = Modifier.testTag("game_boy_reset_colors")
                    ) { Text(stringResource(R.string.game_boy_reset_colors)) }
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(
                            text = stringResource(R.string.game_boy_brightness_label),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.game_boy_brightness_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = calmPrefs.gameBoyBrightness,
                            onValueChange = { onSetCalmPrefs(calmPrefs.copy(gameBoyBrightness = it)) },
                            valueRange = 0.3f..1f,
                            modifier = Modifier.testTag("slider_game_boy_brightness")
                        )
                    }
                }
                CalmToggleRow(
                    title = stringResource(R.string.calm_hide_counts_label),
                    description = stringResource(R.string.calm_hide_counts_desc),
                    checked = calmPrefs.hideUnreadCounts,
                    testTag = "calm_toggle_hide_counts",
                    onCheckedChange = {
                        onSetCalmPrefs(calmPrefs.copy(hideUnreadCounts = it))
                    }
                )
            }
        },
        dismissButton = if (onResetLayout != null) {
            {
                TextButton(
                    onClick = onResetLayout,
                    modifier = Modifier.testTag("home_layout_reset_button")
                ) {
                    Text(stringResource(R.string.home_layout_reset))
                }
            }
        } else {
            null
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("home_sections_done_button")
            ) {
                Text(stringResource(R.string.dock_done_editing))
            }
        }
    )
}

@Composable
private fun CalmToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalNephoPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.surface,
                checkedTrackColor = palette.accent
            ),
            modifier = Modifier
                .semantics { contentDescription = title }
                .testTag(testTag)
        )
    }
}

@Composable
private fun HomeWidgetOrderRow(
    label: String,
    idKey: String,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit
) {
    var confirmRemove by remember { mutableStateOf(false) }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(R.string.widget_remove_title, label)) },
            text = { Text(stringResource(R.string.widget_remove_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    onRemove()
                }) { Text(stringResource(R.string.widget_remove_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = false }) {
                    Text(stringResource(R.string.widget_remove_cancel))
                }
            }
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp)
        )
        IconButton(
            onClick = onMoveUp,
            enabled = canMoveUp,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("home_section_move_up_$idKey")
        ) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowUp,
                contentDescription = stringResource(R.string.home_section_move_up, label),
                tint = if (canMoveUp) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                modifier = Modifier.size(20.dp)
            )
        }
        IconButton(
            onClick = onMoveDown,
            enabled = canMoveDown,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("home_section_move_down_$idKey")
        ) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = stringResource(R.string.home_section_move_down, label),
                tint = if (canMoveDown) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                modifier = Modifier.size(20.dp)
            )
        }
        IconButton(
            onClick = { confirmRemove = true },
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("home_section_remove_$idKey")
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(R.string.widget_remove, label),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun HomeSectionOrderRow(
    label: String,
    visible: Boolean,
    minimized: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    toggleTag: String,
    idKey: String,
    onToggleVisible: (Boolean) -> Unit,
    onToggleMinimized: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    val palette = LocalNephoPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .clickable { onToggleVisible(!visible) }
                .padding(horizontal = 4.dp)
                .testTag(toggleTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Checkbox(
                checked = visible,
                onCheckedChange = null,
                colors = CheckboxDefaults.colors(checkedColor = palette.accent)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (visible) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(
            onClick = onToggleMinimized,
            enabled = visible,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("home_section_minimize_$idKey")
        ) {
            Icon(
                imageVector = if (minimized) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                contentDescription = if (minimized) {
                    stringResource(R.string.home_section_expand, label)
                } else {
                    stringResource(R.string.home_section_minimize, label)
                },
                tint = when {
                    !visible -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                    minimized -> palette.accent
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp)
            )
        }

        IconButton(
            onClick = onMoveUp,
            enabled = canMoveUp,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("home_section_move_up_$idKey")
        ) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowUp,
                contentDescription = stringResource(R.string.home_section_move_up, label),
                tint = if (canMoveUp) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                },
                modifier = Modifier.size(20.dp)
            )
        }

        IconButton(
            onClick = onMoveDown,
            enabled = canMoveDown,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("home_section_move_down_$idKey")
        ) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = stringResource(R.string.home_section_move_down, label),
                tint = if (canMoveDown) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                },
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun HomeSectionToggleRow(
    label: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalNephoPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 4.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            colors = CheckboxDefaults.colors(checkedColor = palette.accent)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun GestureActionRow(
    gesture: com.example.data.HomeGesture,
    action: com.example.data.GestureAction,
    appLabel: String?,
    apps: List<com.example.launcher.LauncherAppInfo>,
    onSelect: (com.example.data.GestureAction, String?) -> Unit
) {
    var showPicker by remember { mutableStateOf(false) }
    var expanded by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val gestureLabel = stringResource(
        when (gesture) {
            com.example.data.HomeGesture.DOUBLE_TAP -> R.string.gesture_double_tap
            com.example.data.HomeGesture.SWIPE_LEFT -> R.string.gesture_swipe_left
            com.example.data.HomeGesture.SWIPE_RIGHT -> R.string.gesture_swipe_right
            com.example.data.HomeGesture.LONG_PRESS -> R.string.gesture_long_press
        }
    )
    @Composable
    fun actionLabel(a: com.example.data.GestureAction) = stringResource(
        when (a) {
            com.example.data.GestureAction.NONE -> R.string.gesture_action_none
            com.example.data.GestureAction.SCREEN_OFF -> R.string.gesture_action_screen_off
            com.example.data.GestureAction.GOOGLE_SEARCH -> R.string.gesture_action_google_search
            com.example.data.GestureAction.APP_DRAWER -> R.string.gesture_action_app_drawer
            com.example.data.GestureAction.CHECK_MESSAGES -> R.string.gesture_action_check_messages
            com.example.data.GestureAction.LAUNCH_APP -> R.string.gesture_action_launch_app
        }
    )
    if (showPicker) {
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text(stringResource(R.string.gesture_pick_app_title)) },
            text = {
                LazyColumn {
                    items(apps, key = { it.packageName }) { app ->
                        Text(
                            text = app.label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showPicker = false
                                    onSelect(com.example.data.GestureAction.LAUNCH_APP, app.packageName)
                                }
                                .padding(vertical = 12.dp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPicker = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = gestureLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Box {
            TextButton(
                onClick = { expanded = true },
                modifier = Modifier.testTag("gesture_action_${gesture.name.lowercase()}")
            ) {
                Text(
                    if (action == com.example.data.GestureAction.LAUNCH_APP && appLabel != null) {
                        appLabel
                    } else {
                        actionLabel(action)
                    }
                )
            }
            androidx.compose.material3.DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                com.example.data.GestureAction.values().forEach { option ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(actionLabel(option)) },
                        onClick = {
                            expanded = false
                            if (option == com.example.data.GestureAction.LAUNCH_APP) {
                                showPicker = true
                            } else {
                                onSelect(option, null)
                            }
                        },
                        modifier = Modifier.testTag(
                            "gesture_option_${gesture.name.lowercase()}_${option.name.lowercase()}"
                        )
                    )
                }
            }
        }
    }
}

/** Color slider (black, a hue sweep, then white) with a swatch preview; -1 means the classic DMG color. */
@Composable
private fun GameBoyColorSlider(
    label: String,
    value: Float,
    saturation: Float,
    testTag: String,
    onChange: (Float) -> Unit
) {
    val position = if (value < 0f) 0.3f else value
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .background(com.example.ui.theme.gameBoySpectrumColor(position, saturation))
                    .border(1.dp, MaterialTheme.colorScheme.onSurface)
            )
        }
        Slider(
            value = position,
            onValueChange = onChange,
            valueRange = 0f..1f,
            modifier = Modifier.testTag(testTag)
        )
    }
}
