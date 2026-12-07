package com.example

import com.example.data.ConversationTurn
import com.example.data.PriorityShieldPolicy
import com.example.data.PriorityShieldPrefs
import com.example.data.PulseNotificationItem
import com.example.data.SOURCE_CHANNEL_FILTERED
import com.example.notifications.CommunicationMessageFilter
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IncomingMessageSafetyTest {

    private val escalationPrefs = PriorityShieldPrefs(
        enabled = true,
        repeatSenderEscalation = true,
        lastPulledAtMillis = 0L
    )

    private fun turn(timestamp: Long, fromUser: Boolean = false) = ConversationTurn(
        text = "msg-$timestamp",
        timestamp = timestamp,
        isFromUser = fromUser
    )

    // --- Repeat-sender escalation ---

    @Test
    fun `two incoming turns inside the window escalate`() {
        val now = 1_000_000L
        assertTrue(
            PriorityShieldPolicy.shouldEscalateRepeatSender(
                prefs = escalationPrefs,
                incomingTurns = listOf(turn(now - 60_000L), turn(now)),
                recentThreadPostTimes = emptyList(),
                postTime = now
            )
        )
    }

    @Test
    fun `a single message does not escalate`() {
        val now = 1_000_000L
        assertFalse(
            PriorityShieldPolicy.shouldEscalateRepeatSender(
                prefs = escalationPrefs,
                incomingTurns = listOf(turn(now)),
                recentThreadPostTimes = emptyList(),
                postTime = now
            )
        )
    }

    @Test
    fun `user replies never count toward escalation`() {
        val now = 1_000_000L
        assertFalse(
            PriorityShieldPolicy.shouldEscalateRepeatSender(
                prefs = escalationPrefs,
                incomingTurns = listOf(turn(now - 30_000L, fromUser = true), turn(now)),
                recentThreadPostTimes = emptyList(),
                postTime = now
            )
        )
    }

    @Test
    fun `a prior held notification in the same thread escalates`() {
        val now = 1_000_000L
        assertTrue(
            PriorityShieldPolicy.shouldEscalateRepeatSender(
                prefs = escalationPrefs,
                incomingTurns = emptyList(),
                recentThreadPostTimes = listOf(now - 120_000L),
                postTime = now
            )
        )
    }

    @Test
    fun `messages outside the window do not escalate`() {
        val now = 1_000_000L
        val outside = now - PriorityShieldPolicy.REPEAT_SENDER_WINDOW_MS - 1_000L
        assertFalse(
            PriorityShieldPolicy.shouldEscalateRepeatSender(
                prefs = escalationPrefs,
                incomingTurns = listOf(turn(outside), turn(now)),
                recentThreadPostTimes = listOf(outside),
                postTime = now
            )
        )
    }

    @Test
    fun `messages already revealed by a pull do not escalate`() {
        val now = 1_000_000L
        val pulledAt = now - 30_000L
        assertFalse(
            PriorityShieldPolicy.shouldEscalateRepeatSender(
                prefs = escalationPrefs.copy(lastPulledAtMillis = pulledAt),
                incomingTurns = listOf(turn(pulledAt - 10_000L), turn(now)),
                recentThreadPostTimes = listOf(pulledAt - 10_000L),
                postTime = now
            )
        )
    }

    @Test
    fun `escalation requires the setting and the shield to be enabled`() {
        val now = 1_000_000L
        val burst = listOf(turn(now - 30_000L), turn(now))
        assertFalse(
            PriorityShieldPolicy.shouldEscalateRepeatSender(
                prefs = escalationPrefs.copy(repeatSenderEscalation = false),
                incomingTurns = burst,
                recentThreadPostTimes = emptyList(),
                postTime = now
            )
        )
        assertFalse(
            PriorityShieldPolicy.shouldEscalateRepeatSender(
                prefs = escalationPrefs.copy(enabled = false),
                incomingTurns = burst,
                recentThreadPostTimes = emptyList(),
                postTime = now
            )
        )
    }

    // --- Phone call protection ---

    @Test
    fun `call and missed-call categories are always protected`() {
        assertTrue(PriorityShieldPolicy.isProtectedCallNotification("com.whatsapp", "call"))
        assertTrue(PriorityShieldPolicy.isProtectedCallNotification("com.whatsapp", "missed_call"))
    }

    @Test
    fun `dialer packages are protected even without a category`() {
        assertTrue(PriorityShieldPolicy.isProtectedCallNotification("com.google.android.dialer", null))
        assertTrue(PriorityShieldPolicy.isProtectedCallNotification("com.android.server.telecom", null))
    }

    @Test
    fun `ordinary messages are not treated as calls`() {
        assertFalse(PriorityShieldPolicy.isProtectedCallNotification("com.whatsapp", "msg"))
        assertFalse(PriorityShieldPolicy.isProtectedCallNotification("com.google.android.apps.messaging", null))
    }

    // --- Filtered safety-net records stay hidden from the Feed ---

    @Test
    fun `filtered safety-net records never surface in the feed`() {
        val filtered = feedItem(sourceChannel = SOURCE_CHANNEL_FILTERED)
        assertFalse(CommunicationMessageFilter.shouldDisplayInFeed(filtered))
        assertTrue(CommunicationMessageFilter.shouldDisplayInFeed(filtered.copy(sourceChannel = "LISTENER")))
    }

    private fun feedItem(sourceChannel: String) = PulseNotificationItem(
        key = "key-1",
        notificationId = 1000,
        packageName = "com.some.shopping.app",
        appLabel = "Shopping",
        title = "Flash sale",
        body = "50% off everything today only!",
        postTime = 1_000_000L,
        isRead = true,
        isDismissed = false,
        canReply = false,
        secondaryActions = emptyList(),
        replies = emptyList(),
        urls = emptyList(),
        sourceChannel = sourceChannel
    )
}
