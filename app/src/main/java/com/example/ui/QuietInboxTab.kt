package com.example.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.NotificationsPaused
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.PulseNotificationItem
import com.example.ui.theme.LocalNephoPalette
import java.text.SimpleDateFormat
import java.util.Date

/**
 * Completely separate Quiet Inbox tab for non-priority messages.
 * Displays zero "messages are waiting" notices, zero counts before checking, and zero promotion.
 * Users can check non-priority messages strictly at their own leisure by pulling down or tapping Check.
 */
fun LazyListScope.quietInboxSectionItems(
    quietNotifications: List<PulseNotificationItem>,
    timeFormatter: SimpleDateFormat,
    collapsedGroups: MutableMap<String, Boolean>,
    isChecking: Boolean,
    onCheckQuietMessages: () -> Unit,
    onOpenThread: (PulseNotificationItem) -> Unit,
    onOpenApp: (PulseNotificationItem) -> Unit,
    onToggleStar: (String) -> Unit,
    onSwipeToggleStar: (String) -> Unit,
    onSwipeDismissItem: (String) -> Unit,
    onSwipeStarBlocked: () -> Unit,
    onMarkGroupRead: (packageName: String, appLabel: String) -> Unit,
    onClearGroup: (packageName: String, appLabel: String) -> Unit,
    onOpenReminderDialog: (PulseNotificationItem) -> Unit,
    onDismissItem: (String) -> Unit,
    onOpenUrl: (String) -> Unit = {}
) {
    item(key = "quiet_inbox_bar") {
        QuietInboxControlBar(
            isChecking = isChecking,
            onCheckMessages = onCheckQuietMessages,
            modifier = Modifier.animateItem()
        )
    }

    if (quietNotifications.isEmpty()) {
        item(key = "quiet_inbox_empty") {
            QuietInboxEmptyCard(modifier = Modifier.animateItem())
        }
    } else {
        val appGroups = quietNotifications
            .groupBy { it.packageName }
            .entries
            .sortedByDescending { entry -> entry.value.maxOf { it.postTime } }

        appGroups.forEach { (packageName, groupItems) ->
            val isCollapsed = collapsedGroups[packageName] == true
            val representative = groupItems.first()
            val unreadCount = groupItems.count { !it.isRead }
            val unstarredCount = groupItems.count { !it.isStarred }
            item(key = "quiet_app_group_$packageName") {
                AppGroupHeader(
                    representative = representative,
                    totalCount = groupItems.size,
                    unreadCount = unreadCount,
                    unstarredCount = unstarredCount,
                    collapsed = isCollapsed,
                    onToggleCollapsed = { collapsedGroups[packageName] = !isCollapsed },
                    onOpenApp = { onOpenApp(representative) },
                    onMarkGroupRead = { onMarkGroupRead(packageName, representative.appLabel) },
                    onClearGroup = { onClearGroup(packageName, representative.appLabel) },
                    modifier = Modifier.animateItem()
                )
            }
            if (!isCollapsed) {
                items(items = groupItems, key = { "quiet_${it.key}" }) { item ->
                    SwipeableNotificationCard(
                        item = item,
                        timeText = timeFormatter.format(Date(item.postTime)),
                        isPriority = false,
                        onOpenThread = { onOpenThread(item) },
                        onOpenApp = { onOpenApp(item) },
                        onToggleStar = { onToggleStar(item.key) },
                        onSwipeToggleStar = { onSwipeToggleStar(item.key) },
                        onSwipeDismiss = { onSwipeDismissItem(item.key) },
                        onSwipeStarBlocked = onSwipeStarBlocked,
                        onOpenReminderDialog = { onOpenReminderDialog(item) },
                        onDismiss = { onDismissItem(item.key) },
                        onOpenUrl = onOpenUrl,
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }
    }
}

@Composable
private fun QuietInboxControlBar(
    isChecking: Boolean,
    onCheckMessages: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalNephoPalette.current
    val barShape = RoundedCornerShape(16.dp)

    Surface(
        shape = barShape,
        color = palette.surface,
        modifier = modifier
            .fillMaxWidth()
            .clip(barShape)
            .calmingLitBorder(
                accentColor = palette.accent,
                cornerRadius = 16.dp,
                strokeWidth = 1.dp,
                intensity = CalmBorderIntensity.SUBTLE
            )
            .testTag("quiet_inbox_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = palette.elevatedSurface,
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.NotificationsPaused,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(R.string.quiet_inbox_title),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.quiet_inbox_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = palette.accentContainer,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .calmingLitBorder(
                        accentColor = palette.accent,
                        cornerRadius = 10.dp,
                        strokeWidth = 1.dp,
                        intensity = CalmBorderIntensity.SUBTLE
                    )
                    .clickable(enabled = !isChecking, onClick = onCheckMessages)
                    .testTag("quiet_pull_messages_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (isChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = palette.accent
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = if (isChecking) {
                            stringResource(R.string.quiet_inbox_checking)
                        } else {
                            stringResource(R.string.quiet_inbox_check_action)
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.accent
                    )
                }
            }
        }
    }
}

@Composable
private fun QuietInboxEmptyCard(modifier: Modifier = Modifier) {
    val palette = LocalNephoPalette.current
    val cardShape = RoundedCornerShape(18.dp)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .calmingLitBorder(
                accentColor = palette.accent,
                cornerRadius = 18.dp,
                strokeWidth = 1.dp,
                intensity = CalmBorderIntensity.SUBTLE
            )
            .testTag("quiet_empty_card"),
        shape = cardShape,
        colors = CardDefaults.cardColors(containerColor = palette.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(R.string.quiet_inbox_empty_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.quiet_inbox_empty_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
