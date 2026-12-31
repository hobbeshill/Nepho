package com.example.ui

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.launcher.CalendarScheduleProvider
import com.example.launcher.CalendarScheduleState
import com.example.launcher.MediaPlaybackState
import com.example.launcher.WeatherUiState
import com.example.ui.theme.LocalCalmVisualPrefs
import com.example.ui.theme.LocalNephoPalette
import com.example.ui.theme.NephoPalette
import com.example.ui.theme.SpaceGroteskFontFamily
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SectionCollapseIconButton(
    minimized: Boolean,
    sectionName: String,
    onToggle: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    IconButton(
        onClick = onToggle,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    ) {
        Icon(
            imageVector = if (minimized) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
            contentDescription = if (minimized) {
                stringResource(R.string.home_section_expand, sectionName)
            } else {
                stringResource(R.string.home_section_minimize, sectionName)
            },
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Immutable
data class CalmBlueLightingState(
    val active: Boolean,
    val breath: Float,
    val sweepPhase: Float,
    val headingColor: Color,
    val borderColor: Color,
    val containerColor: Color,
    val textShadow: Shadow?
)

@Composable
fun rememberCalmBlueLightingState(active: Boolean): CalmBlueLightingState {
    val palette = LocalNephoPalette.current
    if (!active) {
        return CalmBlueLightingState(
            active = false,
            breath = 0.55f,
            sweepPhase = 0.08f,
            headingColor = MaterialTheme.colorScheme.onSurface,
            borderColor = palette.border,
            containerColor = palette.surface,
            textShadow = null
        )
    }

    val headingColor = lerp(palette.calmBlue, palette.calmBlueBright, 0.55f)
    val borderColor = lerp(
        palette.calmBlue.copy(alpha = 0.28f),
        palette.calmBlueBright.copy(alpha = 0.62f),
        0.55f
    )
    val containerColor = lerp(
        palette.surface,
        palette.calmBlueSurface,
        0.55f
    )
    val textShadow = Shadow(
        color = palette.calmBlue.copy(alpha = 0.36f),
        offset = Offset.Zero,
        blurRadius = 14f
    )

    return CalmBlueLightingState(
        active = true,
        breath = 0.55f,
        sweepPhase = 0.08f,
        headingColor = headingColor,
        borderColor = borderColor,
        containerColor = containerColor,
        textShadow = textShadow
    )
}

fun Modifier.calmBlueLightingBackdrop(
    lighting: CalmBlueLightingState,
    palette: NephoPalette
): Modifier = composed {
    if (!lighting.active || LocalCalmVisualPrefs.current.gameBoyMode) return@composed this
    val sharedPhase = LocalCalmLightingPhase.current
    this.drawBehind {
        if (size.width <= 0f || size.height <= 0f) return@drawBehind
        val breath = sharedPhase.breath.coerceIn(0f, 1f)
        val sweepPhase = -0.35f + sharedPhase.sweep.coerceIn(0f, 1f) * 1.70f
        val scale = sharedPhase.glowScale.coerceIn(0.55f, 1.5f)
        // Soft ambient breathing wash
        drawRect(
            color = palette.calmBlueDeep.copy(alpha = ((0.14f + breath * 0.18f) * scale).coerceIn(0f, 0.42f))
        )
        // Slow drifting calming blue light wave
        val centerX = sweepPhase * size.width
        val halfBand = size.width * 0.44f
        val startX = centerX - halfBand
        val endX = centerX + halfBand
        drawRect(
            brush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0.0f to Color.Transparent,
                    0.35f to palette.calmBlue.copy(alpha = ((0.12f + breath * 0.09f) * scale).coerceIn(0f, 0.32f)),
                    0.50f to palette.calmBlueBright.copy(alpha = ((0.20f + breath * 0.12f) * scale).coerceIn(0f, 0.44f)),
                    0.65f to palette.calmBlue.copy(alpha = ((0.12f + breath * 0.09f) * scale).coerceIn(0f, 0.32f)),
                    1.0f to Color.Transparent
                ),
                startX = startX,
                endX = endX
            )
        )
    }
}

/**
 * Pure helper determining whether the calm Priority waiting animation should be active
 * on the Inbox button. Driven strictly by unread Priority count (never by Quiet items).
 */
internal fun isPriorityInboxWaitingAnimationActive(unreadPriorityCount: Int): Boolean =
    unreadPriorityCount > 0

/**
 * Noticeable yet deeply serene breathing emerald aura with a slow sweeping emerald-mint
 * light wave across the Inbox button whenever an unread Priority message is waiting.
 * Powered by [LocalCalmLightingPhase] so it stays smooth on real devices at any animator scale.
 */
fun Modifier.priorityEmeraldWaveBackdrop(
    active: Boolean,
    palette: NephoPalette
): Modifier = composed {
    if (!active || LocalCalmVisualPrefs.current.gameBoyMode) return@composed this
    val sharedPhase = LocalCalmLightingPhase.current
    this.drawBehind {
        if (size.width <= 0f || size.height <= 0f) return@drawBehind
        val breath = sharedPhase.breath.coerceIn(0f, 1f)
        val sweepNorm = sharedPhase.sweep.coerceIn(0f, 1f)
        val scale = sharedPhase.glowScale.coerceIn(0.60f, 1.50f)

        val mintHighlight = lerp(palette.emerald, palette.calmBlueBright, 0.34f)

        // 1. Soft rhythmic breathing emerald ambient wash across the whole button
        drawRect(
            color = palette.emerald.copy(
                alpha = ((0.11f + breath * 0.16f) * scale).coerceIn(0f, 0.36f)
            )
        )

        // 2. Gentle warm-emerald radial bloom anchored behind the Inbox icon on the left
        val iconCenter = Offset(x = 24.dp.toPx().coerceAtMost(size.width * 0.25f), y = size.height * 0.5f)
        val bloomRadius = (size.height * (1.25f + 0.35f * breath)).coerceAtLeast(36f)
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to mintHighlight.copy(alpha = ((0.28f + breath * 0.18f) * scale).coerceIn(0f, 0.52f)),
                    0.55f to palette.emerald.copy(alpha = ((0.12f + breath * 0.08f) * scale).coerceIn(0f, 0.28f)),
                    1.0f to Color.Transparent
                ),
                center = iconCenter,
                radius = bloomRadius
            ),
            radius = bloomRadius,
            center = iconCenter
        )

        // 3. Slow sweeping luminous emerald-mint light wave gliding left-to-right
        val sweepPos = -0.35f + sweepNorm * 1.70f
        val centerX = sweepPos * size.width
        val halfBand = size.width * 0.42f
        drawRect(
            brush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0.0f to Color.Transparent,
                    0.28f to palette.emerald.copy(alpha = ((0.12f + breath * 0.10f) * scale).coerceIn(0f, 0.32f)),
                    0.50f to mintHighlight.copy(alpha = ((0.28f + breath * 0.16f) * scale).coerceIn(0f, 0.54f)),
                    0.72f to palette.emerald.copy(alpha = ((0.12f + breath * 0.10f) * scale).coerceIn(0f, 0.32f)),
                    1.0f to Color.Transparent
                ),
                startX = centerX - halfBand,
                endX = centerX + halfBand
            )
        )
    }
}

@Composable
internal fun MinimizedSectionContainer(
    icon: ImageVector,
    testTag: String,
    onExpand: () -> Unit,
    content: @Composable () -> Unit,
    trailingAction: @Composable (() -> Unit)? = null,
    iconTint: Color? = null,
    containerColor: Color? = null,
    borderAccentColor: Color? = null,
    borderIntensity: CalmBorderIntensity = CalmBorderIntensity.AMBIENT,
    borderExtraGlowBoost: Float = 0f,
    backdropModifier: Modifier = Modifier,
    leadingIconContent: (@Composable () -> Unit)? = null,
    borderStrokeOverride: androidx.compose.ui.unit.Dp? = null
) {
    val palette = LocalNephoPalette.current
    val resolvedAccent = borderAccentColor ?: palette.accent
    val shape = RoundedCornerShape(16.dp)
    Surface(
        shape = shape,
        color = containerColor ?: palette.surface,
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(shape)
            .calmingLitBorder(
                accentColor = resolvedAccent,
                cornerRadius = 16.dp,
                strokeWidth = borderStrokeOverride
                    ?: if (borderIntensity == CalmBorderIntensity.ACTIVE) 1.55.dp else 1.1.dp,
                intensity = borderIntensity,
                extraGlowBoost = borderExtraGlowBoost
            )
            .clickable(onClick = onExpand)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(backdropModifier)
                .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (leadingIconContent != null) {
                leadingIconContent()
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint ?: palette.accent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                content()
            }
            if (trailingAction != null) {
                trailingAction()
            }
            Icon(
                imageVector = Icons.Default.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(20.dp)
            )
        }
    }
}

@Composable
fun MinimizedClockBar(
    weatherState: WeatherUiState,
    onExpand: () -> Unit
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
        SimpleDateFormat(if (is24Hour) "HH:mm" else "h:mm a", Locale.getDefault())
    }
    val dateFmt = remember { SimpleDateFormat("EEE, MMM d", Locale.getDefault()) }
    val nowDate = Date(nowMillis)

    MinimizedSectionContainer(
        icon = Icons.Filled.AccessTime,
        testTag = "minimized_section_clock",
        onExpand = onExpand,
        content = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = timeFmt.format(nowDate),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1
                )
                Text(
                    text = dateFmt.format(nowDate),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (weatherState.hasWeatherData) {
                    Text(
                        text = "• ${weatherState.displayTemp}${weatherState.unitSuffix}",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accent,
                        maxLines = 1
                    )
                }
            }
        }
    )
}

@Composable
fun MinimizedMusicBar(
    mediaState: MediaPlaybackState,
    onTogglePlayPause: () -> Unit,
    onExpand: () -> Unit
) {
    val palette = LocalNephoPalette.current
    MinimizedSectionContainer(
        icon = Icons.Filled.MusicNote,
        testTag = "minimized_section_music",
        onExpand = onExpand,
        content = {
            val label = if (mediaState.isActive) {
                val track = mediaState.title.ifBlank { stringResource(R.string.music_idle_title) }
                if (mediaState.artist.isNotBlank()) "$track • ${mediaState.artist}" else track
            } else {
                stringResource(R.string.minimized_music_idle)
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (mediaState.isActive) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        trailingAction = if (mediaState.isActive) {
            {
                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("minimized_music_play_pause")
                ) {
                    Icon(
                        imageVector = if (mediaState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (mediaState.isPlaying) {
                            stringResource(R.string.music_action_pause)
                        } else {
                            stringResource(R.string.music_action_play)
                        },
                        tint = palette.accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        } else {
            null
        }
    )
}

@Composable
fun MinimizedCalendarBar(
    scheduleState: CalendarScheduleState,
    onExpand: () -> Unit
) {
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    val allDayLabel = stringResource(R.string.calendar_all_day)
    val nextEvent = remember(scheduleState.days) {
        scheduleState.days.firstOrNull { it.events.isNotEmpty() }?.let { day ->
            day.dayTitle to day.events.first()
        }
    }

    MinimizedSectionContainer(
        icon = Icons.Filled.CalendarMonth,
        testTag = "minimized_section_calendar",
        onExpand = onExpand,
        content = {
            val summary = when {
                !scheduleState.hasPermission -> stringResource(R.string.minimized_calendar_connect)
                nextEvent != null -> {
                    val (dayTitle, event) = nextEvent
                    val timeText = CalendarScheduleProvider.formatEventTimeRange(
                        event = event,
                        is24Hour = is24Hour,
                        allDayLabel = allDayLabel
                    )
                    "$dayTitle • ${event.title} ($timeText)"
                }
                else -> stringResource(R.string.minimized_calendar_clear)
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = if (nextEvent != null) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    )
}

@Composable
fun MinimizedInboxBar(
    unreadCount: Int,
    starredCount: Int = 0,
    onExpand: () -> Unit,
    totalInboxCount: Int = unreadCount,
    priorityShieldActive: Boolean = false
) {
    val calmPrefs = LocalCalmVisualPrefs.current
    val palette = LocalNephoPalette.current
    val sharedPhase = LocalCalmLightingPhase.current
    val hasPriorityWaiting = isPriorityInboxWaitingAnimationActive(unreadCount)
    val hasReviewedItems = !hasPriorityWaiting && totalInboxCount > 0
    val lighting = rememberCalmBlueLightingState(active = hasReviewedItems)

    val emeraldHeading = lerp(palette.emerald, palette.calmBlueBright, 0.24f)
    val emeraldShadow = Shadow(
        color = palette.emerald.copy(alpha = 0.45f),
        offset = Offset.Zero,
        blurRadius = 16f
    )
    val priorityContainer = lerp(palette.surface, palette.emerald, 0.08f)

    MinimizedSectionContainer(
        icon = if (priorityShieldActive) Icons.Filled.Shield else Icons.Filled.DynamicFeed,
        testTag = "minimized_section_inbox",
        onExpand = onExpand,
        iconTint = when {
            hasPriorityWaiting -> emeraldHeading
            hasReviewedItems -> lighting.headingColor
            else -> palette.accent
        },
        containerColor = when {
            hasPriorityWaiting -> priorityContainer
            hasReviewedItems -> lighting.containerColor
            else -> palette.surface
        },
        borderAccentColor = when {
            hasPriorityWaiting -> palette.emerald
            hasReviewedItems -> palette.calmBlue
            else -> palette.accent
        },
        borderIntensity = if (hasPriorityWaiting || hasReviewedItems) {
            CalmBorderIntensity.ACTIVE
        } else {
            CalmBorderIntensity.AMBIENT
        },
        borderExtraGlowBoost = if (hasPriorityWaiting) 0.45f + 0.45f * sharedPhase.breath else 0f,
        backdropModifier = when {
            hasPriorityWaiting -> Modifier.priorityEmeraldWaveBackdrop(active = true, palette = palette)
            hasReviewedItems -> Modifier.calmBlueLightingBackdrop(lighting, palette)
            else -> Modifier
        },
        leadingIconContent = if (hasPriorityWaiting) {
            {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .drawBehind {
                            val b = sharedPhase.breath.coerceIn(0f, 1f)
                            val radius = (size.minDimension * (0.46f + 0.14f * b))
                            drawCircle(
                                color = palette.emerald.copy(alpha = 0.18f + 0.20f * b),
                                radius = radius
                            )
                        }
                        .testTag("minimized_inbox_priority_glow"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (priorityShieldActive) Icons.Filled.Shield else Icons.Filled.DynamicFeed,
                        contentDescription = null,
                        tint = emeraldHeading,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        } else {
            null
        },
        content = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.minimized_inbox_label),
                    style = when {
                        hasPriorityWaiting -> MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            shadow = emeraldShadow
                        )
                        hasReviewedItems -> MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            shadow = lighting.textShadow
                        )
                        else -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    },
                    color = when {
                        hasPriorityWaiting -> emeraldHeading
                        hasReviewedItems -> lighting.headingColor
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.testTag("minimized_inbox_heading")
                )
                if (calmPrefs.hideUnreadCounts) {
                    if (hasPriorityWaiting) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(emeraldHeading)
                                .testTag("minimized_inbox_quiet_dot")
                        )
                        Text(
                            text = if (priorityShieldActive) {
                                stringResource(R.string.minimized_inbox_priority_waiting)
                            } else {
                                stringResource(R.string.calm_inbox_new_activity)
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = emeraldHeading.copy(alpha = 0.92f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("minimized_inbox_status")
                        )
                    } else if (totalInboxCount > 0) {
                        Text(
                            text = stringResource(R.string.calm_inbox_reviewed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("minimized_inbox_status")
                        )
                    } else {
                        Text(
                            text = if (priorityShieldActive) {
                                stringResource(R.string.minimized_inbox_shield_quiet)
                            } else {
                                stringResource(R.string.calm_inbox_caught_up)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("minimized_inbox_status")
                        )
                    }
                } else {
                    val parts = buildList {
                        if (hasPriorityWaiting) {
                            add(
                                if (priorityShieldActive) {
                                    stringResource(R.string.minimized_inbox_priority_waiting_count, unreadCount)
                                } else {
                                    "$unreadCount unread"
                                }
                            )
                        } else if (totalInboxCount > 0) {
                            add("$totalInboxCount alert${if (totalInboxCount == 1) "" else "s"}")
                        }
                        if (starredCount > 0) add("$starredCount starred")
                    }
                    Text(
                        text = if (parts.isNotEmpty()) {
                            parts.joinToString(" • ")
                        } else if (priorityShieldActive) {
                            stringResource(R.string.minimized_inbox_shield_quiet)
                        } else {
                            stringResource(R.string.calm_inbox_caught_up)
                        },
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = if (hasPriorityWaiting) FontWeight.Medium else FontWeight.Normal
                        ),
                        color = if (hasPriorityWaiting) emeraldHeading.copy(alpha = 0.92f) else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("minimized_inbox_status")
                    )
                }
            }
        }
    )
}

@Composable
fun MinimizedAppDrawerBar(
    totalInstalledCount: Int,
    onExpand: () -> Unit,
    onQuickSearch: () -> Unit
) {
    val calmPrefs = LocalCalmVisualPrefs.current
    val palette = LocalNephoPalette.current

    MinimizedSectionContainer(
        icon = Icons.Filled.Apps,
        testTag = "minimized_section_apps",
        onExpand = onExpand,
        content = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.minimized_apps_label),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!calmPrefs.hideUnreadCounts && totalInstalledCount > 0) {
                    Text(
                        text = stringResource(R.string.drawer_app_count, totalInstalledCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        },
        trailingAction = {
            IconButton(
                onClick = onQuickSearch,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("minimized_apps_search_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = stringResource(R.string.minimized_apps_search_desc),
                    tint = palette.accent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    )
}
