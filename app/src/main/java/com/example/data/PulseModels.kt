package com.example.data

import org.json.JSONArray
import org.json.JSONObject

/** Conversation identity: all notifications from the same app with the same title form a thread. */
fun pulseThreadId(packageName: String, title: String): String =
    "$packageName|${title.trim().lowercase()}"

/**
 * Source channel for notifications Nepho suppressed from the shade without normal capture
 * (e.g. non-communication alerts blocked by the Priority Shield). They are hidden from the
 * Feed, counts, widget, and digest, but kept in Room as a recoverable safety net until the
 * 24-hour retention purge — Nepho only suppresses what it has stored.
 */
const val SOURCE_CHANNEL_FILTERED = "FILTERED"

data class ReplyEntry(
    val text: String,
    val sentAt: Long,
    val gifPath: String? = null
)

/**
 * Represents a single chronological turn inside a messaging conversation thread,
 * including both incoming messages and replies made by the user (whether sent
 * from Nepho or pulled from the messaging app's MessagingStyle history).
 */
data class ConversationTurn(
    val text: String,
    val timestamp: Long,
    val senderName: String = "",
    val isFromUser: Boolean = false
)

data class PulseNotificationItem(
    val key: String,
    val notificationId: Int,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val body: String,
    val postTime: Long,
    val isRead: Boolean,
    val isDismissed: Boolean,
    val canReply: Boolean,
    val secondaryActions: List<String>,
    val replies: List<ReplyEntry>,
    val urls: List<String>,
    val imageUri: String? = null,
    val sourceChannel: String,
    val isStarred: Boolean = false,
    val reminderAt: Long? = null,
    val reminderNote: String? = null,
    val conversationTurns: List<ConversationTurn> = emptyList(),
    /** Source account inside the app (e.g. Gmail account email), when the app reports one. */
    val account: String? = null
) {
    val supportedApp: SupportedApp
        get() = SupportedApp.fromPackageName(packageName)

    /** Conversation identity: all notifications from the same app with the same title form a thread. */
    val threadId: String
        get() = pulseThreadId(packageName, title)

    /** URLs in the message body that point at directly renderable images or GIFs. */
    val imageUrls: List<String>
        get() = urls.filter { UrlExtractor.isImageUrl(it) }

    /** Native activity-based reply action label (e.g., Gmail's "Reply" or "Reply all") when RemoteInput is absent. */
    val nativeReplyActionLabel: String?
        get() = secondaryActions.firstOrNull { isNativeReplyActionLabel(it) }

    /** True when the user can reply either via inline RemoteInput or via a native app Reply action. */
    val hasAnyReplyAction: Boolean
        get() = canReply || nativeReplyActionLabel != null
}

fun isNativeReplyActionLabel(label: String): Boolean {
    val normalized = label.trim().lowercase()
    return normalized == "reply" ||
        normalized == "reply all" ||
        normalized == "quick reply" ||
        normalized.startsWith("reply ")
}

/** True when [packageName] belongs to a supported email app (Gmail, Outlook). */
fun isEmailAppPackage(packageName: String): Boolean =
    packageName == SupportedApp.GMAIL.packageName ||
        packageName == SupportedApp.OUTLOOK.packageName

/** True when a captured notification action label represents a delete/trash action. */
fun isDeleteActionLabel(label: String): Boolean {
    val normalized = label.trim().lowercase()
    return normalized == "delete" ||
        normalized == "trash" ||
        normalized.startsWith("delete ") ||
        normalized.startsWith("trash ")
}

fun isSaveMessageActionLabel(label: String): Boolean {
    val normalized = label.trim().lowercase()
    return normalized == "star" || normalized == "unstar" ||
        normalized == "save" || normalized == "unsave" ||
        normalized == "save for later" || normalized == "save message" ||
        normalized == "star message" || normalized == "unstar message"
}

/**
 * For email apps, reorders captured secondary actions so delete-style actions come first
 * (ahead of Archive). Other apps keep their original captured order.
 */
fun orderSecondaryActionsForApp(packageName: String, actions: List<String>): List<String> {
    val visibleActions = actions.filterNot(::isSaveMessageActionLabel)
    if (!isEmailAppPackage(packageName) || visibleActions.size < 2) return visibleActions
    val (deleteActions, otherActions) = visibleActions.partition { isDeleteActionLabel(it) }
    return if (deleteActions.isEmpty()) visibleActions else deleteActions + otherActions
}

data class ExtractedLinkItem(
    val id: String,
    val url: String,
    val normalizedUrl: String,
    val domain: String,
    val parentNotificationKey: String,
    val packageName: String,
    val appLabel: String,
    val senderTitle: String,
    val postTime: Long,
    val isStarred: Boolean = false
) {
    val supportedApp: SupportedApp
        get() = SupportedApp.fromPackageName(packageName)
}

data class SessionMetrics(
    val totalInWindow: Int = 0,
    val unreadTotal: Int = 0,
    val unreadByApp: Map<SupportedApp, Int> = emptyMap(),
    val totalStarred: Int = 0,
    val totalLinks: Int = 0,
    val heldWaitingCount: Int = 0,
    val priorityCount: Int = 0
)

enum class ShadeMode {
    /** Silenced: captured into the Nepho feed only; no alert anywhere. */
    SILENT,

    /** Allowed: captured and re-surfaced as a single Nepho shade alert. */
    NEPHO_ALERT,

    /** Not allowed: original notification is cancelled and nothing is captured. */
    BLOCKED
}

data class AppShadePreference(
    val packageName: String,
    val appLabel: String,
    val isOptedIn: Boolean,
    val shadeMode: ShadeMode,
    val isCoreApp: Boolean,
    val isPriorityApp: Boolean = false
)

object PulseJsonCodec {
    fun encodeStringList(items: List<String>): String {
        val array = JSONArray()
        items.forEach { array.put(it) }
        return array.toString()
    }

    fun decodeStringList(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).map { array.getString(it) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encodeReplies(replies: List<ReplyEntry>): String {
        val array = JSONArray()
        replies.forEach { reply ->
            array.put(
                JSONObject().apply {
                    put("text", reply.text)
                    put("sentAt", reply.sentAt)
                    if (!reply.gifPath.isNullOrBlank()) {
                        put("gifPath", reply.gifPath)
                    }
                }
            )
        }
        return array.toString()
    }

    fun decodeReplies(raw: String): List<ReplyEntry> {
        if (raw.isBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).map { idx ->
                val obj = array.getJSONObject(idx)
                ReplyEntry(
                    text = obj.getString("text"),
                    sentAt = obj.getLong("sentAt"),
                    gifPath = obj.optString("gifPath").takeIf { it.isNotBlank() }
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encodeConversationTurns(turns: List<ConversationTurn>): String {
        val array = JSONArray()
        turns.forEach { turn ->
            array.put(
                JSONObject().apply {
                    put("text", turn.text)
                    put("timestamp", turn.timestamp)
                    if (turn.senderName.isNotBlank()) {
                        put("senderName", turn.senderName)
                    }
                    put("isFromUser", turn.isFromUser)
                }
            )
        }
        return array.toString()
    }

    fun decodeConversationTurns(raw: String): List<ConversationTurn> {
        if (raw.isBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { idx ->
                val obj = array.getJSONObject(idx)
                val text = obj.optString("text").trim()
                if (text.isEmpty()) return@mapNotNull null
                ConversationTurn(
                    text = text,
                    timestamp = obj.optLong("timestamp", 0L),
                    senderName = obj.optString("senderName").trim(),
                    isFromUser = obj.optBoolean("isFromUser", false)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}

private const val TURN_DEDUPE_WINDOW_MS = 120_000L

/**
 * Merges [existing] and [incoming] conversation turns in ascending chronological order,
 * deduplicating overlapping messages/replies that messaging apps echo across updates.
 */
fun mergeConversationTurns(
    existing: List<ConversationTurn>,
    incoming: List<ConversationTurn>,
    maxTurns: Int = 40
): List<ConversationTurn> {
    if (existing.isEmpty() && incoming.isEmpty()) return emptyList()
    val merged = ArrayList<ConversationTurn>(existing.size + incoming.size)
    for (candidate in existing + incoming) {
        val cleanText = candidate.text.trim()
        if (cleanText.isEmpty()) continue
        val normText = cleanText.lowercase()
        val matchIdx = merged.indexOfFirst { prev ->
            prev.isFromUser == candidate.isFromUser &&
                prev.text.trim().lowercase() == normText &&
                kotlin.math.abs(prev.timestamp - candidate.timestamp) <= TURN_DEDUPE_WINDOW_MS
        }
        if (matchIdx >= 0) {
            val prev = merged[matchIdx]
            merged[matchIdx] = prev.copy(
                senderName = prev.senderName.ifBlank { candidate.senderName },
                timestamp = if (prev.timestamp > 0L) prev.timestamp else candidate.timestamp
            )
        } else {
            merged.add(candidate.copy(text = cleanText))
        }
    }
    return merged
        .sortedBy { it.timestamp }
        .takeLast(maxTurns)
}

/**
 * Merges user replies sent from Nepho with user replies pulled from the messaging app,
 * avoiding duplicate entries when the messaging app echoes a Nepho-sent reply back.
 */
fun mergeUserReplies(
    existing: List<ReplyEntry>,
    incomingFromApp: List<ReplyEntry>,
    maxReplies: Int = 30
): List<ReplyEntry> {
    if (existing.isEmpty() && incomingFromApp.isEmpty()) return emptyList()
    val merged = ArrayList<ReplyEntry>(existing.size + incomingFromApp.size)
    for (candidate in existing + incomingFromApp) {
        val cleanText = candidate.text.trim()
        if (cleanText.isEmpty()) continue
        val normText = cleanText.lowercase()
        val matchIdx = merged.indexOfFirst { prev ->
            prev.text.trim().lowercase() == normText &&
                kotlin.math.abs(prev.sentAt - candidate.sentAt) <= TURN_DEDUPE_WINDOW_MS
        }
        if (matchIdx >= 0) {
            val prev = merged[matchIdx]
            merged[matchIdx] = prev.copy(
                gifPath = prev.gifPath ?: candidate.gifPath,
                sentAt = if (prev.sentAt > 0L) prev.sentAt else candidate.sentAt
            )
        } else {
            merged.add(candidate.copy(text = cleanText))
        }
    }
    return merged
        .sortedBy { it.sentAt }
        .takeLast(maxReplies)
}
