package com.example.ui

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccessAlarm
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.AlarmAdd
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.launcher.ClockAlarmHelper
import com.example.launcher.LauncherAppInfo
import com.example.launcher.MediaPlaybackState
import com.example.launcher.WeatherUiState
import com.example.ui.theme.LocalNephoPalette
import com.example.ui.theme.SpaceGroteskFontFamily
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun HomeClockCard(
    nextAlarmSummary: String?,
    onClick: () -> Unit,
    weatherState: WeatherUiState = WeatherUiState(),
    onWeatherClick: () -> Unit = {},
    onMinimize: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalNephoPalette.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            val msIntoSecond = nowMillis % 1_000L
            delay((1_000L - msIntoSecond).coerceAtLeast(250L))
        }
    }

    val timeFmt = remember(is24Hour) {
        SimpleDateFormat(if (is24Hour) "HH:mm" else "h:mm", Locale.getDefault())
    }
    val amPmFmt = remember { SimpleDateFormat("a", Locale.getDefault()) }
    val dateFmt = remember { SimpleDateFormat("EEEE, MMM d", Locale.getDefault()) }

    val nowDate = Date(nowMillis)
    val timeText = timeFmt.format(nowDate)
    val amPmText = if (is24Hour) "" else amPmFmt.format(nowDate)
    val dateText = dateFmt.format(nowDate)

    val cardShape = RoundedCornerShape(20.dp)
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .calmingLitBorder(
                accentColor = palette.accent,
                cornerRadius = 20.dp,
                strokeWidth = 1.15.dp,
                intensity = CalmBorderIntensity.AMBIENT
            )
            .testTag("home_clock_card_container"),
        shape = cardShape,
        colors = CardDefaults.cardColors(containerColor = palette.surface)
    ) {
        val backgroundModifier = if (palette.isCalmMode) {
            Modifier.background(palette.surface)
        } else {
            Modifier.background(
                Brush.linearGradient(
                    colors = listOf(
                        palette.accent.copy(alpha = 0.10f),
                        palette.surface,
                        palette.secondaryAccent.copy(alpha = 0.08f)
                    )
                )
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(backgroundModifier)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Clock + Date + Next Alarm (tap opens the Clock/Alarms app directly)
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onClick)
                        .padding(vertical = 2.dp)
                        .testTag("home_clock_card")
                ) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = timeText,
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 40.sp,
                                lineHeight = 44.sp,
                                letterSpacing = (-1.0).sp
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            modifier = Modifier.testTag("home_clock_time")
                        )
                        if (amPmText.isNotEmpty()) {
                            Text(
                                text = amPmText,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = palette.accent,
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                        }
                    }

                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("home_clock_date")
                    )

                    Spacer(Modifier.height(2.dp))

                    val alarmPillShape = RoundedCornerShape(10.dp)
                    Surface(
                        shape = alarmPillShape,
                        color = if (nextAlarmSummary != null) palette.amberContainer else palette.highSurface,
                        modifier = Modifier
                            .clip(alarmPillShape)
                            .calmingLitBorder(
                                accentColor = if (nextAlarmSummary != null) palette.amber else palette.accent,
                                cornerRadius = 10.dp,
                                strokeWidth = 1.dp,
                                intensity = CalmBorderIntensity.SUBTLE
                            )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (nextAlarmSummary != null) {
                                    Icons.Filled.AccessAlarm
                                } else {
                                    Icons.Outlined.AlarmAdd
                                },
                                contentDescription = null,
                                tint = if (nextAlarmSummary != null) palette.amber else palette.accent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (nextAlarmSummary != null) {
                                    stringResource(R.string.clock_next_alarm_prefix, nextAlarmSummary)
                                } else {
                                    stringResource(R.string.clock_tap_hint)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (nextAlarmSummary != null) palette.amber else palette.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("home_clock_alarm_pill")
                            )
                        }
                    }
                }

                // Weather Area inside Clock Card (tap to view/configure weather & add/open weather app shortcut)
                val weatherShape = RoundedCornerShape(16.dp)
                Surface(
                    shape = weatherShape,
                    color = palette.elevatedSurface.copy(alpha = 0.92f),
                    modifier = Modifier
                        .widthIn(min = 108.dp, max = 142.dp)
                        .minimumInteractiveComponentSize()
                        .clip(weatherShape)
                        .calmingLitBorder(
                            accentColor = palette.accent,
                            cornerRadius = 16.dp,
                            strokeWidth = 1.dp,
                            intensity = CalmBorderIntensity.SUBTLE
                        )
                        .clickable(onClick = onWeatherClick)
                        .testTag("home_clock_weather_area")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        if (weatherState.hasWeatherData) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                WeatherConditionIcon(
                                    kind = weatherState.conditionKind,
                                    size = 22.dp
                                )
                                Text(
                                    text = "${weatherState.displayTemp}${weatherState.unitSuffix}",
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontFamily = SpaceGroteskFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                    modifier = Modifier.testTag("home_clock_weather_temp")
                                )
                            }
                            Text(
                                text = weatherState.conditionLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subLabel = weatherState.locationName.substringBefore(",")
                                .ifBlank { weatherState.shortcutApp?.label.orEmpty() }
                            if (subLabel.isNotBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = subLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (weatherState.shortcutApp != null) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                            contentDescription = null,
                                            tint = palette.accent,
                                            modifier = Modifier.size(11.dp)
                                        )
                                    }
                                }
                            }
                        } else {
                            WeatherConditionIcon(
                                kind = weatherState.conditionKind,
                                size = 24.dp
                            )
                            Text(
                                text = if (weatherState.isLoading) {
                                    stringResource(R.string.weather_loading)
                                } else {
                                    stringResource(R.string.weather_add_cta)
                                },
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = palette.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("home_clock_weather_cta")
                            )
                            Text(
                                text = weatherState.shortcutApp?.label
                                    ?: stringResource(R.string.weather_tap_configure),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (onMinimize != null) {
                    SectionCollapseIconButton(
                        minimized = false,
                        sectionName = stringResource(R.string.home_section_clock),
                        onToggle = onMinimize,
                        testTag = "minimize_section_clock"
                    )
                }
            }
        }
    }
}

@Composable
fun QuickAlarmDialog(
    onSetAlarm: (hour: Int, minute: Int, label: String?) -> Unit,
    onOpenClockApp: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalNephoPalette.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }

    val initialCal = remember {
        Calendar.getInstance().apply { add(Calendar.MINUTE, 15) }
    }
    var selectedHour by rememberSaveable { mutableIntStateOf(initialCal.get(Calendar.HOUR_OF_DAY)) }
    var selectedMinute by rememberSaveable { mutableIntStateOf(initialCal.get(Calendar.MINUTE)) }
    var alarmLabel by rememberSaveable { mutableStateOf("") }

    val formattedTime = remember(selectedHour, selectedMinute, is24Hour) {
        ClockAlarmHelper.formatAlarmTime(selectedHour, selectedMinute, is24Hour)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val dialogShape = RoundedCornerShape(22.dp)
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 460.dp)
                .clip(dialogShape)
                .calmingLitBorder(
                    accentColor = palette.accent,
                    cornerRadius = 22.dp,
                    strokeWidth = 1.15.dp,
                    intensity = CalmBorderIntensity.AMBIENT
                )
                .testTag("quick_alarm_dialog"),
            shape = dialogShape,
            color = palette.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AccessAlarm,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = stringResource(R.string.alarm_dialog_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("alarm_dialog_close")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.dock_close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.alarm_dialog_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Crisp digital time adjuster that adapts to both Portrait and Landscape
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = palette.elevatedSurface,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = formattedTime,
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontFamily = SpaceGroteskFontFamily,
                                fontSize = 36.sp
                            ),
                            color = palette.accent,
                            modifier = Modifier.testTag("alarm_selected_time_text")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TimeStepperControl(
                                label = "Hour",
                                valueText = String.format(
                                    Locale.getDefault(),
                                    "%02d",
                                    if (is24Hour) selectedHour else {
                                        val h12 = selectedHour % 12
                                        if (h12 == 0) 12 else h12
                                    }
                                ),
                                onDecrement = { selectedHour = (selectedHour + 23) % 24 },
                                onIncrement = { selectedHour = (selectedHour + 1) % 24 },
                                testTagPrefix = "alarm_hour"
                            )

                            TimeStepperControl(
                                label = "Min",
                                valueText = String.format(Locale.getDefault(), "%02d", selectedMinute),
                                onDecrement = { selectedMinute = (selectedMinute + 59) % 60 },
                                onIncrement = { selectedMinute = (selectedMinute + 1) % 60 },
                                testTagPrefix = "alarm_minute"
                            )

                            if (!is24Hour) {
                                val isPm = selectedHour >= 12
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Period",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedButton(
                                        onClick = { selectedHour = (selectedHour + 12) % 24 },
                                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.5f)),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("alarm_ampm_toggle")
                                    ) {
                                        Text(
                                            text = if (isPm) "PM" else "AM",
                                            color = palette.accent,
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Quick alarm presets
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssistChip(
                        onClick = {
                            val cal = Calendar.getInstance().apply { add(Calendar.MINUTE, 15) }
                            selectedHour = cal.get(Calendar.HOUR_OF_DAY)
                            selectedMinute = cal.get(Calendar.MINUTE)
                        },
                        label = { Text(stringResource(R.string.alarm_preset_15m)) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = palette.highSurface,
                            labelColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.testTag("alarm_preset_15m")
                    )
                    AssistChip(
                        onClick = {
                            val cal = Calendar.getInstance().apply { add(Calendar.MINUTE, 30) }
                            selectedHour = cal.get(Calendar.HOUR_OF_DAY)
                            selectedMinute = cal.get(Calendar.MINUTE)
                        },
                        label = { Text(stringResource(R.string.alarm_preset_30m)) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = palette.highSurface,
                            labelColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.testTag("alarm_preset_30m")
                    )
                    AssistChip(
                        onClick = {
                            selectedHour = 7
                            selectedMinute = 0
                        },
                        label = { Text(stringResource(R.string.alarm_preset_7am)) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = palette.highSurface,
                            labelColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.testTag("alarm_preset_7am")
                    )
                    AssistChip(
                        onClick = {
                            selectedHour = 8
                            selectedMinute = 0
                        },
                        label = { Text(stringResource(R.string.alarm_preset_8am)) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = palette.highSurface,
                            labelColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.testTag("alarm_preset_8am")
                    )
                }

                OutlinedTextField(
                    value = alarmLabel,
                    onValueChange = { alarmLabel = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("alarm_label_input"),
                    placeholder = { Text(stringResource(R.string.alarm_label_hint)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = palette.elevatedSurface,
                        unfocusedContainerColor = palette.elevatedSurface,
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = palette.border
                    )
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = {
                            onSetAlarm(selectedHour, selectedMinute, alarmLabel.takeIf { it.isNotBlank() })
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("alarm_confirm_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.background
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AccessAlarm,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${stringResource(R.string.alarm_action_set)} ($formattedTime)",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            onOpenClockApp()
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("alarm_open_clock_button"),
                        border = BorderStroke(1.dp, palette.border)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.alarm_action_open_clock))
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeStepperControl(
    label: String,
    valueText: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    testTagPrefix: String
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            IconButton(
                onClick = onDecrement,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("${testTagPrefix}_dec")
            ) {
                Icon(
                    imageVector = Icons.Default.Remove,
                    contentDescription = "Decrease $label",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = valueText,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            IconButton(
                onClick = onIncrement,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("${testTagPrefix}_inc")
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Increase $label",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
fun HomeMusicCard(
    heightDp: Float? = null,
    mediaState: MediaPlaybackState,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onOpenMusicApp: () -> Unit,
    onGrantNotificationAccess: () -> Unit,
    preferredMusicApp: LauncherAppInfo? = null,
    onChooseMusicService: () -> Unit = {},
    onMinimize: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalNephoPalette.current
    val accent = if (mediaState.isActive && mediaState.isPlaying) palette.emerald else palette.accent
    val sectionLabel = stringResource(R.string.home_section_music)

    val musicCardShape = RoundedCornerShape(18.dp)
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(musicCardShape)
            .calmingLitBorder(
                accentColor = accent,
                cornerRadius = 18.dp,
                strokeWidth = if (mediaState.isActive && mediaState.isPlaying) 1.35.dp else 1.15.dp,
                intensity = if (mediaState.isActive && mediaState.isPlaying) CalmBorderIntensity.ACTIVE else CalmBorderIntensity.AMBIENT
            )
            .testTag("home_music_card"),
        shape = musicCardShape,
        colors = CardDefaults.cardColors(containerColor = palette.surface)
    ) {
        if (mediaState.isActive) {
            val activeBgModifier = if (palette.isCalmMode) {
                Modifier.background(palette.surface)
            } else {
                Modifier.background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.12f),
                            palette.surface
                        )
                    )
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(activeBgModifier)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
            ) {
                val recordSize = (((heightDp ?: 0f) * 0.5f).coerceIn(150f, 300f)).dp

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenMusicApp)
                            .testTag("music_open_app_area"),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (mediaState.isPlaying) palette.emeraldContainer else palette.highSurface
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.GraphicEq,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = if (mediaState.isPlaying) {
                                            stringResource(R.string.music_now_playing)
                                        } else {
                                            stringResource(R.string.music_paused)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = accent
                                    )
                                }
                            }
                            if (mediaState.appLabel.isNotBlank()) {
                                Text(
                                    text = mediaState.appLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                    }

                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = stringResource(R.string.music_action_open_app),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )

                    IconButton(
                        onClick = onChooseMusicService,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("music_choose_service_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = stringResource(R.string.music_service_choose_desc),
                            tint = palette.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    if (onMinimize != null) {
                        SectionCollapseIconButton(
                            minimized = false,
                            sectionName = sectionLabel,
                            onToggle = onMinimize,
                            testTag = "minimize_section_music"
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onOpenMusicApp),
                    contentAlignment = Alignment.Center
                ) {
                    SpinningRecord(
                        artwork = mediaState.artworkBitmap,
                        contentDescription = stringResource(R.string.music_artwork_desc, mediaState.title),
                        spinning = mediaState.isPlaying,
                        accent = accent,
                        modifier = Modifier.size(recordSize)
                    )
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = mediaState.title.ifBlank { stringResource(R.string.music_idle_title) },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("music_track_title")
                    )
                    if (mediaState.artist.isNotBlank()) {
                        Text(
                            text = mediaState.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("music_track_artist")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onSkipPrevious,
                        enabled = mediaState.canSkipPrevious,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("music_prev_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SkipPrevious,
                            contentDescription = stringResource(R.string.music_action_previous),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = palette.accent,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onTogglePlayPause)
                            .testTag("music_play_pause_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (mediaState.isPlaying) {
                                    Icons.Filled.Pause
                                } else {
                                    Icons.Filled.PlayArrow
                                },
                                contentDescription = if (mediaState.isPlaying) {
                                    stringResource(R.string.music_action_pause)
                                } else {
                                    stringResource(R.string.music_action_play)
                                },
                                tint = palette.background,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onSkipNext,
                        enabled = mediaState.canSkipNext,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("music_next_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SkipNext,
                            contentDescription = stringResource(R.string.music_action_next),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenMusicApp)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag("music_idle_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (preferredMusicApp != null) {
                    AppIconBadge(
                        packageName = preferredMusicApp.packageName,
                        label = preferredMusicApp.label,
                        size = 44.dp
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.highSurface),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MusicNote,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = preferredMusicApp?.label ?: stringResource(R.string.music_idle_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("music_idle_title_text")
                    )
                    Text(
                        text = when {
                            preferredMusicApp != null && mediaState.hasSessionAccess -> {
                                stringResource(R.string.music_service_connected_subtitle, preferredMusicApp.label)
                            }
                            preferredMusicApp != null -> {
                                stringResource(R.string.music_service_connected_need_access, preferredMusicApp.label)
                            }
                            mediaState.hasSessionAccess -> {
                                stringResource(R.string.music_idle_subtitle)
                            }
                            else -> {
                                stringResource(R.string.music_access_needed)
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onChooseMusicService,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("music_choose_service_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = stringResource(R.string.music_service_choose_desc),
                        tint = palette.accent,
                        modifier = Modifier.size(20.dp)
                    )
                }

                if (!mediaState.hasSessionAccess) {
                    IconButton(
                        onClick = onGrantNotificationAccess,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("music_grant_access_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsActive,
                            contentDescription = stringResource(R.string.banner_grant_access),
                            tint = palette.amber
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onOpenMusicApp,
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("music_open_app_button")
                    ) {
                        Text(
                            text = stringResource(R.string.music_action_open_app),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1
                        )
                    }
                }

                if (onMinimize != null) {
                    SectionCollapseIconButton(
                        minimized = false,
                        sectionName = sectionLabel,
                        onToggle = onMinimize,
                        testTag = "minimize_section_music"
                    )
                }
            }
        }
    }
}

/** Angle (degrees) that turns the opposite way, and slower, than the small record. */
@Composable
fun rememberCounterSpinAngle(spinning: Boolean): androidx.compose.runtime.State<Float> {
    val angle = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(spinning) {
        if (!spinning) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            angle.floatValue = (angle.floatValue - (now - last) / 1_000_000_000f * 12f) % 360f
            last = now
        }
    }
    return angle
}

/**
 * Draws grayscale album art zoomed so the rotating square always covers the whole screen,
 * dimmed so the drawers stay readable.
 */
fun Modifier.albumArtBackdrop(
    artwork: ImageBitmap?,
    angle: androidx.compose.runtime.State<Float>,
    alpha: Float = 0.4f,
    colorAmount: Float = 0f
): Modifier = if (artwork == null) this else drawBehind {
    val side = kotlin.math.sqrt(size.width * size.width + size.height * size.height)
    val srcSide = minOf(artwork.width, artwork.height)
    rotate(degrees = angle.value, pivot = center) {
        drawImage(
            image = artwork,
            srcOffset = androidx.compose.ui.unit.IntOffset(
                (artwork.width - srcSide) / 2,
                (artwork.height - srcSide) / 2
            ),
            srcSize = androidx.compose.ui.unit.IntSize(srcSide, srcSide),
            dstOffset = androidx.compose.ui.unit.IntOffset(
                (center.x - side / 2f).toInt(),
                (center.y - side / 2f).toInt()
            ),
            dstSize = androidx.compose.ui.unit.IntSize(side.toInt() + 1, side.toInt() + 1),
            alpha = alpha,
            colorFilter = com.example.ui.theme.albumArtColorFilter(colorAmount)
        )
    }
}

/** Record that spins while music plays; the album art fills the whole disc. */
@Composable
private fun SpinningRecord(
    artwork: ImageBitmap?,
    contentDescription: String,
    spinning: Boolean,
    accent: Color,
    modifier: Modifier = Modifier
) {
    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(spinning) {
        if (!spinning) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            angle = (angle + (now - last) / 1_000_000_000f * 60f) % 360f
            last = now
        }
    }
    Box(
        modifier = modifier
            .graphicsLayer { rotationZ = angle }
            .clip(CircleShape)
            .background(Color(0xFF121212)),
        contentAlignment = Alignment.Center
    ) {
        if (artwork != null) {
            Image(
                bitmap = artwork,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                colorFilter = com.example.ui.theme.albumArtColorFilter(
                    com.example.ui.theme.LocalCalmVisualPrefs.current.albumArtColor
                ),
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Filled.Album,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.fillMaxSize(0.5f)
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            for (i in 1..4) {
                drawCircle(
                    Color.Black.copy(alpha = 0.10f),
                    radius = r * (0.45f + i * 0.12f),
                    style = Stroke(width = 0.8f)
                )
            }
            drawCircle(accent.copy(alpha = 0.45f), radius = r - 1f, style = Stroke(width = 2f))
            drawCircle(Color(0xFF121212), radius = r * 0.06f)
            drawCircle(Color.White.copy(alpha = 0.25f), radius = r * 0.06f, style = Stroke(width = 1f))
        }
    }
}
