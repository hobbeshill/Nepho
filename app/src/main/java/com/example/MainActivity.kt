package com.example

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.ai.configureAppCheck
import com.example.data.SupportedApp
import com.example.notifications.ListenerRecoveryCoordinator
import com.example.ui.NephoApp
import com.example.ui.PulseViewModel
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.ui.theme.ArtworkColorExtractor
import com.example.ui.theme.ArtworkColors
import com.example.ui.theme.NephoTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.widget.NephoUnreadWidgetProvider
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: PulseViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC

        // Configure Firebase App Check with launch intent before rendering UI or creating ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        handleIncomingShareIntent(intent)
        handleWidgetIntent(intent)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                viewModel.autoRestartRequests.collect {
                    restartNephoCleanly(showToast = false)
                }
            }
        }

        setContent {
            val calmVisualPrefs by viewModel.calmVisualPrefs.collectAsStateWithLifecycle()
            val mediaState by viewModel.mediaPlaybackState.collectAsStateWithLifecycle()
            val artworkBitmap = mediaState.artworkBitmap.takeIf {
                mediaState.isActive && calmVisualPrefs.artworkColorsEnabled
            }
            val artworkColors by produceState<ArtworkColors?>(null, artworkBitmap) {
                value = artworkBitmap?.let {
                    withContext(Dispatchers.Default) { ArtworkColorExtractor.extract(it) }
                }
            }
            NephoTheme(calmPrefs = calmVisualPrefs, artworkColors = artworkColors) {
                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) {
                    viewModel.refreshNotificationPermission()
                }
                val coarseLocationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    if (granted) {
                        viewModel.useCurrentLocationForWeather()
                    } else {
                        viewModel.notifyLocationPermissionDenied()
                    }
                }
                val calendarPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    if (granted) {
                        viewModel.refreshCalendarSchedule()
                    } else {
                        viewModel.notifyCalendarPermissionDenied()
                    }
                }
                val screenLockAdminLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) {
                    val enabled = com.example.launcher.HomeGestureActions.isScreenLockEnabled(this)
                    viewModel.onScreenLockAdminResult(enabled)
                }
                val launchScreenLockAdminPrompt: () -> Unit = {
                    runCatching {
                        screenLockAdminLauncher.launch(
                            com.example.launcher.HomeGestureActions.buildActivateScreenLockIntent(this)
                        )
                    }.onFailure { e ->
                        Log.w("MainActivity", "Device admin activation unavailable", e)
                        viewModel.notifyScreenLockUnavailable()
                    }
                }

                val visualsActive = calmVisualPrefs.musicVisualsEnabled &&
                    mediaState.isActive &&
                    calmVisualPrefs.animationPace != com.example.data.local.CalmAnimationPace.STILL
                var audioGranted by remember {
                    mutableStateOf(
                        checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                            android.content.pm.PackageManager.PERMISSION_GRANTED
                    )
                }
                var askedForAudio by rememberSaveable { mutableStateOf(false) }
                val audioPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted -> audioGranted = granted }
                LaunchedEffect(visualsActive, mediaState.isPlaying) {
                    if (visualsActive && mediaState.isPlaying && !audioGranted && !askedForAudio) {
                        askedForAudio = true
                        audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }

                androidx.compose.foundation.layout.Box {
                NephoApp(
                    viewModel = viewModel,
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            viewModel.refreshNotificationPermission()
                        }
                    },
                    onOpenNotificationAccessSettings = {
                        try {
                            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        } catch (e: ActivityNotFoundException) {
                            Log.w("MainActivity", "Notification access settings unavailable", e)
                            Toast.makeText(
                                this@MainActivity,
                                R.string.notification_access_settings_unavailable,
                                Toast.LENGTH_LONG
                            ).show()
                        } catch (e: SecurityException) {
                            Log.w("MainActivity", "Notification access settings restricted", e)
                            Toast.makeText(
                                this@MainActivity,
                                R.string.notification_access_settings_unavailable,
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    },
                    onRequestWeatherLocation = {
                        if (com.example.launcher.WeatherService.hasCoarseLocationPermission(this@MainActivity)) {
                            viewModel.useCurrentLocationForWeather()
                        } else {
                            coarseLocationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        }
                    },
                    onRequestCalendarPermission = {
                        if (com.example.launcher.CalendarScheduleProvider.hasCalendarPermission(this@MainActivity)) {
                            viewModel.refreshCalendarSchedule()
                        } else {
                            calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR)
                        }
                    },
                    onDoubleTapScreenOff = {
                        when (com.example.launcher.HomeGestureActions.turnScreenOff(this@MainActivity)) {
                            com.example.launcher.ScreenLockResult.LOCKED -> Unit
                            com.example.launcher.ScreenLockResult.NEEDS_ADMIN_ACTIVATION -> launchScreenLockAdminPrompt()
                            com.example.launcher.ScreenLockResult.UNAVAILABLE -> viewModel.notifyScreenLockUnavailable()
                        }
                    },
                    onEnableScreenLockAdmin = launchScreenLockAdminPrompt,
                    onHideKeyboard = ::hideSoftKeyboard,
                    onRestartNepho = { restartNephoCleanly(showToast = true) }
                )
                if (visualsActive) {
                    com.example.ui.MusicVisualOverlay(
                        mediaState = mediaState,
                        accent = com.example.ui.theme.LocalNephoPalette.current.accent,
                        audioPermissionGranted = audioGranted,
                        isPlaying = mediaState.isPlaying
                    )
                }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ListenerRecoveryCoordinator.setForeground(true)
        viewModel.refreshAccessAndPermissions()
        viewModel.refreshLauncherState()
    }

    override fun onPause() {
        ListenerRecoveryCoordinator.setForeground(false)
        super.onPause()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        hideSoftKeyboard()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleHomeIntent(intent)
        handleIncomingShareIntent(intent)
        handleWidgetIntent(intent)
    }

    private fun restartNephoCleanly(showToast: Boolean = true) {
        hideSoftKeyboard()
        viewModel.resetAndRestartListener()
        if (showToast) {
            Toast.makeText(
                this,
                R.string.restart_nepho_in_progress,
                Toast.LENGTH_SHORT
            ).show()
        }
        val relaunched = runCatching {
            val restartIntent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
            startActivity(restartIntent)
            finish()
            true
        }.onFailure { e ->
            Log.w("MainActivity", "Clean relaunch failed; falling back to recreate()", e)
        }.getOrDefault(false)
        if (!relaunched) {
            recreate()
        }
    }

    private fun hideSoftKeyboard() {
        val decorView = window?.decorView ?: return
        currentFocus?.clearFocus()
        WindowInsetsControllerCompat(window, decorView).hide(WindowInsetsCompat.Type.ime())
        val imm = getSystemService(InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(decorView.windowToken, 0)
    }

    private fun handleHomeIntent(intent: Intent?) {
        if (intent == null) return
        val isHomeOrMainReturn = intent.action == Intent.ACTION_MAIN &&
            (intent.hasCategory(Intent.CATEGORY_HOME) ||
                (intent.hasCategory(Intent.CATEGORY_LAUNCHER) &&
                    !intent.hasExtra(NephoUnreadWidgetProvider.EXTRA_WIDGET_THREAD_ID) &&
                    !intent.hasExtra(NephoUnreadWidgetProvider.EXTRA_WIDGET_APP_PACKAGE)))
        if (isHomeOrMainReturn) {
            hideSoftKeyboard()
            viewModel.onHomeButtonPressed()
        }
    }

    private fun handleWidgetIntent(intent: Intent?) {
        if (intent == null) return
        val threadId = intent.getStringExtra(NephoUnreadWidgetProvider.EXTRA_WIDGET_THREAD_ID)
        if (!threadId.isNullOrBlank()) {
            viewModel.openThreadFromWidget(threadId)
            intent.removeExtra(NephoUnreadWidgetProvider.EXTRA_WIDGET_THREAD_ID)
            return
        }
        val appPackage = intent.getStringExtra(NephoUnreadWidgetProvider.EXTRA_WIDGET_APP_PACKAGE)
        if (!appPackage.isNullOrBlank()) {
            val appLabel = intent.getStringExtra(NephoUnreadWidgetProvider.EXTRA_WIDGET_APP_LABEL)
            val unreadOnly = intent.getBooleanExtra(NephoUnreadWidgetProvider.EXTRA_WIDGET_UNREAD_ONLY, true)
            viewModel.applyAppFilterFromWidget(
                packageName = appPackage,
                appLabel = appLabel,
                unreadOnly = unreadOnly
            )
            intent.removeExtra(NephoUnreadWidgetProvider.EXTRA_WIDGET_APP_PACKAGE)
            intent.removeExtra(NephoUnreadWidgetProvider.EXTRA_WIDGET_APP_LABEL)
            intent.removeExtra(NephoUnreadWidgetProvider.EXTRA_WIDGET_UNREAD_ONLY)
        }
    }

    private fun handleIncomingShareIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND || intent.type != "text/plain") return
        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        val sharedSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
        if (sharedText.isBlank() && sharedSubject.isNullOrBlank()) return

        val detectedApp = SupportedApp.detectFromSharedContent(sharedSubject, sharedText)
        viewModel.ingestSharedOrCustomMessage(
            app = detectedApp,
            title = sharedSubject ?: "${detectedApp.displayName} Shared Alert",
            body = sharedText,
            sourceChannel = "SHARE_SHEET"
        )
        intent.action = null
    }
}
