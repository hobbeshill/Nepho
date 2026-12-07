package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.CaptureOutcome
import com.example.data.NativeReplyHandle
import com.example.data.PriorityShieldPolicy
import com.example.data.PulseJsonCodec
import com.example.data.PulseRepository
import com.example.data.isNativeReplyActionLabel
import com.example.data.pulseThreadId
import com.example.widget.NephoUnreadWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object LocalPulseNotifier {
    const val CHANNEL_ID = "nepho_stream"
    const val PRIORITY_CHANNEL_ID = "nepho_priority"
    const val REMINDER_CHANNEL_ID = "nepho_reminders"
    const val DIGEST_CHANNEL_ID = "nepho_digests"
    const val REMOTE_INPUT_KEY = "pulse_inline_reply"
    const val EXTRA_NEPHO_KEY = "extra_nepho_feed_key"

    private val threadAlertCoalescer = ThreadAlertCoalescer()

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager?.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = context.getString(R.string.notification_channel_desc)
                }
                manager?.createNotificationChannel(channel)
            }
            if (manager?.getNotificationChannel(PRIORITY_CHANNEL_ID) == null) {
                val priorityChannel = NotificationChannel(
                    PRIORITY_CHANNEL_ID,
                    context.getString(R.string.priority_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = context.getString(R.string.priority_channel_desc)
                }
                manager?.createNotificationChannel(priorityChannel)
            }
            if (manager?.getNotificationChannel(REMINDER_CHANNEL_ID) == null) {
                val reminderChannel = NotificationChannel(
                    REMINDER_CHANNEL_ID,
                    context.getString(R.string.reminder_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = context.getString(R.string.reminder_channel_desc)
                }
                manager?.createNotificationChannel(reminderChannel)
            }
            if (manager?.getNotificationChannel(DIGEST_CHANNEL_ID) == null) {
                manager?.createNotificationChannel(
                    NotificationChannel(
                        DIGEST_CHANNEL_ID,
                        context.getString(R.string.digest_channel_name),
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply { description = context.getString(R.string.digest_channel_desc) }
                )
            }
        }
    }

    /** Builds a PendingIntent that opens Nepho directly on the message's thread. */
    private fun buildOpenThreadIntent(
        context: Context,
        notificationId: Int,
        packageName: String,
        title: String
    ): PendingIntent = PendingIntent.getActivity(
        context,
        notificationId,
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(
                NephoUnreadWidgetProvider.EXTRA_WIDGET_THREAD_ID,
                pulseThreadId(packageName, title)
            )
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun postReminderNotification(
        context: Context,
        notificationId: Int,
        packageName: String,
        appLabel: String,
        title: String,
        body: String,
        reminderNote: String?
    ) {
        ensureChannel(context)
        if (!hasNotificationPermission(context)) return

        val openAppIntent = buildOpenThreadIntent(
            context = context,
            notificationId = notificationId,
            packageName = packageName,
            title = title
        )

        val displayBody = if (!reminderNote.isNullOrBlank()) {
            "Note: $reminderNote\n$body"
        } else {
            body
        }

        val notification = NotificationCompat.Builder(context, REMINDER_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_nepho_notification)
            .setContentTitle("Reminder • [$appLabel] $title")
            .setContentText(displayBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(displayBody))
            .setContentIntent(openAppIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: SecurityException) {
            // Permission revoked concurrently; ignore safely
        }
    }

    fun postInteractiveLocalNotification(
        context: Context,
        repository: PulseRepository,
        key: String,
        notificationId: Int,
        packageName: String,
        appLabel: String,
        title: String,
        body: String,
        canReply: Boolean,
        secondaryActions: List<String>,
        registerLocalFallbackHandle: Boolean = true,
        isStarred: Boolean = false,
        onlyAlertOnce: Boolean = false,
        isPriority: Boolean = false,
        fallbackReplyActionLabel: String? = null,
        fallbackReplyPendingIntent: PendingIntent? = null
    ) {
        ensureChannel(context)

        val openAppIntent = buildOpenThreadIntent(
            context = context,
            notificationId = notificationId,
            packageName = packageName,
            title = title
        )

        val remoteInput = RemoteInput.Builder(REMOTE_INPUT_KEY)
            .setLabel(context.getString(R.string.reply_placeholder))
            .build()

        val replyIntent = Intent(context, PulseActionReceiver::class.java).apply {
            action = PulseActionReceiver.ACTION_REPLY
            putExtra(PulseActionReceiver.EXTRA_KEY, key)
            putExtra(PulseActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val replyFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val replyPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId * 10 + 1,
            replyIntent,
            replyFlags
        )

        val secondaryIntents = LinkedHashMap<String, PendingIntent>()
        secondaryActions.take(4).forEachIndexed { idx, label ->
            val secIntent = Intent(context, PulseActionReceiver::class.java).apply {
                action = PulseActionReceiver.ACTION_SECONDARY
                putExtra(PulseActionReceiver.EXTRA_KEY, key)
                putExtra(PulseActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
                putExtra(PulseActionReceiver.EXTRA_ACTION_LABEL, label)
            }
            val secPendingIntent = PendingIntent.getBroadcast(
                context,
                notificationId * 10 + 2 + idx,
                secIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            secondaryIntents[label] = secPendingIntent
        }

        val dismissIntent = Intent(context, PulseActionReceiver::class.java).apply {
            action = PulseActionReceiver.ACTION_DISMISS
            putExtra(PulseActionReceiver.EXTRA_KEY, key)
            putExtra(PulseActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val dismissPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId * 10 + 4,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val starIntent = Intent(context, PulseActionReceiver::class.java).apply {
            action = PulseActionReceiver.ACTION_STAR
            putExtra(PulseActionReceiver.EXTRA_KEY, key)
            putExtra(PulseActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val starPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId * 10 + 5,
            starIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val swipeDismissIntent = Intent(context, PulseActionReceiver::class.java).apply {
            action = PulseActionReceiver.ACTION_SWIPE_DISMISS
            putExtra(PulseActionReceiver.EXTRA_KEY, key)
            putExtra(PulseActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val swipeDismissPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId * 10 + 6,
            swipeDismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (registerLocalFallbackHandle) {
            // Register real PendingIntent & RemoteInput handles in-memory keyed by notification key
            repository.registerNativeActionHandle(
                key = key,
                handle = NativeReplyHandle(
                    replyPendingIntent = replyPendingIntent,
                    compatRemoteInput = remoteInput,
                    secondaryActionIntents = secondaryIntents,
                    isSelfBroadcast = true
                )
            )
        }

        if (!hasNotificationPermission(context)) return

        // Coalesce bursts: one updating notification per conversation thread,
        // with a single audible alert per coalescing window.
        val coalesceDecision = threadAlertCoalescer.onPost(
            threadId = pulseThreadId(packageName, title),
            notificationId = notificationId,
            forceSilent = onlyAlertOnce
        )
        coalesceDecision.cancelNotificationId?.let { staleId ->
            NotificationManagerCompat.from(context).cancel(staleId)
        }

        val channelId = if (isPriority) PRIORITY_CHANNEL_ID else CHANNEL_ID
        val contentTitle = if (isPriority) "Priority • [$appLabel] $title" else "[$appLabel] $title"
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_nepho_notification)
            .setContentTitle(contentTitle)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(openAppIntent)
            .setDeleteIntent(swipeDismissPendingIntent)
            .addExtras(Bundle().apply { putString(EXTRA_NEPHO_KEY, key) })
            .setAutoCancel(true)
            .setOnlyAlertOnce(onlyAlertOnce)
            .setPriority(if (isPriority) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .apply { if (coalesceDecision.silent) setSilent(true) }

        // Mirror the actions Nepho offers in-app: Reply (RemoteInput or source app's native
        // Reply action such as Gmail), the source app's other actions, Dismiss, and Star.
        var actionSlots = 3
        var promotedReplyLabel: String? = null
        if (canReply) {
            val replyAction = NotificationCompat.Action.Builder(
                android.R.drawable.ic_menu_send,
                context.getString(R.string.action_reply),
                replyPendingIntent
            )
                .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
                .setShowsUserInterface(false)
                .addRemoteInput(remoteInput)
                .setAllowGeneratedReplies(true)
                .build()
            builder.addAction(replyAction)
            actionSlots--
        } else {
            val resolvedFallbackLabel = fallbackReplyActionLabel
                ?: secondaryActions.firstOrNull(::isNativeReplyActionLabel)
            val resolvedFallbackIntent = fallbackReplyPendingIntent
                ?: resolvedFallbackLabel?.let { secondaryIntents[it] }
            if (resolvedFallbackIntent != null) {
                val nativeReplyAction = NotificationCompat.Action.Builder(
                    android.R.drawable.ic_menu_send,
                    resolvedFallbackLabel ?: context.getString(R.string.action_reply),
                    resolvedFallbackIntent
                )
                    .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
                    .setShowsUserInterface(true)
                    .build()
                builder.addAction(nativeReplyAction)
                promotedReplyLabel = resolvedFallbackLabel
                actionSlots--
            }
        }

        secondaryIntents.entries
            .filterNot { (label, _) -> promotedReplyLabel != null && label == promotedReplyLabel }
            .take((actionSlots - 1).coerceAtLeast(0))
            .forEach { (label, pendingIntent) ->
                builder.addAction(0, label, pendingIntent)
                actionSlots--
            }

        if (actionSlots > 0) {
            builder.addAction(0, context.getString(R.string.action_dismiss), dismissPendingIntent)
            actionSlots--
        }
        if (actionSlots > 0) {
            val starLabel = if (isStarred) {
                context.getString(R.string.action_unstar_message)
            } else {
                context.getString(R.string.action_star_message)
            }
            builder.addAction(0, starLabel, starPendingIntent)
        }

        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (_: SecurityException) {
            // Permission revoked concurrently; ignore safely
        }
    }
}

class PulseActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra(EXTRA_KEY) ?: return
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        val replyText = if (intent.action == ACTION_REPLY) {
            RemoteInput.getResultsFromIntent(intent)
                ?.getCharSequence(LocalPulseNotifier.REMOTE_INPUT_KEY)
                ?.toString()
        } else {
            null
        }
        val pendingResult = goAsync()
        val repository = PulseRepository.getInstance(context)

        CoroutineScope(Dispatchers.IO).launch {
            try {
                handleAction(
                    context = context,
                    repository = repository,
                    action = intent.action,
                    key = key,
                    notificationId = notificationId,
                    actionLabel = intent.getStringExtra(EXTRA_ACTION_LABEL),
                    replyText = replyText
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    internal suspend fun handleAction(
        context: Context,
        repository: PulseRepository,
        action: String?,
        key: String,
        notificationId: Int,
        actionLabel: String? = null,
        replyText: String? = null
    ) {
        val existing = repository.getNotificationByKey(key)
        when (action) {
            ACTION_REPLY -> {
                if (!replyText.isNullOrBlank()) {
                    val result = repository.sendReplyWithResult(
                        key = key,
                        replyText = replyText,
                        fromShadeReceiver = true
                    )
                    if (existing != null && !existing.isDismissed) {
                        val detail = when {
                            result.deliveredToSourceApp -> "Replied from shade and synced to Nepho Feed."
                            result.fallbackOpened -> "Opened ${existing.appLabel} from shade to complete reply."
                            else -> "Direct reply handle expired; kept message in Nepho Feed."
                        }
                        repository.recordCaptureDiagnostic(
                            packageName = existing.packageName,
                            appLabel = existing.appLabel,
                            titlePreview = existing.title,
                            outcome = CaptureOutcome.SYNCED_REMOVAL,
                            detail = detail
                        )
                    }
                }
                if (notificationId != -1) {
                    NotificationManagerCompat.from(context).cancel(notificationId)
                }
            }
            ACTION_SECONDARY -> {
                val label = actionLabel ?: "Mark Read"
                repository.executeSecondaryAction(key, label, fromShadeReceiver = true)
                if (notificationId != -1) {
                    NotificationManagerCompat.from(context).cancel(notificationId)
                }
                if (existing != null && !existing.isDismissed) {
                    repository.recordCaptureDiagnostic(
                        packageName = existing.packageName,
                        appLabel = existing.appLabel,
                        titlePreview = existing.title,
                        outcome = CaptureOutcome.SYNCED_REMOVAL,
                        detail = "Acted on from shade ($label) and synced to Nepho Feed."
                    )
                }
            }
            ACTION_DISMISS -> {
                val synced = repository.syncDismissalFromSystem(key)
                if (notificationId != -1) {
                    NotificationManagerCompat.from(context).cancel(notificationId)
                }
                if (synced && existing != null) {
                    repository.recordCaptureDiagnostic(
                        packageName = existing.packageName,
                        appLabel = existing.appLabel,
                        titlePreview = existing.title,
                        outcome = CaptureOutcome.SYNCED_REMOVAL,
                        detail = "Dismissed in Nepho from shade action button."
                    )
                }
            }
            ACTION_SWIPE_DISMISS -> {
                val synced = repository.syncDismissalFromSystem(key)
                if (synced && existing != null) {
                    repository.recordCaptureDiagnostic(
                        packageName = existing.packageName,
                        appLabel = existing.appLabel,
                        titlePreview = existing.title,
                        outcome = CaptureOutcome.SYNCED_REMOVAL,
                        detail = "Dismissed in Nepho to match shade swipe/clear."
                    )
                }
            }
            ACTION_STAR -> {
                val nextStarred = repository.toggleNotificationStar(key)
                if (existing != null && !existing.isDismissed && notificationId != -1) {
                    val priorityPrefs = repository.sessionPreferences.getPriorityShieldPrefs()
                    val isPriority = PriorityShieldPolicy.isPriorityApp(
                        packageName = existing.packageName,
                        priorityAppPackages = priorityPrefs.priorityAppPackages
                    ) || PriorityShieldPolicy.isPriorityMessage(
                        packageName = existing.packageName,
                        title = existing.title,
                        body = existing.body,
                        contacts = priorityPrefs.contacts,
                        sourceChannel = existing.sourceChannel
                    )
                    val decodedActions = PulseJsonCodec.decodeStringList(existing.secondaryActionsJson)
                    val fallbackLabel = decodedActions.firstOrNull(::isNativeReplyActionLabel)
                    val fallbackIntent = repository.getNativeReplyActionIntent(
                        key = key,
                        threadId = pulseThreadId(existing.packageName, existing.title)
                    )
                    LocalPulseNotifier.postInteractiveLocalNotification(
                        context = context,
                        repository = repository,
                        key = key,
                        notificationId = notificationId,
                        packageName = existing.packageName,
                        appLabel = existing.appLabel,
                        title = existing.title,
                        body = existing.body,
                        canReply = existing.canReply,
                        secondaryActions = decodedActions,
                        registerLocalFallbackHandle = false,
                        isStarred = nextStarred,
                        onlyAlertOnce = true,
                        isPriority = isPriority,
                        fallbackReplyActionLabel = fallbackLabel,
                        fallbackReplyPendingIntent = fallbackIntent
                    )
                }
            }
        }
    }

    companion object {
        const val ACTION_REPLY = "com.example.ACTION_PULSE_REPLY"
        const val ACTION_SECONDARY = "com.example.ACTION_PULSE_SECONDARY"
        const val ACTION_DISMISS = "com.example.ACTION_PULSE_DISMISS"
        const val ACTION_SWIPE_DISMISS = "com.example.ACTION_PULSE_SWIPE_DISMISS"
        const val ACTION_STAR = "com.example.ACTION_PULSE_STAR"
        const val EXTRA_KEY = "extra_pulse_key"
        const val EXTRA_NOTIFICATION_ID = "extra_pulse_notification_id"
        const val EXTRA_ACTION_LABEL = "extra_pulse_action_label"
    }
}
