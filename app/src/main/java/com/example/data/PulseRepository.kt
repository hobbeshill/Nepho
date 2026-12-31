package com.example.data

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.example.data.local.CaptureDiagnosticEntity
import com.example.data.local.ExtractedLinkEntity
import com.example.data.local.DigestEventEntity
import com.example.data.local.PulseDao
import com.example.data.local.PulseDatabase
import com.example.data.local.PulseNotificationEntity
import com.example.data.local.SessionPreferences
import com.example.data.local.TaskItemEntity
import com.example.notifications.NephoNotificationListener
import com.example.widget.NephoWidgetSnapshot
import com.example.widget.NephoWidgetSnapshotBuilder
import com.example.widget.NephoWidgetUpdater
import com.example.worker.ReminderWorker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

data class NativeReplyHandle(
    val replyPendingIntent: PendingIntent?,
    val frameworkRemoteInputs: Array<android.app.RemoteInput>? = null,
    val compatRemoteInput: RemoteInput? = null,
    val secondaryActionIntents: Map<String, PendingIntent> = emptyMap(),
    val isSelfBroadcast: Boolean = false,
    val fallbackReplyPendingIntent: PendingIntent? = null,
    val fallbackReplyLabel: String? = null,
    val deletePendingIntent: PendingIntent? = null
)

class PulseRepository private constructor(
    private val appContext: Context,
    private val dao: PulseDao,
    val sessionPreferences: SessionPreferences
) {
    private val actionHandleMap = ConcurrentHashMap<String, NativeReplyHandle>()
    private val threadActionHandleMap = ConcurrentHashMap<String, NativeReplyHandle>()
    private val contentIntentMap = ConcurrentHashMap<String, PendingIntent>()
    private val threadContentIntentMap = ConcurrentHashMap<String, PendingIntent>()
    private val retentionCutoffTicker = MutableStateFlow(computeRetentionCutoff())
    private val sourceDeletionMutex = Mutex()

    fun registerContentIntent(key: String, intent: PendingIntent?) {
        if (intent != null) contentIntentMap[key] = intent else contentIntentMap.remove(key)
    }

    fun registerThreadContentIntent(threadId: String, intent: PendingIntent?) {
        if (intent != null) threadContentIntentMap[threadId] = intent
    }

    private fun buildBalSafeActivityOptions(): Bundle? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ActivityOptions.makeBasic().apply {
                setPendingIntentBackgroundActivityStartMode(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
                    } else {
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    }
                )
            }.toBundle()
        } else {
            null
        }

    private fun sendPendingIntentSafely(
        pendingIntent: PendingIntent,
        fillInIntent: Intent? = null
    ): Boolean {
        return try {
            val options = buildBalSafeActivityOptions()
            if (options != null) {
                pendingIntent.send(appContext, 0, fillInIntent, null, null, null, options)
            } else {
                pendingIntent.send(appContext, 0, fillInIntent)
            }
            true
        } catch (e: PendingIntent.CanceledException) {
            Log.w("PulseRepository", "PendingIntent expired before dispatch", e)
            false
        } catch (e: SecurityException) {
            Log.w("PulseRepository", "SecurityException while dispatching PendingIntent", e)
            false
        }
    }

    /** Opens a source notification link, with an optional conversation fallback for reply flows. */
    fun openSourceConversation(key: String, threadId: String? = null): Boolean {
        val directIntent = contentIntentMap[key]
        if (directIntent != null) {
            if (sendPendingIntentSafely(directIntent)) return true
            contentIntentMap.remove(key, directIntent)
        }
        if (threadId != null) {
            val threadIntent = threadContentIntentMap[threadId]
            if (threadIntent != null) {
                if (sendPendingIntentSafely(threadIntent)) return true
                threadContentIntentMap.remove(threadId, threadIntent)
            }
        }
        return false
    }

    /**
     * Opens only this notification's source-provided link and clears it once dispatched.
     */
    suspend fun openSourceConversationAndClear(key: String, threadId: String? = null): Boolean {
        val opened = openSourceConversation(key, threadId)
        if (opened) {
            dismissNotification(key)
        }
        return opened
    }

    /**
     * Last-resort fallback when the original thread PendingIntent has expired (e.g. after a
     * process restart): opens the source app's launcher screen so a tap on the app name
     * always goes somewhere useful. The message stays in the Feed since the exact thread
     * could not be opened.
     */
    fun launchSourceApp(packageName: String): Boolean {
        val intent = appContext.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            appContext.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            Log.w("PulseRepository", "Cannot launch $packageName", e)
            false
        } catch (e: SecurityException) {
            Log.w("PulseRepository", "Cannot launch $packageName", e)
            false
        }
    }

    fun registerNativeActionHandle(key: String, handle: NativeReplyHandle?) {
        if (handle == null) actionHandleMap.remove(key) else actionHandleMap[key] = handle
    }

    fun registerThreadActionHandle(threadId: String, handle: NativeReplyHandle) {
        threadActionHandleMap[threadId] = handle
    }

    fun isSourceDeleteAction(key: String, label: String): Boolean {
        if (isDeleteActionLabel(label)) return true
        val handle = actionHandleMap[key]?.takeUnless { it.isSelfBroadcast } ?: return false
        return handle.deletePendingIntent != null &&
            handle.secondaryActionIntents[label] == handle.deletePendingIntent
    }

    fun getNativeReplyActionIntent(key: String, threadId: String? = null): PendingIntent? {
        val handle = actionHandleMap[key] ?: threadId?.let { threadActionHandleMap[it] } ?: return null
        return handle.fallbackReplyPendingIntent
            ?: handle.secondaryActionIntents.entries.firstOrNull { (label, _) ->
                isNativeReplyActionLabel(label)
            }?.value
    }

    fun canSendGifReply(key: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return actionHandleMap[key]?.frameworkRemoteInputs
            ?.any { input -> input.allowedDataTypes.any(::supportsGifMimeType) } == true
    }

    fun shouldDirectShareGif(key: String, packageName: String): Boolean =
        GifReplyStore.shouldDirectShareGif(packageName, canSendGifReply(key))

    fun stageGifAttachment(sourceUri: Uri): CachedGifAttachment? =
        GifReplyStore.cacheGifFromUri(appContext, sourceUri)

    fun refreshRetentionTicker() {
        retentionCutoffTicker.value = computeRetentionCutoff()
    }

    val activeNotificationsFlow: Flow<List<PulseNotificationItem>> =
        dao.observeAllActiveNotifications().map { entities ->
            entities.map { it.toDomain() }
        }

    val activeLinksFlow: Flow<List<ExtractedLinkItem>> =
        dao.observeAllActiveLinks().map { entities ->
            entities.map { it.toDomain() }
        }

    val captureDiagnosticsFlow: Flow<List<CaptureDiagnosticEntity>> =
        dao.observeCaptureDiagnostics(MAX_DIAGNOSTIC_ROWS)

    suspend fun recordCaptureDiagnostic(
        packageName: String,
        appLabel: String,
        titlePreview: String,
        outcome: CaptureOutcome,
        detail: String,
        timestamp: Long = System.currentTimeMillis()
    ) {
        dao.recordCaptureDiagnostic(
            entry = CaptureDiagnosticEntity(
                timestamp = timestamp,
                packageName = packageName,
                appLabel = appLabel,
                titlePreview = titlePreview.take(80),
                outcome = outcome.name,
                detail = detail
            ),
            maxRows = MAX_DIAGNOSTIC_ROWS
        )
    }

    suspend fun clearCaptureDiagnostics() {
        dao.clearCaptureDiagnostics()
    }

    suspend fun initializeSession(): Long {
        return sessionPreferences.ensureSessionOpenedAt()
    }

    suspend fun loadWidgetSnapshot(): NephoWidgetSnapshot {
        val sessionOpenedAt = sessionPreferences.ensureSessionOpenedAt()
        val active = dao.getAllActiveNotificationsSnapshot().map { it.toDomain() }
        return NephoWidgetSnapshotBuilder.build(
            activeNotifications = active,
            sessionOpenedAt = sessionOpenedAt,
            isNotificationAccessGranted = NephoNotificationListener.isListenerEnabled(appContext)
        )
    }

    suspend fun purgeExpired(): Int {
        val now = System.currentTimeMillis()
        val cutoff = now - RETENTION_WINDOW_MS
        retentionCutoffTicker.value = cutoff
        val removed = dao.purgeExpiredBefore(cutoff)
        // Clean up stale handles if keys no longer exist
        if (removed > 0) {
            for (key in actionHandleMap.keys + contentIntentMap.keys) {
                if (dao.getByKey(key) == null) {
                    actionHandleMap.remove(key)
                    contentIntentMap.remove(key)
                }
            }
            NotificationImageStore.purgeOrphans(appContext, dao.getAllImageUris().toSet())
            NephoWidgetUpdater.requestUpdate(appContext)
        }
        return removed
    }

    suspend fun ingestNotification(
        key: String,
        notificationId: Int,
        packageName: String,
        appLabel: String,
        title: String,
        body: String,
        postTime: Long,
        canReply: Boolean,
        secondaryActions: List<String>,
        sourceChannel: String,
        imageUri: String? = null,
        conversationTurns: List<ConversationTurn> = emptyList(),
        isSelfUpdate: Boolean = false,
        account: String? = null
    ): IngestResult {
        val existing = dao.getByKey(key)
        val recentThreadRows = dao.getRecentByThread(packageName, title)
            .filter { row ->
                postTime - row.postTime <= RETENTION_WINDOW_MS &&
                    row.sourceChannel != SOURCE_CHANNEL_FILTERED
            }
        val parsedUrls = UrlExtractor.extractUrls(title, body)
        val urlStrings = parsedUrls.map { it.url }
        val preserveStar = existing?.isStarred == true
        // The user's own reply keeps the thread in the Priority inbox even when it arrives as a new row.
        val inheritedPriorityChannel = (existing?.sourceChannel?.let { listOf(it) }.orEmpty() +
            if (isSelfUpdate) recentThreadRows.map { it.sourceChannel } else emptyList())
            .firstOrNull { PriorityShieldPolicy.decodePriorityContactId(it) != null }
        val effectiveSourceChannel = if (
            inheritedPriorityChannel != null &&
            PriorityShieldPolicy.decodePriorityContactId(sourceChannel) == null
        ) {
            inheritedPriorityChannel
        } else {
            sourceChannel
        }

        // Gather prior conversation turns & user replies from this key and recent rows in the same thread
        val priorRows = buildList {
            recentThreadRows.forEach { add(it) }
            if (existing != null && recentThreadRows.none { it.key == existing.key }) {
                add(existing)
            }
        }.sortedBy { it.postTime }

        val priorReplies = priorRows.flatMap { PulseJsonCodec.decodeReplies(it.repliesJson) }
        val priorTurns = priorRows.flatMap { row ->
            val storedTurns = PulseJsonCodec.decodeConversationTurns(row.conversationTurnsJson)
            val rowRepliesAsTurns = PulseJsonCodec.decodeReplies(row.repliesJson).map { reply ->
                ConversationTurn(
                    text = reply.text,
                    timestamp = reply.sentAt,
                    senderName = "",
                    isFromUser = true
                )
            }
            if (storedTurns.isNotEmpty()) {
                storedTurns + rowRepliesAsTurns
            } else {
                rowRepliesAsTurns
            }
        }

        val incomingUserReplies = conversationTurns
            .filter { it.isFromUser }
            .map { turn -> ReplyEntry(text = turn.text, sentAt = turn.timestamp) }
        val mergedReplies = mergeUserReplies(priorReplies, incomingUserReplies)
        val mergedTurns = if (conversationTurns.isNotEmpty() || priorTurns.isNotEmpty()) {
            val effectiveIncomingTurns = conversationTurns.ifEmpty {
                listOf(
                    ConversationTurn(
                        text = body,
                        timestamp = postTime,
                        senderName = "",
                        isFromUser = isSelfUpdate
                    )
                )
            }
            mergeConversationTurns(priorTurns, effectiveIncomingTurns)
        } else {
            emptyList()
        }

        val entity = PulseNotificationEntity(
            key = key,
            notificationId = notificationId,
            packageName = packageName,
            appLabel = appLabel,
            title = title,
            body = body,
            postTime = postTime,
            isRead = if (isSelfUpdate) (existing?.isRead ?: true) else false,
            isDismissed = false,
            canReply = canReply,
            secondaryActionsJson = PulseJsonCodec.encodeStringList(secondaryActions),
            repliesJson = PulseJsonCodec.encodeReplies(mergedReplies),
            urlsJson = PulseJsonCodec.encodeStringList(urlStrings),
            imageUri = imageUri,
            sourceChannel = effectiveSourceChannel,
            isStarred = preserveStar,
            reminderAt = existing?.reminderAt,
            reminderNote = existing?.reminderNote,
            conversationTurnsJson = PulseJsonCodec.encodeConversationTurns(mergedTurns),
            account = account?.takeIf { it.isNotBlank() } ?: existing?.account
        )

        val linkEntities = parsedUrls.map { parsed ->
            ExtractedLinkEntity(
                id = UrlExtractor.deterministicId(parsed.normalizedUrl),
                url = parsed.url,
                normalizedUrl = parsed.normalizedUrl,
                domain = parsed.domain,
                parentNotificationKey = key,
                packageName = packageName,
                appLabel = appLabel,
                senderTitle = title,
                postTime = postTime,
                isStarred = preserveStar
            )
        }

        dao.insertNotificationAndLinks(entity, linkEntities)
        NephoWidgetUpdater.requestUpdate(appContext)
        return IngestResult(
            extractedLinkCount = linkEntities.size,
            purgedExpiredCount = 0
        )
    }

    suspend fun getNotificationByKey(key: String): PulseNotificationEntity? =
        dao.getByKey(key)

    /**
     * Stores a minimal hidden record for a notification Nepho is about to suppress from the
     * shade WITHOUT normal capture (e.g. a non-communication alert blocked by the Priority
     * Shield). Guarantees nothing is ever silently lost to a misclassification: the content
     * stays recoverable in Room until the retention purge. Never overwrites a real captured
     * record for the same key.
     */
    suspend fun recordFilteredCapture(
        key: String,
        notificationId: Int,
        packageName: String,
        appLabel: String,
        title: String,
        body: String,
        postTime: Long
    ): Boolean {
        val existing = dao.getByKey(key)
        if (existing != null && existing.sourceChannel != SOURCE_CHANNEL_FILTERED) return true
        return runCatching {
            dao.insertNotification(
                PulseNotificationEntity(
                    key = key,
                    notificationId = notificationId,
                    packageName = packageName,
                    appLabel = appLabel,
                    title = title,
                    body = body,
                    postTime = postTime,
                    isRead = true,
                    sourceChannel = SOURCE_CHANNEL_FILTERED,
                    isStarred = existing?.isStarred == true
                )
            )
        }.onFailure { error ->
            Log.e("PulseRepository", "Failed to store filtered capture for $key", error)
        }.isSuccess
    }

    /**
     * Post times of recently captured notifications in the same thread, excluding [excludeKey].
     * Used by repeat-sender escalation to detect message bursts across separate notifications.
     */
    suspend fun getRecentThreadPostTimes(
        packageName: String,
        title: String,
        excludeKey: String
    ): List<Long> =
        dao.getRecentByThread(packageName, title)
            .filter { it.key != excludeKey && it.sourceChannel != SOURCE_CHANNEL_FILTERED }
            .map { it.postTime }

    suspend fun toggleNotificationStar(key: String): Boolean {
        val existing = dao.getByKey(key) ?: return false
        val next = !existing.isStarred
        dao.setNotificationStarred(key, next)
        NephoWidgetUpdater.requestUpdate(appContext)
        return next
    }

    suspend fun toggleLinkStar(linkId: String, currentlyStarred: Boolean): Boolean {
        val next = !currentlyStarred
        dao.setLinkStarred(linkId, next)
        return next
    }

    suspend fun scheduleReminder(key: String, triggerAtMillis: Long, reminderNote: String?) {
        val cleanNote = reminderNote?.trim()?.takeIf { it.isNotEmpty() }
        dao.updateReminder(key, triggerAtMillis, cleanNote)
        ReminderWorker.scheduleReminder(appContext, key, triggerAtMillis, cleanNote)
    }

    suspend fun cancelReminder(key: String) {
        dao.updateReminder(key, null, null)
        ReminderWorker.cancelReminder(appContext, key)
    }

    suspend fun clearReminderMetadataOnly(key: String) {
        dao.updateReminder(key, null, null)
    }

    suspend fun markAsRead(key: String) {
        dao.markAsRead(key)
        NephoWidgetUpdater.requestUpdate(appContext)
    }

    suspend fun isAppOptedIn(packageName: String): Boolean =
        sessionPreferences.isAppOptedIn(packageName)

    suspend fun shouldPostShadeAlert(packageName: String): Boolean =
        sessionPreferences.getEffectiveShadeMode(packageName) == ShadeMode.NEPHO_ALERT

    suspend fun sendInlineReply(
        key: String,
        replyText: String,
        gifUri: Uri? = null,
        fromShadeReceiver: Boolean = false
    ): Boolean = sendReplyWithResult(
        key = key,
        replyText = replyText,
        gifAttachment = null,
        gifUri = gifUri,
        fromShadeReceiver = fromShadeReceiver
    ).success

    suspend fun sendReplyWithResult(
        key: String,
        replyText: String,
        gifAttachment: CachedGifAttachment? = null,
        gifUri: Uri? = null,
        fromShadeReceiver: Boolean = false
    ): ReplyDispatchResult {
        val trimmed = replyText.trim()
        val hasGif = gifAttachment != null || gifUri != null
        if (trimmed.isEmpty() && !hasGif) return ReplyDispatchResult(false)

        val existing = dao.getByKey(key) ?: return ReplyDispatchResult(false, deliveredToSourceApp = false)
        val threadId = pulseThreadId(existing.packageName, existing.title)
        val nativeHandle = actionHandleMap[key] ?: threadActionHandleMap[threadId]

        if (hasGif) {
            val supportsNativeGif = canSendGifReply(key)
            val useDirectShare = GifReplyStore.shouldDirectShareGif(
                packageName = existing.packageName,
                supportsNativeGifReply = supportsNativeGif
            )

            val resolvedAttachment: CachedGifAttachment? = when {
                gifAttachment != null -> gifAttachment
                gifUri != null && gifUri.authority == GifReplyStore.fileProviderAuthority(appContext) ->
                    CachedGifAttachment(filePath = "", shareUri = gifUri)
                gifUri != null -> GifReplyStore.cacheGifFromUri(appContext, gifUri)
                else -> null
            }

            // Native RemoteInput image/gif path: delivers the GIF inside the conversation itself.
            val nativeGifUri = resolvedAttachment?.shareUri ?: gifUri
            val canAttemptNative = !useDirectShare &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                nativeGifUri != null &&
                nativeGifUri.scheme == "content" &&
                supportsNativeGif
            if (canAttemptNative && nativeGifUri != null) {
                val shouldDispatchIntent = nativeHandle?.replyPendingIntent != null &&
                    (!fromShadeReceiver || !nativeHandle.isSelfBroadcast)
                var dispatched = false
                if (shouldDispatchIntent && nativeHandle != null) {
                    try {
                        val frameworkInputs = nativeHandle.frameworkRemoteInputs
                        if (!frameworkInputs.isNullOrEmpty()) {
                            runCatching {
                                appContext.grantUriPermission(
                                    existing.packageName,
                                    nativeGifUri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                                )
                            }
                            val fillInIntent = Intent()
                            frameworkInputs
                                .filter { input -> input.allowedDataTypes.any(::supportsGifMimeType) }
                                .forEach { input ->
                                    android.app.RemoteInput.addDataResultToIntent(
                                        input,
                                        fillInIntent,
                                        mapOf(GIF_MIME_TYPE to nativeGifUri)
                                    )
                                }
                            fillInIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            val resultsBundle = Bundle().apply {
                                frameworkInputs.forEach { ri ->
                                    if (trimmed.isNotEmpty()) putCharSequence(ri.resultKey, trimmed)
                                }
                            }
                            android.app.RemoteInput.addResultsToIntent(
                                frameworkInputs,
                                fillInIntent,
                                resultsBundle
                            )
                            nativeHandle.replyPendingIntent?.send(appContext, 0, fillInIntent)
                            dispatched = true
                        }
                    } catch (e: PendingIntent.CanceledException) {
                        Log.w("PulseRepository", "Native GIF reply intent expired; falling back to share", e)
                    }
                }
                if (dispatched) {
                    val savedPath = resolvedAttachment?.filePath?.takeIf { it.isNotBlank() }
                    recordReplyAndDismiss(
                        key = key,
                        existing = existing,
                        replyText = trimmed.ifEmpty { "GIF attachment" },
                        gifPath = savedPath
                    )
                    return ReplyDispatchResult(
                        success = true,
                        deliveryMode = GifDeliveryMode.NATIVE_REMOTE_INPUT
                    )
                }
                // Fall through to direct ACTION_SEND share as a last resort.
            }

            val shareUri = resolvedAttachment?.shareUri
                ?: return ReplyDispatchResult(
                    success = false,
                    deliveryMode = GifDeliveryMode.DIRECT_SHARE
                )
            val spec = GifReplyStore.buildDirectShareIntent(
                context = appContext,
                targetPackage = existing.packageName,
                targetAppLabel = existing.appLabel,
                gifUri = shareUri,
                caption = trimmed.ifEmpty { null }
            )
            val launched = try {
                appContext.startActivity(spec.intent)
                true
            } catch (e: ActivityNotFoundException) {
                Log.w("PulseRepository", "No activity available to share GIF for ${existing.packageName}", e)
                false
            } catch (e: SecurityException) {
                Log.w("PulseRepository", "Security exception while sharing GIF for ${existing.packageName}", e)
                false
            }
            if (!launched) {
                return ReplyDispatchResult(
                    success = false,
                    deliveryMode = GifDeliveryMode.DIRECT_SHARE,
                    usedChooserFallback = spec.usedChooserFallback
                )
            }

            val savedPath = resolvedAttachment.filePath.takeIf { it.isNotBlank() }
            recordReplyAndDismiss(
                key = key,
                existing = existing,
                replyText = trimmed.ifEmpty { "GIF attachment" },
                gifPath = savedPath
            )
            return ReplyDispatchResult(
                success = true,
                deliveryMode = GifDeliveryMode.DIRECT_SHARE,
                usedChooserFallback = spec.usedChooserFallback
            )
        }

        // Standard text-only inline reply path.
        if (nativeHandle?.isSelfBroadcast == true) {
            if (!fromShadeReceiver && nativeHandle.replyPendingIntent != null) {
                val fillInIntent = Intent()
                val compatInput = nativeHandle.compatRemoteInput
                if (compatInput != null) {
                    val resultsBundle = Bundle().apply {
                        putCharSequence(compatInput.resultKey, trimmed)
                    }
                    RemoteInput.addResultsToIntent(
                        arrayOf(compatInput),
                        fillInIntent,
                        resultsBundle
                    )
                    sendPendingIntentSafely(nativeHandle.replyPendingIntent, fillInIntent)
                }
            }
            recordReplyAndDismiss(
                key = key,
                existing = existing,
                replyText = trimmed,
                gifPath = null
            )
            return ReplyDispatchResult(
                success = true,
                deliveredToSourceApp = true
            )
        }

        val replyPendingIntent = nativeHandle?.replyPendingIntent
        var deliveredDirectly = false
        if (replyPendingIntent != null && nativeHandle != null) {
            val fillInIntent = Intent()
            val frameworkInputs = nativeHandle.frameworkRemoteInputs
            val compatInput = nativeHandle.compatRemoteInput
            val prepared = if (!frameworkInputs.isNullOrEmpty()) {
                val targetInputs = frameworkInputs
                    .filter { it.allowFreeFormInput }
                    .ifEmpty { frameworkInputs.toList() }
                    .toTypedArray()
                val resultsBundle = Bundle().apply {
                    targetInputs.forEach { ri ->
                        putCharSequence(ri.resultKey, trimmed)
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    android.app.RemoteInput.setResultsSource(
                        fillInIntent,
                        android.app.RemoteInput.SOURCE_FREE_FORM_INPUT
                    )
                }
                android.app.RemoteInput.addResultsToIntent(
                    targetInputs,
                    fillInIntent,
                    resultsBundle
                )
                true
            } else if (compatInput != null) {
                val resultsBundle = Bundle().apply {
                    putCharSequence(compatInput.resultKey, trimmed)
                }
                RemoteInput.addResultsToIntent(
                    arrayOf(compatInput),
                    fillInIntent,
                    resultsBundle
                )
                true
            } else {
                false
            }

            if (prepared) {
                deliveredDirectly = sendPendingIntentSafely(replyPendingIntent, fillInIntent)
                if (!deliveredDirectly) {
                    actionHandleMap.remove(key, nativeHandle)
                }
            }
        }

        if (deliveredDirectly) {
            recordReplyAndDismiss(
                key = key,
                existing = existing,
                replyText = trimmed,
                gifPath = null
            )
            return ReplyDispatchResult(
                success = true,
                deliveredToSourceApp = true
            )
        }

        // Direct RemoteInput handle is unavailable or expired (e.g., process restart or Gmail
        // activity-based Reply). Fall back cleanly to the app's native Reply action, original
        // conversation, or a pre-filled SMS/mailto composer rather than silently dropping the reply.
        val fallbackOpened = openReplyFallback(
            key = key,
            threadId = threadId,
            existing = existing,
            nativeHandle = nativeHandle,
            draftText = trimmed
        )
        if (fallbackOpened) {
            markAsRead(key)
        }
        return ReplyDispatchResult(
            success = fallbackOpened,
            deliveredToSourceApp = false,
            fallbackOpened = fallbackOpened
        )
    }

    private fun openReplyFallback(
        key: String,
        threadId: String,
        existing: PulseNotificationEntity,
        nativeHandle: NativeReplyHandle?,
        draftText: String
    ): Boolean {
        val nativeReplyIntent = nativeHandle?.fallbackReplyPendingIntent
            ?: nativeHandle?.secondaryActionIntents?.entries?.firstOrNull { (label, _) ->
                isNativeReplyActionLabel(label)
            }?.value
        if (nativeReplyIntent != null && sendPendingIntentSafely(nativeReplyIntent)) {
            return true
        }
        if (openSourceConversation(key, threadId)) {
            return true
        }
        return launchPrefilledComposerFallback(existing, draftText)
    }

    private fun launchPrefilledComposerFallback(
        existing: PulseNotificationEntity,
        draftText: String
    ): Boolean {
        val pkg = existing.packageName
        val intent = when {
            pkg in PriorityShieldPolicy.MESSAGING_PACKAGES -> {
                val phoneDigits = PriorityShieldPolicy.normalizePhoneDigits(existing.title)
                if (phoneDigits.length >= 7) {
                    Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$phoneDigits")).apply {
                        putExtra("sms_body", draftText)
                        setPackage(pkg)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                } else {
                    null
                }
            }
            pkg in PriorityShieldPolicy.GMAIL_PACKAGES -> {
                val emailRegex = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
                val targetEmail = emailRegex.find(existing.title)?.value
                    ?: emailRegex.find(existing.body)?.value
                if (targetEmail != null) {
                    Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$targetEmail")).apply {
                        putExtra(Intent.EXTRA_TEXT, draftText)
                        setPackage(pkg)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                } else {
                    null
                }
            }
            else -> null
        } ?: return false

        return try {
            appContext.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private suspend fun recordReplyAndDismiss(
        key: String,
        existing: PulseNotificationEntity,
        replyText: String,
        gifPath: String?
    ) {
        val now = System.currentTimeMillis()
        val currentReplies = PulseJsonCodec.decodeReplies(existing.repliesJson)
        val updatedReplies = mergeUserReplies(
            existing = currentReplies,
            incomingFromApp = listOf(
                ReplyEntry(
                    text = replyText,
                    sentAt = now,
                    gifPath = gifPath
                )
            )
        )
        val existingTurns = PulseJsonCodec.decodeConversationTurns(existing.conversationTurnsJson)
        val baseTurns = existingTurns.ifEmpty {
            listOf(
                ConversationTurn(
                    text = existing.body,
                    timestamp = existing.postTime,
                    senderName = "",
                    isFromUser = false
                )
            )
        }
        val updatedTurns = mergeConversationTurns(
            existing = baseTurns,
            incoming = listOf(
                ConversationTurn(
                    text = replyText,
                    timestamp = now,
                    senderName = "",
                    isFromUser = true
                )
            )
        )
        dao.updateRepliesAndTurns(
            key = key,
            repliesJson = PulseJsonCodec.encodeReplies(updatedReplies),
            conversationTurnsJson = PulseJsonCodec.encodeConversationTurns(updatedTurns)
        )
        // Responding completes the alert: clear it from the feed and the shade
        dismissNotification(key)
    }

    suspend fun dismissNotification(key: String) {
        val existing = dao.getByKey(key)
        if (existing != null) {
            NotificationManagerCompat.from(appContext).cancel(existing.notificationId)
        }
        NephoNotificationListener.cancelSystemNotification(key)
        ReminderWorker.cancelReminder(appContext, key)
        actionHandleMap.remove(key)
        contentIntentMap.remove(key)
        dao.dismissByKey(key)
        NephoWidgetUpdater.requestUpdate(appContext)
    }

    /**
     * Requests deletion only through this notification's own source action. A thread-level
     * handle may refer to a different message, and a local fallback would call Nepho itself.
     */
    suspend fun deleteFromSourceAndDismiss(key: String): SourceDeletionResult? = sourceDeletionMutex.withLock {
        val existing = dao.getByKey(key) ?: return null
        if (existing.isDismissed) return null
        val handle = actionHandleMap[key]
        val sourceHandle = handle?.takeUnless { it.isSelfBroadcast }
        val deleteIntent = sourceHandle?.deletePendingIntent
            ?: sourceHandle?.secondaryActionIntents?.entries
                ?.firstOrNull { isDeleteActionLabel(it.key) }?.value
        val result = when {
            deleteIntent == null -> SourceDeletionResult.NOT_AVAILABLE
            sendPendingIntentSafely(deleteIntent) -> SourceDeletionResult.REQUESTED
            else -> SourceDeletionResult.FAILED
        }
        dismissNotification(key)
        result
    }

    /** Dismisses the notification in Nepho only; the source app's message is never deleted. */
    suspend fun dismissLocally(key: String): Boolean {
        val existing = dao.getByKey(key) ?: return false
        if (existing.isDismissed) return false
        dismissNotification(key)
        return true
    }

    suspend fun dismissPackageLocally(packageName: String): Int =
        dao.getAllActiveNotificationsSnapshot()
            .filter { it.packageName == packageName && it.sourceChannel != SOURCE_CHANNEL_FILTERED }
            .count { dismissLocally(it.key) }

    /**
     * Dismisses a single notification while keeping in-memory reply and conversation intents
     * alive until the next 24h purge or session reset so tapping Undo restores full functionality.
     */
    suspend fun dismissNotificationWithUndo(key: String): UndoDismissBatch? {
        val existing = dao.getByKey(key) ?: return null
        if (existing.isDismissed) return null
        NotificationManagerCompat.from(appContext).cancel(existing.notificationId)
        NephoNotificationListener.cancelSystemNotification(key)
        ReminderWorker.cancelReminder(appContext, key)
        dao.dismissByKey(key)
        NephoWidgetUpdater.requestUpdate(appContext)
        return UndoDismissBatch(
            items = listOf(
                DismissedItemSnapshot(
                    key = existing.key,
                    reminderAt = existing.reminderAt,
                    reminderNote = existing.reminderNote
                )
            )
        )
    }

    /**
     * Dismisses all active non-starred notifications for [packageName], preserving starred items
     * and returning an [UndoDismissBatch] for one-tap restoration.
     */
    suspend fun dismissUnstarredForPackageWithUndo(packageName: String): UndoDismissBatch {
        val targets = dao.getAllActiveUnstarredByPackage(packageName)
        val keptStarred = dao.countActiveStarredByPackage(packageName)
        val snapshots = targets.map { entity ->
            NotificationManagerCompat.from(appContext).cancel(entity.notificationId)
            NephoNotificationListener.cancelSystemNotification(entity.key)
            ReminderWorker.cancelReminder(appContext, entity.key)
            dao.dismissByKey(entity.key)
            DismissedItemSnapshot(
                key = entity.key,
                reminderAt = entity.reminderAt,
                reminderNote = entity.reminderNote
            )
        }
        if (snapshots.isNotEmpty()) {
            NephoWidgetUpdater.requestUpdate(appContext)
        }
        return UndoDismissBatch(items = snapshots, keptStarredCount = keptStarred)
    }

    suspend fun restoreDismissedBatch(batch: UndoDismissBatch): Int {
        val now = System.currentTimeMillis()
        batch.items.forEach { snapshot ->
            val validReminderAt = snapshot.reminderAt?.takeIf { it > now }
            val validNote = if (validReminderAt != null) snapshot.reminderNote else null
            dao.restoreDismissedByKey(snapshot.key, validReminderAt, validNote)
            if (validReminderAt != null) {
                ReminderWorker.scheduleReminder(appContext, snapshot.key, validReminderAt, validNote)
            }
        }
        if (batch.items.isNotEmpty()) {
            NephoWidgetUpdater.requestUpdate(appContext)
        }
        return batch.items.size
    }

    suspend fun markPackageAsRead(packageName: String): Int {
        val updated = dao.markPackageAsRead(packageName)
        if (updated > 0) {
            NephoWidgetUpdater.requestUpdate(appContext)
        }
        return updated
    }

    suspend fun executeSecondaryAction(
        key: String,
        actionLabel: String,
        fromShadeReceiver: Boolean = false
    ): Boolean {
        val existing = dao.getByKey(key)
        val threadId = existing?.let { pulseThreadId(it.packageName, it.title) }
        val handle = actionHandleMap[key] ?: threadId?.let { threadActionHandleMap[it] }
        val shouldDispatchIntent = handle != null && (!fromShadeReceiver || !handle.isSelfBroadcast)
        val isReplyAction = isNativeReplyActionLabel(actionLabel)
        val pendingIntent = if (shouldDispatchIntent) {
            handle?.secondaryActionIntents?.get(actionLabel)
                ?: if (isReplyAction) handle?.fallbackReplyPendingIntent else null
        } else {
            null
        }
        var dispatched = false
        if (pendingIntent != null) {
            dispatched = sendPendingIntentSafely(pendingIntent)
        }
        if (isReplyAction) {
            if (!dispatched) {
                dispatched = openSourceConversation(key, threadId)
            }
            if (dispatched) {
                markAsRead(key)
            }
            return dispatched
        }
        // Acting on a non-reply alert action (Mark Read, Archive, Delete) completes it
        dismissNotification(key)
        return dispatched
    }

    /**
     * Mirrors a removal that happened outside Nepho (user or source app cleared the
     * original notification) into the Nepho feed and shade. Ignores stale removals
     * whose [removedPostTime] is older than the currently stored update for [key].
     */
    suspend fun syncDismissalFromSystem(key: String, removedPostTime: Long? = null): Boolean {
        val existing = dao.getByKey(key) ?: return false
        if (existing.isDismissed) return false
        if (removedPostTime != null && existing.postTime > removedPostTime) return false
        dismissNotification(key)
        return true
    }

    suspend fun resetSession(): Long {
        NotificationManagerCompat.from(appContext).cancelAll()
        actionHandleMap.clear()
        threadActionHandleMap.clear()
        contentIntentMap.clear()
        threadContentIntentMap.clear()
        dao.clearUnstarredSessionData()
        NotificationImageStore.purgeOrphans(appContext, dao.getAllImageUris().toSet())
        val now = sessionPreferences.resetSessionOpenedAt()
        retentionCutoffTicker.value = now - RETENTION_WINDOW_MS
        NephoWidgetUpdater.requestUpdate(appContext)
        return now
    }

    fun observeTasks(): Flow<List<TaskItemEntity>> = dao.observeTasks()

    suspend fun addTask(text: String): Boolean {
        val clean = text.trim()
        if (clean.isEmpty()) return false
        val nextTopOrder = (dao.getMinOpenTaskSortOrder() ?: 0) - 1
        dao.insertTask(
            TaskItemEntity(
                text = clean,
                isCompleted = false,
                createdAt = System.currentTimeMillis(),
                completedAt = null,
                sortOrder = nextTopOrder
            )
        )
        return true
    }

    suspend fun setTaskCompleted(id: Long, completed: Boolean) {
        val nextGroupOrder = (dao.getMaxTaskSortOrder(completed) ?: -1) + 1
        dao.setTaskCompleted(
            id = id,
            completed = completed,
            completedAt = if (completed) System.currentTimeMillis() else null,
            sortOrder = nextGroupOrder
        )
    }

    suspend fun setTaskImportant(id: Long, important: Boolean) {
        dao.setTaskImportant(id, important)
    }

    suspend fun updateTaskText(id: Long, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        dao.updateTaskText(id, clean)
    }

    suspend fun reorderTasks(orderedTaskIds: List<Long>) {
        if (orderedTaskIds.isEmpty()) return
        dao.updateTasksSortOrder(orderedTaskIds)
    }

    suspend fun deleteTask(id: Long) {
        dao.deleteTaskById(id)
    }

    suspend fun clearCompletedTasks(): List<TaskItemEntity> {
        val completed = dao.getCompletedTasks()
        if (completed.isNotEmpty()) {
            dao.deleteCompletedTasks()
        }
        return completed
    }

    suspend fun restoreTasks(tasks: List<TaskItemEntity>) {
        if (tasks.isNotEmpty()) {
            dao.insertTasks(tasks)
        }
    }

    private fun computeRetentionCutoff(): Long =
        System.currentTimeMillis() - RETENTION_WINDOW_MS

    companion object {
        const val RETENTION_WINDOW_MS = 86_400_000L
        const val GIF_MIME_TYPE = "image/gif"
        const val MAX_DIAGNOSTIC_ROWS = 100

        @Volatile
        private var INSTANCE: PulseRepository? = null

        fun getInstance(context: Context): PulseRepository {
            val appCtx = context.applicationContext
            val existing = INSTANCE
            if (existing != null && existing.appContext === appCtx) return existing
            return synchronized(this) {
                val current = INSTANCE
                if (current != null && current.appContext === appCtx) {
                    current
                } else {
                    val db = PulseDatabase.getInstance(appCtx)
                    val prefs = SessionPreferences(appCtx)
                    PulseRepository(appCtx, db.pulseDao(), prefs).also {
                        INSTANCE = it
                    }
                }
            }
        }
    }
}

private fun supportsGifMimeType(mimeType: String): Boolean =
    mimeType == PulseRepository.GIF_MIME_TYPE || mimeType == "image/*"

enum class GifDeliveryMode {
    DIRECT_SHARE,
    NATIVE_REMOTE_INPUT
}

data class ReplyDispatchResult(
    val success: Boolean,
    val deliveryMode: GifDeliveryMode? = null,
    val usedChooserFallback: Boolean = false,
    val deliveredToSourceApp: Boolean = success,
    val fallbackOpened: Boolean = false
)

data class IngestResult(
    val extractedLinkCount: Int,
    val purgedExpiredCount: Int
)

enum class CaptureOutcome {
    CAPTURED,
    CAPTURED_CATCHUP,
    SKIPPED_OPTED_OUT,
    SKIPPED_BLOCKED,
    SKIPPED_GROUP_SUMMARY,
    SKIPPED_PRE_SESSION,
    SKIPPED_ONGOING,
    SKIPPED_SYSTEM_MESSAGE,
    SYNCED_REMOVAL,
    SELF_CANCEL_IGNORED,
    FALLBACK_KEPT_ORIGINAL,
    LISTENER_CONNECTED,
    LISTENER_DISCONNECTED,
    LISTENER_RECONNECTING,
    LISTENER_AUTO_RESTARTED
}

data class DismissedItemSnapshot(
    val key: String,
    val reminderAt: Long?,
    val reminderNote: String?
)

data class UndoDismissBatch(
    val items: List<DismissedItemSnapshot>,
    val keptStarredCount: Int = 0
)

enum class SourceDeletionResult {
    REQUESTED,
    NOT_AVAILABLE,
    FAILED
}

private fun PulseNotificationEntity.toDomain(): PulseNotificationItem =
    PulseNotificationItem(
        key = key,
        notificationId = notificationId,
        packageName = packageName,
        appLabel = appLabel,
        title = title,
        body = body,
        postTime = postTime,
        isRead = isRead,
        isDismissed = isDismissed,
        canReply = canReply,
        secondaryActions = PulseJsonCodec.decodeStringList(secondaryActionsJson)
            .filterNot(::isSaveMessageActionLabel),
        replies = PulseJsonCodec.decodeReplies(repliesJson),
        urls = PulseJsonCodec.decodeStringList(urlsJson),
        imageUri = imageUri,
        sourceChannel = sourceChannel,
        isStarred = isStarred,
        reminderAt = reminderAt,
        reminderNote = reminderNote,
        conversationTurns = PulseJsonCodec.decodeConversationTurns(conversationTurnsJson),
        account = account
    )

private fun ExtractedLinkEntity.toDomain(): ExtractedLinkItem =
    ExtractedLinkItem(
        id = id,
        url = url,
        normalizedUrl = normalizedUrl,
        domain = domain,
        parentNotificationKey = parentNotificationKey,
        packageName = packageName,
        appLabel = appLabel,
        senderTitle = senderTitle,
        postTime = postTime,
        isStarred = isStarred
    )
