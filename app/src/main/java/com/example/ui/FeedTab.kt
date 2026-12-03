package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.AlarmOn
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AlarmAdd
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.PriorityShieldPolicy
import com.example.data.PriorityShieldPrefs
import com.example.data.PulseNotificationItem
import com.example.data.SupportedApp
import com.example.ui.theme.AmberSignal
import com.example.ui.theme.AmberSignalContainer
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorContainer
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.CyanPulseContainer
import com.example.ui.theme.ElevatedSurface
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.HighSurface
import com.example.ui.theme.LocalCalmVisualPrefs
import com.example.ui.theme.LocalNephoPalette
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.MutedBorderFallbackPalette
import com.example.ui.theme.MutedBorderGmail
import com.example.ui.theme.MutedBorderGroupMe
import com.example.ui.theme.MutedBorderMessages
import com.example.ui.theme.MutedBorderOutlook
import com.example.ui.theme.MutedBorderTeamSnap
import com.example.ui.theme.MutedBorderTwitter
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun feedAppColor(packageName: String): Color =
    when (SupportedApp.fromPackageName(packageName)) {
        SupportedApp.OUTLOOK -> MutedBorderOutlook
        SupportedApp.GMAIL -> MutedBorderGmail
        SupportedApp.GROUPME -> MutedBorderGroupMe
        SupportedApp.TEAMSNAP -> MutedBorderTeamSnap
        SupportedApp.MESSAGES -> MutedBorderMessages
        SupportedApp.TWITTER -> MutedBorderTwitter
        SupportedApp.OTHER -> MutedBorderFallbackPalette[
            Math.floorMod(packageName.hashCode(), MutedBorderFallbackPalette.size)
        ]
    }

@Composable
fun FeedTab(
    notifications: List<PulseNotificationItem>,
    selectedAppFilter: SupportedApp?,
    unreadOnly: Boolean,
    hasLinksOnly: Boolean,
    bannerDismissed: Boolean,
    hasNotificationPermission: Boolean,
    isNotificationAccessGranted: Boolean,
    onSelectAppFilter: (SupportedApp?) -> Unit,
    onToggleUnreadOnly: () -> Unit,
    onToggleHasLinksOnly: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenNotificationAccessSettings: () -> Unit,
    onOpenShadePreferences: () -> Unit,
    onDismissBanner: () -> Unit,
    onOpenThread: (PulseNotificationItem) -> Unit,
    onOpenApp: (PulseNotificationItem) -> Unit,
    onOpenSelectedApp: (SupportedApp) -> Unit,
    onToggleStar: (String) -> Unit,
    onSwipeToggleStar: (String) -> Unit,
    onSwipeDismissItem: (String) -> Unit,
    onSwipeStarBlocked: () -> Unit,
    onMarkGroupRead: (packageName: String, appLabel: String) -> Unit,
    onClearGroup: (packageName: String, appLabel: String) -> Unit,
    onOpenReminderDialog: (PulseNotificationItem) -> Unit,
    onDismissItem: (String) -> Unit,
    onOpenUrl: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    initialFiltersExpanded: Boolean = true,
    priorityShieldPrefs: PriorityShieldPrefs = PriorityShieldPrefs(enabled = false),
    heldWaitingCount: Int = 0,
    isPullingMessages: Boolean = false,
    onPullMessages: () -> Unit = {},
    onOpenPriorityDialog: () -> Unit = {}
) {
    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val collapsedGroups = remember { mutableStateMapOf<String, Boolean>() }
    var filtersExpanded by rememberSaveable { mutableStateOf(initialFiltersExpanded) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("feed_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        feedSectionItems(
            notifications = notifications,
            selectedAppFilter = selectedAppFilter,
            unreadOnly = unreadOnly,
            hasLinksOnly = hasLinksOnly,
            bannerDismissed = bannerDismissed,
            hasNotificationPermission = hasNotificationPermission,
            isNotificationAccessGranted = isNotificationAccessGranted,
            timeFormatter = timeFormatter,
            collapsedGroups = collapsedGroups,
            onSelectAppFilter = onSelectAppFilter,
            onToggleUnreadOnly = onToggleUnreadOnly,
            onToggleHasLinksOnly = onToggleHasLinksOnly,
            onRequestNotificationPermission = onRequestNotificationPermission,
            onOpenNotificationAccessSettings = onOpenNotificationAccessSettings,
            onOpenShadePreferences = onOpenShadePreferences,
            onDismissBanner = onDismissBanner,
            onOpenThread = onOpenThread,
            onOpenApp = onOpenApp,
            onOpenSelectedApp = onOpenSelectedApp,
            onToggleStar = onToggleStar,
            onSwipeToggleStar = onSwipeToggleStar,
            onSwipeDismissItem = onSwipeDismissItem,
            onSwipeStarBlocked = onSwipeStarBlocked,
            onMarkGroupRead = onMarkGroupRead,
            onClearGroup = onClearGroup,
            onOpenReminderDialog = onOpenReminderDialog,
            onDismissItem = onDismissItem,
            onOpenUrl = onOpenUrl,
            filtersExpanded = filtersExpanded,
            onToggleFiltersExpanded = { filtersExpanded = !filtersExpanded },
            onClearAllFilters = {
                if (selectedAppFilter != null) onSelectAppFilter(null)
                if (unreadOnly) onToggleUnreadOnly()
                if (hasLinksOnly) onToggleHasLinksOnly()
            },
            priorityShieldPrefs = priorityShieldPrefs,
            heldWaitingCount = heldWaitingCount,
            isPullingMessages = isPullingMessages,
            onPullMessages = onPullMessages,
            onOpenPriorityDialog = onOpenPriorityDialog
        )
    }
}

fun LazyListScope.feedSectionItems(
    notifications: List<PulseNotificationItem>,
    selectedAppFilter: SupportedApp?,
    unreadOnly: Boolean,
    hasLinksOnly: Boolean,
    bannerDismissed: Boolean,
    hasNotificationPermission: Boolean,
    isNotificationAccessGranted: Boolean,
    timeFormatter: SimpleDateFormat,
    collapsedGroups: MutableMap<String, Boolean>,
    onSelectAppFilter: (SupportedApp?) -> Unit,
    onToggleUnreadOnly: () -> Unit,
    onToggleHasLinksOnly: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenNotificationAccessSettings: () -> Unit,
    onOpenShadePreferences: () -> Unit,
    onDismissBanner: () -> Unit,
    onOpenThread: (PulseNotificationItem) -> Unit,
    onOpenApp: (PulseNotificationItem) -> Unit,
    onOpenSelectedApp: (SupportedApp) -> Unit,
    onToggleStar: (String) -> Unit,
    onSwipeToggleStar: (String) -> Unit,
    onSwipeDismissItem: (String) -> Unit,
    onSwipeStarBlocked: () -> Unit,
    onMarkGroupRead: (packageName: String, appLabel: String) -> Unit,
    onClearGroup: (packageName: String, appLabel: String) -> Unit,
    onOpenReminderDialog: (PulseNotificationItem) -> Unit,
    onDismissItem: (String) -> Unit,
    onOpenUrl: (String) -> Unit = {},
    filtersExpanded: Boolean = true,
    onToggleFiltersExpanded: () -> Unit = {},
    onClearAllFilters: () -> Unit = {},
    showSoothingQuotesWhenEmpty: Boolean = true,
    priorityShieldPrefs: PriorityShieldPrefs = PriorityShieldPrefs(enabled = false),
    heldWaitingCount: Int = 0,
    isPullingMessages: Boolean = false,
    onPullMessages: () -> Unit = {},
    onOpenPriorityDialog: () -> Unit = {},
    onStartMeditation: (() -> Unit)? = null
) {
        if (!isNotificationAccessGranted || !bannerDismissed) {
            item(key = "onboarding_banner") {
                OnboardingIntakeBanner(
                    isNotificationAccessGranted = isNotificationAccessGranted,
                    hasNotificationPermission = hasNotificationPermission,
                    onGrantNotificationAccess = onOpenNotificationAccessSettings,
                    onOpenShadePreferences = onOpenShadePreferences,
                    onEnableLocalAlerts = onRequestNotificationPermission,
                    onDismiss = onDismissBanner
                )
            }
        }

        if (notifications.isNotEmpty()) {
            // Group all notifications from the same app together, newest group first
            val appGroups = notifications
                .groupBy { it.packageName }
                .entries
                .sortedByDescending { entry -> entry.value.maxOf { it.postTime } }

            appGroups.forEach { (packageName, groupItems) ->
                val isCollapsed = collapsedGroups[packageName] == true
                val representative = groupItems.first()
                val unreadCount = groupItems.count { !it.isRead }
                val unstarredCount = groupItems.count { !it.isStarred }
                item(key = "app_group_$packageName") {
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
                    fun emitCards(cardItems: List<PulseNotificationItem>) {
                        items(items = cardItems, key = { it.key }) { item ->
                            SwipeableNotificationCard(
                                item = item,
                                timeText = timeFormatter.format(Date(item.postTime)),
                                isPriority = PriorityShieldPolicy.isPriorityItem(item, priorityShieldPrefs),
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

                    // When one app reports multiple source accounts, sub-group its
                    // messages by account under the main app heading.
                    val distinctAccounts = groupItems
                        .mapNotNull { it.account?.takeIf(String::isNotBlank) }
                        .distinct()
                    if (distinctAccounts.size > 1) {
                        val accountGroups = groupItems
                            .groupBy { it.account?.takeIf(String::isNotBlank).orEmpty() }
                            .entries
                            .sortedByDescending { entry -> entry.value.maxOf { it.postTime } }
                        accountGroups.forEach { (account, accountItems) ->
                            item(key = "account_header_${packageName}_$account") {
                                AccountSubHeader(
                                    account = account,
                                    appColor = feedAppColor(packageName),
                                    messageCount = accountItems.size,
                                    modifier = Modifier.animateItem()
                                )
                            }
                            emitCards(accountItems)
                        }
                    } else {
                        emitCards(groupItems)
                    }
                }
            }
        } else if (selectedAppFilter == null && !unreadOnly && !hasLinksOnly && isNotificationAccessGranted && showSoothingQuotesWhenEmpty) {
            item(key = "empty_inbox_soothing_quote") {
                SoothingQuotesCard(
                    modifier = Modifier.animateItem(),
                    onStartMeditation = onStartMeditation
                )
            }
        }
}

@Composable
private fun OnboardingIntakeBanner(
    isNotificationAccessGranted: Boolean,
    hasNotificationPermission: Boolean,
    onGrantNotificationAccess: () -> Unit,
    onOpenShadePreferences: () -> Unit,
    onEnableLocalAlerts: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = if (isNotificationAccessGranted) EmeraldOk else CyanPulse
    val bannerShape = RoundedCornerShape(18.dp)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(bannerShape)
            .calmingLitBorder(
                accentColor = accent,
                cornerRadius = 18.dp,
                strokeWidth = 1.2.dp,
                intensity = CalmBorderIntensity.AMBIENT
            )
            .testTag("onboarding_banner_card"),
        shape = bannerShape,
        colors = CardDefaults.cardColors(containerColor = MidnightSurface)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.16f),
                            MidnightSurface
                        )
                    )
                )
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = if (isNotificationAccessGranted) {
                                stringResource(R.string.banner_active_title)
                            } else {
                                stringResource(R.string.banner_title)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (isNotificationAccessGranted) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("dismiss_banner_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.banner_dismiss),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Text(
                    text = if (isNotificationAccessGranted) {
                        stringResource(R.string.banner_active_body)
                    } else {
                        stringResource(R.string.banner_body)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!isNotificationAccessGranted) {
                        Button(
                            onClick = onGrantNotificationAccess,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("grant_notification_access_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = CyanPulse)
                        ) {
                            Icon(
                                imageVector = Icons.Default.NotificationsActive,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.banner_grant_access),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Button(
                            onClick = onOpenShadePreferences,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("banner_shade_prefs_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldOk)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Tune,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.banner_shade_prefs),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (isNotificationAccessGranted && !hasNotificationPermission) {
                        OutlinedButton(
                            onClick = onEnableLocalAlerts,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("enable_local_alerts_button"),
                            border = BorderStroke(1.dp, BorderHairline)
                        ) {
                            Icon(
                                imageVector = Icons.Default.NotificationsActive,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.banner_enable_alerts),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AppGroupHeader(
    representative: PulseNotificationItem,
    totalCount: Int,
    unreadCount: Int,
    unstarredCount: Int,
    collapsed: Boolean,
    onToggleCollapsed: () -> Unit,
    onOpenApp: () -> Unit,
    onMarkGroupRead: () -> Unit,
    onClearGroup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val app = representative.supportedApp
    val palette = LocalNephoPalette.current
    val calmPrefs = LocalCalmVisualPrefs.current
    val appBorderColor = feedAppColor(representative.packageName)
    val headerShape = RoundedCornerShape(14.dp)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("app_group_header_${representative.packageName}")
            .clip(headerShape)
            .calmingLitBorder(
                accentColor = appBorderColor,
                cornerRadius = 14.dp,
                strokeWidth = if (unreadCount > 0) 1.35.dp else 1.1.dp,
                intensity = if (unreadCount > 0) CalmBorderIntensity.ACTIVE else CalmBorderIntensity.AMBIENT
            )
            .clickable { onToggleCollapsed() },
        shape = headerShape,
        color = if (palette.isCalmMode) palette.elevatedSurface else HighSurface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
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
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onOpenApp() }
                            .testTag("open_app_${representative.packageName}")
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
                    if (calmPrefs.hideUnreadCounts) {
                        Text(
                            text = if (unreadCount > 0) {
                                stringResource(R.string.group_status_new)
                            } else {
                                stringResource(R.string.group_status_read)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("group_quiet_status_${representative.packageName}")
                        )
                    } else {
                        Text(
                            text = if (unreadCount > 0) {
                                "$totalCount alert${if (totalCount > 1) "s" else ""} • $unreadCount unread"
                            } else {
                                "$totalCount alert${if (totalCount > 1) "s" else ""}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (unreadCount > 0) {
                    IconButton(
                        onClick = onMarkGroupRead,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("group_mark_read_${representative.packageName}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DoneAll,
                            contentDescription = stringResource(R.string.action_group_mark_read, representative.appLabel),
                            tint = CyanPulse,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                if (unstarredCount > 0) {
                    IconButton(
                        onClick = onClearGroup,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("group_clear_${representative.packageName}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteSweep,
                            contentDescription = stringResource(R.string.action_group_clear, representative.appLabel),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Icon(
                    imageVector = if (collapsed) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                    contentDescription = if (collapsed) "Expand ${representative.appLabel} group" else "Collapse ${representative.appLabel} group",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 4.dp)
                )
            }
        }
    }
}

@Composable
internal fun AccountSubHeader(
    account: String,
    appColor: Color,
    messageCount: Int,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 8.dp, top = 2.dp)
            .testTag("account_subheader_$account"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.AlternateEmail,
            contentDescription = null,
            tint = appColor.copy(alpha = 0.85f),
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = account.ifEmpty { stringResource(R.string.feed_account_other) },
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = appColor.copy(alpha = 0.95f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Text(
            text = messageCount.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SwipeableNotificationCard(
    item: PulseNotificationItem,
    timeText: String,
    isPriority: Boolean = false,
    onOpenThread: () -> Unit,
    onOpenApp: () -> Unit,
    onToggleStar: () -> Unit,
    onSwipeToggleStar: () -> Unit,
    onSwipeDismiss: () -> Unit,
    onSwipeStarBlocked: () -> Unit,
    onOpenReminderDialog: () -> Unit,
    onDismiss: () -> Unit,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val currentStarred by rememberUpdatedState(item.isStarred)
    val currentOnSwipeDismiss by rememberUpdatedState(onSwipeDismiss)
    val currentOnSwipeStarBlocked by rememberUpdatedState(onSwipeStarBlocked)
    val currentOnSwipeToggleStar by rememberUpdatedState(onSwipeToggleStar)

    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { targetValue ->
            when (targetValue) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (currentStarred) {
                        currentOnSwipeStarBlocked()
                        false
                    } else {
                        currentOnSwipeDismiss()
                        true
                    }
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    currentOnSwipeToggleStar()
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
            .testTag("swipe_box_${item.key}"),
        backgroundContent = {
            val direction = dismissState.dismissDirection
            val isSwipeRight = direction == SwipeToDismissBoxValue.StartToEnd
            val isSwipeLeft = direction == SwipeToDismissBoxValue.EndToStart

            val bgColor = when {
                isSwipeRight && item.isStarred -> AmberSignalContainer
                isSwipeRight -> CrimsonErrorContainer
                isSwipeLeft -> AmberSignalContainer
                else -> MidnightSurface
            }
            val borderColor = when {
                isSwipeRight && item.isStarred -> AmberSignal.copy(alpha = 0.45f)
                isSwipeRight -> CrimsonError.copy(alpha = 0.45f)
                isSwipeLeft -> AmberSignal.copy(alpha = 0.45f)
                else -> BorderHairline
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
                        val icon = if (item.isStarred) Icons.Outlined.Shield else Icons.Outlined.DeleteSweep
                        val tint = if (item.isStarred) AmberSignal else CrimsonError
                        val label = if (item.isStarred) {
                            stringResource(R.string.swipe_label_protected)
                        } else {
                            stringResource(R.string.swipe_label_dismiss)
                        }
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = tint
                        )
                    } else if (isSwipeLeft) {
                        val icon = if (item.isStarred) Icons.Outlined.StarBorder else Icons.Filled.Star
                        val label = if (item.isStarred) {
                            stringResource(R.string.swipe_label_unstar)
                        } else {
                            stringResource(R.string.swipe_label_star)
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = AmberSignal
                        )
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = AmberSignal,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    ) {
        NotificationFeedCard(
            item = item,
            timeText = timeText,
            isPriority = isPriority,
            onOpenThread = onOpenThread,
            onOpenApp = onOpenApp,
            onToggleStar = onToggleStar,
            onOpenReminderDialog = onOpenReminderDialog,
            onDismiss = onDismiss,
            onOpenUrl = onOpenUrl
        )
    }
}

@Composable
private fun NotificationFeedCard(
    item: PulseNotificationItem,
    timeText: String,
    isPriority: Boolean = false,
    onOpenThread: () -> Unit,
    onOpenApp: () -> Unit,
    onToggleStar: () -> Unit,
    onOpenReminderDialog: () -> Unit,
    onDismiss: () -> Unit,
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
                accentColor = appBorderColor,
                cornerRadius = 16.dp,
                strokeWidth = if (!item.isRead) 1.5.dp else 1.1.dp,
                intensity = if (!item.isRead) CalmBorderIntensity.ACTIVE else CalmBorderIntensity.AMBIENT
            )
            .testTag("notification_card_${item.key}")
            .clickable { onOpenThread() },
        shape = cardShape,
        colors = CardDefaults.cardColors(
            containerColor = if (!item.isRead) palette.elevatedSurface else palette.surface
        )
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
                    .testTag("card_app_watermark_${item.key}")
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = item.appLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = appBorderColor,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onOpenApp() }
                                    .testTag("card_open_app_${item.key}")
                            )
                            if (!item.isRead) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(appBorderColor)
                                )
                            }
                            if (isPriority) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = palette.emerald.copy(alpha = 0.16f),
                                    modifier = Modifier.testTag("card_priority_badge_${item.key}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Shield,
                                            contentDescription = null,
                                            tint = palette.emerald,
                                            modifier = Modifier.size(11.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.priority_badge_label),
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = palette.emerald
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!palette.isCalmMode) {
                            IconButton(
                                onClick = onToggleStar,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("star_button_${item.key}")
                            ) {
                                Icon(
                                    imageVector = if (item.isStarred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                    contentDescription = if (item.isStarred) {
                                        stringResource(R.string.action_unstar_message)
                                    } else {
                                        stringResource(R.string.action_star_message)
                                    },
                                    tint = if (item.isStarred) AmberSignal else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = onOpenReminderDialog,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("remind_button_${item.key}")
                            ) {
                                Icon(
                                    imageVector = if (item.reminderAt != null) Icons.Filled.AlarmOn else Icons.Outlined.AlarmAdd,
                                    contentDescription = stringResource(R.string.action_set_reminder),
                                    tint = if (item.reminderAt != null) CyanPulse else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("dismiss_button_${item.key}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(R.string.action_dismiss),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            text = timeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (item.isStarred || item.reminderAt != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (item.isStarred) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = AmberSignalContainer,
                                modifier = Modifier.testTag("starred_badge_${item.key}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Star,
                                        contentDescription = null,
                                        tint = AmberSignal,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.badge_starred_protected),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AmberSignal
                                    )
                                }
                            }
                        }

                        if (item.reminderAt != null) {
                            val notePart = item.reminderNote?.let { " • $it" }.orEmpty()
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = CyanPulseContainer,
                                modifier = Modifier
                                    .clickable { onOpenReminderDialog() }
                                    .testTag("reminder_badge_${item.key}")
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
                }

                Text(
                    text = item.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )

                val mediaPreview = item.imageUri ?: item.imageUrls.firstOrNull()
                if (mediaPreview != null) {
                    NotificationMediaImage(
                        source = mediaPreview,
                        contentDescription = "Image from ${item.appLabel}",
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("card_media_${item.key}"),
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
                        modifier = Modifier.testTag("card_links_chip_${item.key}")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Reply,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (item.replies.isNotEmpty()) {
                                stringResource(R.string.card_thread_hint_with_replies, item.replies.size)
                            } else {
                                stringResource(R.string.card_thread_hint)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (item.hasAnyReplyAction) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = palette.accent.copy(alpha = 0.14f),
                            modifier = Modifier.testTag("card_reply_cue_${item.key}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Reply,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = stringResource(R.string.card_reply_cue),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                    color = palette.accent
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
