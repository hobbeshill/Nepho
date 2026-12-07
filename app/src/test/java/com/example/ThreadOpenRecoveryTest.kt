package com.example

import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import com.example.data.PulseRepository
import com.example.data.SupportedApp
import com.example.notifications.NephoNotificationListener
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Covers recovery of tap-to-open-thread after the in-memory PendingIntent handles are lost
 * (e.g. a process restart), plus the launch-the-app fallback when no handle can be restored.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ThreadOpenRecoveryTest {

    @Test
    fun `catch-up restores the open-thread handle for an already-captured active notification`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = PulseRepository.getInstance(context)
        val sessionOpenedAt = repo.resetSession()

        val contentIntent = PendingIntent.getBroadcast(
            context, 7301, Intent("com.example.OPEN_THREAD_TEST"), PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(context, "messages")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setContentTitle("Jordan")
            .setContentText("Lunch at noon?")
            .setContentIntent(contentIntent)
            .build()
        val sbn = StatusBarNotification(
            SupportedApp.MESSAGES.packageName, SupportedApp.MESSAGES.packageName, 7301, null,
            Process.myUid(), Process.myPid(), 0,
            notification, Process.myUserHandle(), sessionOpenedAt + 1_000L
        )

        // Simulate a message captured before a process restart: the Room row exists,
        // but no in-memory handles are registered.
        repo.ingestNotification(
            key = sbn.key,
            notificationId = 7301,
            packageName = SupportedApp.MESSAGES.packageName,
            appLabel = SupportedApp.MESSAGES.displayName,
            title = "Jordan",
            body = "Lunch at noon?",
            postTime = sbn.postTime,
            canReply = false,
            secondaryActions = emptyList(),
            sourceChannel = "LISTENER"
        )
        assertFalse(repo.openSourceConversation(sbn.key))

        val serviceController = Robolectric.buildService(NephoNotificationListener::class.java).create()
        try {
            serviceController.get().catchUpActiveNotifications(repo, listOf(sbn))
            assertTrue(repo.openSourceConversation(sbn.key))
        } finally {
            serviceController.destroy()
            repo.resetSession()
        }
    }

    @Test
    fun `launchSourceApp opens the source app launcher as a fallback`() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val repo = PulseRepository.getInstance(context)
        val packageManager = shadowOf(context.packageManager)
        val component = ComponentName("com.custom.chatapp", "MainActivity")
        packageManager.addActivityIfNotPresent(component)
        packageManager.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        )

        assertTrue(repo.launchSourceApp("com.custom.chatapp"))
        val started = shadowOf(context).nextStartedActivity
        assertEquals(component, started.component)
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)

        // Unknown package: no launcher intent available
        assertFalse(repo.launchSourceApp("com.does.not.exist"))
    }
}
