package com.example.ui

import android.net.Uri
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AlarmOn
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AlarmAdd
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.PulseNotificationItem
import com.example.ui.theme.AmberSignal
import com.example.ui.theme.AmberSignalContainer
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.CyanPulseContainer
import com.example.ui.theme.HighSurface
import com.example.ui.theme.LocalCalmVisualPrefs
import com.example.ui.theme.LocalNephoPalette
import com.example.ui.theme.MidnightSurface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure partitioning and per-app grouping helper shared by [PulseViewModel] and [StarredDrawerTab]:
 * - Unstarred messages belong in the live Feed.
 * - Starred messages move into the Starred drawer, grouped beneath their source app headings
 *   ordered by most recently starred app first.
 */
internal object InboxPartitioner {
    fun feedItems(allItems: List<PulseNotificationItem>): List<PulseNotificationItem> =
        allItems.filter { !it.isStarred }

    fun starredItems(
        allItems: List<PulseNotificationItem>,
        query: String = ""
    ): List<PulseNotificationItem> {
        val q = query.trim().lowercase()
        return allItems.filter { item ->
            item.isStarred && (
                q.isEmpty() ||
                    item.title.lowercase().contains(q) ||
                    item.body.lowercase().contains(q) ||
                    item.appLabel.lowercase().contains(q)
                )
        }
    }

    fun groupByAppNewestFirst(
        items: List<PulseNotificationItem>
    ): List<Pair<String, List<PulseNotificationItem>>> =
        items
            .groupBy { it.packageName }
            .entries
            .map { (pkg, group) -> pkg to group.sortedByDescending { it.postTime } }
            .sortedByDescending { (_, group) -> group.maxOf { it.postTime } }
}

internal fun extractDisplayHost(rawUrl: String): String {
    val host = runCatching { Uri.parse(rawUrl).host }.getOrNull()
    return if (!host.isNullOrBlank()) {
        host.removePrefix("www.")
    } else {
        rawUrl.removePrefix("https://").removePrefix("http://").substringBefore("/").removePrefix("www.")
    }
}

@Composable
fun StarredDrawerTab(
    starredNotifications: List<PulseNotificationItem>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onOpenThread: (PulseNotificationItem) -> Unit,
    onOpenApp: (PulseNotificationItem) -> Unit,
    onUnstar: (String) -> Unit,
    onSwipeUnstar: (String) -> Unit,
    onSwipeStarBlocked: () -> Unit,
    onOpenReminderDialog: (PulseNotificationItem) -> Unit,
    onOpenUrl: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    onSearchFocusChanged: (Boolean) -> Unit = {}
) {
    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val collapsedGroups = remember { mutableStateMapOf<String, Boolean>() }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("starred_drawer_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        starredDrawerSectionItems(
            starredNotifications = starredNotifications,
            searchQuery = searchQuery,
            timeFormatter = timeFormatter,
            collapsedGroups = collapsedGroups,
            onSearchQueryChange = onSearchQueryChange,
            onOpenThread = onOpenThread,
            onOpenApp = onOpenApp,
            onUnstar = onUnstar,
            onSwipeUnstar = onSwipeUnstar,
            onSwipeStarBlocked = onSwipeStarBlocked,
            onOpenReminderDialog = onOpenReminderDialog,
            onOpenUrl = onOpenUrl,
            onSearchFocusChanged = onSearchFocusChanged
        )
    }
}

fun LazyListScope.starredDrawerSectionItems(
    starredNotifications: List<PulseNotificationItem>,
    searchQuery: String,
    timeFormatter: SimpleDateFormat,
    collapsedGroups: MutableMap<String, Boolean>,
    onSearchQueryChange: (String) -> Unit,
    onOpenThread: (PulseNotificationItem) -> Unit,
    onOpenApp: (PulseNotificationItem) -> Unit,
    onUnstar: (String) -> Unit,
    onSwipeUnstar: (String) -> Unit,
    onSwipeStarBlocked: () -> Unit,
    onOpenReminderDialog: (PulseNotificationItem) -> Unit,
    onOpenUrl: (String) -> Unit = {},
    onSearchFocusChanged: (Boolean) -> Unit = {}
) {
    val appGroups = InboxPartitioner.groupByAppNewestFirst(starredNotifications)

    item(key = "starred_drawer_header") {
        val palette = LocalNephoPalette.current
        val calmPrefs = LocalCalmVisualPrefs.current
        val keyboardController = LocalSoftwareKeyboardController.current
        val focusManager = LocalFocusManager.current
        Column(
            modifier = Modifier.animateItem(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = palette.amber,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (calmPrefs.hideUnreadCounts) {
                            stringResource(R.string.starred_drawer_header)
                        } else {
                            "${starredNotifications.size} Starred Message${if (starredNotifications.size == 1) "" else "s"}"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.amber
                    )
                }
                if (!calmPrefs.hideUnreadCounts && appGroups.isNotEmpty()) {
                    val appCount = appGroups.size
                    Text(
                        text = "$appCount app${if (appCount == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .keepKeyboardOpenArea("starred_search")
                    .onFocusChanged { onSearchFocusChanged(it.isFocused) }
                    .testTag("starred_search_input"),
                placeholder = {
                    Text(
                        text = stringResource(R.string.search_starred_hint),
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = stringResource(R.string.search_starred_hint)
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchQueryChange("") },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("clear_starred_search")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.drawer_clear_search)
                            )
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        focusManager.clearFocus(force = true)
                        keyboardController?.hide()
                    }
                ),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = palette.surface,
                    unfocusedContainerColor = palette.surface,
                    focusedBorderColor = palette.amber,
                    unfocusedBorderColor = palette.border
                )
            )
        }
    }

    if (appGroups.isEmpty()) {
        item(key = "empty_starred") {
            val palette = LocalNephoPalette.current
            val emptyShape = RoundedCornerShape(18.dp)
            Card(
                modifier = Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .clip(emptyShape)
                    .calmingLitBorder(
                        accentColor = palette.amber,
                        cornerRadius = 18.dp,
                        strokeWidth = 1.15.dp,
                        intensity = CalmBorderIntensity.AMBIENT
                    )
                    .testTag("empty_starred_card"),
                shape = emptyShape,
                colors = CardDefaults.cardColors(containerColor = palette.surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(AmberSignalContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = palette.amber,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.starred_empty_title),
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = if (searchQuery.isNotBlank()) {
                            stringResource(R.string.starred_search_empty_subtitle, searchQuery.trim())
                        } else {
                            stringResource(R.string.starred_empty_subtitle)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    } else {
        appGroups.forEach { (packageName, groupItems) ->
            val isCollapsed = collapsedGroups[packageName] == true
            val representative = groupItems.first()
            item(key = "starred_app_group_$packageName") {
                StarredAppGroupHeader(
                    representative = representative,
                    starredCount = groupItems.size,
                    collapsed = isCollapsed,
                    onToggleCollapsed = { collapsedGroups[packageName] = !isCollapsed },
                    onOpenApp = { onOpenApp(representative) },
                    modifier = Modifier.animateItem()
                )
            }
            if (!isCollapsed) {
                items(
                    items = groupItems,
                    key = { "starred_item_${it.key}" }
                ) { item ->
                    StarredSwipeableCard(
                        item = item,
                        timeText = timeFormatter.format(Date(item.postTime)),
                        onOpenThread = { onOpenThread(item) },
                        onOpenApp = { onOpenApp(item) },
                        onUnstar = { onUnstar(item.key) },
                        onSwipeUnstar = { onSwipeUnstar(item.key) },
                        onSwipeStarBlocked = onSwipeStarBlocked,
                        onOpenReminderDialog = { onOpenReminderDialog(item) },
                        onOpenUrl = onOpenUrl,
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }
    }
}

@Composable
private fun StarredAppGroupHeader(
    representative: PulseNotificationItem,
    starredCount: Int,
    collapsed: Boolean,
    onToggleCollapsed: () -> Unit,
    onOpenApp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val app = representative.supportedApp
    val palette = LocalNephoPalette.current
    val calmPrefs = LocalCalmVisualPrefs.current
    val appBorderColor = feedAppColor(representative.packageName)
    val animMs = LocalCalmLightingPhase.current.transitionDurationMs
    val chevronRotation by animateFloatAsState(
        targetValue = if (collapsed) 0f else 180f,
        animationSpec = tween(durationMillis = animMs, easing = FastOutSlowInEasing),
        label = "starred_group_chevron_${representative.packageName}"
    )
    val headerShape = RoundedCornerShape(14.dp)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("starred_app_group_header_${representative.packageName}")
            .clip(headerShape)
            .calmingLitBorder(
                accentColor = appBorderColor,
                cornerRadius = 14.dp,
                strokeWidth = 1.25.dp,
                intensity = CalmBorderIntensity.ACTIVE
            )
            .clickable { onToggleCollapsed() },
        shape = headerShape,
        color = if (palette.isCalmMode) palette.elevatedSurface else HighSurface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { if (collapsed) onToggleCollapsed() else onOpenApp() }
                    .testTag("starred_open_app_${representative.packageName}")
            ) {
                SupportedAppIcon(
                    app = app,
                    packageName = representative.packageName,
                    size = 30.dp,
                    cornerRadius = 8.dp
                )
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = representative.appLabel,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = appBorderColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = stringResource(R.string.action_open_app, representative.appLabel),
                            tint = appBorderColor,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Text(
                        text = if (calmPrefs.hideUnreadCounts) {
                            stringResource(R.string.starred_group_status_quiet)
                        } else {
                            stringResource(R.string.starred_group_count, starredCount)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.amber
                    )
                }
            }

            Icon(
                imageVector = Icons.Default.ExpandMore,
                contentDescription = if (collapsed) {
                    "Expand ${representative.appLabel} starred group"
                } else {
                    "Collapse ${representative.appLabel} starred group"
                },
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(end = 4.dp)
                    .rotate(chevronRotation)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StarredSwipeableCard(
    item: PulseNotificationItem,
    timeText: String,
    onOpenThread: () -> Unit,
    onOpenApp: () -> Unit,
    onUnstar: () -> Unit,
    onSwipeUnstar: () -> Unit,
    onSwipeStarBlocked: () -> Unit,
    onOpenReminderDialog: () -> Unit,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val currentOnSwipeStarBlocked by rememberUpdatedState(onSwipeStarBlocked)
    val currentOnSwipeUnstar by rememberUpdatedState(onSwipeUnstar)

    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { targetValue ->
            when (targetValue) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    currentOnSwipeStarBlocked()
                    false
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    currentOnSwipeUnstar()
                    false
                }
                SwipeToDismissBoxValue.Settled -> true
            }
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier
            .fillMaxWidth()
            .testTag("starred_swipe_box_${item.key}"),
        backgroundContent = {
            val direction = dismissState.dismissDirection
            val isSwipeRight = direction == SwipeToDismissBoxValue.StartToEnd
            val isSwipeLeft = direction == SwipeToDismissBoxValue.EndToStart

            val bgColor = if (isSwipeRight || isSwipeLeft) AmberSignalContainer else MidnightSurface
            val borderColor = if (isSwipeRight || isSwipeLeft) {
                AmberSignal.copy(alpha = 0.45f)
            } else {
                BorderHairline
            }

            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(16.dp),
                color = bgColor,
                border = BorderStroke(1.dp, borderColor)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (isSwipeLeft) Arrangement.End else Arrangement.Start
                ) {
                    if (isSwipeRight) {
                        Icon(
                            imageVector = Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = AmberSignal,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.swipe_label_protected),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = AmberSignal
                        )
                    } else if (isSwipeLeft) {
                        Text(
                            text = stringResource(R.string.swipe_label_unstar),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = AmberSignal
                        )
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Outlined.StarBorder,
                            contentDescription = null,
                            tint = AmberSignal,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    ) {
        StarredNotificationCard(
            item = item,
            timeText = timeText,
            onOpenThread = onOpenThread,
            onOpenApp = onOpenApp,
            onUnstar = onUnstar,
            onOpenReminderDialog = onOpenReminderDialog,
            onOpenUrl = onOpenUrl
        )
    }
}

@Composable
private fun StarredNotificationCard(
    item: PulseNotificationItem,
    timeText: String,
    onOpenThread: () -> Unit,
    onOpenApp: () -> Unit,
    onUnstar: () -> Unit,
    onOpenReminderDialog: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val app = item.supportedApp
    val palette = LocalNephoPalette.current
    val appBorderColor = feedAppColor(item.packageName)
    val cardShape = RoundedCornerShape(16.dp)
    val reminderFormatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .calmingLitBorder(
                accentColor = palette.amber,
                cornerRadius = 16.dp,
                strokeWidth = 1.35.dp,
                intensity = CalmBorderIntensity.ACTIVE
            )
            .testTag("starred_card_${item.key}")
            .clickable { onOpenThread() },
        shape = cardShape,
        colors = CardDefaults.cardColors(containerColor = palette.elevatedSurface)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            SupportedAppIcon(
                app = app,
                packageName = item.packageName,
                size = 96.dp,
                colorFilter = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.35f) }) },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 4.dp, bottom = 4.dp)
                    .alpha(0.12f)
                    .clearAndSetSemantics { }
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.appLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = appBorderColor,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onOpenApp() }
                                .padding(vertical = 4.dp)
                                .testTag("starred_card_open_app_${item.key}")
                        )
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onUnstar,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("starred_unstar_button_${item.key}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = stringResource(R.string.action_unstar_message),
                                tint = palette.amber
                            )
                        }
                        IconButton(
                            onClick = onOpenReminderDialog,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("starred_remind_button_${item.key}")
                        ) {
                            Icon(
                                imageVector = if (item.reminderAt != null) Icons.Filled.AlarmOn else Icons.Outlined.AlarmAdd,
                                contentDescription = stringResource(R.string.action_set_reminder),
                                tint = if (item.reminderAt != null) CyanPulse else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = timeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (item.reminderAt != null) {
                    val notePart = item.reminderNote?.let { " • $it" }.orEmpty()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = CyanPulseContainer,
                            modifier = Modifier
                                .clickable { onOpenReminderDialog() }
                                .testTag("starred_reminder_badge_${item.key}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AlarmOn,
                                    contentDescription = null,
                                    tint = CyanPulse,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Reminder: ${reminderFormatter.format(Date(item.reminderAt))}$notePart",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CyanPulse,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Text(
                    text = item.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )

                val mediaPreview = item.imageUri ?: item.imageUrls.firstOrNull()
                if (mediaPreview != null) {
                    NotificationMediaImage(
                        source = mediaPreview,
                        contentDescription = "Image from ${item.appLabel}",
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("starred_card_media_${item.key}"),
                        maxHeight = 180.dp
                    )
                }

                if (item.urls.isNotEmpty()) {
                    val primaryUrl = item.urls.first()
                    val host = extractDisplayHost(primaryUrl)
                    AssistChip(
                        onClick = { onOpenUrl(primaryUrl) },
                        label = {
                            Text(
                                text = if (item.urls.size == 1) {
                                    stringResource(R.string.card_open_link_single, host)
                                } else {
                                    stringResource(R.string.card_open_links_count, item.urls.size - 1)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Link,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = CyanPulse
                            )
                        },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = CyanPulseContainer.copy(alpha = 0.5f),
                            labelColor = CyanPulse
                        ),
                        modifier = Modifier.testTag("starred_card_links_chip_${item.key}")
                    )
                }
            }
        }
    }
}
