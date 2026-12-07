package com.example.data

import android.app.Notification
import com.example.notifications.CommunicationMessageFilter
import java.util.Locale
import java.util.UUID

/**
 * Priority contacts are intentionally scoped to Gmail and the Messaging app so users
 * can keep a tiny, calm VIP circle while Nepho holds all other apps and senders quietly.
 */
enum class PriorityChannel {
    MESSAGES,
    GMAIL
}

data class PriorityContact(
    val id: String = UUID.randomUUID().toString(),
    val channel: PriorityChannel,
    val query: String,
    val label: String = ""
) {
    val displayTitle: String
        get() = label.trim().ifEmpty { query.trim() }
}

data class PriorityShieldPrefs(
    val enabled: Boolean = true,
    val contacts: List<PriorityContact> = emptyList(),
    val lastPulledAtMillis: Long = 0L,
    val priorityAppPackages: Set<String> = emptySet(),
    /** When true, a second message in the same held conversation within a short window breaks through. */
    val repeatSenderEscalation: Boolean = false
)

/**
 * Pure policy engine governing Nepho's Priority Quiet Shield:
 * 1. Gmail and Messaging apps can have Priority contacts (email address, phone number, or sender name).
 * 2. Any app marked as a Priority App in Settings ALWAYS comes through immediately.
 * 3. Matching Priority messages and Priority apps are never blocked and never held behind pull.
 * 4. All other senders and non-priority apps are blocked from interrupting the shade and
 *    held quietly until the user initiates a pull.
 */
object PriorityShieldPolicy {

    const val PRIORITY_SOURCE_PREFIX = "PRIORITY:"

    val GMAIL_PACKAGES: Set<String> = setOf(
        SupportedApp.GMAIL.packageName
    )

    val MESSAGING_PACKAGES: Set<String> = setOf(
        SupportedApp.MESSAGES.packageName,
        "com.samsung.android.messaging",
        "com.android.mms",
        "com.textra",
        "xyz.klinker.messenger",
        "com.p1.chompsms",
        "com.verizon.messaging.vzmsgs",
        "com.oneplus.mms",
        "com.motorola.messaging"
    )

    private val ESSENTIAL_SYSTEM_CATEGORIES: Set<String> = buildSet {
        add(Notification.CATEGORY_CALL)
        add(Notification.CATEGORY_ALARM)
        add(Notification.CATEGORY_NAVIGATION)
        add(Notification.CATEGORY_TRANSPORT)
        add(Notification.CATEGORY_PROGRESS)
        add(Notification.CATEGORY_SYSTEM)
        add(Notification.CATEGORY_SERVICE)
        add("stopwatch")
    }

    /** Phone call notification categories that Nepho must never cancel or hold. */
    private val PROTECTED_CALL_CATEGORIES: Set<String> = setOf(
        Notification.CATEGORY_CALL,
        "missed_call" // Notification.CATEGORY_MISSED_CALL (API 31 constant value)
    )

    /** Dialer / telecom packages whose notifications represent phone calls. */
    private val PROTECTED_DIALER_PACKAGES: Set<String> = setOf(
        "com.google.android.dialer",
        "com.android.dialer",
        "com.samsung.android.dialer",
        "com.samsung.android.incallui",
        "com.android.incallui",
        "com.android.server.telecom",
        "com.android.phone"
    )

    /** How long a second message in the same conversation counts as a repeat-sender burst. */
    const val REPEAT_SENDER_WINDOW_MS: Long = 3 * 60_000L

    /**
     * True when a notification represents a phone call (incoming, ongoing, or missed).
     * Call notifications must ALWAYS stay untouched in the shade — Nepho never cancels,
     * captures, or holds them, no matter the shield or per-app settings.
     */
    fun isProtectedCallNotification(
        packageName: String,
        category: String?
    ): Boolean {
        if (category != null && category in PROTECTED_CALL_CATEGORIES) return true
        return packageName in PROTECTED_DIALER_PACKAGES
    }

    /**
     * Repeat-sender escalation: while the shield is holding a conversation, a second
     * unseen incoming message in the same thread within [windowMs] signals possible
     * urgency and breaks through to the shade.
     *
     * Counts both conversation turns inside a single updating notification (messaging
     * apps reuse one notification key per conversation) and separate recent
     * notifications in the same thread (e.g. email apps post one per message).
     */
    fun shouldEscalateRepeatSender(
        prefs: PriorityShieldPrefs,
        incomingTurns: List<ConversationTurn>,
        recentThreadPostTimes: List<Long>,
        postTime: Long,
        windowMs: Long = REPEAT_SENDER_WINDOW_MS
    ): Boolean {
        if (!prefs.enabled || !prefs.repeatSenderEscalation) return false
        val windowStart = postTime - windowMs
        // Only unseen messages count: anything at or before the last pull was already revealed.
        val floor = maxOf(windowStart, prefs.lastPulledAtMillis + 1)
        val turnsInBurst = incomingTurns.count { turn ->
            !turn.isFromUser && turn.timestamp in floor..postTime
        }
        if (turnsInBurst >= 2) return true
        // Otherwise the current message plus at least one earlier held message in the window.
        return recentThreadPostTimes.any { it in floor until postTime }
    }

    fun channelForPackage(packageName: String): PriorityChannel? = when (packageName) {
        in GMAIL_PACKAGES -> PriorityChannel.GMAIL
        in MESSAGING_PACKAGES -> PriorityChannel.MESSAGES
        else -> null
    }

    fun isPriorityEligiblePackage(packageName: String): Boolean =
        channelForPackage(packageName) != null

    fun isPriorityApp(
        packageName: String,
        priorityAppPackages: Set<String>
    ): Boolean = packageName.isNotBlank() && packageName in priorityAppPackages

    fun encodePrioritySourceChannel(contactId: String): String =
        "$PRIORITY_SOURCE_PREFIX$contactId"

    fun decodePriorityContactId(sourceChannel: String): String? =
        if (sourceChannel.startsWith(PRIORITY_SOURCE_PREFIX)) {
            sourceChannel.removePrefix(PRIORITY_SOURCE_PREFIX).takeIf { it.isNotBlank() }
        } else {
            null
        }

    private val INVISIBLE_FORMAT_CHARS_REGEX = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069\\uFEFF]")

    fun sanitizeMatchText(raw: String): String =
        raw.replace('\u00A0', ' ')
            .replace(INVISIBLE_FORMAT_CHARS_REGEX, "")
            .trim()

    fun normalizePhoneDigits(raw: String): String {
        val digits = sanitizeMatchText(raw).filter { it.isDigit() }
        return if (digits.length == 11 && digits.startsWith("1")) {
            digits.substring(1)
        } else {
            digits
        }
    }

    fun isPhoneLikeQuery(raw: String): Boolean {
        val trimmed = sanitizeMatchText(raw)
        if (trimmed.isEmpty() || '@' in trimmed) return false
        if (trimmed.any { it.isLetter() }) return false
        return normalizePhoneDigits(trimmed).length >= 7
    }

    fun findMatchingContact(
        packageName: String,
        title: String,
        body: String,
        contacts: List<PriorityContact>,
        extraHints: List<String> = emptyList(),
        sourceChannel: String = ""
    ): PriorityContact? {
        if (contacts.isEmpty()) return null
        val channel = channelForPackage(packageName) ?: return null

        // Check if notification was matched at listener capture time via hidden mailto:/tel: metadata
        val capturedContactId = decodePriorityContactId(sourceChannel)
        if (capturedContactId != null) {
            contacts.firstOrNull { it.id == capturedContactId && it.channel == channel }?.let { return it }
        }

        return contacts.firstOrNull { contact ->
            contact.channel == channel && matchesContactFields(contact, title, body, extraHints)
        }
    }

    fun isPriorityMessage(
        packageName: String,
        title: String,
        body: String,
        contacts: List<PriorityContact>,
        extraHints: List<String> = emptyList(),
        sourceChannel: String = ""
    ): Boolean = findMatchingContact(
        packageName = packageName,
        title = title,
        body = body,
        contacts = contacts,
        extraHints = extraHints,
        sourceChannel = sourceChannel
    ) != null

    fun isPriorityItem(
        item: PulseNotificationItem,
        contacts: List<PriorityContact>,
        priorityAppPackages: Set<String> = emptySet()
    ): Boolean = isPriorityApp(item.packageName, priorityAppPackages) || isPriorityMessage(
        packageName = item.packageName,
        title = item.title,
        body = item.body,
        contacts = contacts,
        sourceChannel = item.sourceChannel
    )

    fun isPriorityItem(
        item: PulseNotificationItem,
        prefs: PriorityShieldPrefs
    ): Boolean = isPriorityItem(
        item = item,
        contacts = prefs.contacts,
        priorityAppPackages = prefs.priorityAppPackages
    )

    /**
     * Returns true when [item] should be kept peacefully hidden behind the Priority Shield
     * until the user initiates a pull.
     */
    fun isHeldByShield(
        item: PulseNotificationItem,
        prefs: PriorityShieldPrefs
    ): Boolean {
        if (!prefs.enabled) return false
        if (item.isStarred) return false
        if (isPriorityItem(item, prefs)) return false
        return item.postTime > prefs.lastPulledAtMillis
    }

    data class InboxPrioritySplit(
        val priorityItems: List<PulseNotificationItem>,
        val quietRevealedItems: List<PulseNotificationItem>,
        val quietHeldItems: List<PulseNotificationItem>
    )

    /**
     * Strictly separates Priority messages (shown immediately in the Priority tab)
     * from non-priority messages (kept completely separate in the Quiet tab).
     * Even after the user checks/pulls in Quiet, non-priority items NEVER enter [priorityItems].
     */
    fun splitPriorityAndQuiet(
        feedItems: List<PulseNotificationItem>,
        prefs: PriorityShieldPrefs
    ): InboxPrioritySplit {
        if (!prefs.enabled) {
            return InboxPrioritySplit(
                priorityItems = feedItems,
                quietRevealedItems = emptyList(),
                quietHeldItems = emptyList()
            )
        }
        val priority = ArrayList<PulseNotificationItem>()
        val quietRevealed = ArrayList<PulseNotificationItem>()
        val quietHeld = ArrayList<PulseNotificationItem>()
        for (item in feedItems) {
            when {
                isPriorityItem(item, prefs) -> priority.add(item)
                item.postTime <= prefs.lastPulledAtMillis -> quietRevealed.add(item)
                else -> quietHeld.add(item)
            }
        }
        return InboxPrioritySplit(
            priorityItems = priority,
            quietRevealedItems = quietRevealed,
            quietHeldItems = quietHeld
        )
    }

    /**
     * Splits Feed items into `(visibleNow, heldUntilPull)`.
     * Visible items include all Priority contacts, Priority apps, plus any messages already pulled.
     */
    fun partitionFeedVisibility(
        feedItems: List<PulseNotificationItem>,
        prefs: PriorityShieldPrefs
    ): Pair<List<PulseNotificationItem>, List<PulseNotificationItem>> {
        if (!prefs.enabled) return feedItems to emptyList()
        val visible = ArrayList<PulseNotificationItem>(feedItems.size)
        val held = ArrayList<PulseNotificationItem>()
        for (item in feedItems) {
            if (isHeldByShield(item, prefs)) {
                held.add(item)
            } else {
                visible.add(item)
            }
        }
        return visible to held
    }

    /**
     * When Priority Shield is active, Nepho also silently suppresses interruptive clearable
     * third-party notifications (e.g., promos, social nudges, news) while never touching
     * OS utilities, calls, alarms, navigation, timers, or media playback.
     */
    fun isInterruptiveNonCommShadeBlockable(
        packageName: String,
        category: String?
    ): Boolean {
        if (CommunicationMessageFilter.isSystemPackage(packageName)) return false
        if (category != null && category in ESSENTIAL_SYSTEM_CATEGORIES) return false
        return true
    }

    private fun matchesContactFields(
        contact: PriorityContact,
        title: String,
        body: String,
        extraHints: List<String>
    ): Boolean {
        val patterns = buildList {
            sanitizeMatchText(contact.query).takeIf { it.isNotEmpty() }?.let { add(it) }
            val cleanLabel = sanitizeMatchText(contact.label)
            if (cleanLabel.isNotEmpty() && !cleanLabel.equals(sanitizeMatchText(contact.query), ignoreCase = true)) {
                add(cleanLabel)
            }
        }
        if (patterns.isEmpty()) return false
        return patterns.any { pattern ->
            matchesSinglePattern(
                rawQuery = pattern,
                channel = contact.channel,
                title = title,
                body = body,
                extraHints = extraHints
            )
        }
    }

    private fun matchesSinglePattern(
        rawQuery: String,
        channel: PriorityChannel,
        title: String,
        body: String,
        extraHints: List<String>
    ): Boolean {
        val cleanQuery = sanitizeMatchText(rawQuery)
        if (cleanQuery.isEmpty()) return false

        val normalizedTitle = sanitizeMatchText(title)
        val normalizedBody = sanitizeMatchText(body)
        val normalizedHints = extraHints.mapNotNull { sanitizeMatchText(it).takeIf { s -> s.isNotEmpty() } }

        if (isPhoneLikeQuery(cleanQuery)) {
            val targetDigits = normalizePhoneDigits(cleanQuery)
            if (targetDigits.length < 7) return false
            val targetLast10 = if (targetDigits.length >= 10) targetDigits.takeLast(10) else targetDigits
            val candidates = listOf(normalizedTitle, normalizedBody) + normalizedHints
            return candidates.any { candidate ->
                val candidateDigits = normalizePhoneDigits(candidate)
                candidateDigits.length >= 7 && (
                    candidateDigits == targetDigits ||
                        candidateDigits.contains(targetDigits) ||
                        targetDigits.contains(candidateDigits) ||
                        (targetDigits.length >= 10 && candidateDigits.endsWith(targetLast10)) ||
                        (candidateDigits.length >= 10 && targetDigits.endsWith(candidateDigits.takeLast(10)))
                    )
            }
        }

        val queryLower = cleanQuery.lowercase(Locale.ROOT)
        val isEmailQuery = '@' in queryLower

        // Always check sanitized title and extracted metadata hints (Person name, mailto:, contact URI lookup, subText, etc.)
        if (normalizedTitle.lowercase(Locale.ROOT).contains(queryLower)) return true
        if (normalizedHints.any { it.lowercase(Locale.ROOT).contains(queryLower) }) return true

        if (isEmailQuery) {
            // Email addresses can also appear inside Gmail body headers / snippets
            return normalizedBody.lowercase(Locale.ROOT).contains(queryLower)
        }

        // For name queries in group chats or Gmail InboxStyle summaries, match leading sender prefixes only
        val bodyLines = normalizedBody.lineSequence().take(6)
        return bodyLines.any { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@any false
            val colonIdx = line.indexOf(':')
            if (colonIdx in 1..48 &&
                line.substring(0, colonIdx).trim().lowercase(Locale.ROOT).contains(queryLower)
            ) {
                return@any true
            }
            if (channel == PriorityChannel.GMAIL) {
                // Gmail InboxStyle lines format as "<Sender>  <Subject>" or "<Sender>\t<Subject>"
                val doubleSpaceIdx = line.indexOf("  ")
                val tabIdx = line.indexOf('\t')
                val sepIdx = listOf(doubleSpaceIdx, tabIdx).filter { it in 1..48 }.minOrNull()
                if (sepIdx != null &&
                    line.substring(0, sepIdx).trim().lowercase(Locale.ROOT).contains(queryLower)
                ) {
                    return@any true
                }
            }
            false
        }
    }
}
