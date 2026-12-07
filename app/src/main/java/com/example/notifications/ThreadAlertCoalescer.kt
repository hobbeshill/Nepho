package com.example.notifications

import java.util.concurrent.ConcurrentHashMap

/**
 * Coalesces rapid bursts of Nepho shade alerts for the same conversation thread so a
 * priority contact firing off several quick messages produces ONE updating notification
 * with a single audible alert, instead of a drumroll of sounds.
 *
 * Pure in-memory decision engine: for every post it reports whether the alert should be
 * silent (a message in the same thread already alerted audibly within the window) and
 * which stale notification id to cancel so only one notification per thread stays visible.
 */
internal class ThreadAlertCoalescer(
    private val windowMs: Long = DEFAULT_WINDOW_MS,
    private val maxTrackedThreads: Int = MAX_TRACKED_THREADS
) {

    internal data class Decision(
        /** True when this post must not play a sound or vibrate. */
        val silent: Boolean,
        /** Previous notification id for this thread to cancel before posting, if different. */
        val cancelNotificationId: Int?
    )

    private data class ThreadAlertState(
        val notificationId: Int,
        /** Null when this thread has not yet alerted audibly. */
        val lastAudibleAlertAtMs: Long?
    )

    private val states = ConcurrentHashMap<String, ThreadAlertState>()

    /**
     * Records a post for [threadId] under [notificationId] and returns how to deliver it.
     * [forceSilent] posts (e.g. star-toggle re-posts) never reset the audible-alert window.
     */
    fun onPost(
        threadId: String,
        notificationId: Int,
        forceSilent: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): Decision {
        pruneIfNeeded(nowMs)
        val previous = states[threadId]
        val lastAudible = previous?.lastAudibleAlertAtMs
        val withinWindow = lastAudible != null && nowMs - lastAudible < windowMs
        val silent = forceSilent || withinWindow
        states[threadId] = ThreadAlertState(
            notificationId = notificationId,
            lastAudibleAlertAtMs = if (silent) lastAudible else nowMs
        )
        return Decision(
            silent = silent,
            cancelNotificationId = previous?.notificationId?.takeIf { it != notificationId }
        )
    }

    private fun pruneIfNeeded(nowMs: Long) {
        if (states.size <= maxTrackedThreads) return
        states.entries.removeIf { (_, state) ->
            val lastAudible = state.lastAudibleAlertAtMs ?: return@removeIf true
            nowMs - lastAudible > STALE_AFTER_MS
        }
    }

    companion object {
        const val DEFAULT_WINDOW_MS = 45_000L
        private const val MAX_TRACKED_THREADS = 256
        private const val STALE_AFTER_MS = 60 * 60_000L
    }
}
