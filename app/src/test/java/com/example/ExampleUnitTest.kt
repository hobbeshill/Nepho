package com.example

import org.junit.Assert.*
import org.junit.Test
import com.example.data.ConversationTurn
import com.example.data.DeviceContactCandidate
import com.example.data.PriorityChannel
import com.example.data.PriorityContact
import com.example.data.PriorityContactsProvider
import com.example.data.PriorityShieldPolicy
import com.example.data.PriorityShieldPrefs
import com.example.data.PulseNotificationItem
import com.example.data.ReplyEntry
import com.example.data.SupportedApp
import com.example.data.local.CalmAnimationPace
import com.example.data.local.CalmBackdropStyle
import com.example.data.local.CalmGlowIntensity
import com.example.data.local.CalmLightingStyle
import com.example.data.local.CalmVisualPrefs
import com.example.data.local.HomeSectionId
import com.example.data.local.HomeSectionPrefs
import com.example.data.local.TaskItemEntity
import android.service.notification.NotificationListenerService
import com.example.data.isNativeReplyActionLabel
import com.example.data.mergeConversationTurns
import com.example.data.mergeUserReplies
import com.example.launcher.LauncherAppCatalog
import com.example.launcher.LauncherAppInfo
import com.example.notifications.ListenerRecoveryPolicy
import com.example.notifications.NephoNotificationListener
import com.example.notifications.SelfCancelSuppressionTracker
import androidx.compose.ui.geometry.Offset
import com.example.ui.CalmLightingTiming
import com.example.ui.CalmTouchRippleController
import com.example.ui.InboxPartitioner
import com.example.ui.ReflectionCategory
import com.example.ui.SoothingQuotesCatalog
import com.example.ui.StarlightField
import com.example.ui.areAllVisibleSectionsMinimized
import com.example.ui.buildThreadTimeline
import com.example.ui.computeCalmWavePhases
import com.example.ui.computeLetterOffsetInDrawer
import com.example.ui.computeRippleProgress
import com.example.ui.computeStarlightMoteFrame
import com.example.ui.easeOutCalmCubic
import com.example.ui.extractDisplayHost
import com.example.ui.feedAppColor
import com.example.ui.isBottomEdgeSwipeUp
import com.example.ui.isPriorityInboxWaitingAnimationActive
import com.example.ui.isUpwardSwipe
import com.example.ui.reorderTaskInGroup
import com.example.ui.summarizeTasks

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun feedColorsAreStableAndDistinctForSupportedApps() {
    val colors = SupportedApp.filterableApps.map { feedAppColor(it.packageName) }
    assertEquals(colors.size, colors.distinct().size)
    assertEquals(feedAppColor("com.example.custom"), feedAppColor("com.example.custom"))
    assertNotEquals(feedAppColor("com.example.custom"), feedAppColor("com.example.custom2"))
  }

  @Test
  fun soothingQuotesCatalogHasCuratedNonRepeatingQuotes() {
    val quotes = SoothingQuotesCatalog.quotes
    assertTrue("Expected at least 20 soothing quotes", quotes.size >= 20)
    assertTrue(quotes.all { it.text.isNotBlank() && it.attribution.isNotBlank() })
    assertEquals(quotes.size, quotes.map { it.text }.distinct().size)

    val initial = SoothingQuotesCatalog.initialIndex(seedMillis = 123_456_789L)
    assertTrue(initial in quotes.indices)
    val next = SoothingQuotesCatalog.nextIndex(initial)
    assertNotEquals(initial, next)
    assertTrue(next in quotes.indices)
  }

  @Test
  fun areAllVisibleSectionsMinimizedChecksVisibleDrawersOnly() {
    assertFalse(areAllVisibleSectionsMinimized(HomeSectionPrefs()))
    assertTrue(
      areAllVisibleSectionsMinimized(
        HomeSectionPrefs(minimizedSections = HomeSectionId.entries.toSet())
      )
    )
    assertTrue(
      areAllVisibleSectionsMinimized(
        HomeSectionPrefs(
          showMusic = false,
          showCalendar = false,
          showTasks = false,
          minimizedSections = setOf(HomeSectionId.CLOCK, HomeSectionId.INBOX, HomeSectionId.APPS)
        )
      )
    )
    assertFalse(
      areAllVisibleSectionsMinimized(
        HomeSectionPrefs(
          showMusic = false,
          showTasks = false,
          minimizedSections = setOf(HomeSectionId.CLOCK, HomeSectionId.INBOX, HomeSectionId.APPS)
        )
      )
    )
  }

  @Test
  fun bottomEdgeSwipeUpDetectsUpwardSwipesFromBottomZoneOnly() {
    // Starts in bottom 200px of a 1000px screen and moves clearly upward past 120px threshold
    assertTrue(
      isBottomEdgeSwipeUp(
        startY = 920f,
        containerHeight = 1000f,
        bottomZonePx = 200f,
        totalDx = 12f,
        totalDy = -160f,
        thresholdPx = 120f
      )
    )
    // Starts in the middle of the screen -> not a bottom-edge swipe
    assertFalse(
      isBottomEdgeSwipeUp(
        startY = 500f,
        containerHeight = 1000f,
        bottomZonePx = 200f,
        totalDx = 0f,
        totalDy = -220f,
        thresholdPx = 120f
      )
    )
    // Mostly horizontal swipe from bottom -> ignored
    assertFalse(
      isBottomEdgeSwipeUp(
        startY = 950f,
        containerHeight = 1000f,
        bottomZonePx = 200f,
        totalDx = -180f,
        totalDy = -130f,
        thresholdPx = 120f
      )
    )
    // Downward or too-short drag -> ignored
    assertFalse(isUpwardSwipe(totalDx = 0f, totalDy = 150f, thresholdPx = 120f))
    assertFalse(isUpwardSwipe(totalDx = 0f, totalDy = -80f, thresholdPx = 120f))
  }

  @Test
  fun computeLetterOffsetInDrawerMatchesAlphabeticalSectionIndices() {
    val apps = listOf(
      LauncherAppInfo("com.a.alpha", "Main", "Alpha", "A"),
      LauncherAppInfo("com.a.atlas", "Main", "Atlas", "A"),
      LauncherAppInfo("com.c.chrome", "Main", "Chrome", "C"),
      LauncherAppInfo("com.s.spotify", "Main", "Spotify", "S")
    )
    val grouped = LauncherAppCatalog.groupAlphabetically(apps)
    assertEquals(0, computeLetterOffsetInDrawer(grouped, "A"))
    assertEquals(3, computeLetterOffsetInDrawer(grouped, "C"))
    assertEquals(5, computeLetterOffsetInDrawer(grouped, "S"))
    assertEquals(-1, computeLetterOffsetInDrawer(grouped, "Z"))
  }

  @Test
  fun listenerRecoveryPolicyEnforcesYellowDetectionAndCooldownGuardrails() {
    assertTrue(ListenerRecoveryPolicy.isYellowDisconnected(isAccessGranted = true, isListenerConnected = false))
    assertFalse(ListenerRecoveryPolicy.isYellowDisconnected(isAccessGranted = false, isListenerConnected = false))
    assertFalse(ListenerRecoveryPolicy.isYellowDisconnected(isAccessGranted = true, isListenerConnected = true))

    val baseTime = 1_000_000L
    // First silent attempt allowed when yellow
    assertTrue(
      ListenerRecoveryPolicy.canRunSilentRecovery(
        isAccessGranted = true,
        isListenerConnected = false,
        nowMs = baseTime,
        lastSilentAttemptMs = 0L
      )
    )
    // Blocked within 30s silent cooldown
    assertFalse(
      ListenerRecoveryPolicy.canRunSilentRecovery(
        isAccessGranted = true,
        isListenerConnected = false,
        nowMs = baseTime + 15_000L,
        lastSilentAttemptMs = baseTime
      )
    )
    // Allowed after 30s silent cooldown
    assertTrue(
      ListenerRecoveryPolicy.canRunSilentRecovery(
        isAccessGranted = true,
        isListenerConnected = false,
        nowMs = baseTime + ListenerRecoveryPolicy.SILENT_RECOVERY_COOLDOWN_MS,
        lastSilentAttemptMs = baseTime
      )
    )

    // Stage 3 auto-restart is foreground-only and throttled by 10-minute cooldown
    assertFalse(
      ListenerRecoveryPolicy.canTriggerAutoRestart(
        isAccessGranted = true,
        isListenerConnected = false,
        isForeground = false,
        nowMs = baseTime,
        lastAutoRestartMs = 0L
      )
    )
    assertTrue(
      ListenerRecoveryPolicy.canTriggerAutoRestart(
        isAccessGranted = true,
        isListenerConnected = false,
        isForeground = true,
        nowMs = baseTime,
        lastAutoRestartMs = 0L
      )
    )
    assertFalse(
      ListenerRecoveryPolicy.canTriggerAutoRestart(
        isAccessGranted = true,
        isListenerConnected = false,
        isForeground = true,
        nowMs = baseTime + 5L * 60L * 1_000L,
        lastAutoRestartMs = baseTime
      )
    )
    assertTrue(
      ListenerRecoveryPolicy.canTriggerAutoRestart(
        isAccessGranted = true,
        isListenerConnected = false,
        isForeground = true,
        nowMs = baseTime + ListenerRecoveryPolicy.AUTO_RESTART_COOLDOWN_MS,
        lastAutoRestartMs = baseTime
      )
    )
    // Once connected again, auto-restart must never fire
    assertFalse(
      ListenerRecoveryPolicy.canTriggerAutoRestart(
        isAccessGranted = true,
        isListenerConnected = true,
        isForeground = true,
        nowMs = baseTime + ListenerRecoveryPolicy.AUTO_RESTART_COOLDOWN_MS,
        lastAutoRestartMs = 0L
      )
    )
  }

  @Test
  fun calmLightingTimingMapsPaceAndGlowIntensityDeterministically() {
    val defaults = CalmVisualPrefs()
    assertEquals(CalmLightingStyle.BREATHING_SWEEP, defaults.lightingStyle)
    assertEquals(CalmGlowIntensity.BALANCED, defaults.glowIntensity)
    assertEquals(CalmAnimationPace.SERENE, defaults.animationPace)
    assertEquals(CalmBackdropStyle.SOFT_AURORA, defaults.backdropStyle)

    val drift = CalmLightingTiming.from(CalmVisualPrefs(animationPace = CalmAnimationPace.DRIFT))
    val serene = CalmLightingTiming.from(CalmVisualPrefs(animationPace = CalmAnimationPace.SERENE))
    val flow = CalmLightingTiming.from(CalmVisualPrefs(animationPace = CalmAnimationPace.FLOW))
    val still = CalmLightingTiming.from(CalmVisualPrefs(animationPace = CalmAnimationPace.STILL))

    assertTrue(drift.isMotionEnabled)
    assertTrue(serene.isMotionEnabled)
    assertTrue(flow.isMotionEnabled)
    assertFalse(still.isMotionEnabled)

    assertTrue(drift.breathDurationMs > serene.breathDurationMs)
    assertTrue(serene.breathDurationMs > flow.breathDurationMs)
    assertTrue(drift.sweepDurationMs > serene.sweepDurationMs)
    assertTrue(serene.sweepDurationMs > flow.sweepDurationMs)
    assertTrue(drift.transitionDurationMs > serene.transitionDurationMs)
    assertTrue(serene.transitionDurationMs > flow.transitionDurationMs)
    assertEquals(0, still.breathDurationMs)
    assertEquals(0, still.sweepDurationMs)
    assertEquals(0, still.transitionDurationMs)

    val whisper = CalmLightingTiming.from(CalmVisualPrefs(glowIntensity = CalmGlowIntensity.WHISPER))
    val balanced = CalmLightingTiming.from(CalmVisualPrefs(glowIntensity = CalmGlowIntensity.BALANCED))
    val radiant = CalmLightingTiming.from(CalmVisualPrefs(glowIntensity = CalmGlowIntensity.RADIANT))
    assertTrue(whisper.glowScale < balanced.glowScale)
    assertTrue(balanced.glowScale < radiant.glowScale)
  }

  @Test
  fun inboxPartitionerSplitsFeedAndStarredAndGroupsStarredBySourceAppNewestFirst() {
    fun sample(
      key: String,
      pkg: String,
      appLabel: String,
      title: String,
      body: String,
      postTime: Long,
      isStarred: Boolean
    ) = PulseNotificationItem(
      key = key,
      notificationId = key.hashCode(),
      packageName = pkg,
      appLabel = appLabel,
      title = title,
      body = body,
      postTime = postTime,
      isRead = false,
      isDismissed = false,
      canReply = false,
      secondaryActions = emptyList(),
      replies = emptyList(),
      urls = emptyList(),
      sourceChannel = "TEST",
      isStarred = isStarred
    )

    val all = listOf(
      sample("g1", SupportedApp.GMAIL.packageName, "Gmail", "Alice", "Older starred email", 1000L, isStarred = true),
      sample("g2", SupportedApp.GMAIL.packageName, "Gmail", "Bob", "Unstarred email", 4000L, isStarred = false),
      sample("m1", SupportedApp.MESSAGES.packageName, "Messages", "Sam", "Newest starred text", 5000L, isStarred = true),
      sample("g3", SupportedApp.GMAIL.packageName, "Gmail", "Carol", "Newer starred email", 3000L, isStarred = true),
      sample("s1", "com.slack", "Slack", "Design", "Unstarred ping", 2000L, isStarred = false)
    )

    // Feed excludes all starred messages
    val feed = InboxPartitioner.feedItems(all)
    assertEquals(listOf("g2", "s1"), feed.map { it.key })

    // Starred includes only starred messages
    val starredAll = InboxPartitioner.starredItems(all)
    assertEquals(listOf("g1", "m1", "g3"), starredAll.map { it.key })

    // Search filters starred messages by app label, sender, or body
    assertEquals(listOf("g1", "g3"), InboxPartitioner.starredItems(all, query = "gmail").map { it.key })
    assertEquals(listOf("m1"), InboxPartitioner.starredItems(all, query = "Sam").map { it.key })
    assertEquals(listOf("g3"), InboxPartitioner.starredItems(all, query = "Newer").map { it.key })

    // Grouped by source app packageName, newest app first and newest message first inside each app
    val grouped = InboxPartitioner.groupByAppNewestFirst(starredAll)
    assertEquals(2, grouped.size)
    assertEquals(SupportedApp.MESSAGES.packageName, grouped[0].first)
    assertEquals(listOf("m1"), grouped[0].second.map { it.key })
    assertEquals(SupportedApp.GMAIL.packageName, grouped[1].first)
    assertEquals(listOf("g3", "g1"), grouped[1].second.map { it.key })

    // Unstarring m1 returns it to Feed and removes Messages group from Starred
    val afterUnstar = all.map { if (it.key == "m1") it.copy(isStarred = false) else it }
    assertTrue(InboxPartitioner.feedItems(afterUnstar).any { it.key == "m1" })
    val groupedAfterUnstar = InboxPartitioner.groupByAppNewestFirst(InboxPartitioner.starredItems(afterUnstar))
    assertEquals(listOf(SupportedApp.GMAIL.packageName), groupedAfterUnstar.map { it.first })
  }

  @Test
  fun extractDisplayHostFormatsUrlsCleanly() {
    assertEquals("github.com", extractDisplayHost("https://www.github.com/android/compose"))
    assertEquals("docs.example.org", extractDisplayHost("http://docs.example.org/guide?ref=1"))
  }

  @Test
  fun priorityShieldPolicyScopesPriorityToGmailAndMessagesAndMatchesEmailsPhonesAndNames() {
    assertEquals(PriorityChannel.GMAIL, PriorityShieldPolicy.channelForPackage(SupportedApp.GMAIL.packageName))
    assertEquals(PriorityChannel.MESSAGES, PriorityShieldPolicy.channelForPackage(SupportedApp.MESSAGES.packageName))
    assertEquals(PriorityChannel.MESSAGES, PriorityShieldPolicy.channelForPackage("com.samsung.android.messaging"))
    assertNull(PriorityShieldPolicy.channelForPackage(SupportedApp.OUTLOOK.packageName))
    assertNull(PriorityShieldPolicy.channelForPackage(SupportedApp.TWITTER.packageName))
    assertNull(PriorityShieldPolicy.channelForPackage("com.slack"))

    val contacts = listOf(
      PriorityContact(id = "c_email", channel = PriorityChannel.GMAIL, query = "boss@company.com"),
      PriorityContact(id = "c_phone", channel = PriorityChannel.MESSAGES, query = "+1 (555) 867-5309"),
      PriorityContact(id = "c_mom", channel = PriorityChannel.MESSAGES, query = "Mom")
    )

    // Gmail email match via extraHints (e.g. mailto: metadata) even when title is display name
    assertTrue(
      PriorityShieldPolicy.isPriorityMessage(
        packageName = SupportedApp.GMAIL.packageName,
        title = "Jordan Lee",
        body = "Quick note before tomorrow",
        contacts = contacts,
        extraHints = listOf("boss@company.com")
      )
    )

    // Messages phone normalization matches 555-867-5309, 5558675309, +15558675309
    assertTrue(
      PriorityShieldPolicy.isPriorityMessage(
        packageName = SupportedApp.MESSAGES.packageName,
        title = "555-867-5309",
        body = "Call me when free",
        contacts = contacts
      )
    )

    // Messages sender name matches title and group-chat prefix, but does NOT leak to Gmail or other apps
    assertTrue(
      PriorityShieldPolicy.isPriorityMessage(
        packageName = SupportedApp.MESSAGES.packageName,
        title = "Family Chat",
        body = "Mom: Dinner at 6!",
        contacts = contacts
      )
    )
    assertFalse(
      PriorityShieldPolicy.isPriorityMessage(
        packageName = SupportedApp.GMAIL.packageName,
        title = "Weekly Newsletter",
        body = "Gift ideas for Mom this weekend",
        contacts = contacts
      )
    )
    assertFalse(
      PriorityShieldPolicy.isPriorityMessage(
        packageName = SupportedApp.OUTLOOK.packageName,
        title = "boss@company.com",
        body = "Outlook is not priority-eligible",
        contacts = contacts
      )
    )
  }

  @Test
  fun priorityShieldHoldsNonPriorityUntilPullWhileLettingPriorityBreakThroughImmediately() {
    fun sample(
      key: String,
      pkg: String,
      appLabel: String,
      title: String,
      body: String,
      postTime: Long,
      sourceChannel: String = "LISTENER"
    ) = PulseNotificationItem(
      key = key,
      notificationId = key.hashCode(),
      packageName = pkg,
      appLabel = appLabel,
      title = title,
      body = body,
      postTime = postTime,
      isRead = false,
      isDismissed = false,
      canReply = true,
      secondaryActions = emptyList(),
      replies = emptyList(),
      urls = emptyList(),
      sourceChannel = sourceChannel,
      isStarred = false
    )

    val vipEmail = PriorityContact(id = "vip_1", channel = PriorityChannel.GMAIL, query = "sarah@studio.io")
    val vipText = PriorityContact(id = "vip_2", channel = PriorityChannel.MESSAGES, query = "Mom")
    val shieldBeforePull = PriorityShieldPrefs(
      enabled = true,
      contacts = listOf(vipEmail, vipText),
      lastPulledAtMillis = 1_000L
    )

    val items = listOf(
      sample("p_gmail", SupportedApp.GMAIL.packageName, "Gmail", "Sarah", "See attached", 2_000L, PriorityShieldPolicy.encodePrioritySourceChannel("vip_1")),
      sample("p_text", SupportedApp.MESSAGES.packageName, "Messages", "Mom", "On my way", 2_500L),
      sample("other_gmail", SupportedApp.GMAIL.packageName, "Gmail", "Promo Store", "50% off today", 3_000L),
      sample("other_app", SupportedApp.TWITTER.packageName, "X (Twitter)", "@news", "Breaking thread", 3_500L),
      sample("already_pulled", SupportedApp.OUTLOOK.packageName, "Outlook", "Earlier email", "Seen earlier", 900L)
    )

    // Before pull: only Priority messages and messages older than lastPulledAtMillis are visible
    val (visibleBeforePull, heldBeforePull) = PriorityShieldPolicy.partitionFeedVisibility(items, shieldBeforePull)
    assertEquals(listOf("p_gmail", "p_text", "already_pulled"), visibleBeforePull.map { it.key })
    assertEquals(listOf("other_gmail", "other_app"), heldBeforePull.map { it.key })

    // After initiating a pull: all waiting messages are revealed
    val shieldAfterPull = shieldBeforePull.copy(lastPulledAtMillis = 4_000L)
    val (visibleAfterPull, heldAfterPull) = PriorityShieldPolicy.partitionFeedVisibility(items, shieldAfterPull)
    assertEquals(5, visibleAfterPull.size)
    assertTrue(heldAfterPull.isEmpty())

    // Removing a priority contact stops its captured sourceChannel from breaking through on future arrivals
    val shieldAfterRemovingVip = PriorityShieldPrefs(
      enabled = true,
      contacts = listOf(vipText),
      lastPulledAtMillis = 1_000L
    )
    assertTrue(PriorityShieldPolicy.isHeldByShield(items[0], shieldAfterRemovingVip))

    // Non-comm shade blockability spares system packages & calls/alarms while blocking third-party noise
    assertTrue(PriorityShieldPolicy.isInterruptiveNonCommShadeBlockable("com.shopping.deals", "promo"))
    assertFalse(PriorityShieldPolicy.isInterruptiveNonCommShadeBlockable("com.android.systemui", null))
    assertFalse(PriorityShieldPolicy.isInterruptiveNonCommShadeBlockable("com.example.phone", "call"))
    assertFalse(PriorityShieldPolicy.isInterruptiveNonCommShadeBlockable("com.example.clock", "alarm"))
  }

  @Test
  fun monotonicCalmWavePhasesAdvanceSmoothlyAndFreezeInStillMode() {
    val serene = CalmLightingTiming.from(CalmVisualPrefs(animationPace = CalmAnimationPace.SERENE))
    val atStart = computeCalmWavePhases(elapsedMillis = 0L, timing = serene)
    val atMidBreath = computeCalmWavePhases(elapsedMillis = serene.breathDurationMs.toLong(), timing = serene)
    val atQuarterSweep = computeCalmWavePhases(elapsedMillis = (serene.sweepDurationMs / 4).toLong(), timing = serene)

    assertEquals(0f, atStart.breath, 0.01f)
    assertEquals(1f, atMidBreath.breath, 0.01f)
    assertEquals(0.25f, atQuarterSweep.sweep, 0.02f)
    assertTrue(atMidBreath.drift in 0f..1f)

    // Still mode holds steady static phases regardless of elapsed wall-clock time
    val still = CalmLightingTiming.from(CalmVisualPrefs(animationPace = CalmAnimationPace.STILL))
    val stillA = computeCalmWavePhases(elapsedMillis = 0L, timing = still)
    val stillB = computeCalmWavePhases(elapsedMillis = 45_000L, timing = still)
    assertEquals(stillA, stillB)

    // Defaults enable both new calming effects
    val defaults = CalmVisualPrefs()
    assertTrue(defaults.starlightParticlesEnabled)
    assertTrue(defaults.touchRipplesEnabled)
  }

  @Test
  fun starlightBokehFieldDriftsUpwardAndStaysWithinLowStimulationBounds() {
    assertTrue(StarlightField.motes.size >= 24)
    val sampleMote = StarlightField.motes.first()

    val frameT0 = computeStarlightMoteFrame(
      spec = sampleMote,
      elapsedSeconds = 0f,
      speedScale = 1f,
      glowScale = 1f,
      isMotionEnabled = true
    )
    val frameT5 = computeStarlightMoteFrame(
      spec = sampleMote,
      elapsedSeconds = 5f,
      speedScale = 1f,
      glowScale = 1f,
      isMotionEnabled = true
    )

    assertNotEquals(frameT0.normalizedY, frameT5.normalizedY, 0.001f)
    for (mote in StarlightField.motes) {
      val frame = computeStarlightMoteFrame(mote, elapsedSeconds = 17.5f, speedScale = 1.2f, glowScale = 1.44f, isMotionEnabled = true)
      assertTrue(frame.normalizedX in 0f..1f)
      assertTrue(frame.normalizedY in 0f..1f)
      assertTrue(frame.alpha in 0f..0.56f)
      assertTrue(frame.radiusScale > 0.5f)
    }

    // Still mode freezes particle position across elapsed seconds
    val stillA = computeStarlightMoteFrame(sampleMote, elapsedSeconds = 0f, speedScale = 0f, glowScale = 1f, isMotionEnabled = false)
    val stillB = computeStarlightMoteFrame(sampleMote, elapsedSeconds = 20f, speedScale = 0f, glowScale = 1f, isMotionEnabled = false)
    assertEquals(stillA, stillB)
  }

  @Test
  fun touchAndPullRippleControllerCapsActiveRipplesAndPrunesExpired() {
    val controller = CalmTouchRippleController()
    for (i in 0 until 10) {
      controller.emitTouchRipple(Offset(i * 20f, i * 10f), nowSeconds = 1.0f + i * 0.05f)
    }
    assertEquals(CalmTouchRippleController.MAX_ACTIVE_RIPPLES, controller.ripples.size)

    controller.triggerPullWave(nowSeconds = 1.5f)
    assertEquals(1, controller.ripples.count { it.isPullWave })
    val pullRipple = controller.ripples.first { it.isPullWave }
    assertEquals(0f, computeRippleProgress(pullRipple, 1.5f), 0.001f)
    assertTrue(computeRippleProgress(pullRipple, 2.0f) in 0.2f..0.6f)
    assertEquals(1f, computeRippleProgress(pullRipple, 5.0f), 0.001f)
    assertTrue(easeOutCalmCubic(0.5f) > 0.5f)

    // Pruning after expiration empties active ripples cleanly
    controller.pruneExpired(nowSeconds = 5.0f)
    assertTrue(controller.ripples.isEmpty())
  }

  @Test
  fun expandedReflectionCatalogContainsOver120UniqueEntriesAndShufflesWithoutRepeats() {
    val quotes = SoothingQuotesCatalog.quotes
    assertTrue("Expected at least 120 calming reflections", quotes.size >= 120)
    assertEquals(quotes.size, quotes.map { it.text }.distinct().size)
    assertTrue(quotes.all { it.text.isNotBlank() && it.attribution.isNotBlank() })

    val byCategory = quotes.groupingBy { it.category }.eachCount()
    assertTrue((byCategory[ReflectionCategory.WISDOM] ?: 0) >= 40)
    assertTrue((byCategory[ReflectionCategory.BREATHE] ?: 0) >= 30)
    assertTrue((byCategory[ReflectionCategory.CALM_NOTE] ?: 0) >= 30)

    val deck = SoothingQuotesCatalog.shuffledDeck(seed = 42_000L, avoidFirstIndex = 7)
    assertEquals(quotes.size, deck.size)
    assertEquals(quotes.size, deck.distinct().size)
    assertNotEquals(7, deck.first())
  }

  @Test
  fun priorityContactPickedFromDeviceMatchesBothDisplayNameAndAddress() {
    val pickedGmail = PriorityContact(
      id = "picked_gmail",
      channel = PriorityChannel.GMAIL,
      query = "s.jenkins@studio.io",
      label = "Sarah Jenkins"
    )
    val pickedSms = PriorityContact(
      id = "picked_sms",
      channel = PriorityChannel.MESSAGES,
      query = "+1 (555) 867-5309",
      label = "Mom"
    )
    val contacts = listOf(pickedGmail, pickedSms)

    // Gmail shows display name in title even when raw email isn't in notification text
    assertTrue(
      PriorityShieldPolicy.isPriorityMessage(
        packageName = SupportedApp.GMAIL.packageName,
        title = "Sarah Jenkins",
        body = "Flight lands at 4pm",
        contacts = contacts
      )
    )
    // Gmail also matches when raw email is shown
    assertTrue(
      PriorityShieldPolicy.isPriorityMessage(
        packageName = SupportedApp.GMAIL.packageName,
        title = "New mail",
        body = "From s.jenkins@studio.io",
        contacts = contacts
      )
    )
    // Messages matches saved contact name OR raw phone digits
    assertTrue(
      PriorityShieldPolicy.isPriorityMessage(
        packageName = SupportedApp.MESSAGES.packageName,
        title = "Mom",
        body = "Dinner at 6?",
        contacts = contacts
      )
    )
    assertTrue(
      PriorityShieldPolicy.isPriorityMessage(
        packageName = SupportedApp.MESSAGES.packageName,
        title = "555-867-5309",
        body = "Dinner at 6?",
        contacts = contacts
      )
    )
  }

  @Test
  fun priorityContactsProviderFiltersRanksAndDeduplicatesDeviceContacts() {
    val candidates = listOf(
      DeviceContactCandidate(PriorityChannel.GMAIL, "Jordan Lee", "jordan@work.io"),
      DeviceContactCandidate(PriorityChannel.GMAIL, "Sarah Jenkins", "s.jenkins@studio.io"),
      DeviceContactCandidate(PriorityChannel.GMAIL, "Dr. Alex Rivera", "alex.rivera@clinic.org"),
      DeviceContactCandidate(PriorityChannel.MESSAGES, "Mom", "+1 (555) 867-5309"),
      DeviceContactCandidate(PriorityChannel.MESSAGES, "Sarah Jenkins", "555-222-3344")
    )
    val existing = listOf(
      PriorityContact(channel = PriorityChannel.GMAIL, query = "jordan@work.io", label = "Jordan Lee"),
      PriorityContact(channel = PriorityChannel.MESSAGES, query = "5558675309", label = "Mom")
    )

    // Gmail search skips already-saved Jordan Lee and ranks exact prefix match first
    val gmailMatches = PriorityContactsProvider.filterCandidates(
      candidates = candidates,
      query = "sar",
      existingContacts = existing,
      channel = PriorityChannel.GMAIL
    )
    assertEquals(listOf("s.jenkins@studio.io"), gmailMatches.map { it.address })

    // Messages skips Mom (normalized digits match 5558675309) and matches partial digits
    val smsMatches = PriorityContactsProvider.filterCandidates(
      candidates = candidates,
      query = "2223344",
      existingContacts = existing,
      channel = PriorityChannel.MESSAGES
    )
    assertEquals(listOf("555-222-3344"), smsMatches.map { it.address })
    assertEquals("Sarah Jenkins", smsMatches.first().displayName)
  }

  @Test
  fun priorityAppPackagesAlwaysBreakThroughQuietShieldAndRevertWhenRemoved() {
    val teamSnapItem = PulseNotificationItem(
      key = "ts_1",
      notificationId = 101,
      packageName = SupportedApp.TEAMSNAP.packageName,
      appLabel = "TeamSnap",
      title = "Coach Dan",
      body = "Field 4 warmup starts in 15 min",
      postTime = 5_000L,
      isRead = false,
      isDismissed = false,
      canReply = false,
      secondaryActions = emptyList(),
      replies = emptyList(),
      urls = emptyList(),
      sourceChannel = "LISTENER"
    )
    val slackItem = PulseNotificationItem(
      key = "slack_1",
      notificationId = 102,
      packageName = "com.Slack",
      appLabel = "Slack",
      title = "#incidents",
      body = "Production alert cleared",
      postTime = 5_500L,
      isRead = false,
      isDismissed = false,
      canReply = true,
      secondaryActions = emptyList(),
      replies = emptyList(),
      urls = emptyList(),
      sourceChannel = "LISTENER"
    )
    val nonPriorityOutlook = PulseNotificationItem(
      key = "outlook_1",
      notificationId = 103,
      packageName = SupportedApp.OUTLOOK.packageName,
      appLabel = "Outlook",
      title = "Newsletter",
      body = "Weekly digest",
      postTime = 6_000L,
      isRead = false,
      isDismissed = false,
      canReply = false,
      secondaryActions = emptyList(),
      replies = emptyList(),
      urls = emptyList(),
      sourceChannel = "LISTENER"
    )

    val items = listOf(teamSnapItem, slackItem, nonPriorityOutlook)
    val shieldWithPriorityApps = PriorityShieldPrefs(
      enabled = true,
      contacts = emptyList(),
      lastPulledAtMillis = 2_000L,
      priorityAppPackages = setOf(SupportedApp.TEAMSNAP.packageName, "com.Slack")
    )

    assertTrue(PriorityShieldPolicy.isPriorityApp(SupportedApp.TEAMSNAP.packageName, shieldWithPriorityApps.priorityAppPackages))
    assertTrue(PriorityShieldPolicy.isPriorityItem(teamSnapItem, shieldWithPriorityApps))
    assertTrue(PriorityShieldPolicy.isPriorityItem(slackItem, shieldWithPriorityApps))
    assertFalse(PriorityShieldPolicy.isPriorityItem(nonPriorityOutlook, shieldWithPriorityApps))

    val (visibleNow, heldNow) = PriorityShieldPolicy.partitionFeedVisibility(items, shieldWithPriorityApps)
    assertEquals(listOf("ts_1", "slack_1"), visibleNow.map { it.key })
    assertEquals(listOf("outlook_1"), heldNow.map { it.key })

    // Removing Slack from priorityAppPackages immediately holds new Slack items behind the shield again
    val shieldAfterRemoval = shieldWithPriorityApps.copy(
      priorityAppPackages = setOf(SupportedApp.TEAMSNAP.packageName)
    )
    val (visibleAfterRemoval, heldAfterRemoval) = PriorityShieldPolicy.partitionFeedVisibility(items, shieldAfterRemoval)
    assertEquals(listOf("ts_1"), visibleAfterRemoval.map { it.key })
    assertEquals(listOf("slack_1", "outlook_1"), heldAfterRemoval.map { it.key })
  }

  @Test
  fun splitPriorityAndQuietKeepsNonPriorityStrictlySeparateEvenAfterPull() {
    fun sample(
      key: String,
      pkg: String,
      appLabel: String,
      title: String,
      postTime: Long
    ) = PulseNotificationItem(
      key = key,
      notificationId = key.hashCode(),
      packageName = pkg,
      appLabel = appLabel,
      title = title,
      body = "Body $key",
      postTime = postTime,
      isRead = false,
      isDismissed = false,
      canReply = true,
      secondaryActions = emptyList(),
      replies = emptyList(),
      urls = emptyList(),
      sourceChannel = "LISTENER"
    )

    val vipContact = PriorityContact(id = "vip_mom", channel = PriorityChannel.MESSAGES, query = "Mom")
    val items = listOf(
      sample("p_msg", SupportedApp.MESSAGES.packageName, "Messages", "Mom", 5_000L),
      sample("p_app", SupportedApp.TEAMSNAP.packageName, "TeamSnap", "Coach", 5_100L),
      sample("q_old", SupportedApp.GMAIL.packageName, "Gmail", "Newsletter", 1_000L),
      sample("q_new", SupportedApp.TWITTER.packageName, "X (Twitter)", "@updates", 6_000L)
    )

    val beforePull = PriorityShieldPrefs(
      enabled = true,
      contacts = listOf(vipContact),
      lastPulledAtMillis = 2_000L,
      priorityAppPackages = setOf(SupportedApp.TEAMSNAP.packageName)
    )
    val splitBefore = PriorityShieldPolicy.splitPriorityAndQuiet(items, beforePull)
    assertEquals(listOf("p_msg", "p_app"), splitBefore.priorityItems.map { it.key })
    assertEquals(listOf("q_old"), splitBefore.quietRevealedItems.map { it.key })
    assertEquals(listOf("q_new"), splitBefore.quietHeldItems.map { it.key })

    // After checking in Quiet, non-priority items appear ONLY in quietRevealedItems and NEVER enter priorityItems
    val afterPull = beforePull.copy(lastPulledAtMillis = 7_000L)
    val splitAfter = PriorityShieldPolicy.splitPriorityAndQuiet(items, afterPull)
    assertEquals(listOf("p_msg", "p_app"), splitAfter.priorityItems.map { it.key })
    assertEquals(listOf("q_old", "q_new"), splitAfter.quietRevealedItems.map { it.key })
    assertTrue(splitAfter.quietHeldItems.isEmpty())

    // When Quiet Shield is disabled, all items return to the main feed and Quiet is empty
    val disabled = afterPull.copy(enabled = false)
    val splitDisabled = PriorityShieldPolicy.splitPriorityAndQuiet(items, disabled)
    assertEquals(4, splitDisabled.priorityItems.size)
    assertTrue(splitDisabled.quietRevealedItems.isEmpty())
    assertTrue(splitDisabled.quietHeldItems.isEmpty())
  }

  @Test
  fun summarizeTasksTracksOpenAndCompletedCountsAccurately() {
    val emptySummary = summarizeTasks(emptyList())
    assertEquals(0, emptySummary.openCount)
    assertEquals(0, emptySummary.completedCount)

    val items = listOf(
      TaskItemEntity(id = 1L, text = "Call pharmacy", isCompleted = false, createdAt = 100L),
      TaskItemEntity(id = 2L, text = "Send invoice", isCompleted = true, createdAt = 200L, completedAt = 300L),
      TaskItemEntity(id = 3L, text = "Pick up groceries", isCompleted = false, createdAt = 400L)
    )
    val summary = summarizeTasks(items)
    assertEquals(2, summary.openCount)
    assertEquals(1, summary.completedCount)
  }

  @Test
  fun priorityInboxWaitingAnimationActivatesOnlyWhenUnreadPriorityMessagesWait() {
    assertFalse(isPriorityInboxWaitingAnimationActive(unreadPriorityCount = 0))
    assertFalse(isPriorityInboxWaitingAnimationActive(unreadPriorityCount = -1))
    assertTrue(isPriorityInboxWaitingAnimationActive(unreadPriorityCount = 1))
    assertTrue(isPriorityInboxWaitingAnimationActive(unreadPriorityCount = 5))
  }

  @Test
  fun homeSectionPrefsIncludesTasksInDefaultOrderVisibilityAndMinimize() {
    val defaults = HomeSectionPrefs()
    assertTrue(defaults.showTasks)
    assertTrue(defaults.isVisible(HomeSectionId.TASKS))
    assertTrue(HomeSectionId.TASKS in defaults.normalizedOrder)
    assertEquals(HomeSectionId.DEFAULT_ORDER, defaults.normalizedOrder)

    // Older saved order strings without TASKS still get normalized to include TASKS
    val legacyOrder = HomeSectionId.normalizeOrder(
      listOf(HomeSectionId.CLOCK, HomeSectionId.MUSIC, HomeSectionId.CALENDAR, HomeSectionId.INBOX, HomeSectionId.APPS)
    )
    assertTrue(HomeSectionId.TASKS in legacyOrder)
    assertEquals(HomeSectionId.entries.size, legacyOrder.size)

    val hiddenTasks = defaults.withVisibility(HomeSectionId.TASKS, false)
    assertFalse(hiddenTasks.showTasks)
    assertFalse(hiddenTasks.isVisible(HomeSectionId.TASKS))

    val minimizedTasks = defaults.toggleMinimized(HomeSectionId.TASKS)
    assertTrue(minimizedTasks.isMinimized(HomeSectionId.TASKS))
  }

  @Test
  fun selfCancelSuppressionTrackerPreservesGuardAcrossListenerCancelAndFollowUpAppCancel() {
    val tracker = SelfCancelSuppressionTracker(windowMs = 15_000L)
    val key = "0|com.google.android.apps.messaging|42|null|10001"
    val postTime = 10_000L

    tracker.recordSelfCancel(key = key, postTime = postTime, nowMs = 10_100L)

    // First callback from Android is REASON_LISTENER_CANCEL — must ignore AND keep guard alive
    assertTrue(
      tracker.shouldIgnoreRemoval(
        key = key,
        removedPostTime = postTime,
        reason = NotificationListenerService.REASON_LISTENER_CANCEL,
        nowMs = 10_120L
      )
    )
    // Follow-up REASON_APP_CANCEL / REASON_GROUP_SUMMARY_CANCELED from Messages or Gmail must ALSO be ignored
    assertTrue(
      tracker.shouldIgnoreRemoval(
        key = key,
        removedPostTime = postTime,
        reason = NotificationListenerService.REASON_APP_CANCEL,
        nowMs = 10_300L
      )
    )
    assertTrue(
      tracker.shouldIgnoreRemoval(
        key = key,
        removedPostTime = postTime,
        reason = NotificationListenerService.REASON_GROUP_SUMMARY_CANCELED,
        nowMs = 10_350L
      )
    )
    // A newer notification update for the same key is NOT suppressed
    assertFalse(
      tracker.shouldIgnoreRemoval(
        key = key,
        removedPostTime = postTime + 1_000L,
        reason = NotificationListenerService.REASON_APP_CANCEL,
        nowMs = 11_100L
      )
    )
    // After the 15s suppression window expires, external removals sync normally
    assertFalse(
      tracker.shouldIgnoreRemoval(
        key = key,
        removedPostTime = postTime,
        reason = NotificationListenerService.REASON_APP_CANCEL,
        nowMs = 30_000L
      )
    )
  }

  @Test
  fun priorityShieldPolicyMatchesUnicodeIsolatedPhonesAndGmailInboxStyleSenderLines() {
    val contacts = listOf(
      PriorityContact(id = "c_phone", channel = PriorityChannel.MESSAGES, query = "5558675309"),
      PriorityContact(id = "c_gmail", channel = PriorityChannel.GMAIL, query = "Sarah Jenkins")
    )

    // Google Messages wraps formatted phone numbers in Unicode isolate/non-breaking space chars
    assertTrue(
      PriorityShieldPolicy.isPriorityMessage(
        packageName = SupportedApp.MESSAGES.packageName,
        title = "\u2068+1\u00A0(555)\u00A0867-5309\u2069",
        body = "Are you free to talk?",
        contacts = contacts
      )
    )

    // Gmail InboxStyle summary lines use "<Sender>  <Subject>" or "<Sender>\t<Subject>"
    assertTrue(
      PriorityShieldPolicy.isPriorityMessage(
        packageName = SupportedApp.GMAIL.packageName,
        title = "2 new messages",
        body = "Newsletter  Weekly roundup\nSarah Jenkins  Flight lands at 4pm",
        contacts = contacts
      )
    )
    assertTrue(
      PriorityShieldPolicy.isPriorityMessage(
        packageName = SupportedApp.GMAIL.packageName,
        title = "2 new messages",
        body = "Sarah Jenkins\tUpdated itinerary",
        contacts = contacts
      )
    )

    // Unrelated Gmail body mentioning the contact name mid-sentence must NOT trigger false Priority
    assertFalse(
      PriorityShieldPolicy.isPriorityMessage(
        packageName = SupportedApp.GMAIL.packageName,
        title = "Store Deals",
        body = "Gift recommendations inspired by Sarah Jenkins and friends",
        contacts = contacts
      )
    )
  }

  @Test
  fun nativeReplyActionLabelDetectionSupportsGmailReplyActionsAndExcludesNonReplyActions() {
    assertTrue(isNativeReplyActionLabel("Reply"))
    assertTrue(isNativeReplyActionLabel("Reply all"))
    assertTrue(isNativeReplyActionLabel("Quick Reply"))
    assertFalse(isNativeReplyActionLabel("Archive"))
    assertFalse(isNativeReplyActionLabel("Mark as read"))
    assertFalse(isNativeReplyActionLabel("Delete"))

    val gmailWithNativeReply = PulseNotificationItem(
      key = "gmail_1",
      notificationId = 501,
      packageName = SupportedApp.GMAIL.packageName,
      appLabel = "Gmail",
      title = "Sarah Jenkins",
      body = "See attached notes",
      postTime = 1_000L,
      isRead = false,
      isDismissed = false,
      canReply = false,
      secondaryActions = listOf("Archive", "Reply"),
      replies = emptyList(),
      urls = emptyList(),
      sourceChannel = PriorityShieldPolicy.encodePrioritySourceChannel("c_gmail")
    )
    assertEquals("Reply", gmailWithNativeReply.nativeReplyActionLabel)
    assertTrue(gmailWithNativeReply.hasAnyReplyAction)

    val readOnlyEmail = gmailWithNativeReply.copy(secondaryActions = listOf("Archive", "Delete"))
    assertNull(readOnlyEmail.nativeReplyActionLabel)
    assertFalse(readOnlyEmail.hasAnyReplyAction)
  }

  @Test
  fun messagingSenderSelfDetectionIdentifiesUserRepliesAcrossMessagingApps() {
    // Android MessagingStyle convention: null sender person + empty name means local user
    assertTrue(
      NephoNotificationListener.isMessagingSenderSelf(
        hasSenderPerson = false,
        senderName = "",
        senderKey = null,
        senderUri = null,
        selfDisplayName = "Alex",
        selfKey = "self_1",
        selfUri = "tel:+15550001111",
        conversationTitle = "Mom"
      )
    )
    // Matching Person key or URI identifies self even if display name varies
    assertTrue(
      NephoNotificationListener.isMessagingSenderSelf(
        hasSenderPerson = true,
        senderName = "A. Rivera",
        senderKey = "self_1",
        senderUri = null,
        selfDisplayName = "Alex",
        selfKey = "self_1",
        selfUri = null,
        conversationTitle = "Mom"
      )
    )
    assertTrue(
      NephoNotificationListener.isMessagingSenderSelf(
        hasSenderPerson = true,
        senderName = "Alex",
        senderKey = null,
        senderUri = "tel:+15550001111",
        selfDisplayName = "",
        selfKey = null,
        selfUri = "TEL:+15550001111",
        conversationTitle = "Mom"
      )
    )
    // Matching self display name or "You"/"Me" identifies self
    assertTrue(
      NephoNotificationListener.isMessagingSenderSelf(
        hasSenderPerson = true,
        senderName = "You",
        senderKey = null,
        senderUri = null,
        selfDisplayName = "Alex",
        selfKey = null,
        selfUri = null,
        conversationTitle = "Mom"
      )
    )
    // Regular contact sender is NOT self
    assertFalse(
      NephoNotificationListener.isMessagingSenderSelf(
        hasSenderPerson = true,
        senderName = "Mom",
        senderKey = "mom_key",
        senderUri = "tel:+15558675309",
        selfDisplayName = "Alex",
        selfKey = "self_1",
        selfUri = "tel:+15550001111",
        conversationTitle = "Mom"
      )
    )
  }

  @Test
  fun mergeConversationTurnsAndRepliesDeduplicateAppEchoesAndKeepSameTextFromOppositeSenders() {
    val existingTurns = listOf(
      ConversationTurn(text = "Sounds good!", timestamp = 1_000L, senderName = "Mom", isFromUser = false),
      ConversationTurn(text = "On my way", timestamp = 2_000L, senderName = "You", isFromUser = true)
    )
    val incomingTurns = listOf(
      // App echoes previous turns with slight timestamp drift plus a new reply with same text as Mom's
      ConversationTurn(text = "On my way", timestamp = 2_015L, senderName = "Alex", isFromUser = true),
      ConversationTurn(text = "Sounds good!", timestamp = 3_000L, senderName = "You", isFromUser = true),
      ConversationTurn(text = "See you at 6", timestamp = 4_000L, senderName = "Mom", isFromUser = false)
    )
    val mergedTurns = mergeConversationTurns(existingTurns, incomingTurns)
    assertEquals(4, mergedTurns.size)
    assertEquals(
      listOf("Sounds good!", "On my way", "Sounds good!", "See you at 6"),
      mergedTurns.map { it.text }
    )
    assertEquals(listOf(false, true, true, false), mergedTurns.map { it.isFromUser })

    // Nepho-sent reply with GIF merges cleanly with app-echoed text reply (preserving gifPath)
    val existingReplies = listOf(
      ReplyEntry(text = "Haha!", sentAt = 5_000L, gifPath = "/cache/funny.gif")
    )
    val appEchoedReplies = listOf(
      ReplyEntry(text = "Haha!", sentAt = 5_020L, gifPath = null),
      ReplyEntry(text = "Left the house now", sentAt = 10_000L, gifPath = null)
    )
    val mergedReplies = mergeUserReplies(existingReplies, appEchoedReplies)
    assertEquals(2, mergedReplies.size)
    assertEquals("/cache/funny.gif", mergedReplies[0].gifPath)
    assertEquals("Left the house now", mergedReplies[1].text)
  }

  @Test
  fun buildThreadTimelineOrdersNewestClosestToReplyBoxAndIncludesMessagingAppUserReplies() {
    val earlierNotification = PulseNotificationItem(
      key = "sms_1",
      notificationId = 10,
      packageName = SupportedApp.MESSAGES.packageName,
      appLabel = "Messages",
      title = "Mom",
      body = "Are we still on for dinner?",
      postTime = 1_000L,
      isRead = false,
      isDismissed = false,
      canReply = true,
      secondaryActions = emptyList(),
      replies = listOf(ReplyEntry(text = "Yes, leaving soon!", sentAt = 2_000L, gifPath = "/cache/wave.gif")),
      urls = emptyList(),
      sourceChannel = "LISTENER",
      conversationTurns = listOf(
        ConversationTurn(text = "Are we still on for dinner?", timestamp = 1_000L, senderName = "Mom", isFromUser = false)
      )
    )
    // Later notification from Messages includes both the Nepho reply echo AND a new reply sent inside Google Messages
    val laterNotification = earlierNotification.copy(
      key = "sms_2",
      postTime = 5_000L,
      body = "You: Just parked outside",
      replies = emptyList(),
      conversationTurns = listOf(
        ConversationTurn(text = "Are we still on for dinner?", timestamp = 1_000L, senderName = "Mom", isFromUser = false),
        ConversationTurn(text = "Yes, leaving soon!", timestamp = 2_005L, senderName = "You", isFromUser = true),
        ConversationTurn(text = "Awesome, table is ready", timestamp = 3_500L, senderName = "Mom", isFromUser = false),
        ConversationTurn(text = "Just parked outside", timestamp = 5_000L, senderName = "You", isFromUser = true)
      )
    )

    val timeline = buildThreadTimeline(listOf(earlierNotification, laterNotification))

    // Index 0 is the MOST RECENT turn (placed at bottom closest to reply box via reverseLayout = true)
    assertEquals(4, timeline.size)
    assertEquals(
      listOf(
        "Just parked outside",
        "Awesome, table is ready",
        "Yes, leaving soon!",
        "Are we still on for dinner?"
      ),
      timeline.map { it.text }
    )
    assertEquals(listOf(true, false, true, false), timeline.map { it.isFromUser })
    // Deduplicated Nepho reply preserves its GIF attachment
    assertEquals("/cache/wave.gif", timeline[2].gifPath)

    // Non-MessagingStyle thread (e.g. Gmail without conversationTurns) still orders newest email/reply at index 0
    val olderEmail = PulseNotificationItem(
      key = "gmail_old",
      notificationId = 20,
      packageName = SupportedApp.GMAIL.packageName,
      appLabel = "Gmail",
      title = "Sarah Jenkins",
      body = "Draft itinerary attached",
      postTime = 1_000L,
      isRead = true,
      isDismissed = false,
      canReply = false,
      secondaryActions = listOf("Reply"),
      replies = emptyList(),
      urls = emptyList(),
      sourceChannel = "LISTENER"
    )
    val newerEmail = olderEmail.copy(
      key = "gmail_new",
      body = "Updated flight number: DL 412",
      postTime = 4_000L
    )
    val emailTimeline = buildThreadTimeline(listOf(olderEmail, newerEmail))
    assertEquals(listOf("Updated flight number: DL 412", "Draft itinerary attached"), emailTimeline.map { it.text })
  }

  @Test
  fun reorderTaskInGroupMovesTasksWithinTheirCompletionGroupAndUpdatesSortOrder() {
    val tasks = listOf(
      TaskItemEntity(id = 1L, text = "First open", isCompleted = false, sortOrder = 0),
      TaskItemEntity(id = 2L, text = "Second open", isCompleted = false, sortOrder = 1),
      TaskItemEntity(id = 3L, text = "Third open", isCompleted = false, sortOrder = 2),
      TaskItemEntity(id = 4L, text = "First done", isCompleted = true, sortOrder = 0),
      TaskItemEntity(id = 5L, text = "Second done", isCompleted = true, sortOrder = 1)
    )

    // Move first open task down to index 2
    val movedDown = reorderTaskInGroup(tasks, fromIndex = 0, toIndex = 2)
    assertEquals(listOf(2L, 3L, 1L, 4L, 5L), movedDown.map { it.id })
    assertEquals(listOf(0, 1, 2), movedDown.take(3).map { it.sortOrder })

    // Dragging an open task past the completed divider clamps it to the last open slot
    val clampedOpen = reorderTaskInGroup(tasks, fromIndex = 0, toIndex = 4)
    assertEquals(listOf(2L, 3L, 1L, 4L, 5L), clampedOpen.map { it.id })

    // Reordering completed tasks stays within completed group
    val movedDone = reorderTaskInGroup(tasks, fromIndex = 4, toIndex = 1)
    assertEquals(listOf(1L, 2L, 3L, 5L, 4L), movedDone.map { it.id })
    assertEquals(listOf(0, 1), movedDone.drop(3).map { it.sortOrder })
  }
}
