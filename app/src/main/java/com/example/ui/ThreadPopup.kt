package com.example.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AlarmOn
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AlarmAdd
import androidx.compose.material.icons.outlined.GifBox
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.ui.theme.LocalCalmVisualPrefs
import com.example.ui.theme.LocalNephoPalette
import com.example.data.CachedGifAttachment
import com.example.data.GifReplyStore
import com.example.data.PulseNotificationItem
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

internal data class ThreadTimelineBubble(
    val id: String,
    val text: String,
    val timestamp: Long,
    val senderName: String,
    val isFromUser: Boolean,
    val mediaSources: List<String> = emptyList(),
    val gifPath: String? = null,
    val appLabel: String = ""
)

private data class RawTimelineBubble(
    val text: String,
    val timestamp: Long,
    val senderName: String,
    val isFromUser: Boolean,
    val mediaSources: List<String> = emptyList(),
    val gifPath: String? = null,
    val appLabel: String = "",
    val orderIndex: Int = 0
)

private const val TIMELINE_DEDUPE_WINDOW_MS = 120_000L

/**
 * Builds a deduplicated conversation timeline from captured [PulseNotificationItem]s,
 * their parsed [com.example.data.ConversationTurn]s (including replies sent inside messaging apps),
 * and replies sent from Nepho.
 *
 * Returns items ordered **newest-first** so index `0` is always the most recent message or reply,
 * placing it closest to the reply composer when displayed inside a `LazyColumn(reverseLayout = true)`.
 */
internal fun buildThreadTimeline(threadItems: List<PulseNotificationItem>): List<ThreadTimelineBubble> {
    if (threadItems.isEmpty()) return emptyList()

    val raw = mutableListOf<RawTimelineBubble>()
    var seq = 0

    threadItems.sortedBy { it.postTime }.forEach { item ->
        val itemMedia = buildList {
            item.imageUri?.takeIf { it.isNotBlank() }?.let { add(it) }
            item.imageUrls.filter { it.isNotBlank() }.forEach { add(it) }
        }.distinct()

        if (item.conversationTurns.isNotEmpty()) {
            val turns = item.conversationTurns.sortedBy { it.timestamp }
            val mediaTargetIdx = turns.indexOfLast { !it.isFromUser }.takeIf { it >= 0 } ?: turns.lastIndex
            turns.forEachIndexed { idx, turn ->
                val cleanText = turn.text.trim()
                val turnMedia = if (idx == mediaTargetIdx) itemMedia else emptyList()
                if (cleanText.isNotEmpty() || turnMedia.isNotEmpty()) {
                    raw += RawTimelineBubble(
                        text = cleanText,
                        timestamp = turn.timestamp,
                        senderName = turn.senderName.trim(),
                        isFromUser = turn.isFromUser,
                        mediaSources = turnMedia,
                        appLabel = item.appLabel,
                        orderIndex = seq++
                    )
                }
            }
        } else {
            val cleanBody = item.body.trim()
            if (cleanBody.isNotEmpty() || itemMedia.isNotEmpty()) {
                raw += RawTimelineBubble(
                    text = cleanBody,
                    timestamp = item.postTime,
                    senderName = item.title.trim(),
                    isFromUser = false,
                    mediaSources = itemMedia,
                    appLabel = item.appLabel,
                    orderIndex = seq++
                )
            }
        }

        item.replies.forEach { reply ->
            val cleanReply = reply.text.trim()
            val cleanGif = reply.gifPath?.takeIf { it.isNotBlank() }
            if (cleanReply.isNotEmpty() || cleanGif != null) {
                raw += RawTimelineBubble(
                    text = cleanReply,
                    timestamp = reply.sentAt,
                    senderName = "",
                    isFromUser = true,
                    gifPath = cleanGif,
                    appLabel = item.appLabel,
                    orderIndex = seq++
                )
            }
        }
    }

    val sortedChronological = raw.sortedWith(
        compareBy<RawTimelineBubble> { it.timestamp }.thenBy { it.orderIndex }
    )

    val deduplicated = mutableListOf<RawTimelineBubble>()
    for (candidate in sortedChronological) {
        val candidateKey = candidate.text.lowercase(Locale.ROOT)
        val matchIdx = deduplicated.indexOfLast { existing ->
            existing.isFromUser == candidate.isFromUser &&
                existing.text.lowercase(Locale.ROOT) == candidateKey &&
                abs(existing.timestamp - candidate.timestamp) <= TIMELINE_DEDUPE_WINDOW_MS &&
                (candidateKey.isNotEmpty() || existing.gifPath == candidate.gifPath)
        }
        if (matchIdx >= 0) {
            val existing = deduplicated[matchIdx]
            deduplicated[matchIdx] = existing.copy(
                senderName = existing.senderName.ifBlank { candidate.senderName },
                mediaSources = (existing.mediaSources + candidate.mediaSources).distinct(),
                gifPath = existing.gifPath?.takeIf { it.isNotBlank() } ?: candidate.gifPath,
                appLabel = existing.appLabel.ifBlank { candidate.appLabel }
            )
        } else {
            deduplicated += candidate
        }
    }

    val newestFirst = deduplicated.sortedWith(
        compareByDescending<RawTimelineBubble> { it.timestamp }.thenByDescending { it.orderIndex }
    )

    return newestFirst.mapIndexed { idx, bubble ->
        ThreadTimelineBubble(
            id = "${if (bubble.isFromUser) "u" else "i"}_${bubble.timestamp}_${idx}_${bubble.text.hashCode()}",
            text = bubble.text,
            timestamp = bubble.timestamp,
            senderName = bubble.senderName,
            isFromUser = bubble.isFromUser,
            mediaSources = bubble.mediaSources,
            gifPath = bubble.gifPath,
            appLabel = bubble.appLabel
        )
    }
}

/**
 * Closeable popup that expands a conversation thread (text threads, X/Twitter threads,
 * email chains) when a feed card is tapped. Shows every captured message in the thread,
 * replies sent from Nepho, a keyboard-GIF-capable reply composer, and card actions.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ThreadPopupDialog(
    threadItems: List<PulseNotificationItem>,
    onDismissRequest: () -> Unit,
    onOpenApp: (PulseNotificationItem?) -> Unit,
    onToggleStar: (String) -> Unit,
    onOpenReminderDialog: (PulseNotificationItem) -> Unit,
    shouldDirectShareGif: Boolean,
    onStageGif: suspend (Uri) -> CachedGifAttachment?,
    onGifLoadFailed: () -> Unit = {},
    onSendReply: (String, String, Uri?, CachedGifAttachment?) -> Unit,
    onDismissThread: (List<String>) -> Unit,
    onSecondaryAction: (String, String) -> Unit,
    initialStagedGif: CachedGifAttachment? = null,
    isPriorityEligible: Boolean = false,
    isPriorityContact: Boolean = false,
    onTogglePriority: (() -> Unit)? = null,
    isAppPriority: Boolean = false,
    onToggleAppPriority: (() -> Unit)? = null,
    sourceItem: PulseNotificationItem? = null,
    onDeleteThread: (List<String>) -> Unit = {}
) {
    if (threadItems.isEmpty()) return
    var confirmDelete by remember { mutableStateOf(false) }
    val latest = threadItems.last()
    if (confirmDelete) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_confirm_title)) },
            text = { Text(stringResource(R.string.delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDeleteThread(threadItems.map { it.key })
                    },
                    modifier = Modifier.testTag("thread_delete_confirm")
                ) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.action_cancel_delete))
                }
            }
        )
    }
    val replyTarget = threadItems.lastOrNull { it.canReply }
    val isDirectGifApp = GifReplyStore.isDirectSharePreferredApp(latest.packageName)
    val composerTarget = replyTarget ?: latest.takeIf { isDirectGifApp }
    val nativeReplyTarget = if (composerTarget == null) {
        threadItems.lastOrNull { it.nativeReplyActionLabel != null }
    } else {
        null
    }
    val nativeReplyLabel = nativeReplyTarget?.nativeReplyActionLabel
    val app = latest.supportedApp
    val timeFormatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
    val scope = rememberCoroutineScope()

    var stagedGif by remember(composerTarget?.key, initialStagedGif) { mutableStateOf(initialStagedGif) }
    var isStagingGif by remember(composerTarget?.key) { mutableStateOf(false) }
    var isInputFocused by remember { mutableStateOf(false) }

    val currentOnStageGif by rememberUpdatedState(onStageGif)
    val currentOnGifLoadFailed by rememberUpdatedState(onGifLoadFailed)

    fun stageGifUri(uri: Uri) {
        isStagingGif = true
        scope.launch {
            val cached = currentOnStageGif(uri)
            isStagingGif = false
            if (cached != null) {
                stagedGif = cached
            } else {
                currentOnGifLoadFailed()
            }
        }
    }

    val gifPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            stageGifUri(uri)
        }
    }

    val receiveContentListener = remember {
        ReceiveContentListener { transferableContent ->
            if (transferableContent.hasMediaType(MediaType.Image)) {
                transferableContent.consume { item ->
                    val uri = item.uri
                    if (uri != null) {
                        stageGifUri(uri)
                    }
                    uri != null
                }
            } else {
                transferableContent
            }
        }
    }

    val gameBoy = LocalCalmVisualPrefs.current.gameBoyMode
    val nephoPalette = LocalNephoPalette.current
    val pAmberSignal = if (gameBoy) nephoPalette.accent else com.example.ui.theme.AmberSignal
    val pBorderHairline = if (gameBoy) nephoPalette.border else com.example.ui.theme.BorderHairline
    val pCyanPulse = if (gameBoy) nephoPalette.accent else com.example.ui.theme.CyanPulse
    val pElevatedSurface = if (gameBoy) nephoPalette.elevatedSurface else com.example.ui.theme.ElevatedSurface
    val pEmeraldOk = if (gameBoy) nephoPalette.accent else com.example.ui.theme.EmeraldOk
    val pHighSurface = if (gameBoy) nephoPalette.highSurface else com.example.ui.theme.HighSurface
    val pMidnightSurface = if (gameBoy) nephoPalette.surface else com.example.ui.theme.MidnightSurface
    val pObsidianBackground = if (gameBoy) nephoPalette.background else com.example.ui.theme.ObsidianBackground
    val pAppAccent = if (gameBoy) nephoPalette.accent else app.accentColor

    Dialog(onDismissRequest = onDismissRequest) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = pMidnightSurface,
            border = BorderStroke(1.dp, pAppAccent.copy(alpha = 0.4f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("thread_popup")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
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
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onOpenApp(sourceItem) },
                            size = 36.dp,
                            cornerRadius = 10.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onOpenApp(sourceItem) }
                                    .padding(vertical = 4.dp)
                                    .testTag("thread_open_app")
                            ) {
                                Text(
                                    text = latest.appLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = pAppAccent
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = stringResource(R.string.action_open_source_message, latest.appLabel),
                                    tint = pAppAccent,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                            Text(
                                text = latest.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isPriorityEligible && onTogglePriority != null) {
                            IconButton(
                                onClick = onTogglePriority,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("thread_priority_toggle_button")
                            ) {
                                Icon(
                                    imageVector = if (isPriorityContact) Icons.Filled.Shield else Icons.Outlined.Shield,
                                    contentDescription = if (isPriorityContact) {
                                        stringResource(R.string.priority_unmark_sender_desc, latest.title)
                                    } else {
                                        stringResource(R.string.priority_mark_sender_desc, latest.title)
                                    },
                                    tint = if (isPriorityContact) pEmeraldOk else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismissRequest,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("close_thread_popup_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.thread_close),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                HorizontalDivider(color = pBorderHairline)

                if ((isPriorityEligible && onTogglePriority != null) || onToggleAppPriority != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isPriorityEligible && onTogglePriority != null) {
                            OutlinedButton(
                                onClick = onTogglePriority,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("thread_priority_sender_button")
                            ) {
                                Text(
                                    text = if (isPriorityContact) {
                                        stringResource(R.string.priority_thread_unmark_sender)
                                    } else {
                                        stringResource(R.string.priority_thread_mark_sender)
                                    },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (onToggleAppPriority != null) {
                            OutlinedButton(
                                onClick = onToggleAppPriority,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("thread_priority_app_button")
                            ) {
                                Text(
                                    text = if (isAppPriority) {
                                        stringResource(R.string.priority_thread_unmark_app)
                                    } else {
                                        stringResource(R.string.priority_thread_mark_app)
                                    },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                val timelineNewestFirst = remember(threadItems) { buildThreadTimeline(threadItems) }
                val listState = rememberLazyListState()
                LaunchedEffect(timelineNewestFirst.firstOrNull()?.id, timelineNewestFirst.size) {
                    if (timelineNewestFirst.isNotEmpty()) {
                        listState.scrollToItem(0)
                    }
                }

                LazyColumn(
                    state = listState,
                    reverseLayout = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 360.dp)
                        .testTag("thread_message_list"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(items = timelineNewestFirst, key = { it.id }) { bubble ->
                        if (bubble.isFromUser) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 28.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(
                                        topStart = 14.dp,
                                        topEnd = 14.dp,
                                        bottomStart = 14.dp,
                                        bottomEnd = 4.dp
                                    ),
                                    color = pHighSurface,
                                    border = BorderStroke(1.dp, pEmeraldOk.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("thread_user_bubble")
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.Reply,
                                                    contentDescription = null,
                                                    tint = pEmeraldOk,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Text(
                                                    text = stringResource(R.string.thread_sender_you),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = pEmeraldOk
                                                )
                                            }
                                            Text(
                                                text = timeFormatter.format(Date(bubble.timestamp)),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = pEmeraldOk
                                            )
                                        }
                                        if (bubble.text.isNotBlank()) {
                                            Text(
                                                text = bubble.text,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        if (!bubble.gifPath.isNullOrBlank()) {
                                            NotificationMediaImage(
                                                source = bubble.gifPath,
                                                contentDescription = stringResource(R.string.gif_sent_reply_description),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("thread_sent_reply_gif"),
                                                maxHeight = 140.dp
                                            )
                                        }
                                        bubble.mediaSources.forEach { source ->
                                            NotificationMediaImage(
                                                source = source,
                                                contentDescription = "Image from ${bubble.appLabel.ifBlank { latest.appLabel }}",
                                                modifier = Modifier.fillMaxWidth(),
                                                maxHeight = 260.dp
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 28.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Surface(
                                    onClick = { onOpenApp(sourceItem ?: latest) },
                                    shape = RoundedCornerShape(
                                        topStart = 14.dp,
                                        topEnd = 14.dp,
                                        bottomEnd = 14.dp,
                                        bottomStart = 4.dp
                                    ),
                                    color = pElevatedSurface,
                                    border = BorderStroke(1.dp, pBorderHairline.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("thread_incoming_bubble")
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        val showSenderName = bubble.senderName.isNotBlank() &&
                                            !bubble.senderName.equals(latest.title, ignoreCase = true)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (showSenderName) {
                                                Text(
                                                    text = bubble.senderName,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = pAppAccent,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .padding(end = 8.dp)
                                                )
                                            }
                                            Text(
                                                text = timeFormatter.format(Date(bubble.timestamp)),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (bubble.text.isNotBlank()) {
                                            Text(
                                                text = bubble.text,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        bubble.mediaSources.forEach { source ->
                                            NotificationMediaImage(
                                                source = source,
                                                contentDescription = "Image from ${bubble.appLabel.ifBlank { latest.appLabel }}",
                                                modifier = Modifier.fillMaxWidth(),
                                                maxHeight = 260.dp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (composerTarget != null) {
                    key(latest.threadId) {
                        val textFieldState = rememberTextFieldState()
                        val replyDraft = textFieldState.text.toString()
                        val activeGif = stagedGif
                        val canSubmit = !isStagingGif && (
                            activeGif != null || (replyTarget != null && replyDraft.isNotBlank())
                            )
                        val isDirectShareAction = activeGif != null && shouldDirectShareGif

                        if (isStagingGif || activeGif != null) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = pElevatedSurface,
                                border = BorderStroke(1.dp, pCyanPulse.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("thread_gif_preview_card")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            if (isStagingGif) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp,
                                                    color = pCyanPulse
                                                )
                                                Text(
                                                    text = stringResource(R.string.gif_loading),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = pCyanPulse
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Outlined.GifBox,
                                                    contentDescription = null,
                                                    tint = pCyanPulse,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = if (shouldDirectShareGif) {
                                                        stringResource(R.string.gif_ready_to_share, latest.appLabel)
                                                    } else {
                                                        stringResource(R.string.gif_attached)
                                                    },
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = pCyanPulse,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        if (!isStagingGif) {
                                            IconButton(
                                                onClick = { stagedGif = null },
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("thread_remove_gif_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = stringResource(R.string.action_remove_gif),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                    if (activeGif != null) {
                                        NotificationMediaImage(
                                            source = activeGif.filePath.ifBlank { activeGif.shareUri.toString() },
                                            contentDescription = stringResource(R.string.gif_preview_description),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("thread_gif_preview_image"),
                                            maxHeight = 140.dp
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = pElevatedSurface,
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (isInputFocused) pCyanPulse else pBorderHairline
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    BasicTextField(
                                        state = textFieldState,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .contentReceiver(receiveContentListener)
                                            .onFocusChanged { isInputFocused = it.isFocused }
                                            .testTag("thread_reply_input"),
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                                            color = MaterialTheme.colorScheme.onSurface
                                        ),
                                        cursorBrush = SolidColor(pCyanPulse),
                                        lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 3),
                                        decorator = { innerTextField ->
                                            if (textFieldState.text.isEmpty()) {
                                                Text(
                                                    text = stringResource(
                                                        if (replyTarget != null) {
                                                            R.string.reply_placeholder
                                                        } else {
                                                            R.string.reply_gif_only_placeholder
                                                        }
                                                    ),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            innerTextField()
                                        }
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    gifPicker.launch(
                                        PickVisualMediaRequest(
                                            ActivityResultContracts.PickVisualMedia.SingleMimeType("image/gif")
                                        )
                                    )
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("thread_attach_gif_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.GifBox,
                                    contentDescription = stringResource(R.string.action_attach_gif),
                                    tint = pCyanPulse
                                )
                            }

                            val buttonDescription = if (isDirectShareAction) {
                                stringResource(R.string.action_share_gif_to_app, latest.appLabel)
                            } else {
                                stringResource(R.string.action_send)
                            }
                            Button(
                                onClick = {
                                    if (canSubmit) {
                                        val selectedGif = stagedGif
                                        onSendReply(
                                            composerTarget.key,
                                            replyDraft,
                                            selectedGif?.shareUri,
                                            selectedGif
                                        )
                                        textFieldState.clearText()
                                        stagedGif = null
                                    }
                                },
                                enabled = canSubmit,
                                colors = if (isDirectShareAction) {
                                    ButtonDefaults.buttonColors(
                                        containerColor = pCyanPulse,
                                        contentColor = pObsidianBackground
                                    )
                                } else {
                                    ButtonDefaults.buttonColors()
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .semantics { contentDescription = buttonDescription }
                                    .testTag("thread_send_reply_button"),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
                            ) {
                                Icon(
                                    imageVector = if (isDirectShareAction) {
                                        Icons.Default.Share
                                    } else {
                                        Icons.AutoMirrored.Filled.Send
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = stringResource(
                                        if (isDirectShareAction) {
                                            R.string.action_share_gif
                                        } else {
                                            R.string.action_send
                                        }
                                    ),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                } else if (nativeReplyTarget != null && nativeReplyLabel != null) {
                    Button(
                        onClick = { onSecondaryAction(nativeReplyTarget.key, nativeReplyLabel) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("thread_native_reply_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = pCyanPulse,
                            contentColor = pObsidianBackground
                        )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Reply,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_reply_in_app, latest.appLabel),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { onOpenReminderDialog(latest) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("thread_remind_button")
                    ) {
                        Icon(
                            imageVector = if (latest.reminderAt != null) Icons.Filled.AlarmOn else Icons.Outlined.AlarmAdd,
                            contentDescription = stringResource(R.string.action_set_reminder),
                            tint = if (latest.reminderAt != null) pCyanPulse else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = { onDismissThread(threadItems.map { it.key }) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("thread_dismiss_button"),
                        border = BorderStroke(1.dp, pBorderHairline),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.thread_dismiss_all),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    OutlinedButton(
                        onClick = { confirmDelete = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("thread_delete_button"),
                        border = BorderStroke(1.dp, pBorderHairline),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.thread_delete_all),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    latest.secondaryActions
                        .filterNot { actionLabel -> nativeReplyLabel != null && actionLabel == nativeReplyLabel }
                        .forEach { actionLabel ->
                            TextButton(
                                onClick = { onSecondaryAction(latest.key, actionLabel) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("thread_secondary_action_$actionLabel")
                            ) {
                                Text(
                                    text = actionLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = pCyanPulse
                                )
                            }
                        }
                }
            }
        }
    }
}
