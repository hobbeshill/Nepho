package com.example.ui

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.text.format.DateFormat
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.R
import com.example.data.AppShadePreference
import com.example.data.CachedGifAttachment
import com.example.data.PriorityChannel
import com.example.data.PriorityContact
import com.example.data.PriorityContactsProvider
import com.example.data.PriorityShieldPolicy
import com.example.data.PriorityShieldPrefs
import com.example.data.PulseNotificationItem
import com.example.data.PulseRepository
import com.example.data.SessionMetrics
import com.example.data.ShadeMode
import com.example.data.SourceDeletionResult
import com.example.data.SupportedApp
import com.example.data.isNativeReplyActionLabel
import com.example.data.local.CalmVisualPrefs
import com.example.data.local.CaptureDiagnosticEntity
import com.example.data.local.HomeSectionId
import com.example.launcher.HostedWidgets
import com.example.data.local.HomeSectionPrefs
import com.example.data.local.PulseDatabase
import com.example.data.local.TaskItemEntity
import com.example.launcher.CalendarEventItem
import com.example.launcher.CalendarScheduleProvider
import com.example.launcher.CalendarScheduleState
import com.example.launcher.ClockAlarmHelper
import com.example.launcher.HomeGestureActions
import com.example.launcher.LauncherAppCatalog
import com.example.launcher.LauncherAppInfo
import com.example.launcher.MediaPlaybackController
import com.example.launcher.MediaPlaybackState
import com.example.launcher.WeatherLocationOption
import com.example.launcher.WeatherService
import com.example.launcher.WeatherUiState
import com.example.notifications.ListenerRecoveryCoordinator
import com.example.notifications.ListenerRecoveryPolicy
import com.example.notifications.LocalPulseNotifier
import com.example.notifications.NephoNotificationListener
import com.example.notifications.RecoveryTrigger
import com.example.updates.GitHubReleaseUpdater
import com.example.updates.UpdateCheckState
import com.example.widget.NephoWidgetUpdater
import com.example.worker.DigestWorker
import com.example.worker.ListenerHealthWatchdogWorker
import com.example.worker.RetentionPurgeWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class PulseTab {
    FEED,
    QUIET,
    STARRED
}

data class PendingThreadOpen(val threadId: String, val messageKey: String?)

data class SnackbarEvent(
    val message: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null
)

data class ListenerHealthState(
    val isAccessGranted: Boolean = false,
    val isListenerConnected: Boolean = false,
    val lastConnectedAt: Long? = null,
    val hasPostNotificationPermission: Boolean = true,
    val isIgnoringBatteryOptimizations: Boolean = true,
    val isReconnecting: Boolean = false
)

class PulseViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = PulseRepository.getInstance(application)
    private val legacyDao = PulseDatabase.getInstance(application).pulseDao()

    private val _pendingWidgetThread = MutableStateFlow<PendingThreadOpen?>(null)
    val pendingWidgetThread: StateFlow<PendingThreadOpen?> = _pendingWidgetThread.asStateFlow()

    val updateGithubRepo: StateFlow<String> = repository.sessionPreferences.updateGithubRepoFlow
        .map { saved -> saved.ifBlank { BuildConfig.DEFAULT_GITHUB_REPO } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BuildConfig.DEFAULT_GITHUB_REPO)

    private val _updateCheckState = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val updateCheckState: StateFlow<UpdateCheckState> = _updateCheckState.asStateFlow()

    private val _selectedTab = MutableStateFlow(PulseTab.FEED)
    val selectedTab: StateFlow<PulseTab> = _selectedTab.asStateFlow()

    // Home Replacement / Launcher state
    private val mediaController = MediaPlaybackController(application)
    val mediaPlaybackState: StateFlow<MediaPlaybackState> = mediaController.state

    /** Most recent album art seen from the player; kept after the media session ends. */
    private val _lastArtwork = MutableStateFlow<androidx.compose.ui.graphics.ImageBitmap?>(null)
    val lastArtwork: StateFlow<androidx.compose.ui.graphics.ImageBitmap?> = _lastArtwork.asStateFlow()

    init {
        viewModelScope.launch {
            mediaController.state.collect { state ->
                state.artworkBitmap?.let { _lastArtwork.value = it }
            }
        }
    }

    private val _installedApps = MutableStateFlow<List<LauncherAppInfo>>(emptyList())
    val installedApps: StateFlow<List<LauncherAppInfo>> = _installedApps.asStateFlow()

    val preferredMusicPackage: StateFlow<String?> =
        repository.sessionPreferences.preferredMusicPackageFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val homeSections: StateFlow<HomeSectionPrefs> =
        repository.sessionPreferences.homeSectionsFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeSectionPrefs())

    val drawerHeights: StateFlow<Map<String, Float>> =
        repository.sessionPreferences.drawerHeightsFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val gesturePrefs: StateFlow<com.example.data.GesturePrefs> =
        repository.sessionPreferences.gesturePrefsFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), com.example.data.GesturePrefs())

    fun setGestureAction(
        gesture: com.example.data.HomeGesture,
        action: com.example.data.GestureAction,
        packageName: String? = null
    ) {
        viewModelScope.launch { repository.sessionPreferences.setGestureAction(gesture, action, packageName) }
    }

    fun setDrawerHeight(key: String, heightDp: Float?) {
        viewModelScope.launch { repository.sessionPreferences.setDrawerHeight(key, heightDp) }
    }

    val hostedWidgetIds: StateFlow<List<Int>> =
        repository.sessionPreferences.hostedWidgetIdsFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun removeHostedWidget(id: Int) {
        viewModelScope.launch {
            HostedWidgets.host(getApplication()).deleteAppWidgetId(id)
            repository.sessionPreferences.removeHostedWidgetId(id)
        }
    }

    val calmVisualPrefs: StateFlow<CalmVisualPrefs> =
        repository.sessionPreferences.calmVisualPrefsFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalmVisualPrefs())

    val priorityShieldPrefs: StateFlow<PriorityShieldPrefs> =
        repository.sessionPreferences.priorityShieldPrefsFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PriorityShieldPrefs())

    private val _isPullingMessages = MutableStateFlow(false)
    val isPullingMessages: StateFlow<Boolean> = _isPullingMessages.asStateFlow()

    fun setHomeSections(sections: HomeSectionPrefs) {
        viewModelScope.launch {
            repository.sessionPreferences.setHomeSections(sections)
        }
    }

    fun moveHomeSection(sectionId: HomeSectionId, delta: Int) {
        viewModelScope.launch {
            val current = repository.sessionPreferences.homeSectionsFlow.first()
            repository.sessionPreferences.setHomeSections(current.moveSection(sectionId, delta))
        }
    }

    fun toggleHomeSectionMinimized(sectionId: HomeSectionId) {
        viewModelScope.launch {
            val current = repository.sessionPreferences.homeSectionsFlow.first()
            repository.sessionPreferences.setHomeSections(current.toggleMinimized(sectionId))
        }
    }

    fun setHomeSectionMinimized(sectionId: HomeSectionId, minimized: Boolean) {
        viewModelScope.launch {
            val current = repository.sessionPreferences.homeSectionsFlow.first()
            if (current.isMinimized(sectionId) != minimized) {
                repository.sessionPreferences.setHomeSections(current.withMinimized(sectionId, minimized))
            }
        }
    }

    fun resetHomeLayout() {
        viewModelScope.launch {
            repository.sessionPreferences.setHomeSections(HomeSectionPrefs())
            _snackbarEvents.tryEmit(
                SnackbarEvent(
                    message = getApplication<Application>().getString(R.string.home_layout_reset_toast)
                )
            )
        }
    }

    fun setCalmVisualPrefs(calmPrefs: CalmVisualPrefs) {
        viewModelScope.launch {
            repository.sessionPreferences.setCalmVisualPrefs(calmPrefs)
        }
    }

    val preferredMusicApp: StateFlow<LauncherAppInfo?> = combine(
        preferredMusicPackage,
        _installedApps
    ) { pkg, installed ->
        if (pkg.isNullOrBlank()) null
        else installed.firstOrNull { it.packageName == pkg }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _appSearchQuery = MutableStateFlow("")
    val appSearchQuery: StateFlow<String> = _appSearchQuery.asStateFlow()

    val groupedInstalledApps: StateFlow<Map<String, List<LauncherAppInfo>>> = combine(
        _installedApps,
        _appSearchQuery
    ) { apps, query ->
        val filtered = LauncherAppCatalog.filterApps(apps, query)
        LauncherAppCatalog.groupAlphabetically(filtered)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val pinnedShortcutPackages: StateFlow<List<String>> =
        repository.sessionPreferences.pinnedShortcutsFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pinnedShortcutApps: StateFlow<List<LauncherAppInfo>> = combine(
        _installedApps,
        pinnedShortcutPackages
    ) { installed, pinnedPkgs ->
        val byPkg = installed.associateBy { it.packageName }
        pinnedPkgs.mapNotNull { byPkg[it] }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _isDefaultHome = MutableStateFlow(LauncherAppCatalog.isDefaultHomeApp(application))
    val isDefaultHome: StateFlow<Boolean> = _isDefaultHome.asStateFlow()

    private val _isScreenLockEnabled = MutableStateFlow(HomeGestureActions.isScreenLockEnabled(application))
    val isScreenLockEnabled: StateFlow<Boolean> = _isScreenLockEnabled.asStateFlow()

    private val _homePressedEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val homePressedEvents: SharedFlow<Unit> = _homePressedEvents.asSharedFlow()

    private val _nextAlarmSummary = MutableStateFlow(ClockAlarmHelper.readNextAlarmSummary(application))
    val nextAlarmSummary: StateFlow<String?> = _nextAlarmSummary.asStateFlow()

    // Google Calendar 3-day schedule state
    private val _calendarScheduleState = MutableStateFlow(
        CalendarScheduleState(
            hasPermission = CalendarScheduleProvider.hasCalendarPermission(application)
        )
    )
    val calendarScheduleState: StateFlow<CalendarScheduleState> = _calendarScheduleState.asStateFlow()

    // Weather & Weather App Shortcut state
    private val _isWeatherLoading = MutableStateFlow(false)
    private val _weatherCityResults = MutableStateFlow<List<WeatherLocationOption>>(emptyList())
    val weatherCityResults: StateFlow<List<WeatherLocationOption>> = _weatherCityResults.asStateFlow()

    private val _isSearchingWeatherCities = MutableStateFlow(false)
    val isSearchingWeatherCities: StateFlow<Boolean> = _isSearchingWeatherCities.asStateFlow()

    val weatherUiState: StateFlow<WeatherUiState> = combine(
        repository.sessionPreferences.weatherPrefsFlow,
        _installedApps,
        _isWeatherLoading
    ) { prefs, installed, loading ->
        val shortcutApp = prefs.shortcutPackage?.let { pkg ->
            installed.firstOrNull { it.packageName == pkg }
        }
        WeatherUiState(
            locationName = prefs.locationName,
            latitude = prefs.latitude,
            longitude = prefs.longitude,
            tempC = prefs.cachedTempC,
            highC = prefs.cachedHighC,
            lowC = prefs.cachedLowC,
            weatherCode = prefs.cachedWeatherCode,
            isDay = prefs.cachedIsDay,
            useFahrenheit = prefs.useFahrenheit,
            shortcutApp = shortcutApp,
            isLoading = loading,
            updatedAt = prefs.cachedUpdatedAt
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WeatherUiState())

    private var packageReceiverRegistered = false
    private val packageChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val changedPkg = intent?.data?.schemeSpecificPart
            if (!changedPkg.isNullOrBlank()) {
                LauncherAppCatalog.invalidateIcon(changedPkg)
            }
            refreshInstalledApps()
        }
    }

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _starredSearchQuery = MutableStateFlow("")
    val starredSearchQuery: StateFlow<String> = _starredSearchQuery.asStateFlow()

    private val _selectedAppFilter = MutableStateFlow<SupportedApp?>(null)
    val selectedAppFilter: StateFlow<SupportedApp?> = _selectedAppFilter.asStateFlow()

    private val _unreadOnly = MutableStateFlow(false)
    val unreadOnly: StateFlow<Boolean> = _unreadOnly.asStateFlow()

    private val _hasLinksOnly = MutableStateFlow(false)
    val hasLinksOnly: StateFlow<Boolean> = _hasLinksOnly.asStateFlow()

    private val _hasNotificationPermission = MutableStateFlow(
        LocalPulseNotifier.hasNotificationPermission(application)
    )
    val hasNotificationPermission: StateFlow<Boolean> = _hasNotificationPermission.asStateFlow()

    private val _isNotificationAccessGranted = MutableStateFlow(
        NephoNotificationListener.isListenerEnabled(application)
    )
    val isNotificationAccessGranted: StateFlow<Boolean> = _isNotificationAccessGranted.asStateFlow()

    private val _isIgnoringBatteryOptimizations = MutableStateFlow(
        checkIgnoringBatteryOptimizations(application)
    )

    val autoRestartRequests: SharedFlow<Unit> =
        ListenerRecoveryCoordinator.foregroundRestartRequests

    val listenerHealth: StateFlow<ListenerHealthState> = combine(
        combine(
            _isNotificationAccessGranted,
            NephoNotificationListener.listenerConnectedFlow,
            NephoNotificationListener.lastConnectedAtFlow
        ) { accessGranted, connected, lastConnectedAt ->
            Triple(accessGranted, connected, lastConnectedAt)
        },
        combine(
            _hasNotificationPermission,
            _isIgnoringBatteryOptimizations,
            ListenerRecoveryCoordinator.isReconnectingFlow
        ) { notifPerm, ignoringBattery, reconnecting ->
            Triple(notifPerm, ignoringBattery, reconnecting)
        }
    ) { (accessGranted, connected, lastConnectedAt), (notifPerm, ignoringBattery, reconnecting) ->
        ListenerHealthState(
            isAccessGranted = accessGranted,
            isListenerConnected = connected,
            lastConnectedAt = lastConnectedAt,
            hasPostNotificationPermission = notifPerm,
            isIgnoringBatteryOptimizations = ignoringBattery,
            isReconnecting = reconnecting &&
                ListenerRecoveryPolicy.isYellowDisconnected(accessGranted, connected)
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        ListenerHealthState(
            isAccessGranted = _isNotificationAccessGranted.value,
            isListenerConnected = NephoNotificationListener.listenerConnectedFlow.value,
            lastConnectedAt = NephoNotificationListener.lastConnectedAtFlow.value,
            hasPostNotificationPermission = _hasNotificationPermission.value,
            isIgnoringBatteryOptimizations = _isIgnoringBatteryOptimizations.value,
            isReconnecting = ListenerRecoveryCoordinator.isReconnectingFlow.value &&
                ListenerRecoveryPolicy.isYellowDisconnected(
                    _isNotificationAccessGranted.value,
                    NephoNotificationListener.listenerConnectedFlow.value
                )
        )
    )

    val captureDiagnostics: StateFlow<List<CaptureDiagnosticEntity>> =
        repository.captureDiagnosticsFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _snackbarEvents = MutableSharedFlow<SnackbarEvent>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<SnackbarEvent> = _snackbarEvents.asSharedFlow()

    private fun emitSnackbar(
        message: String,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null
    ) {
        _snackbarEvents.tryEmit(SnackbarEvent(message, actionLabel, onAction))
    }

    val bannerDismissed: StateFlow<Boolean> = repository.sessionPreferences.bannerDismissedFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val defaultShadeMode: StateFlow<ShadeMode> = repository.sessionPreferences.defaultShadeModeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShadeMode.SILENT)

    val shadePreferenceItems: StateFlow<List<AppShadePreference>> = combine(
        combine(
            repository.sessionPreferences.perAppShadeModesFlow,
            repository.sessionPreferences.defaultShadeModeFlow,
            repository.sessionPreferences.observedAppsFlow,
            repository.sessionPreferences.optedOutAppsFlow
        ) { perAppModes, defaultMode, observedApps, optedOutApps ->
            ShadePrefsSnapshot(perAppModes, defaultMode, observedApps, optedOutApps)
        },
        priorityShieldPrefs,
        installedApps
    ) { snapshot, shieldPrefs, deviceApps ->
        val corePackages = SupportedApp.filterableApps.map { it.packageName }.toSet()
        val selfPkg = getApplication<Application>().packageName
        val priorityPackages = shieldPrefs.priorityAppPackages
        val coreItems = SupportedApp.filterableApps.map { app ->
            AppShadePreference(
                packageName = app.packageName,
                appLabel = app.displayName,
                isOptedIn = app.packageName !in snapshot.optedOutApps,
                shadeMode = snapshot.perAppModes[app.packageName] ?: snapshot.defaultMode,
                isCoreApp = true,
                isPriorityApp = app.packageName in priorityPackages
            )
        }
        val extraLabels = LinkedHashMap<String, String>()
        deviceApps.forEach { app ->
            if (app.packageName !in corePackages && app.packageName != selfPkg && app.packageName != SupportedApp.OTHER.packageName) {
                extraLabels[app.packageName] = app.label
            }
        }
        snapshot.observedApps.forEach { (pkg, label) ->
            if (pkg !in corePackages && pkg != selfPkg && pkg != SupportedApp.OTHER.packageName && !extraLabels.containsKey(pkg)) {
                extraLabels[pkg] = label
            }
        }
        priorityPackages.forEach { pkg ->
            if (pkg !in corePackages && pkg != selfPkg && pkg != SupportedApp.OTHER.packageName && !extraLabels.containsKey(pkg)) {
                extraLabels[pkg] = pkg
            }
        }
        val extraItems = extraLabels.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, String>> { it.key in priorityPackages }
                    .thenBy { it.value.lowercase() }
            )
            .map { (pkg, label) ->
                AppShadePreference(
                    packageName = pkg,
                    appLabel = label,
                    isOptedIn = pkg !in snapshot.optedOutApps,
                    shadeMode = snapshot.perAppModes[pkg] ?: snapshot.defaultMode,
                    isCoreApp = false,
                    isPriorityApp = pkg in priorityPackages
                )
            }
        coreItems + extraItems
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allActiveNotifications: StateFlow<List<PulseNotificationItem>> =
        repository.activeNotificationsFlow
            .map { items ->
                items.filter { com.example.notifications.CommunicationMessageFilter.shouldDisplayInFeed(it) }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recentPrioritySuggestions: StateFlow<List<Pair<PriorityChannel, String>>> = combine(
        allActiveNotifications,
        priorityShieldPrefs
    ) { items, shieldPrefs ->
        val seen = LinkedHashSet<Pair<PriorityChannel, String>>()
        items.forEach { item ->
            val channel = PriorityShieldPolicy.channelForPackage(item.packageName) ?: return@forEach
            val sender = item.title.trim()
            if (sender.isEmpty()) return@forEach
            val alreadyPriority = PriorityShieldPolicy.isPriorityItem(item, shieldPrefs.contacts) ||
                shieldPrefs.contacts.any {
                    it.channel == channel && it.query.equals(sender, ignoreCase = true)
                }
            if (!alreadyPriority) {
                seen.add(channel to sender)
            }
        }
        seen.take(8)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val visibleFeedNotifications: StateFlow<List<PulseNotificationItem>> = combine(
        allActiveNotifications,
        priorityShieldPrefs
    ) { items, shieldPrefs ->
        val feedItems = InboxPartitioner.feedItems(items)
        PriorityShieldPolicy.splitPriorityAndQuiet(feedItems, shieldPrefs).priorityItems
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val quietNotifications: StateFlow<List<PulseNotificationItem>> = combine(
        allActiveNotifications,
        priorityShieldPrefs
    ) { items, shieldPrefs ->
        val feedItems = InboxPartitioner.feedItems(items)
        PriorityShieldPolicy.splitPriorityAndQuiet(feedItems, shieldPrefs).quietRevealedItems
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val tasks: StateFlow<List<TaskItemEntity>> = repository.observeTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val filteredNotifications: StateFlow<List<PulseNotificationItem>> = visibleFeedNotifications

    fun addTask(text: String) {
        viewModelScope.launch {
            repository.addTask(text)
        }
    }

    fun toggleTaskCompleted(task: TaskItemEntity) {
        viewModelScope.launch {
            repository.setTaskCompleted(task.id, !task.isCompleted)
        }
    }

    fun toggleTaskImportant(task: TaskItemEntity) {
        viewModelScope.launch {
            repository.setTaskImportant(task.id, !task.isImportant)
        }
    }

    fun updateTaskText(taskId: Long, text: String) {
        viewModelScope.launch {
            repository.updateTaskText(taskId, text)
        }
    }

    fun deleteTask(taskId: Long) {
        viewModelScope.launch {
            repository.deleteTask(taskId)
        }
    }

    fun reorderTasks(reorderedTasks: List<TaskItemEntity>) {
        viewModelScope.launch {
            repository.reorderTasks(reorderedTasks.map { it.id })
        }
    }

    fun clearCompletedTasks() {
        viewModelScope.launch {
            val cleared = repository.clearCompletedTasks()
            if (cleared.isNotEmpty()) {
                val ctx = getApplication<Application>()
                emitSnackbar(
                    message = ctx.getString(R.string.tasks_cleared_toast, cleared.size),
                    actionLabel = "Undo",
                    onAction = {
                        viewModelScope.launch {
                            repository.restoreTasks(cleared)
                        }
                    }
                )
            }
        }
    }

    val filteredStarredNotifications: StateFlow<List<PulseNotificationItem>> = combine(
        allActiveNotifications,
        _starredSearchQuery
    ) { items, query ->
        InboxPartitioner.starredItems(items, query)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val metrics: StateFlow<SessionMetrics> = combine(
        allActiveNotifications,
        priorityShieldPrefs
    ) { notifications, shieldPrefs ->
        val allFeedItems = InboxPartitioner.feedItems(notifications)
        val split = PriorityShieldPolicy.splitPriorityAndQuiet(allFeedItems, shieldPrefs)
        val visibleFeed = split.priorityItems
        val starredItems = InboxPartitioner.starredItems(notifications)
        val unread = visibleFeed.filter { !it.isRead }
        val unreadByApp = SupportedApp.filterableApps.associateWith { app ->
            unread.count { it.packageName == app.packageName }
        }
        val priorityVisibleCount = visibleFeed.count {
            PriorityShieldPolicy.isPriorityItem(it, shieldPrefs)
        }
        SessionMetrics(
            totalInWindow = visibleFeed.size,
            unreadTotal = unread.size,
            unreadByApp = unreadByApp,
            totalStarred = starredItems.size,
            heldWaitingCount = split.quietHeldItems.size,
            priorityCount = priorityVisibleCount
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SessionMetrics())

    init {
        // Cancel legacy 24h auto-purge and 6 AM/PM digest background jobs on existing installs
        RetentionPurgeWorker.cancel(application)
        DigestWorker.cancel(application)
        registerPackageChangeReceiver(application)
        refreshLauncherState()
        viewModelScope.launch {
            repository.sessionPreferences.preferredMusicPackageFlow.collect { pkg ->
                mediaController.setPreferredPackage(pkg)
            }
        }
        viewModelScope.launch {
            repository.initializeSession()
            legacyDao.getDigestSettings()?.takeIf { it.enabled }?.let { settings ->
                legacyDao.setDigestEnabled(false, settings.nextEnd)
            }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(60_000L)
                _nextAlarmSummary.value = ClockAlarmHelper.readNextAlarmSummary(getApplication())
            }
        }
        ListenerHealthWatchdogWorker.syncSchedule(
            context = application,
            isAccessGranted = _isNotificationAccessGranted.value
        )
    }

    override fun onCleared() {
        super.onCleared()
        mediaController.release()
        if (packageReceiverRegistered) {
            runCatching {
                getApplication<Application>().unregisterReceiver(packageChangeReceiver)
            }
            packageReceiverRegistered = false
        }
    }

    private fun registerPackageChangeReceiver(context: Context) {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        runCatching {
            ContextCompat.registerReceiver(
                context,
                packageChangeReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            packageReceiverRegistered = true
        }.onFailure {
            Log.w(TAG, "Unable to register package change receiver", it)
        }
    }

    fun onHomeButtonPressed() {
        _appSearchQuery.value = ""
        _homePressedEvents.tryEmit(Unit)
        minimizeAllHomeSections()
    }

    private fun minimizeAllHomeSections() {
        viewModelScope.launch {
            val current = repository.sessionPreferences.homeSectionsFlow.first()
            val all = HomeSectionId.entries.toSet()
            if (current.minimizedSections != all) {
                repository.sessionPreferences.setHomeSections(current.copy(minimizedSections = all))
            }
        }
    }

    fun refreshLauncherState() {
        val ctx = getApplication<Application>()
        _isDefaultHome.value = LauncherAppCatalog.isDefaultHomeApp(ctx)
        _isScreenLockEnabled.value = HomeGestureActions.isScreenLockEnabled(ctx)
        _nextAlarmSummary.value = ClockAlarmHelper.readNextAlarmSummary(ctx)
        mediaController.refresh()
        refreshInstalledApps()
        refreshWeatherIfStale()
        refreshCalendarSchedule()
    }

    fun openGoogleSearch() {
        val ctx = getApplication<Application>()
        if (!HomeGestureActions.openGoogleSearch(ctx)) {
            emitSnackbar(ctx.getString(R.string.google_search_unavailable))
        }
    }

    fun onScreenLockAdminResult(enabled: Boolean) {
        val ctx = getApplication<Application>()
        _isScreenLockEnabled.value = enabled
        emitSnackbar(
            ctx.getString(
                if (enabled) R.string.screen_lock_enabled_toast
                else R.string.screen_lock_activation_canceled
            )
        )
    }

    fun notifyScreenLockUnavailable() {
        emitSnackbar(getApplication<Application>().getString(R.string.screen_lock_unavailable))
    }

    fun refreshCalendarSchedule() {
        val ctx = getApplication<Application>()
        if (!CalendarScheduleProvider.hasCalendarPermission(ctx)) {
            _calendarScheduleState.value = CalendarScheduleState(hasPermission = false)
            return
        }
        viewModelScope.launch {
            _calendarScheduleState.value = _calendarScheduleState.value.copy(
                hasPermission = true,
                isLoading = true
            )
            val loaded = withContext(Dispatchers.IO) {
                CalendarScheduleProvider.loadThreeDaySchedule(ctx)
            }
            _calendarScheduleState.value = loaded
        }
    }

    fun openCalendarEvent(event: CalendarEventItem) {
        val ctx = getApplication<Application>()
        if (!CalendarScheduleProvider.openEventInCalendar(ctx, event)) {
            emitSnackbar(ctx.getString(R.string.calendar_app_unavailable))
        }
    }

    fun openGoogleCalendar() {
        val ctx = getApplication<Application>()
        if (!CalendarScheduleProvider.openGoogleCalendarApp(ctx)) {
            emitSnackbar(ctx.getString(R.string.calendar_app_unavailable))
        }
    }

    fun notifyCalendarPermissionDenied() {
        _calendarScheduleState.value = CalendarScheduleState(hasPermission = false)
        emitSnackbar(getApplication<Application>().getString(R.string.calendar_permission_denied))
    }

    private fun refreshWeatherIfStale() {
        viewModelScope.launch {
            val prefs = repository.sessionPreferences.weatherPrefsFlow.first()
            val lat = prefs.latitude ?: return@launch
            val lon = prefs.longitude ?: return@launch
            val ageMs = System.currentTimeMillis() - prefs.cachedUpdatedAt
            if (prefs.cachedTempC == null || ageMs > WEATHER_STALE_MS) {
                fetchAndSaveWeather(lat, lon, showErrorSnackbar = false)
            }
        }
    }

    fun refreshWeather() {
        viewModelScope.launch {
            val prefs = repository.sessionPreferences.weatherPrefsFlow.first()
            val lat = prefs.latitude
            val lon = prefs.longitude
            if (lat == null || lon == null) return@launch
            fetchAndSaveWeather(lat, lon, showErrorSnackbar = true)
        }
    }

    fun searchWeatherCities(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _weatherCityResults.value = emptyList()
            return
        }
        viewModelScope.launch {
            _isSearchingWeatherCities.value = true
            val results = WeatherService.searchCities(trimmed)
            _weatherCityResults.value = results
            _isSearchingWeatherCities.value = false
            if (results.isEmpty()) {
                emitSnackbar(
                    getApplication<Application>().getString(R.string.weather_city_not_found, trimmed)
                )
            }
        }
    }

    fun selectWeatherLocation(option: WeatherLocationOption) {
        viewModelScope.launch {
            repository.sessionPreferences.setWeatherLocation(
                name = option.displayName,
                latitude = option.latitude,
                longitude = option.longitude
            )
            _weatherCityResults.value = emptyList()
            fetchAndSaveWeather(option.latitude, option.longitude, showErrorSnackbar = true)
        }
    }

    fun useCurrentLocationForWeather() {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _isWeatherLoading.value = true
            val location = WeatherService.getDeviceCoarseLocation(ctx)
            if (location == null) {
                _isWeatherLoading.value = false
                emitSnackbar(ctx.getString(R.string.weather_location_unavailable))
                return@launch
            }
            repository.sessionPreferences.setWeatherLocation(
                name = location.displayName,
                latitude = location.latitude,
                longitude = location.longitude
            )
            _weatherCityResults.value = emptyList()
            fetchAndSaveWeather(location.latitude, location.longitude, showErrorSnackbar = true)
        }
    }

    fun notifyLocationPermissionDenied() {
        emitSnackbar(getApplication<Application>().getString(R.string.weather_location_denied))
    }

    fun toggleWeatherTemperatureUnit() {
        viewModelScope.launch {
            val current = repository.sessionPreferences.weatherPrefsFlow.first().useFahrenheit
            repository.sessionPreferences.setWeatherUseFahrenheit(!current)
        }
    }

    fun setWeatherAppShortcut(app: LauncherAppInfo?) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            repository.sessionPreferences.setWeatherShortcutPackage(app?.packageName)
            if (app != null) {
                emitSnackbar(ctx.getString(R.string.weather_shortcut_saved, app.label))
            } else {
                emitSnackbar(ctx.getString(R.string.weather_shortcut_cleared))
            }
        }
    }

    fun openWeatherAppShortcut() {
        val app = weatherUiState.value.shortcutApp ?: return
        launchInstalledApp(app)
    }

    private suspend fun fetchAndSaveWeather(
        latitude: Double,
        longitude: Double,
        showErrorSnackbar: Boolean
    ) {
        _isWeatherLoading.value = true
        val forecast = WeatherService.fetchForecast(latitude, longitude)
        _isWeatherLoading.value = false
        if (forecast != null) {
            repository.sessionPreferences.saveWeatherSnapshot(
                tempC = forecast.tempC,
                highC = forecast.highC,
                lowC = forecast.lowC,
                weatherCode = forecast.weatherCode,
                isDay = forecast.isDay
            )
        } else if (showErrorSnackbar) {
            emitSnackbar(getApplication<Application>().getString(R.string.weather_fetch_failed))
        }
    }

    private fun refreshInstalledApps() {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val apps = withContext(Dispatchers.IO) {
                LauncherAppCatalog.loadLaunchableApps(ctx)
            }
            _installedApps.value = apps
            val customized = repository.sessionPreferences.shortcutsCustomizedFlow.first()
            val currentPinned = repository.sessionPreferences.pinnedShortcutsFlow.first()
            if (!customized && currentPinned.isEmpty() && apps.isNotEmpty()) {
                val seeded = LauncherAppCatalog.seedDefaultShortcuts(apps)
                if (seeded.isNotEmpty()) {
                    repository.sessionPreferences.setPinnedShortcuts(seeded, markCustomized = false)
                }
            }
        }
    }

    fun updateAppSearchQuery(query: String) {
        _appSearchQuery.value = query
    }

    fun launchGestureApp(packageName: String) {
        val ctx = getApplication<Application>()
        if (!LauncherAppCatalog.launchPackage(ctx, packageName)) {
            emitSnackbar(
                ctx.getString(
                    R.string.open_app_unavailable,
                    _installedApps.value.firstOrNull { it.packageName == packageName }?.label ?: packageName
                )
            )
        }
    }

    fun launchInstalledApp(app: LauncherAppInfo) {
        val ctx = getApplication<Application>()
        if (!LauncherAppCatalog.launchApp(ctx, app)) {
            emitSnackbar(ctx.getString(R.string.open_app_unavailable, app.label))
        }
    }

    fun togglePinnedShortcut(app: LauncherAppInfo) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val current = repository.sessionPreferences.pinnedShortcutsFlow.first().toMutableList()
            if (app.packageName in current) {
                current.remove(app.packageName)
                repository.sessionPreferences.setPinnedShortcuts(current, markCustomized = true)
                emitSnackbar(ctx.getString(R.string.drawer_unpinned_toast, app.label))
            } else {
                if (current.size >= LauncherAppCatalog.MAX_PINNED_SHORTCUTS) {
                    emitSnackbar(
                        ctx.getString(
                            R.string.drawer_pin_limit_toast,
                            LauncherAppCatalog.MAX_PINNED_SHORTCUTS
                        )
                    )
                    return@launch
                }
                current.add(app.packageName)
                repository.sessionPreferences.setPinnedShortcuts(current, markCustomized = true)
                emitSnackbar(ctx.getString(R.string.drawer_pinned_toast, app.label))
            }
        }
    }

    fun movePinnedShortcut(packageName: String, delta: Int) {
        viewModelScope.launch {
            val current = repository.sessionPreferences.pinnedShortcutsFlow.first().toMutableList()
            val index = current.indexOf(packageName)
            if (index < 0) return@launch
            val target = (index + delta).coerceIn(0, current.lastIndex)
            if (target == index) return@launch
            val item = current.removeAt(index)
            current.add(target, item)
            repository.sessionPreferences.setPinnedShortcuts(current, markCustomized = true)
        }
    }

    fun openDefaultHomeSettings() {
        val ctx = getApplication<Application>()
        if (!LauncherAppCatalog.openHomeSettings(ctx)) {
            emitSnackbar(ctx.getString(R.string.default_home_settings_unavailable))
        }
    }

    fun setQuickAlarm(hour: Int, minute: Int, label: String?) {
        val ctx = getApplication<Application>()
        val launched = ClockAlarmHelper.launchSetAlarm(ctx, hour, minute, label)
        if (launched) {
            val formatted = ClockAlarmHelper.formatAlarmTime(
                hour = hour,
                minute = minute,
                is24Hour = DateFormat.is24HourFormat(ctx)
            )
            emitSnackbar(ctx.getString(R.string.alarm_set_success, formatted))
            viewModelScope.launch {
                delay(1_200L)
                _nextAlarmSummary.value = ClockAlarmHelper.readNextAlarmSummary(ctx)
            }
        } else {
            emitSnackbar(ctx.getString(R.string.alarm_app_unavailable))
        }
    }

    fun openClockApp() {
        val ctx = getApplication<Application>()
        if (!ClockAlarmHelper.openClockApp(ctx)) {
            emitSnackbar(ctx.getString(R.string.alarm_app_unavailable))
        }
    }

    fun mediaTogglePlayPause() {
        mediaController.togglePlayPause()
    }

    fun mediaSkipNext() {
        mediaController.skipNext()
    }

    fun mediaSkipPrevious() {
        mediaController.skipPrevious()
    }

    fun setPreferredMusicService(app: LauncherAppInfo?) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            repository.sessionPreferences.setPreferredMusicPackage(app?.packageName)
            mediaController.setPreferredPackage(app?.packageName)
            if (app != null) {
                emitSnackbar(ctx.getString(R.string.music_service_saved, app.label))
            } else {
                emitSnackbar(ctx.getString(R.string.music_service_reset_auto))
            }
        }
    }

    fun openPreferredMusicService() {
        val app = preferredMusicApp.value
        if (app != null) {
            launchInstalledApp(app)
        } else {
            openMusicApp()
        }
    }

    fun openMusicApp() {
        val ctx = getApplication<Application>()
        val fallbackPkg = LauncherAppCatalog.findDefaultMusicPackage(ctx, _installedApps.value)
        if (!mediaController.openActiveMediaApp(
                context = ctx,
                preferredMusicPackage = preferredMusicPackage.value,
                fallbackMusicPackage = fallbackPkg
            )
        ) {
            emitSnackbar(ctx.getString(R.string.music_app_unavailable))
        }
    }

    fun selectTab(tab: PulseTab) {
        _selectedTab.value = tab
    }

    fun openThreadFromWidget(threadId: String, messageKey: String? = null) {
        if (threadId.isBlank()) return
        _selectedTab.value = PulseTab.FEED
        _selectedAppFilter.value = null
        _unreadOnly.value = false
        _hasLinksOnly.value = false
        _searchQuery.value = ""
        _pendingWidgetThread.value = PendingThreadOpen(threadId, messageKey?.takeIf { it.isNotBlank() })
    }

    fun clearPendingWidgetThreadId() {
        _pendingWidgetThread.value = null
    }

    fun applyAppFilterFromWidget(
        packageName: String,
        appLabel: String? = null,
        unreadOnly: Boolean = true
    ) {
        _selectedTab.value = PulseTab.FEED
        _hasLinksOnly.value = false
        _unreadOnly.value = unreadOnly
        val coreApp = SupportedApp.filterableApps.firstOrNull { it.packageName == packageName }
        if (coreApp != null) {
            _selectedAppFilter.value = coreApp
            _searchQuery.value = ""
        } else {
            _selectedAppFilter.value = null
            _searchQuery.value = appLabel?.trim().orEmpty()
        }
    }

    fun requestPinHomeWidget() {
        val ctx = getApplication<Application>()
        val requested = NephoWidgetUpdater.requestPinWidget(ctx)
        emitSnackbar(
            ctx.getString(
                if (requested) R.string.widget_pin_requested else R.string.widget_pin_unavailable
            )
        )
    }

    fun checkForAppUpdates(rawRepoInput: String) {
        val ctx = getApplication<Application>()
        val normalized = GitHubReleaseUpdater.normalizeRepoSlug(rawRepoInput)
        if (normalized == null) {
            _updateCheckState.value = UpdateCheckState.Error(
                ctx.getString(R.string.updates_invalid_repo)
            )
            return
        }
        viewModelScope.launch {
            repository.sessionPreferences.setUpdateGithubRepo(normalized)
            _updateCheckState.value = UpdateCheckState.Checking
            _updateCheckState.value = GitHubReleaseUpdater.checkLatestRelease(
                repoSlug = normalized,
                currentVersionName = BuildConfig.VERSION_NAME
            )
        }
    }

    fun openExternalUrl(url: String) {
        val ctx = getApplication<Application>()
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            ctx.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to open URL $url", e)
            emitSnackbar(ctx.getString(R.string.updates_browser_unavailable))
        }
    }

    fun searchGoogle(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        openExternalUrl("https://www.google.com/search?q=" + Uri.encode(trimmed))
    }

    fun copyToClipboard(label: String, text: String, confirmationMessage: String) {
        val ctx = getApplication<Application>()
        val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
        emitSnackbar(confirmationMessage)
    }

    fun updateStarredSearchQuery(query: String) {
        _starredSearchQuery.value = query
    }

    fun selectAppFilter(app: SupportedApp?) {
        _searchQuery.value = ""
        _selectedAppFilter.value = if (_selectedAppFilter.value == app) null else app
    }

    fun toggleUnreadOnly() {
        _unreadOnly.value = !_unreadOnly.value
    }

    fun toggleHasLinksOnly() {
        _hasLinksOnly.value = !_hasLinksOnly.value
    }

    fun pullHeldMessages() {
        if (_isPullingMessages.value) return
        viewModelScope.launch {
            _isPullingMessages.value = true
            val ctx = getApplication<Application>()
            NephoNotificationListener.triggerManualCatchUp(ctx)
            val shieldPrefs = repository.sessionPreferences.getPriorityShieldPrefs()
            val allFeed = InboxPartitioner.feedItems(allActiveNotifications.value)
            val heldBefore = PriorityShieldPolicy.splitPriorityAndQuiet(allFeed, shieldPrefs).quietHeldItems
            val latestPostTime = allFeed.maxOfOrNull { it.postTime } ?: 0L
            val pullWatermark = maxOf(System.currentTimeMillis(), latestPostTime)
            repository.sessionPreferences.markMessagesPulled(pullWatermark)
            delay(320L)
            _isPullingMessages.value = false
            val toast = if (heldBefore.isNotEmpty()) {
                ctx.getString(R.string.priority_pull_revealed_toast, heldBefore.size)
            } else {
                ctx.getString(R.string.priority_pull_none_toast)
            }
            emitSnackbar(toast)
        }
    }

    fun setPriorityShieldEnabled(enabled: Boolean) {
        if (!enabled && _selectedTab.value == PulseTab.QUIET) {
            _selectedTab.value = PulseTab.FEED
        }
        viewModelScope.launch {
            repository.sessionPreferences.setPriorityShieldEnabled(enabled)
        }
    }

    fun setRepeatSenderEscalation(enabled: Boolean) {
        viewModelScope.launch {
            repository.sessionPreferences.setRepeatSenderEscalation(enabled)
        }
    }

    fun addPriorityContact(channel: PriorityChannel, query: String, label: String = "") {
        val clean = PriorityShieldPolicy.sanitizeMatchText(query)
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            var effectiveQuery = clean
            var effectiveLabel = label.trim()
            if (effectiveLabel.isEmpty()) {
                val companion = PriorityContactsProvider.lookupCompanionContactInfo(ctx, channel, clean)
                if (companion != null) {
                    effectiveQuery = companion.address.ifBlank { clean }
                    effectiveLabel = companion.displayName
                }
            }
            val saved = repository.sessionPreferences.addPriorityContact(channel, effectiveQuery, effectiveLabel)
            if (saved != null) {
                val channelName = if (channel == PriorityChannel.GMAIL) {
                    ctx.getString(R.string.priority_channel_gmail)
                } else {
                    ctx.getString(R.string.priority_channel_messages)
                }
                emitSnackbar(ctx.getString(R.string.priority_added_toast, saved.displayTitle, channelName))
            }
        }
    }

    fun removePriorityContact(contactId: String) {
        viewModelScope.launch {
            val existing = priorityShieldPrefs.value.contacts.firstOrNull { it.id == contactId }
            repository.sessionPreferences.removePriorityContact(contactId)
            val ctx = getApplication<Application>()
            if (existing != null) {
                emitSnackbar(ctx.getString(R.string.priority_removed_toast, existing.displayTitle))
            }
        }
    }

    fun toggleSenderPriority(item: PulseNotificationItem) {
        val channel = PriorityShieldPolicy.channelForPackage(item.packageName) ?: return
        val senderQuery = item.title.trim()
        if (senderQuery.isEmpty()) return
        viewModelScope.launch {
            val prefs = repository.sessionPreferences.getPriorityShieldPrefs()
            val matched = PriorityShieldPolicy.findMatchingContact(
                packageName = item.packageName,
                title = item.title,
                body = item.body,
                contacts = prefs.contacts,
                sourceChannel = item.sourceChannel
            )
            if (matched != null) {
                removePriorityContact(matched.id)
            } else {
                addPriorityContact(channel = channel, query = senderQuery)
            }
        }
    }

    fun toggleNotificationStar(key: String) {
        viewModelScope.launch {
            val isNowStarred = repository.toggleNotificationStar(key)
            val ctx = getApplication<Application>()
            if (isNowStarred) {
                emitSnackbar(
                    message = ctx.getString(R.string.starred_moved_toast),
                    actionLabel = ctx.getString(R.string.starred_view_action),
                    onAction = { _selectedTab.value = PulseTab.STARRED }
                )
            } else {
                emitSnackbar(ctx.getString(R.string.starred_returned_toast))
            }
        }
    }

    fun toggleNotificationStarFromSwipe(key: String) {
        toggleNotificationStar(key)
    }

    fun scheduleReminder(key: String, triggerAtMillis: Long, note: String?) {
        viewModelScope.launch {
            repository.scheduleReminder(key, triggerAtMillis, note)
            // Only surface a message when the reminder can't actually alert the user
            if (!LocalPulseNotifier.hasNotificationPermission(getApplication())) {
                emitSnackbar("Reminder saved, but enable Local Alerts to receive its push notification.")
            }
        }
    }

    fun clearReminder(key: String) {
        viewModelScope.launch {
            repository.cancelReminder(key)
        }
    }

    fun dismissBanner() {
        viewModelScope.launch {
            repository.sessionPreferences.setBannerDismissed(true)
        }
    }

    fun refreshAccessAndPermissions() {
        val ctx = getApplication<Application>()
        val previousAccess = _isNotificationAccessGranted.value
        val currentAccess = NephoNotificationListener.isListenerEnabled(ctx)
        _hasNotificationPermission.value = LocalPulseNotifier.hasNotificationPermission(ctx)
        _isNotificationAccessGranted.value = currentAccess
        _isIgnoringBatteryOptimizations.value = checkIgnoringBatteryOptimizations(ctx)
        ListenerHealthWatchdogWorker.syncSchedule(ctx, currentAccess)
        if (ListenerRecoveryPolicy.isYellowDisconnected(
                isAccessGranted = currentAccess,
                isListenerConnected = NephoNotificationListener.listenerConnectedFlow.value
            )
        ) {
            ListenerRecoveryCoordinator.onYellowStatusDetected(
                context = ctx,
                trigger = RecoveryTrigger.APP_RESUME,
                allowForegroundRestart = true
            )
        }
        if (previousAccess != currentAccess) {
            NephoWidgetUpdater.requestUpdate(ctx)
        }
    }

    fun requestListenerRebind() {
        val ctx = getApplication<Application>()
        val requested = NephoNotificationListener.requestRebindService(ctx)
        refreshAccessAndPermissions()
        emitSnackbar(
            ctx.getString(
                if (requested) R.string.diagnostics_rebind_sent else R.string.diagnostics_rebind_failed
            )
        )
    }

    fun resetAndRestartListener(): Boolean {
        val ctx = getApplication<Application>()
        val resetOk = NephoNotificationListener.resetAndRebindService(ctx)
        refreshAccessAndPermissions()
        refreshLauncherState()
        return resetOk
    }

    fun openBatteryOptimizationSettings() {
        val ctx = getApplication<Application>()
        val primaryIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val fallbackIntent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", ctx.packageName, null)
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            ctx.startActivity(primaryIntent)
        } catch (e: Exception) {
            Log.w(TAG, "Primary battery settings unavailable, falling back to app details", e)
            try {
                ctx.startActivity(fallbackIntent)
            } catch (fallbackError: Exception) {
                Log.w(TAG, "App details settings unavailable", fallbackError)
                emitSnackbar(ctx.getString(R.string.diagnostics_battery_settings_unavailable))
            }
        }
    }

    fun clearCaptureDiagnostics() {
        viewModelScope.launch {
            repository.clearCaptureDiagnostics()
            emitSnackbar(getApplication<Application>().getString(R.string.diagnostics_cleared))
        }
    }

    private fun checkIgnoringBatteryOptimizations(context: Context): Boolean {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return true
        return runCatching {
            powerManager.isIgnoringBatteryOptimizations(context.packageName)
        }.getOrDefault(true)
    }

    fun refreshNotificationPermission() {
        val granted = LocalPulseNotifier.hasNotificationPermission(getApplication())
        _hasNotificationPermission.value = granted
        viewModelScope.launch {
            repository.sessionPreferences.setLocalAlertsEnabled(granted)
        }
        if (granted) {
            emitSnackbar("Nepho notifications allowed.")
        }
    }

    fun setAppOptedIn(packageName: String, optedIn: Boolean) {
        viewModelScope.launch {
            repository.sessionPreferences.setAppOptedIn(packageName, optedIn)
        }
    }

    fun setAppPriority(packageName: String, isPriority: Boolean) {
        viewModelScope.launch {
            repository.sessionPreferences.setAppPriority(packageName, isPriority)
            val ctx = getApplication<Application>()
            val appLabel = shadePreferenceItems.value.firstOrNull { it.packageName == packageName }?.appLabel
                ?: installedApps.value.firstOrNull { it.packageName == packageName }?.label
                ?: SupportedApp.fromPackageName(packageName).takeIf { it != SupportedApp.OTHER }?.displayName
                ?: packageName
            val message = if (isPriority) {
                ctx.getString(R.string.priority_app_enabled_toast, appLabel)
            } else {
                ctx.getString(R.string.priority_app_disabled_toast, appLabel)
            }
            emitSnackbar(message)
        }
    }

    fun setAppShadeMode(packageName: String, mode: ShadeMode) {
        viewModelScope.launch {
            repository.sessionPreferences.setAppShadeMode(packageName, mode)
            when (mode) {
                ShadeMode.BLOCKED -> {
                    // Immediately clear anything the blocked app already has in the shade
                    NephoNotificationListener.cancelActiveNotificationsForPackage(packageName)
                    emitSnackbar(
                        "App blocked in Nepho. Opening system settings so you can turn its notifications off there too."
                    )
                    openSystemNotificationSettings(packageName)
                }
                ShadeMode.SILENT -> {
                    emitSnackbar(
                        "App silenced in Nepho (feed only). Opening system settings so you can mark it Silent there too."
                    )
                    openSystemNotificationSettings(packageName)
                }
                ShadeMode.NEPHO_ALERT -> Unit
            }
        }
    }

    /**
     * Nepho cannot rewrite another app's notification settings directly, so syncing means
     * deep-linking to that app's system notification settings screen for the user to confirm.
     */
    fun openSystemNotificationSettings(packageName: String) {
        val ctx = getApplication<Application>()
        val intent = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
        } else {
            @Suppress("DEPRECATION")
            android.content.Intent("android.settings.APP_NOTIFICATION_SETTINGS")
                .putExtra("app_package", packageName)
                .putExtra(
                    "app_uid",
                    runCatching { ctx.packageManager.getApplicationInfo(packageName, 0).uid }.getOrDefault(0)
                )
        }
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ctx.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open system notification settings for $packageName", e)
            emitSnackbar("Couldn't open system notification settings for this app.")
        }
    }

    fun setDefaultShadeMode(mode: ShadeMode) {
        viewModelScope.launch {
            repository.sessionPreferences.setDefaultShadeMode(mode)
        }
    }

    fun ingestSharedOrCustomMessage(
        app: SupportedApp,
        title: String,
        body: String,
        sourceChannel: String = "SHARE_SHEET"
    ) {
        if (title.isBlank() && body.isBlank()) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val key = "custom_${UUID.randomUUID().toString().take(8)}"
            val notifId = (now % 100000).toInt() + 500
            val cleanTitle = title.ifBlank { "${app.displayName} Shared Note" }
            val cleanBody = body.ifBlank { cleanTitle }
            val secondary = when (app) {
                SupportedApp.OUTLOOK, SupportedApp.GMAIL -> listOf("Delete", "Archive")
                else -> listOf("Mark Read", "Mute")
            }

            val shieldPrefs = repository.sessionPreferences.getPriorityShieldPrefs()
            val matchedPriority = PriorityShieldPolicy.findMatchingContact(
                packageName = app.packageName,
                title = cleanTitle,
                body = cleanBody,
                contacts = shieldPrefs.contacts
            )
            val isPriorityApp = PriorityShieldPolicy.isPriorityApp(
                packageName = app.packageName,
                priorityAppPackages = shieldPrefs.priorityAppPackages
            )
            val isPriority = matchedPriority != null || isPriorityApp
            val resolvedSource = if (matchedPriority != null) {
                PriorityShieldPolicy.encodePrioritySourceChannel(matchedPriority.id)
            } else {
                sourceChannel
            }

            repository.ingestNotification(
                key = key,
                notificationId = notifId,
                packageName = app.packageName,
                appLabel = app.displayName,
                title = cleanTitle,
                body = cleanBody,
                postTime = now,
                canReply = true,
                secondaryActions = secondary,
                sourceChannel = resolvedSource
            )

            val shouldAlert = when {
                isPriority -> true
                shieldPrefs.enabled -> false
                else -> repository.shouldPostShadeAlert(app.packageName)
            }
            if (shouldAlert) {
                LocalPulseNotifier.postInteractiveLocalNotification(
                    context = getApplication(),
                    repository = repository,
                    key = key,
                    notificationId = notifId,
                    packageName = app.packageName,
                    appLabel = app.displayName,
                    title = cleanTitle,
                    body = cleanBody,
                    canReply = true,
                    secondaryActions = secondary,
                    isPriority = isPriority
                )
            }

            val ctx = getApplication<Application>()
            if (shieldPrefs.enabled && !isPriority) {
                emitSnackbar(ctx.getString(R.string.priority_held_capture_toast))
            } else {
                emitSnackbar("Captured ${app.displayName} item.")
            }
        }
    }

    fun markAsRead(key: String) {
        viewModelScope.launch {
            repository.markAsRead(key)
        }
    }

    fun canSendGifReply(key: String): Boolean =
        repository.canSendGifReply(key)

    fun shouldDirectShareGif(key: String, packageName: String): Boolean =
        repository.shouldDirectShareGif(key, packageName)

    suspend fun stageGifAttachment(sourceUri: Uri): CachedGifAttachment? =
        withContext(Dispatchers.IO) {
            repository.stageGifAttachment(sourceUri)
        }

    fun notifyGifLoadFailed() {
        emitSnackbar(getApplication<Application>().getString(R.string.gif_cache_failed))
    }

    fun sendInlineReply(
        key: String,
        replyText: String,
        gifUri: Uri? = null,
        cachedGif: CachedGifAttachment? = null
    ) {
        viewModelScope.launch {
            val targetAppLabel = allActiveNotifications.value
                .firstOrNull { it.key == key }?.appLabel
                ?: "the app"
            val result = withContext(Dispatchers.IO) {
                repository.sendReplyWithResult(
                    key = key,
                    replyText = replyText,
                    gifAttachment = cachedGif,
                    gifUri = gifUri
                )
            }
            val ctx = getApplication<Application>()
            if (gifUri != null || cachedGif != null) {
                when {
                    !result.success -> emitSnackbar(ctx.getString(R.string.gif_send_failed))
                    result.usedChooserFallback -> emitSnackbar(ctx.getString(R.string.gif_share_chooser_hint))
                }
            } else {
                when {
                    result.fallbackOpened -> emitSnackbar(
                        ctx.getString(R.string.reply_fallback_opened_toast, targetAppLabel)
                    )
                    !result.success -> emitSnackbar(
                        ctx.getString(R.string.reply_failed_toast, targetAppLabel)
                    )
                }
            }
        }
    }

    fun deleteNotification(key: String) {
        deleteNotifications(listOf(key))
    }

    fun dismissNotificationLocally(key: String) = deleteNotifications(listOf(key))

    /** Dismisses notifications in Nepho only; source messages are not deleted. */
    fun deleteNotifications(keys: List<String>) {
        viewModelScope.launch {
            keys.distinct().forEach { repository.dismissLocally(it) }
        }
    }

    /** Explicit source "Delete" action: asks the source app to delete the message. */
    private fun deleteFromSource(keys: List<String>) {
        viewModelScope.launch {
            val results = keys.distinct().mapNotNull { repository.deleteFromSourceAndDismiss(it) }
            showDeletionResult(results)
        }
    }

    private fun showDeletionResult(results: List<SourceDeletionResult>) {
        if (results.isEmpty()) return
        val notDeleted = results.count { it != SourceDeletionResult.REQUESTED }
        val ctx = getApplication<Application>()
        emitSnackbar(
            if (notDeleted > 0) ctx.getString(R.string.source_delete_fallback, notDeleted)
            else ctx.getString(R.string.source_delete_requested)
        )
    }

    fun notifyStarredSwipeProtected() {
        emitSnackbar("Starred alert is protected. Swipe left to unstar first.")
    }

    fun markAppGroupAsRead(packageName: String, appLabel: String) {
        viewModelScope.launch {
            val updated = repository.markPackageAsRead(packageName)
            if (updated > 0) {
                emitSnackbar("Marked $updated $appLabel alert${if (updated == 1) "" else "s"} as read.")
            }
        }
    }

    fun clearAppGroup(packageName: String, appLabel: String) {
        viewModelScope.launch {
            repository.dismissPackageLocally(packageName)
        }
    }

    fun executeSecondaryAction(key: String, actionLabel: String) {
        if (repository.isSourceDeleteAction(key, actionLabel)) {
            deleteFromSource(listOf(key))
            return
        }
        viewModelScope.launch {
            val targetAppLabel = allActiveNotifications.value
                .firstOrNull { it.key == key }?.appLabel
                ?: "the app"
            val dispatched = withContext(Dispatchers.IO) {
                repository.executeSecondaryAction(key, actionLabel)
            }
            if (isNativeReplyActionLabel(actionLabel) && !dispatched) {
                emitSnackbar(
                    getApplication<Application>().getString(R.string.reply_failed_toast, targetAppLabel)
                )
            } else if (!dispatched) {
                emitSnackbar(getApplication<Application>().getString(R.string.source_action_failed))
            }
        }
    }

    fun markThreadAsRead(keys: List<String>) {
        if (keys.isEmpty()) return
        viewModelScope.launch {
            keys.forEach { repository.markAsRead(it) }
        }
    }

    fun openSourceApp(item: PulseNotificationItem?) {
        openSourceApp(item, item)
    }

    fun openSourceApp(item: PulseNotificationItem?, sourceApp: PulseNotificationItem?) {
        val app = item ?: sourceApp
        if (app == null) {
            emitSnackbar(getApplication<Application>().getString(R.string.source_message_unavailable))
            return
        }
        viewModelScope.launch {
            if (item != null && repository.openSourceConversationAndClear(item.key, item.threadId)) return@launch
            val context = getApplication<Application>()
            if (!repository.launchSourceApp(app.packageName)) {
                emitSnackbar(context.getString(R.string.source_message_app_unavailable, app.appLabel))
            }
        }
    }

    fun openSelectedApp(app: SupportedApp) {
        val context = getApplication<Application>()
        val intent = context.packageManager.getLaunchIntentForPackage(app.packageName)
        if (intent == null) {
            emitSnackbar(context.getString(R.string.open_app_unavailable, app.displayName))
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "Cannot launch ${app.packageName}", e)
            emitSnackbar(context.getString(R.string.open_app_unavailable, app.displayName))
        } catch (e: SecurityException) {
            Log.w(TAG, "Cannot launch ${app.packageName}", e)
            emitSnackbar(context.getString(R.string.open_app_unavailable, app.displayName))
        }
    }

    companion object {
        private const val TAG = "PulseViewModel"
        private const val WEATHER_STALE_MS = 20 * 60 * 1000L
    }
}

private data class ShadePrefsSnapshot(
    val perAppModes: Map<String, ShadeMode>,
    val defaultMode: ShadeMode,
    val observedApps: Map<String, String>,
    val optedOutApps: Set<String>
)
