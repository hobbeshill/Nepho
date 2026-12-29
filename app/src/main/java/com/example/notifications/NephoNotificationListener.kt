package com.example.notifications

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.example.data.CaptureOutcome
import com.example.data.ConversationTurn
import com.example.data.NativeReplyHandle
import com.example.data.NotificationImageStore
import com.example.data.PriorityContactsProvider
import com.example.data.PriorityShieldPolicy
import com.example.data.PulseRepository
import com.example.data.SOURCE_CHANNEL_FILTERED
import com.example.data.ShadeMode
import com.example.data.SupportedApp
import com.example.data.isNativeReplyActionLabel
import com.example.data.mergeConversationTurns
import com.example.data.orderSecondaryActionsForApp
import com.example.data.pulseThreadId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

internal data class ExtractedNotificationContent(
    val title: String,
    val body: String,
    val hasDirectBodyText: Boolean,
    val hasMedia: Boolean,
    val senderHints: List<String> = emptyList(),
    val conversationTurns: List<ConversationTurn> = emptyList(),
    val isLatestTurnFromUser: Boolean = false,
    val accountHint: String = ""
)

/** PendingIntent action handles harvested from a source notification before suppression. */
internal class ExtractedActionHandles(
    val replyPendingIntent: PendingIntent?,
    val replyRemoteInputs: Array<android.app.RemoteInput>?,
    val fallbackReplyPendingIntent: PendingIntent?,
    val fallbackReplyLabel: String?,
    val secondaryActionIntents: LinkedHashMap<String, PendingIntent>,
    val secondaryLabels: List<String>,
    val deletePendingIntent: PendingIntent?
) {
    val canReply: Boolean
        get() = replyPendingIntent != null && !replyRemoteInputs.isNullOrEmpty()

    fun toNativeReplyHandle(): NativeReplyHandle? =
        if (canReply || secondaryActionIntents.isNotEmpty() || fallbackReplyPendingIntent != null || deletePendingIntent != null) {
            NativeReplyHandle(
                replyPendingIntent = replyPendingIntent,
                frameworkRemoteInputs = replyRemoteInputs,
                secondaryActionIntents = secondaryActionIntents,
                isSelfBroadcast = false,
                fallbackReplyPendingIntent = fallbackReplyPendingIntent,
                fallbackReplyLabel = fallbackReplyLabel,
                deletePendingIntent = deletePendingIntent
            )
        } else {
            null
        }
}

/**
 * Extracts RemoteInput reply handles and secondary actions from BOTH standard
 * notification.actions AND WearableExtender actions (used by Gmail & messaging apps).
 */
internal fun extractActionHandles(notification: Notification): ExtractedActionHandles {
    val allActions = buildList {
        notification.actions?.let { addAll(it) }
        runCatching { Notification.WearableExtender(notification).actions }
            .getOrNull()
            ?.let { addAll(it) }
    }
    var replyPendingIntent: PendingIntent? = null
    var replyRemoteInputs: Array<android.app.RemoteInput>? = null
    var fallbackReplyPendingIntent: PendingIntent? = null
    var fallbackReplyLabel: String? = null
    var deletePendingIntent: PendingIntent? = null
    val secondaryActionIntents = LinkedHashMap<String, PendingIntent>()
    val secondaryLabels = mutableListOf<String>()

    for (action in allActions) {
        val remoteInputs = action.remoteInputs
        if (!remoteInputs.isNullOrEmpty() && action.actionIntent != null) {
            val hasFreeForm = remoteInputs.any { it.allowFreeFormInput }
            val existingHasFreeForm = replyRemoteInputs?.any { it.allowFreeFormInput } == true
            if (replyPendingIntent == null || (hasFreeForm && !existingHasFreeForm)) {
                replyPendingIntent = action.actionIntent
                replyRemoteInputs = remoteInputs
            }
        } else if (remoteInputs.isNullOrEmpty() && action.actionIntent != null) {
            val label = action.title?.toString()?.trim().orEmpty()
            if (deletePendingIntent == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                action.semanticAction == Notification.Action.SEMANTIC_ACTION_DELETE
            ) {
                deletePendingIntent = action.actionIntent
            }
            if (label.isNotEmpty() && !secondaryActionIntents.containsKey(label)) {
                secondaryActionIntents[label] = action.actionIntent
                secondaryLabels.add(label)
                if (fallbackReplyPendingIntent == null && isNativeReplyActionLabel(label)) {
                    fallbackReplyPendingIntent = action.actionIntent
                    fallbackReplyLabel = label
                }
            }
        }
    }

    return ExtractedActionHandles(
        replyPendingIntent = replyPendingIntent,
        replyRemoteInputs = replyRemoteInputs,
        fallbackReplyPendingIntent = fallbackReplyPendingIntent,
        fallbackReplyLabel = fallbackReplyLabel,
        secondaryActionIntents = secondaryActionIntents,
        secondaryLabels = secondaryLabels,
        deletePendingIntent = deletePendingIntent
    )
}

/**
 * Tracks notifications that Nepho itself canceled from the Android shade so follow-up
 * removal callbacks (e.g. REASON_LISTENER_CANCEL followed milliseconds later by
 * REASON_APP_CANCEL or REASON_GROUP_SUMMARY_CANCELED from Google Messages or Gmail)
 * never wipe the freshly captured message out of Nepho's Room database.
 */
internal class SelfCancelSuppressionTracker(
    private val windowMs: Long = DEFAULT_WINDOW_MS
) {
    private data class SelfCancelEntry(
        val postTime: Long,
        val canceledAtMs: Long
    )

    private val entries = ConcurrentHashMap<String, SelfCancelEntry>()

    fun recordSelfCancel(
        key: String,
        postTime: Long,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (entries.size > MAX_CACHED_KEYS) {
            entries.entries.removeIf { (_, value) -> nowMs - value.canceledAtMs > windowMs }
        }
        entries[key] = SelfCancelEntry(postTime = postTime, canceledAtMs = nowMs)
    }

    /**
     * Returns true when a removal callback for [key] corresponds to Nepho's own
     * cancelNotification() call and must NOT dismiss the captured Room record.
     * Deliberately preserves the entry across REASON_LISTENER_CANCEL because Android
     * and source apps (Google Messages, Gmail) frequently emit a secondary APP_CANCEL
     * or GROUP_SUMMARY_CANCELED callback right after LISTENER_CANCEL.
     */
    fun shouldIgnoreRemoval(
        key: String,
        removedPostTime: Long,
        reason: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (reason == NotificationListenerService.REASON_LISTENER_CANCEL) {
            return true
        }
        val entry = entries[key] ?: return false
        if (nowMs - entry.canceledAtMs > windowMs) {
            entries.remove(key, entry)
            return false
        }
        if (removedPostTime <= entry.postTime && reason in FOLLOWUP_SELF_CANCEL_REASONS) {
            return true
        }
        return false
    }

    fun clear() {
        entries.clear()
    }

    companion object {
        const val DEFAULT_WINDOW_MS = 15_000L
        private const val MAX_CACHED_KEYS = 64

        private val FOLLOWUP_SELF_CANCEL_REASONS = setOf(
            NotificationListenerService.REASON_APP_CANCEL,
            NotificationListenerService.REASON_APP_CANCEL_ALL,
            NotificationListenerService.REASON_GROUP_SUMMARY_CANCELED,
            NotificationListenerService.REASON_CANCEL,
            NotificationListenerService.REASON_CANCEL_ALL
        )
    }
}

class NephoNotificationListener : NotificationListenerService() {

    @OptIn(ExperimentalCoroutinesApi::class)
    private val serializedDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val serviceScope = CoroutineScope(SupervisorJob() + serializedDispatcher)
    private val selfCancelTracker = SelfCancelSuppressionTracker()

    override fun onListenerConnected() {
        super.onListenerConnected()
        activeInstance = WeakReference(this)
        val connectedAt = System.currentTimeMillis()
        _listenerConnected.value = true
        _lastConnectedAt.value = connectedAt
        ListenerRecoveryCoordinator.onListenerConnected(applicationContext)

        val repository = PulseRepository.getInstance(applicationContext)
        val currentActive = runCatching { activeNotifications?.toList().orEmpty() }
            .getOrDefault(emptyList())

        serviceScope.launch {
            repository.recordCaptureDiagnostic(
                packageName = applicationContext.packageName,
                appLabel = "Nepho",
                titlePreview = "Listener connected",
                outcome = CaptureOutcome.LISTENER_CONNECTED,
                detail = "Active shade sweep checking ${currentActive.size} notification(s) posted since session start.",
                timestamp = connectedAt
            )
            catchUpActiveNotifications(repository, currentActive)
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (activeInstance?.get() === this) {
            activeInstance = null
        }
        _listenerConnected.value = false
        ListenerRecoveryCoordinator.onYellowStatusDetected(
            context = applicationContext,
            trigger = RecoveryTrigger.DISCONNECT
        )
        val repository = PulseRepository.getInstance(applicationContext)
        serviceScope.launch {
            repository.recordCaptureDiagnostic(
                packageName = applicationContext.packageName,
                appLabel = "Nepho",
                titlePreview = "Listener disconnected",
                outcome = CaptureOutcome.LISTENER_DISCONNECTED,
                detail = "Android unbound the notification listener. Automatic recovery is running and will catch up post-session alerts on reconnect."
            )
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (sbn.packageName == applicationContext.packageName) return
        val activeSnapshot = runCatching { activeNotifications?.toList() }.getOrNull()
        val repository = PulseRepository.getInstance(applicationContext)
        serviceScope.launch {
            processPostedNotification(
                repository = repository,
                sbn = sbn,
                isCatchUp = false,
                activeSnapshot = activeSnapshot
            )
        }
    }

    override fun onNotificationRemoved(
        sbn: StatusBarNotification?,
        rankingMap: RankingMap?,
        reason: Int
    ) {
        super.onNotificationRemoved(sbn, rankingMap, reason)
        if (sbn == null) return

        val repository = PulseRepository.getInstance(applicationContext)
        serviceScope.launch {
            handleNotificationRemoved(repository, sbn, reason)
        }
    }

    internal suspend fun handleNotificationRemoved(
        repository: PulseRepository,
        sbn: StatusBarNotification,
        reason: Int
    ) {
        // Sync user actions on Nepho's own re-posted shade alerts back into the Feed
        if (sbn.packageName == applicationContext.packageName) {
            val nephoKey = sbn.notification?.extras?.getString(LocalPulseNotifier.EXTRA_NEPHO_KEY)
                ?: return
            when {
                reason in NEPHO_SHADE_DISMISS_REASONS -> {
                    val existing = repository.getNotificationByKey(nephoKey)
                    val result = if (reason == REASON_SNOOZED) {
                        repository.syncDismissalFromSystem(key = nephoKey)
                        null
                    } else {
                        repository.deleteFromSourceAndDismiss(nephoKey)
                    }
                    showSourceDeletionResult(applicationContext, result)
                    if (result != null && existing != null) {
                        repository.recordCaptureDiagnostic(
                            packageName = existing.packageName,
                            appLabel = existing.appLabel,
                            titlePreview = existing.title,
                            outcome = CaptureOutcome.SYNCED_REMOVAL,
                            detail = "Dismissed in Nepho to match shade removal (${removalReasonLabel(reason)})."
                        )
                    }
                }
                reason == REASON_CLICK -> {
                    repository.markAsRead(nephoKey)
                }
            }
            return
        }

        // Skip non-syncable removals (e.g. REASON_LISTENER_CANCEL, system housekeeping).
        // Do NOT clear the self-cancel tracker here so follow-up APP_CANCEL or
        // GROUP_SUMMARY_CANCELED callbacks from Google Messages / Gmail are still suppressed.
        if (reason !in SYNCABLE_REMOVAL_REASONS) {
            return
        }

        // Guard against Android / source apps firing a syncable removal callback right after
        // Nepho itself suppressed the original notification from the shade.
        if (selfCancelTracker.shouldIgnoreRemoval(sbn.key, sbn.postTime, reason)) {
            val appLabel = resolveAppLabel(sbn.packageName)
            val titlePreview = sbn.notification?.extras
                ?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
                .orEmpty()
                .ifEmpty { appLabel }
            repository.recordCaptureDiagnostic(
                packageName = sbn.packageName,
                appLabel = appLabel,
                titlePreview = titlePreview,
                outcome = CaptureOutcome.SELF_CANCEL_IGNORED,
                detail = "Ignored removal callback (${removalReasonLabel(reason)}) matching Nepho's own shade suppression."
            )
            return
        }

        val synced = repository.syncDismissalFromSystem(
            key = sbn.key,
            removedPostTime = sbn.postTime
        )
        if (synced) {
            val appLabel = resolveAppLabel(sbn.packageName)
            val titlePreview = sbn.notification?.extras
                ?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
                .orEmpty()
                .ifEmpty { appLabel }
            repository.recordCaptureDiagnostic(
                packageName = sbn.packageName,
                appLabel = appLabel,
                titlePreview = titlePreview,
                outcome = CaptureOutcome.SYNCED_REMOVAL,
                detail = "Dismissed in Nepho to match removal outside Nepho (${removalReasonLabel(reason)})."
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (activeInstance?.get() === this) {
            activeInstance = null
        }
        _listenerConnected.value = false
        selfCancelTracker.clear()
        serviceScope.cancel()
    }

    internal suspend fun catchUpActiveNotifications(
        repository: PulseRepository,
        activeList: List<StatusBarNotification>
    ) {
        val sessionOpenedAt = repository.sessionPreferences.ensureSessionOpenedAt()
        val appPkg = applicationContext.packageName
        for (sbn in activeList.sortedBy { it.postTime }) {
            if (sbn.packageName == appPkg) continue
            if (sbn.postTime < sessionOpenedAt) continue
            val existing = repository.getNotificationByKey(sbn.key)
            if (existing != null && existing.postTime >= sbn.postTime) {
                // Already captured, but the in-memory PendingIntent handles may have been lost
                // to a process restart — restore them so tapping the source app name keeps
                // opening the original thread and replies keep working.
                if (existing.sourceChannel != SOURCE_CHANNEL_FILTERED) {
                    reRegisterActionHandles(repository, sbn, existing.packageName, existing.title)
                }
                continue
            }
            processPostedNotification(
                repository = repository,
                sbn = sbn,
                isCatchUp = true,
                activeSnapshot = activeList
            )
        }
    }

    /**
     * Restores the in-memory open-thread content intent plus reply/secondary action handles
     * for an already-captured notification that is still active in the shade. These handles
     * live only in process memory, so without this, a process restart silently breaks
     * tap-to-open-thread and inline replies for everything captured before the restart.
     */
    internal fun reRegisterActionHandles(
        repository: PulseRepository,
        sbn: StatusBarNotification,
        packageName: String,
        title: String
    ) {
        val notification = sbn.notification ?: return
        val threadId = pulseThreadId(packageName, title)
        val sourceHandle = extractActionHandles(notification).toNativeReplyHandle()
        repository.registerNativeActionHandle(key = sbn.key, handle = sourceHandle)
        sourceHandle?.let { handle ->
            repository.registerThreadActionHandle(threadId = threadId, handle = handle)
        }
        repository.registerContentIntent(sbn.key, notification.contentIntent)
        repository.registerThreadContentIntent(threadId, notification.contentIntent)
    }

    internal suspend fun processPostedNotification(
        repository: PulseRepository,
        sbn: StatusBarNotification,
        isCatchUp: Boolean,
        activeSnapshot: List<StatusBarNotification>?
    ) {
        val notification = sbn.notification ?: return
        // Ignore ongoing/persistent system notifications (foreground services, media players, charging)
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
            (notification.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0 ||
            (notification.flags and Notification.FLAG_NO_CLEAR) != 0
        ) return

        val appLabel = resolveAppLabel(sbn.packageName)
        val extracted = extractNotificationContent(notification, appLabel, postTime = sbn.postTime)

        // Phone calls (incoming, ongoing, or missed) ALWAYS ring through untouched:
        // never canceled, captured, or held, regardless of shield or per-app settings.
        if (PriorityShieldPolicy.isProtectedCallNotification(sbn.packageName, notification.category)) {
            repository.recordCaptureDiagnostic(
                packageName = sbn.packageName,
                appLabel = appLabel,
                titlePreview = extracted.title.ifEmpty { appLabel },
                outcome = CaptureOutcome.FALLBACK_KEPT_ORIGINAL,
                detail = "Phone call notification — always left untouched in the shade."
            )
            return
        }

        val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        if (isGroupSummary) {
            val hasSiblingChildren = activeSnapshot?.any { other ->
                other.key != sbn.key &&
                    other.packageName == sbn.packageName &&
                    (other.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0 &&
                    (notification.group == null || other.notification.group == notification.group)
            } == true
            if (hasSiblingChildren || !extracted.hasDirectBodyText) {
                repository.recordCaptureDiagnostic(
                    packageName = sbn.packageName,
                    appLabel = appLabel,
                    titlePreview = extracted.title,
                    outcome = CaptureOutcome.SKIPPED_GROUP_SUMMARY,
                    detail = if (hasSiblingChildren) {
                        "Skipped redundant group summary wrapper because child message notifications exist."
                    } else {
                        "Skipped group summary without direct message content."
                    }
                )
                return
            }
        }

        if (extracted.title.isEmpty() && extracted.body.isEmpty() && !extracted.hasMedia) return

        val finalTitle = extracted.title.ifEmpty { appLabel }
        val finalBody = extracted.body.ifEmpty {
            if (extracted.hasMedia) "Media attachment" else finalTitle
        }

        val priorityPrefs = repository.sessionPreferences.getPriorityShieldPrefs()
        val isPriorityApp = PriorityShieldPolicy.isPriorityApp(
            packageName = sbn.packageName,
            priorityAppPackages = priorityPrefs.priorityAppPackages
        )

        val filterDecision = CommunicationMessageFilter.evaluateIncoming(
            sbn = sbn,
            extracted = extracted,
            resolvedTitle = finalTitle,
            resolvedBody = finalBody,
            appLabel = appLabel
        )
        if (!filterDecision.isCommunication) {
            if (!filterDecision.isSilentOngoing) {
                val shouldBlockShade = priorityPrefs.enabled &&
                    !isPriorityApp &&
                    repository.isAppOptedIn(sbn.packageName) &&
                    PriorityShieldPolicy.isInterruptiveNonCommShadeBlockable(
                        packageName = sbn.packageName,
                        category = notification.category
                    )
                // Suppress only what has been stored: keep a hidden recoverable record so a
                // misclassified real message is never silently lost.
                var storedFiltered = false
                if (shouldBlockShade) {
                    storedFiltered = repository.recordFilteredCapture(
                        key = sbn.key,
                        notificationId = (sbn.key.hashCode() and 0x7FFFFFFF).coerceAtLeast(1000),
                        packageName = sbn.packageName,
                        appLabel = appLabel,
                        title = finalTitle,
                        body = finalBody,
                        postTime = sbn.postTime
                    )
                    if (storedFiltered) {
                        selfCancelTracker.recordSelfCancel(sbn.key, sbn.postTime)
                        try {
                            cancelNotification(sbn.key)
                        } catch (_: Exception) {
                            // Listener may have disconnected concurrently
                        }
                    }
                }
                repository.recordCaptureDiagnostic(
                    packageName = sbn.packageName,
                    appLabel = appLabel,
                    titlePreview = finalTitle,
                    outcome = CaptureOutcome.SKIPPED_SYSTEM_MESSAGE,
                    detail = when {
                        isPriorityApp -> "Priority app — kept original notification in shade."
                        shouldBlockShade && storedFiltered ->
                            "Blocked from shade by Priority Shield (${filterDecision.reason ?: "non-communication alert"}). " +
                                "Content held for 24h: \"${finalBody.take(120)}\""
                        shouldBlockShade ->
                            "Storage error while holding alert; kept original notification in shade."
                        else -> filterDecision.reason ?: "Skipped non-communication system/status notification."
                    }
                )
            }
            return
        }

        val sessionOpenedAt = repository.sessionPreferences.ensureSessionOpenedAt()
        if (sbn.postTime < sessionOpenedAt) {
            if (!isCatchUp) {
                repository.recordCaptureDiagnostic(
                    packageName = sbn.packageName,
                    appLabel = appLabel,
                    titlePreview = finalTitle,
                    outcome = CaptureOutcome.SKIPPED_PRE_SESSION,
                    detail = "Skipped alert posted before the active session start time."
                )
            }
            return
        }

        repository.sessionPreferences.recordObservedApp(sbn.packageName, appLabel)

        // Enrich sender hints by resolving content://com.android.contacts/... URIs
        // (used by Google Messages Person.uri) into display name, phone numbers, and emails.
        val resolvedSenderHints = LinkedHashSet<String>(extracted.senderHints)
        for (hint in extracted.senderHints) {
            if (hint.startsWith("content://com.android.contacts/")) {
                resolvedSenderHints.addAll(
                    PriorityContactsProvider.resolveHintsForContactUri(applicationContext, hint)
                )
            }
        }

        val matchedPriorityContact = PriorityShieldPolicy.findMatchingContact(
            packageName = sbn.packageName,
            title = finalTitle,
            body = finalBody,
            contacts = priorityPrefs.contacts,
            extraHints = resolvedSenderHints.toList()
        )
        val isPriorityBreakthrough = matchedPriorityContact != null || isPriorityApp

        // Leave opted-out apps completely untouched so their original notifications remain in the shade
        // (unless a specific Priority contact matched so Nepho ensures breakthrough)
        if (matchedPriorityContact == null && !repository.isAppOptedIn(sbn.packageName)) {
            repository.recordCaptureDiagnostic(
                packageName = sbn.packageName,
                appLabel = appLabel,
                titlePreview = finalTitle,
                outcome = CaptureOutcome.SKIPPED_OPTED_OUT,
                detail = if (isPriorityApp) {
                    "Priority app (opted out) — left original notification in shade."
                } else {
                    "App is opted out of Nepho interception; left original notification in shade."
                }
            )
            return
        }

        val shadeMode = repository.sessionPreferences.getEffectiveShadeMode(sbn.packageName)

        // Blocked apps: cancel the original notification and capture nothing — unless Priority matched!
        if (!isPriorityBreakthrough && shadeMode == ShadeMode.BLOCKED) {
            selfCancelTracker.recordSelfCancel(sbn.key, sbn.postTime)
            try {
                cancelNotification(sbn.key)
            } catch (_: Exception) {
                // Listener may have disconnected concurrently
            }
            repository.recordCaptureDiagnostic(
                packageName = sbn.packageName,
                appLabel = appLabel,
                titlePreview = finalTitle,
                outcome = CaptureOutcome.SKIPPED_BLOCKED,
                detail = "App is set to Blocked; suppressed original notification without capturing."
            )
            return
        }

        // Extract RemoteInput reply handles and secondary actions from BOTH standard
        // notification.actions AND WearableExtender actions (used by Gmail & messaging apps)
        // BEFORE canceling the original notification.
        val actionHandles = extractActionHandles(notification)

        // Email apps must surface Delete ahead of Archive as the first action
        val orderedSecondaryLabels = orderSecondaryActionsForApp(sbn.packageName, actionHandles.secondaryLabels)

        val canReply = actionHandles.canReply
        val fallbackReplyLabel = actionHandles.fallbackReplyLabel
        val fallbackReplyPendingIntent = actionHandles.fallbackReplyPendingIntent
        val localNotificationId = (sbn.key.hashCode() and 0x7FFFFFFF).coerceAtLeast(1000)
        val threadId = pulseThreadId(sbn.packageName, finalTitle)

        val sourceHandle = actionHandles.toNativeReplyHandle()
        repository.registerNativeActionHandle(key = sbn.key, handle = sourceHandle)
        sourceHandle?.let { handle ->
            repository.registerThreadActionHandle(threadId = threadId, handle = handle)
        }
        repository.registerContentIntent(sbn.key, notification.contentIntent)
        repository.registerThreadContentIntent(threadId, notification.contentIntent)

        val resolvedSourceChannel = when {
            matchedPriorityContact != null -> PriorityShieldPolicy.encodePrioritySourceChannel(matchedPriorityContact.id)
            isCatchUp -> "LISTENER_CATCHUP"
            else -> "LISTENER"
        }

        // Persist first; never suppress the original notification if ingestion fails.
        val ingestSucceeded = runCatching {
            repository.ingestNotification(
                key = sbn.key,
                notificationId = localNotificationId,
                packageName = sbn.packageName,
                appLabel = appLabel,
                title = finalTitle,
                body = finalBody,
                postTime = sbn.postTime,
                canReply = canReply,
                secondaryActions = orderedSecondaryLabels,
                sourceChannel = resolvedSourceChannel,
                imageUri = NotificationImageStore.capture(applicationContext, sbn.key, notification),
                conversationTurns = extracted.conversationTurns,
                isSelfUpdate = extracted.isLatestTurnFromUser,
                account = extracted.accountHint.takeIf { it.isNotBlank() }
            )
        }.onFailure { error ->
            Log.e(TAG, "Failed to persist notification ${sbn.key}", error)
        }.isSuccess

        if (!ingestSucceeded) {
            repository.recordCaptureDiagnostic(
                packageName = sbn.packageName,
                appLabel = appLabel,
                titlePreview = finalTitle,
                outcome = CaptureOutcome.FALLBACK_KEPT_ORIGINAL,
                detail = "Storage error while saving alert; kept original notification in shade."
            )
            return
        }

        // Priority contacts ALWAYS break through to the shade no matter what.
        // Non-priority messages are completely blocked from the shade while Priority Shield is enabled,
        // unless repeat-sender escalation detects an urgent burst in the same held conversation.
        // Never buzz the shade for an update whose newest turn is the user's own outgoing reply.
        val repeatSenderBreakthrough = !isCatchUp &&
            !isPriorityBreakthrough &&
            !extracted.isLatestTurnFromUser &&
            priorityPrefs.enabled &&
            priorityPrefs.repeatSenderEscalation &&
            PriorityShieldPolicy.shouldEscalateRepeatSender(
                prefs = priorityPrefs,
                incomingTurns = extracted.conversationTurns,
                recentThreadPostTimes = repository.getRecentThreadPostTimes(
                    packageName = sbn.packageName,
                    title = finalTitle,
                    excludeKey = sbn.key
                ),
                postTime = sbn.postTime
            )
        val shouldDeliverShadeAlert = when {
            extracted.isLatestTurnFromUser -> false
            isPriorityBreakthrough -> true
            repeatSenderBreakthrough -> true
            priorityPrefs.enabled -> false
            else -> shadeMode == ShadeMode.NEPHO_ALERT
        }

        // If configured to deliver a shade alert (or Priority breakthrough) without POST_NOTIFICATIONS
        // permission, keep the original shade notification so the user never misses a Priority alert.
        if (shouldDeliverShadeAlert && !LocalPulseNotifier.hasNotificationPermission(applicationContext)) {
            repository.recordCaptureDiagnostic(
                packageName = sbn.packageName,
                appLabel = appLabel,
                titlePreview = finalTitle,
                outcome = CaptureOutcome.FALLBACK_KEPT_ORIGINAL,
                detail = when {
                    matchedPriorityContact != null -> "Priority contact matched — kept original shade alert because Nepho alert permission is off."
                    isPriorityApp -> "Priority app — kept original shade alert because Nepho alert permission is off."
                    else -> "Captured to Feed; kept original shade alert because Nepho shade permission is off."
                }
            )
            return
        }

        // Suppress the original app notification so only Nepho surfaces it (or holds it quietly)
        selfCancelTracker.recordSelfCancel(sbn.key, sbn.postTime)
        try {
            cancelNotification(sbn.key)
        } catch (_: Exception) {
            // Listener may have disconnected concurrently
        }

        if (shouldDeliverShadeAlert) {
            LocalPulseNotifier.postInteractiveLocalNotification(
                context = applicationContext,
                repository = repository,
                key = sbn.key,
                notificationId = localNotificationId,
                packageName = sbn.packageName,
                appLabel = appLabel,
                title = finalTitle,
                body = finalBody,
                canReply = canReply,
                secondaryActions = orderedSecondaryLabels,
                registerLocalFallbackHandle = false,
                isPriority = isPriorityBreakthrough || repeatSenderBreakthrough,
                fallbackReplyActionLabel = fallbackReplyLabel,
                fallbackReplyPendingIntent = fallbackReplyPendingIntent
            )
        }

        val outcome = if (isCatchUp) CaptureOutcome.CAPTURED_CATCHUP else CaptureOutcome.CAPTURED
        val routeText = when {
            matchedPriorityContact != null -> "Priority Contact Breakthrough (Immediate Alert + Feed)"
            isPriorityApp -> "Priority App Breakthrough (Immediate Alert + Feed)"
            repeatSenderBreakthrough -> "Repeat-Sender Escalation (Immediate Alert + Feed)"
            priorityPrefs.enabled -> "Held by Priority Shield (Blocked from shade until pull)"
            shadeMode == ShadeMode.NEPHO_ALERT -> "Feed + Nepho Alert"
            shadeMode == ShadeMode.SILENT -> "Feed only (Silent)"
            else -> "Blocked"
        }
        val detail = if (isCatchUp) {
            "Recovered during reconnect catch-up • $routeText"
        } else {
            "Captured & original suppressed • $routeText"
        }
        repository.recordCaptureDiagnostic(
            packageName = sbn.packageName,
            appLabel = appLabel,
            titlePreview = finalTitle,
            outcome = outcome,
            detail = detail
        )
    }

    private fun resolveAppLabel(packageName: String): String {
        val supported = SupportedApp.fromPackageName(packageName)
        if (supported != SupportedApp.OTHER) {
            return supported.displayName
        }
        return try {
            val info = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(info).toString().ifBlank {
                formatPackageFallback(packageName)
            }
        } catch (_: Exception) {
            formatPackageFallback(packageName)
        }
    }

    private fun formatPackageFallback(packageName: String): String {
        val raw = packageName.substringAfterLast('.').ifBlank { packageName }
        return raw.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
        }
    }

    private fun removalReasonLabel(reason: Int): String = when (reason) {
        REASON_CLICK -> "opened"
        REASON_CANCEL -> "swiped away"
        REASON_CANCEL_ALL -> "cleared all"
        REASON_APP_CANCEL -> "cleared by app"
        REASON_APP_CANCEL_ALL -> "cleared all by app"
        REASON_GROUP_SUMMARY_CANCELED -> "group swiped away"
        REASON_SNOOZED -> "snoozed in shade"
        REASON_PACKAGE_BANNED -> "app notifications turned off"
        REASON_CHANNEL_BANNED -> "channel muted"
        else -> "reason $reason"
    }

    companion object {
        private const val TAG = "NephoListener"

        @Volatile
        private var activeInstance: WeakReference<NephoNotificationListener>? = null

        private val _listenerConnected = MutableStateFlow(false)
        val listenerConnectedFlow: StateFlow<Boolean> = _listenerConnected.asStateFlow()

        private val _lastConnectedAt = MutableStateFlow<Long?>(null)
        val lastConnectedAtFlow: StateFlow<Long?> = _lastConnectedAt.asStateFlow()

        private val NEPHO_SHADE_DISMISS_REASONS = setOf(
            REASON_CANCEL,
            REASON_CANCEL_ALL,
            REASON_GROUP_SUMMARY_CANCELED,
            REASON_SNOOZED
        )

        private val SYNCABLE_REMOVAL_REASONS = setOf(
            REASON_CLICK,
            REASON_CANCEL,
            REASON_CANCEL_ALL,
            REASON_APP_CANCEL,
            REASON_APP_CANCEL_ALL,
            REASON_GROUP_SUMMARY_CANCELED,
            REASON_SNOOZED,
            REASON_PACKAGE_BANNED,
            REASON_CHANNEL_BANNED
        )

        fun isListenerEnabled(context: Context): Boolean {
            return NotificationManagerCompat.getEnabledListenerPackages(context)
                .contains(context.packageName)
        }

        fun requestRebindService(context: Context): Boolean {
            return runCatching {
                requestRebind(ComponentName(context, NephoNotificationListener::class.java))
                true
            }.onFailure { e ->
                Log.w(TAG, "requestRebind failed", e)
            }.getOrDefault(false)
        }

        /**
         * Two-stage recovery for a stalled ("yellow light") notification listener:
         * cycles the listener service component registration via PackageManager and
         * immediately requests Android's NotificationManagerService to rebind it.
         */
        fun resetAndRebindService(context: Context): Boolean {
            val component = ComponentName(context, NephoNotificationListener::class.java)
            val componentCycled = runCatching {
                val pm = context.packageManager
                pm.setComponentEnabledSetting(
                    component,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    android.content.pm.PackageManager.DONT_KILL_APP
                )
                pm.setComponentEnabledSetting(
                    component,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    android.content.pm.PackageManager.DONT_KILL_APP
                )
                true
            }.onFailure { e ->
                Log.w(TAG, "Component toggle during listener reset failed", e)
            }.getOrDefault(false)

            val rebindRequested = requestRebindService(context)
            return componentCycled || rebindRequested
        }

        fun cancelSystemNotification(key: String) {
            try {
                activeInstance?.get()?.cancelNotification(key)
            } catch (_: Exception) {
                // Ignore if listener is not actively bound
            }
        }

        /**
         * Clears every active system notification posted by [packageName] (used when an app
         * is blocked). Phone call notifications are always left untouched.
         */
        fun cancelActiveNotificationsForPackage(packageName: String) {
            val listener = activeInstance?.get() ?: return
            try {
                listener.activeNotifications
                    ?.filter { sbn ->
                        sbn.packageName == packageName &&
                            !PriorityShieldPolicy.isProtectedCallNotification(
                                packageName = sbn.packageName,
                                category = sbn.notification?.category
                            )
                    }
                    ?.forEach { listener.cancelNotification(it.key) }
            } catch (_: Exception) {
                // Ignore if listener is not actively bound
            }
        }

        /** Sweeps active shade notifications into Nepho when the user manually initiates a pull. */
        fun triggerManualCatchUp(context: Context) {
            val listener = activeInstance?.get() ?: return
            val snapshot = runCatching { listener.activeNotifications?.toList().orEmpty() }
                .getOrDefault(emptyList())
            if (snapshot.isEmpty()) return
            val repository = PulseRepository.getInstance(context.applicationContext)
            listener.serviceScope.launch {
                listener.catchUpActiveNotifications(repository, snapshot)
            }
        }

        @Suppress("DEPRECATION")
        internal fun extractNotificationContent(
            notification: Notification,
            appLabel: String,
            postTime: Long = notification.`when`.takeIf { it > 0L } ?: System.currentTimeMillis()
        ): ExtractedNotificationContent {
            val extras = notification.extras ?: Bundle.EMPTY
            val conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
                ?.toString()?.trim().orEmpty()
            val bigTitle = extras.getCharSequence(Notification.EXTRA_TITLE_BIG)
                ?.toString()?.trim().orEmpty()
            val normalTitle = extras.getCharSequence(Notification.EXTRA_TITLE)
                ?.toString()?.trim().orEmpty()
            val resolvedTitle = conversationTitle.ifEmpty { normalTitle }.ifEmpty { bigTitle }

            // Identify the local device user so replies made inside messaging apps are pulled accurately
            val selfPerson: Person? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching { extras.getParcelable<Person>(Notification.EXTRA_MESSAGING_PERSON) }.getOrNull()
            } else {
                null
            }
            val selfDisplayName = extras.getCharSequence(Notification.EXTRA_SELF_DISPLAY_NAME)
                ?.toString()?.trim().orEmpty()
                .ifEmpty {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        selfPerson?.name?.toString()?.trim().orEmpty()
                    } else {
                        ""
                    }
                }
            val selfKey = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) selfPerson?.key?.trim() else null
            val selfUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) selfPerson?.uri?.trim() else null

            // 1. MessagingStyle (Google Messages, WhatsApp, Discord, Slack, GroupMe, etc.)
            // Read BOTH EXTRA_HISTORIC_MESSAGES (where messaging apps often place the user's prior replies)
            // and EXTRA_MESSAGES, plus EXTRA_REMOTE_INPUT_HISTORY.
            val historicMessages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                extras.getParcelableArray(Notification.EXTRA_HISTORIC_MESSAGES)
            } else {
                null
            }
            val rawMessages = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
            val activePreviewLines = mutableListOf<String>()
            val historicPreviewLines = mutableListOf<String>()
            val extractedTurns = mutableListOf<ConversationTurn>()
            var latestMessagingSender = ""
            var messagingHasMedia = false
            var fallbackSeqOffset = 0L

            fun collectMessagingBundle(entry: android.os.Parcelable?, isHistoric: Boolean) {
                val bundle = entry as? Bundle ?: return
                val msgText = bundle.getCharSequence("text")?.toString()?.trim().orEmpty()
                val senderPerson = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    bundle.getParcelable<Person>("sender_person")
                } else {
                    null
                }
                val senderName = extractSenderName(bundle)
                val senderKey = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) senderPerson?.key?.trim() else null
                val senderUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) senderPerson?.uri?.trim() else null
                val isFromUser = isMessagingSenderSelf(
                    hasSenderPerson = senderPerson != null,
                    senderName = senderName,
                    senderKey = senderKey,
                    senderUri = senderUri,
                    selfDisplayName = selfDisplayName,
                    selfKey = selfKey,
                    selfUri = selfUri,
                    conversationTitle = resolvedTitle
                )
                if (bundle.getParcelable<android.net.Uri>("uri") != null) {
                    messagingHasMedia = true
                }
                if (msgText.isNotEmpty()) {
                    val rawTime = bundle.getLong("time", 0L)
                    val resolvedTime = if (rawTime > 0L) {
                        rawTime
                    } else {
                        (postTime - 1000L + fallbackSeqOffset++).coerceAtLeast(1L)
                    }
                    if (!isFromUser && senderName.isNotEmpty()) {
                        latestMessagingSender = senderName
                    }
                    extractedTurns.add(
                        ConversationTurn(
                            text = msgText,
                            timestamp = resolvedTime,
                            senderName = if (isFromUser) "" else senderName,
                            isFromUser = isFromUser
                        )
                    )
                    val formatted = when {
                        isFromUser -> "You: $msgText"
                        senderName.isNotEmpty() && !senderName.equals(resolvedTitle, ignoreCase = true) ->
                            "$senderName: $msgText"
                        else -> msgText
                    }
                    if (isHistoric) {
                        historicPreviewLines.add(formatted)
                    } else {
                        activePreviewLines.add(formatted)
                    }
                }
            }

            historicMessages?.forEach { collectMessagingBundle(it, isHistoric = true) }
            rawMessages?.forEach { collectMessagingBundle(it, isHistoric = false) }

            // Also capture replies stored in EXTRA_REMOTE_INPUT_HISTORY (newest at index 0)
            val remoteInputHistory = extras.getCharSequenceArray(Notification.EXTRA_REMOTE_INPUT_HISTORY)
                ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
                ?.reversed()
                .orEmpty()
            if (remoteInputHistory.isNotEmpty()) {
                val existingUserNorms = extractedTurns
                    .filter { it.isFromUser }
                    .map { it.text.trim().lowercase(Locale.ROOT) }
                    .toMutableSet()
                val baseHistoryTime = (extractedTurns.maxOfOrNull { it.timestamp } ?: postTime)
                remoteInputHistory.forEachIndexed { idx, replyText ->
                    val norm = replyText.lowercase(Locale.ROOT)
                    if (existingUserNorms.add(norm)) {
                        extractedTurns.add(
                            ConversationTurn(
                                text = replyText,
                                timestamp = baseHistoryTime + idx + 1L,
                                senderName = "",
                                isFromUser = true
                            )
                        )
                        activePreviewLines.add("You: $replyText")
                    }
                }
            }

            val dedupedTurns = mergeConversationTurns(emptyList(), extractedTurns)
            val previewSource = activePreviewLines.ifEmpty { historicPreviewLines }
            val messagingBody = previewSource.takeLast(3).joinToString("\n").trim()

            // 2. BigTextStyle
            val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?.toString()?.trim().orEmpty()

            // 3. InboxStyle (Gmail, Outlook, multi-message summaries)
            val inboxLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
                ?.mapNotNull { it?.toString()?.trim()?.takeIf { line -> line.isNotEmpty() } }
                ?.take(5)
                ?.joinToString("\n")
                .orEmpty()

            // 4. Standard text & subtext
            val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)
                ?.toString()?.trim().orEmpty()
            val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)
                ?.toString()?.trim().orEmpty()

            val directBody = when {
                messagingBody.isNotEmpty() -> messagingBody
                bigText.isNotEmpty() -> bigText
                inboxLines.isNotEmpty() -> inboxLines
                normalText.isNotEmpty() -> normalText
                else -> ""
            }
            val finalTitle = resolvedTitle.ifEmpty { latestMessagingSender }.ifEmpty { appLabel }
            val hasMedia = messagingHasMedia ||
                extras.containsKey(Notification.EXTRA_PICTURE) ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    extras.containsKey(Notification.EXTRA_PICTURE_ICON))

            val combinedMessagingBundles: Array<android.os.Parcelable>? = when {
                historicMessages != null && rawMessages != null -> historicMessages + rawMessages
                rawMessages != null -> rawMessages
                else -> historicMessages
            }
            val senderHints = extractSenderHints(
                extras = extras,
                rawMessages = combinedMessagingBundles,
                selfDisplayName = selfDisplayName,
                selfKey = selfKey,
                selfUri = selfUri,
                conversationTitle = resolvedTitle
            )

            return ExtractedNotificationContent(
                title = if (resolvedTitle.isNotEmpty() || latestMessagingSender.isNotEmpty()) finalTitle else "",
                body = directBody.ifEmpty { subText },
                hasDirectBodyText = directBody.isNotEmpty(),
                hasMedia = hasMedia,
                senderHints = senderHints,
                conversationTurns = dedupedTurns,
                isLatestTurnFromUser = dedupedTurns.lastOrNull()?.isFromUser == true,
                // EXTRA_SUB_TEXT carries the source account (e.g. Gmail/Outlook account email)
                accountHint = subText
            )
        }

        internal fun isMessagingSenderSelf(
            hasSenderPerson: Boolean,
            senderName: String,
            senderKey: String?,
            senderUri: String?,
            selfDisplayName: String,
            selfKey: String?,
            selfUri: String?,
            conversationTitle: String
        ): Boolean {
            val cleanSender = senderName.trim()
            // Android MessagingStyle convention: a null sender (no Person and no name) means the local user
            if (!hasSenderPerson && cleanSender.isEmpty()) return true
            if (!selfKey.isNullOrBlank() && !senderKey.isNullOrBlank() && senderKey == selfKey) return true
            if (!selfUri.isNullOrBlank() && !senderUri.isNullOrBlank() && senderUri.equals(selfUri, ignoreCase = true)) {
                return true
            }
            val cleanSelf = selfDisplayName.trim()
            val cleanTitle = conversationTitle.trim()
            if (cleanSelf.isNotEmpty() &&
                cleanSender.equals(cleanSelf, ignoreCase = true) &&
                !cleanSelf.equals(cleanTitle, ignoreCase = true)
            ) {
                return true
            }
            if ((cleanSender.equals("You", ignoreCase = true) || cleanSender.equals("Me", ignoreCase = true)) &&
                !cleanSender.equals(cleanTitle, ignoreCase = true)
            ) {
                return true
            }
            return false
        }

        @Suppress("DEPRECATION")
        private fun extractSenderHints(
            extras: Bundle,
            rawMessages: Array<android.os.Parcelable>?,
            selfDisplayName: String = "",
            selfKey: String? = null,
            selfUri: String? = null,
            conversationTitle: String = ""
        ): List<String> {
            val hints = LinkedHashSet<String>()
            fun addHint(raw: String?) {
                val clean = raw?.trim()?.removePrefix("mailto:")?.removePrefix("tel:")?.trim().orEmpty()
                if (clean.isNotEmpty()) hints.add(clean)
            }

            addHint(extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString())
            addHint(extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString())
            addHint(extras.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString())
            addHint(extras.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString())
            addHint(extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString())

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching {
                    extras.getParcelableArrayList<Person>(Notification.EXTRA_PEOPLE_LIST)
                }.getOrNull()?.forEach { person ->
                    addHint(person.name?.toString())
                    addHint(person.uri)
                    addHint(person.key)
                }
            }
            runCatching {
                extras.getStringArray(Notification.EXTRA_PEOPLE)
            }.getOrNull()?.forEach { addHint(it) }

            rawMessages?.forEach { entry ->
                val bundle = entry as? Bundle ?: return@forEach
                val senderName = extractSenderName(bundle)
                val person = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    bundle.getParcelable<Person>("sender_person")
                } else {
                    null
                }
                val isSelf = isMessagingSenderSelf(
                    hasSenderPerson = person != null,
                    senderName = senderName,
                    senderKey = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) person?.key?.trim() else null,
                    senderUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) person?.uri?.trim() else null,
                    selfDisplayName = selfDisplayName,
                    selfKey = selfKey,
                    selfUri = selfUri,
                    conversationTitle = conversationTitle
                )
                if (!isSelf) {
                    addHint(senderName)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        addHint(person?.uri)
                        addHint(person?.key)
                    }
                }
            }

            return hints.toList()
        }

        @Suppress("DEPRECATION")
        private fun extractSenderName(messageBundle: Bundle): String {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val person = messageBundle.getParcelable<Person>("sender_person")
                val personName = person?.name?.toString()?.trim().orEmpty()
                if (personName.isNotEmpty()) return personName
            }
            return messageBundle.getCharSequence("sender")?.toString()?.trim().orEmpty()
        }
    }
}
