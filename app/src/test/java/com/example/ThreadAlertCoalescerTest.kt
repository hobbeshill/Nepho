package com.example

import com.example.notifications.ThreadAlertCoalescer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreadAlertCoalescerTest {

    @Test
    fun `first alert for a thread is audible`() {
        val coalescer = ThreadAlertCoalescer(windowMs = 45_000L)
        val decision = coalescer.onPost("thread-a", notificationId = 1, nowMs = 0L)
        assertFalse(decision.silent)
        assertNull(decision.cancelNotificationId)
    }

    @Test
    fun `burst within the window is silenced and coalesced to one notification`() {
        val coalescer = ThreadAlertCoalescer(windowMs = 45_000L)
        coalescer.onPost("thread-a", notificationId = 1, nowMs = 0L)
        val second = coalescer.onPost("thread-a", notificationId = 2, nowMs = 10_000L)
        assertTrue(second.silent)
        assertEquals(1, second.cancelNotificationId)
        val third = coalescer.onPost("thread-a", notificationId = 3, nowMs = 20_000L)
        assertTrue(third.silent)
        assertEquals(2, third.cancelNotificationId)
    }

    @Test
    fun `alert sounds again once the window has passed`() {
        val coalescer = ThreadAlertCoalescer(windowMs = 45_000L)
        coalescer.onPost("thread-a", notificationId = 1, nowMs = 0L)
        coalescer.onPost("thread-a", notificationId = 1, nowMs = 30_000L)
        // 30s post was silent and must NOT extend the window beyond the first audible alert
        val afterWindow = coalescer.onPost("thread-a", notificationId = 1, nowMs = 46_000L)
        assertFalse(afterWindow.silent)
    }

    @Test
    fun `same notification id updates do not request a cancel`() {
        val coalescer = ThreadAlertCoalescer(windowMs = 45_000L)
        coalescer.onPost("thread-a", notificationId = 7, nowMs = 0L)
        val update = coalescer.onPost("thread-a", notificationId = 7, nowMs = 5_000L)
        assertNull(update.cancelNotificationId)
    }

    @Test
    fun `independent threads alert independently`() {
        val coalescer = ThreadAlertCoalescer(windowMs = 45_000L)
        coalescer.onPost("thread-a", notificationId = 1, nowMs = 0L)
        val other = coalescer.onPost("thread-b", notificationId = 2, nowMs = 1_000L)
        assertFalse(other.silent)
        assertNull(other.cancelNotificationId)
    }

    @Test
    fun `force-silent posts never reset the audible window`() {
        val coalescer = ThreadAlertCoalescer(windowMs = 45_000L)
        // Star-toggle style repost before any audible alert
        val repost = coalescer.onPost("thread-a", notificationId = 1, forceSilent = true, nowMs = 0L)
        assertTrue(repost.silent)
        // A real message right after must still alert audibly
        val real = coalescer.onPost("thread-a", notificationId = 1, nowMs = 1_000L)
        assertFalse(real.silent)
    }
}
