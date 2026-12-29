package com.example

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import android.os.Process
import androidx.work.testing.WorkManagerTestInitHelper
import android.service.notification.StatusBarNotification
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.PulseRepository
import com.example.data.PulseNotificationItem
import com.example.data.SupportedApp
import com.example.data.pulseThreadId
import com.example.notifications.NephoNotificationListener
import com.example.notifications.LocalPulseNotifier
import com.example.ui.PulseViewModel
import com.example.widget.NephoUnreadWidgetProvider
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * Covers recovery of tap-to-open-thread after the in-memory PendingIntent handles are lost
 * (e.g. a process restart), plus the launch-the-app fallback when no handle can be restored.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ThreadOpenRecoveryTest {

    private fun message(key: String, packageName: String = "com.custom.chatapp") =
        PulseNotificationItem(
            key = key, notificationId = 1, packageName = packageName, appLabel = "Chat",
            title = "Alex", body = "Message", postTime = System.currentTimeMillis(),
            isRead = false, isDismissed = false, canReply = false, secondaryActions = emptyList(),
            replies = emptyList(), urls = emptyList(), sourceChannel = "LISTENER"
        )

    private fun addChatLauncher(context: Context): ComponentName {
        val component = ComponentName("com.custom.chatapp", "MainActivity")
        val packageManager = shadowOf(context.packageManager)
        packageManager.addActivityIfNotPresent(component)
        packageManager.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        )
        return component
    }

    private fun createViewModel(context: android.app.Application): Pair<ViewModelStore, PulseViewModel> {
        val store = ViewModelStore()
        val factory = ViewModelProvider.AndroidViewModelFactory(context)
        return store to ViewModelProvider(store, factory)[PulseViewModel::class.java]
    }

    @Test
    fun `missing and expired message links open the source app without dismissing the message`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val component = addChatLauncher(context)
        val repo = PulseRepository.getInstance(context)
        repo.resetSession()
        val item = message("fallback-message")
        repo.ingestNotification(
            item.key, item.notificationId, item.packageName, item.appLabel, item.title, item.body,
            item.postTime, false, emptyList(), item.sourceChannel
        )
        val (store, viewModel) = createViewModel(context)
        try {
            viewModel.openSourceApp(item)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(component, shadowOf(context).nextStartedActivity.component)
            assertEquals(context.getString(R.string.source_message_fallback, item.appLabel), ShadowToast.getTextOfLatestToast())
            assertFalse(repo.getNotificationByKey(item.key)!!.isDismissed)

            val expired = PendingIntent.getActivity(
                context, 7350, Intent(context, MainActivity::class.java).setAction("open.expired.fallback"),
                PendingIntent.FLAG_IMMUTABLE
            )
            expired.cancel()
            repo.registerContentIntent(item.key, expired)
            viewModel.openSourceApp(item)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(component, shadowOf(context).nextStartedActivity.component)
            assertFalse(repo.getNotificationByKey(item.key)!!.isDismissed)
        } finally {
            store.clear()
            repo.resetSession()
        }
    }

    @Test
    fun `missing selected message opens its thread source app instead of another message`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val component = addChatLauncher(context)
        val (store, viewModel) = createViewModel(context)
        try {
            viewModel.openSourceApp(null, message("other-thread-message"))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(component, shadowOf(context).nextStartedActivity.component)
            assertEquals(context.getString(R.string.source_message_fallback, "Chat"), ShadowToast.getTextOfLatestToast())
        } finally {
            store.clear()
        }
    }

    @Test
    fun `unavailable message link and source app reports failure`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val (store, viewModel) = createViewModel(context)
        try {
            val item = message("missing-app-message", "com.example.not.installed")
            val event = async(start = CoroutineStart.UNDISPATCHED) { viewModel.snackbarEvents.first() }
            viewModel.openSourceApp(item)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(context.getString(R.string.source_message_app_unavailable, item.appLabel), withTimeout(5_000) { event.await() }.message)
            assertEquals(null, shadowOf(context).nextStartedActivity)
        } finally {
            store.clear()
        }
    }

    @Test
    fun `missing selected message reports that its source link is unavailable`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val viewModel = PulseViewModel(context)
        val event = async(start = CoroutineStart.UNDISPATCHED) { viewModel.snackbarEvents.first() }
        viewModel.openSourceApp(null)
        assertEquals(context.getString(R.string.source_message_unavailable), event.await().message)
        assertEquals(null, shadowOf(context).nextStartedActivity)
    }

    @Test
    fun `Nepho alerts and reminders retain the originating message key`() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val repo = PulseRepository.getInstance(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        LocalPulseNotifier.postInteractiveLocalNotification(
            context, repo, "alert-key", 7310, SupportedApp.GMAIL.packageName,
            "Gmail", "Alex", "Message", false, emptyList(), registerLocalFallbackHandle = false
        )
        val alert = shadowOf(manager).getNotification(7310)
        alert.contentIntent.send()
        val alertIntent = shadowOf(context).nextStartedActivity
        assertEquals("alert-key", alertIntent.getStringExtra(NephoUnreadWidgetProvider.EXTRA_WIDGET_MESSAGE_KEY))
        assertEquals(pulseThreadId(SupportedApp.GMAIL.packageName, "Alex"), alertIntent.getStringExtra(NephoUnreadWidgetProvider.EXTRA_WIDGET_THREAD_ID))

        LocalPulseNotifier.postReminderNotification(
            context, 7311, "reminder-key", SupportedApp.GMAIL.packageName,
            "Gmail", "Alex", "Message", null
        )
        val reminder = shadowOf(manager).getNotification(7311)
        reminder.contentIntent.send()
        val reminderIntent = shadowOf(context).nextStartedActivity
        assertEquals("reminder-key", reminderIntent.getStringExtra(NephoUnreadWidgetProvider.EXTRA_WIDGET_MESSAGE_KEY))
    }

    @Test
    fun `opening an older message uses its own source intent not the newer thread intent`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val repo = PulseRepository.getInstance(context)
        repo.resetSession()
        val now = System.currentTimeMillis()
        repo.ingestNotification(
            "older", 7302, SupportedApp.GMAIL.packageName, "Gmail", "Alex", "Older", now,
            false, emptyList(), "LISTENER"
        )
        val olderIntent = PendingIntent.getActivity(
            context, 7302, Intent(context, MainActivity::class.java).setAction("open.older"),
            PendingIntent.FLAG_IMMUTABLE
        )
        val newerIntent = PendingIntent.getActivity(
            context, 7303, Intent(context, MainActivity::class.java).setAction("open.newer"),
            PendingIntent.FLAG_IMMUTABLE
        )
        repo.registerContentIntent("older", olderIntent)
        repo.registerThreadContentIntent(pulseThreadId(SupportedApp.GMAIL.packageName, "Alex"), newerIntent)
        try {
            assertTrue(repo.openSourceConversationAndClear("older"))
            assertEquals("open.older", shadowOf(context).nextStartedActivity.action)
            assertTrue(repo.getNotificationByKey("older")!!.isDismissed)
        } finally {
            repo.resetSession()
        }
    }

    @Test
    fun `missing or expired source intent never opens another thread message`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val repo = PulseRepository.getInstance(context)
        repo.resetSession()
        repo.ingestNotification(
            "missing", 7304, SupportedApp.GMAIL.packageName, "Gmail", "Alex", "Message",
            System.currentTimeMillis(), false, emptyList(), "LISTENER"
        )
        val otherIntent = PendingIntent.getActivity(
            context, 7305, Intent(context, MainActivity::class.java).setAction("open.other"),
            PendingIntent.FLAG_IMMUTABLE
        )
        repo.registerThreadContentIntent(pulseThreadId(SupportedApp.GMAIL.packageName, "Alex"), otherIntent)
        try {
            assertFalse(repo.openSourceConversationAndClear("missing"))
            assertEquals(null, shadowOf(context).nextStartedActivity)
            assertFalse(repo.getNotificationByKey("missing")!!.isDismissed)

            val expired = PendingIntent.getActivity(
                context, 7306, Intent(context, MainActivity::class.java).setAction("open.expired"),
                PendingIntent.FLAG_IMMUTABLE
            )
            expired.cancel()
            repo.registerContentIntent("missing", expired)
            assertFalse(repo.openSourceConversationAndClear("missing"))
            assertEquals(null, shadowOf(context).nextStartedActivity)
            assertFalse(repo.getNotificationByKey("missing")!!.isDismissed)
        } finally {
            repo.resetSession()
        }
    }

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
