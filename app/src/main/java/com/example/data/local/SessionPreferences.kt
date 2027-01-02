package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.PriorityChannel
import com.example.data.PriorityContact
import com.example.data.PriorityShieldPolicy
import com.example.data.PriorityShieldPrefs
import com.example.data.ShadeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import kotlin.math.pow

data class StoredWeatherPrefs(
    val locationName: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val useFahrenheit: Boolean = defaultUseFahrenheit(),
    val shortcutPackage: String? = null,
    val cachedTempC: Double? = null,
    val cachedHighC: Double? = null,
    val cachedLowC: Double? = null,
    val cachedWeatherCode: Int? = null,
    val cachedIsDay: Boolean = true,
    val cachedUpdatedAt: Long = 0L
) {
    companion object {
        private val fahrenheitCountries = setOf("US", "BS", "BZ", "KY", "PW")
        fun defaultUseFahrenheit(): Boolean = Locale.getDefault().country.uppercase() in fahrenheitCountries
    }
}

/** Ordered homepage content sections that can be shown, hidden, reordered, or minimized. */
enum class HomeSectionId {
    CLOCK,
    MUSIC,
    CALENDAR,
    TASKS,
    INBOX,
    APPS;

    companion object {
        val DEFAULT_ORDER: List<HomeSectionId> = listOf(CLOCK, MUSIC, CALENDAR, TASKS, INBOX, APPS)

        fun normalizeOrder(raw: List<HomeSectionId>): List<HomeSectionId> {
            val seen = LinkedHashSet<HomeSectionId>()
            raw.forEach { seen.add(it) }
            DEFAULT_ORDER.forEach { seen.add(it) }
            return seen.toList()
        }
    }
}

/** A reorderable home screen entry: either a built-in section or a hosted widget drawer. */
sealed interface HomeEntry {
    val key: String

    data class Section(val id: HomeSectionId) : HomeEntry {
        override val key: String get() = id.name
    }

    data class Widget(val widgetId: Int) : HomeEntry {
        override val key: String get() = "$WIDGET_KEY_PREFIX$widgetId"
    }

    companion object {
        const val WIDGET_KEY_PREFIX = "widget:"
    }
}

/** Selectable calming border lighting style across Nepho. */
enum class CalmLightingStyle {
    BREATHING_SWEEP,
    AURORA_SHIMMER,
    MOONLIGHT_HALO,
    TIDE_WAVE,
    STILL_MIST,
    OFF
}

/** Selectable luminance strength for calming borders and atmospheric glow. */
enum class CalmGlowIntensity {
    WHISPER,
    BALANCED,
    RADIANT
}

/** Selectable motion tempo for lighting cycles and UI transitions. */
enum class CalmAnimationPace {
    DRIFT,
    SERENE,
    FLOW,
    STILL
}

/** Selectable ambient canvas glow drawn softly behind the home screen. */
enum class CalmBackdropStyle {
    SOFT_AURORA,
    MIDNIGHT_HORIZON,
    BREATHING_MIST,
    OFF
}

/** Low-stimulation visual, lighting, and animation preferences; defaults to calm minimalist serenity. */
data class CalmVisualPrefs(
    val calmPaletteEnabled: Boolean = true,
    val monochromeIcons: Boolean = true,
    val hideUnreadCounts: Boolean = true,
    val lightingStyle: CalmLightingStyle = CalmLightingStyle.BREATHING_SWEEP,
    val glowIntensity: CalmGlowIntensity = CalmGlowIntensity.BALANCED,
    val animationPace: CalmAnimationPace = CalmAnimationPace.SERENE,
    val backdropStyle: CalmBackdropStyle = CalmBackdropStyle.SOFT_AURORA,
    val starlightParticlesEnabled: Boolean = true,
    val touchRipplesEnabled: Boolean = true,
    val accentRed: Float = 143f / 255f,
    val accentGreen: Float = 168f / 255f,
    val accentBlue: Float = 184f / 255f,
    val customAccentEnabled: Boolean = false,
    val backgroundRed: Float = 0f,
    val backgroundGreen: Float = 0f,
    val backgroundBlue: Float = 0f,
    val customBackgroundEnabled: Boolean = false,
    val drawerOpacity: Float = 1f,
    val effectRed: Float = 143f / 255f,
    val effectGreen: Float = 168f / 255f,
    val effectBlue: Float = 184f / 255f,
    val customEffectColorEnabled: Boolean = false,
    val artworkColorsEnabled: Boolean = true,
    val musicVisualsEnabled: Boolean = true,
    val gameBoyMode: Boolean = false,
    val gameBoyBrightness: Float = 0.65f,
    val gameBoyBgColor: Float = -1f,
    val gameBoyInkColor: Float = -1f,
    val albumArtColor: Float = 0f
)

/** Which optional home screen sections the user wants rendered, their order, and minimized states. */
data class HomeSectionPrefs(
    val showClock: Boolean = true,
    val showMusic: Boolean = true,
    val showCalendar: Boolean = true,
    val showTasks: Boolean = true,
    val showInbox: Boolean = true,
    val showQuotes: Boolean = true,
    val showAppDrawer: Boolean = true,
    val showShortcutDock: Boolean = true,
    val sectionOrder: List<HomeSectionId> = HomeSectionId.DEFAULT_ORDER,
    val minimizedSections: Set<HomeSectionId> = emptySet(),
    /** Saved order of sections and widget drawers as [HomeEntry.key] values. */
    val entryOrder: List<String> = emptyList(),
    val widgetIds: List<Int> = emptyList()
) {
    /** Sections and widget drawers interleaved; unknown/removed entries dropped, new ones appended. */
    val normalizedEntries: List<HomeEntry>
        get() {
            val widgetSet = widgetIds.toSet()
            val result = LinkedHashMap<String, HomeEntry>()
            entryOrder.forEach { key ->
                val widgetId = key.removePrefix(HomeEntry.WIDGET_KEY_PREFIX).toIntOrNull()
                    ?.takeIf { key.startsWith(HomeEntry.WIDGET_KEY_PREFIX) }
                if (widgetId != null) {
                    if (widgetId in widgetSet) result[key] = HomeEntry.Widget(widgetId)
                } else {
                    runCatching { HomeSectionId.valueOf(key) }.getOrNull()
                        ?.let { result[key] = HomeEntry.Section(it) }
                }
            }
            // Sections not yet in entryOrder follow the legacy section order, then defaults.
            HomeSectionId.normalizeOrder(sectionOrder).forEach { id ->
                result.putIfAbsent(id.name, HomeEntry.Section(id))
            }
            widgetIds.forEach { id -> result.putIfAbsent("${HomeEntry.WIDGET_KEY_PREFIX}$id", HomeEntry.Widget(id)) }
            return result.values.toList()
        }

    val normalizedOrder: List<HomeSectionId>
        get() = normalizedEntries.filterIsInstance<HomeEntry.Section>().map { it.id }

    fun isEntryVisible(entry: HomeEntry): Boolean = when (entry) {
        is HomeEntry.Section -> isVisible(entry.id)
        is HomeEntry.Widget -> true
    }

    fun moveEntry(key: String, delta: Int): HomeSectionPrefs {
        val list = normalizedEntries.toMutableList()
        val index = list.indexOfFirst { it.key == key }
        if (index < 0) return this
        val target = (index + delta).coerceIn(0, list.lastIndex)
        if (target == index) return this
        val entry = list.removeAt(index)
        list.add(target, entry)
        return copy(
            entryOrder = list.map { it.key },
            sectionOrder = list.filterIsInstance<HomeEntry.Section>().map { it.id }
        )
    }

    fun isVisible(id: HomeSectionId): Boolean = when (id) {
        HomeSectionId.CLOCK -> showClock
        HomeSectionId.MUSIC -> showMusic
        HomeSectionId.CALENDAR -> showCalendar
        HomeSectionId.TASKS -> showTasks
        HomeSectionId.INBOX -> showInbox
        HomeSectionId.APPS -> showAppDrawer
    }

    fun isMinimized(id: HomeSectionId): Boolean = id in minimizedSections

    fun withVisibility(id: HomeSectionId, visible: Boolean): HomeSectionPrefs = when (id) {
        HomeSectionId.CLOCK -> copy(showClock = visible)
        HomeSectionId.MUSIC -> copy(showMusic = visible)
        HomeSectionId.CALENDAR -> copy(showCalendar = visible)
        HomeSectionId.TASKS -> copy(showTasks = visible)
        HomeSectionId.INBOX -> copy(showInbox = visible)
        HomeSectionId.APPS -> copy(showAppDrawer = visible)
    }

    fun withMinimized(id: HomeSectionId, minimized: Boolean): HomeSectionPrefs {
        val updated = minimizedSections.toMutableSet()
        if (minimized) updated.add(id) else updated.remove(id)
        return copy(minimizedSections = updated)
    }

    fun toggleMinimized(id: HomeSectionId): HomeSectionPrefs = withMinimized(id, id !in minimizedSections)

    fun moveSection(id: HomeSectionId, delta: Int): HomeSectionPrefs = moveEntry(id.name, delta)
}

private val Context.pulseSessionDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "nepho_session_prefs"
)

class SessionPreferences(private val context: Context) {

    private object Keys {
        val SESSION_OPENED_AT = longPreferencesKey("session_opened_at")
        val BANNER_DISMISSED = booleanPreferencesKey("onboarding_banner_dismissed")
        val LOCAL_ALERTS_ENABLED = booleanPreferencesKey("local_alerts_enabled")
        val PER_APP_SHADE_MODES = stringPreferencesKey("per_app_shade_modes_json")
        val DEFAULT_SHADE_MODE = stringPreferencesKey("default_shade_mode")
        val OBSERVED_APPS = stringPreferencesKey("observed_apps_json")
        val OPTED_OUT_APPS = stringPreferencesKey("opted_out_apps_json")
        val UPDATE_GITHUB_REPO = stringPreferencesKey("update_github_repo")
        val PINNED_SHORTCUTS_JSON = stringPreferencesKey("pinned_shortcuts_json")
        val SHORTCUTS_CUSTOMIZED = booleanPreferencesKey("shortcuts_customized")
        val WEATHER_LOCATION_NAME = stringPreferencesKey("weather_location_name")
        val WEATHER_LAT_LON = stringPreferencesKey("weather_lat_lon")
        val WEATHER_USE_FAHRENHEIT = booleanPreferencesKey("weather_use_fahrenheit")
        val WEATHER_SHORTCUT_PACKAGE = stringPreferencesKey("weather_shortcut_package")
        val WEATHER_CACHE_JSON = stringPreferencesKey("weather_cache_json")
        val PREFERRED_MUSIC_PACKAGE = stringPreferencesKey("preferred_music_package")
        val HOME_SHOW_CLOCK = booleanPreferencesKey("home_show_clock")
        val HOME_SHOW_MUSIC = booleanPreferencesKey("home_show_music")
        val HOME_SHOW_CALENDAR = booleanPreferencesKey("home_show_calendar")
        val HOME_SHOW_TASKS = booleanPreferencesKey("home_show_tasks")
        val HOME_SHOW_INBOX = booleanPreferencesKey("home_show_inbox")
        val HOME_SHOW_QUOTES = booleanPreferencesKey("home_show_quotes")
        val HOME_SHOW_APP_DRAWER = booleanPreferencesKey("home_show_app_drawer")
        val HOME_SHOW_SHORTCUT_DOCK = booleanPreferencesKey("home_show_shortcut_dock")
        fun gestureKey(gesture: com.example.data.HomeGesture) =
            stringPreferencesKey("gesture_action_" + gesture.name.lowercase())
        fun gestureAppKey(gesture: com.example.data.HomeGesture) =
            stringPreferencesKey("gesture_app_" + gesture.name.lowercase())
        val HOME_DRAWER_HEIGHTS_JSON = stringPreferencesKey("home_drawer_heights_json")
        val HOSTED_WIDGET_IDS_JSON = stringPreferencesKey("hosted_widget_ids_json")
        val HOME_SECTION_ORDER_JSON = stringPreferencesKey("home_section_order_json")
        val HOME_MINIMIZED_SECTIONS_JSON = stringPreferencesKey("home_minimized_sections_json")
        val CALM_PALETTE_ENABLED = booleanPreferencesKey("calm_palette_enabled")
        val CALM_MONOCHROME_ICONS = booleanPreferencesKey("calm_monochrome_icons")
        val CALM_HIDE_UNREAD_COUNTS = booleanPreferencesKey("calm_hide_unread_counts")
        val CALM_LIGHTING_STYLE = stringPreferencesKey("calm_lighting_style")
        val CALM_GLOW_INTENSITY = stringPreferencesKey("calm_glow_intensity")
        val CALM_ANIMATION_PACE = stringPreferencesKey("calm_animation_pace")
        val CALM_BACKDROP_STYLE = stringPreferencesKey("calm_backdrop_style")
        val CALM_STARLIGHT_PARTICLES_ENABLED = booleanPreferencesKey("calm_starlight_particles_enabled")
        val CALM_ARTWORK_COLORS_ENABLED = booleanPreferencesKey("calm_artwork_colors_enabled")
        val CALM_MUSIC_VISUALS_ENABLED = booleanPreferencesKey("calm_music_visuals_enabled")
        val GAME_BOY_MODE = booleanPreferencesKey("game_boy_mode")
        val GAME_BOY_BRIGHTNESS = floatPreferencesKey("game_boy_brightness")
        val GAME_BOY_BG_COLOR = floatPreferencesKey("game_boy_bg_color")
        val GAME_BOY_INK_COLOR = floatPreferencesKey("game_boy_ink_color")
        val ALBUM_ART_COLOR = floatPreferencesKey("album_art_color")
        val CALM_TOUCH_RIPPLES_ENABLED = booleanPreferencesKey("calm_touch_ripples_enabled")
        val CALM_ACCENT_RED = floatPreferencesKey("calm_accent_red")
        val CALM_ACCENT_GREEN = floatPreferencesKey("calm_accent_green")
        val CALM_ACCENT_BLUE = floatPreferencesKey("calm_accent_blue")
        val CALM_ACCENT_CUSTOMIZED = booleanPreferencesKey("calm_accent_customized")
        val CALM_BG_RED = floatPreferencesKey("calm_bg_red")
        val CALM_BG_GREEN = floatPreferencesKey("calm_bg_green")
        val CALM_BG_BLUE = floatPreferencesKey("calm_bg_blue")
        val CALM_BG_CUSTOMIZED = booleanPreferencesKey("calm_bg_customized")
        val CALM_DRAWER_OPACITY = floatPreferencesKey("calm_drawer_opacity")
        val CALM_FX_RED = floatPreferencesKey("calm_fx_red")
        val CALM_FX_GREEN = floatPreferencesKey("calm_fx_green")
        val CALM_FX_BLUE = floatPreferencesKey("calm_fx_blue")
        val CALM_FX_CUSTOMIZED = booleanPreferencesKey("calm_fx_customized")
        val LAST_AUTO_RESTART_AT = longPreferencesKey("listener_last_auto_restart_at")
        val PRIORITY_SHIELD_ENABLED = booleanPreferencesKey("priority_shield_enabled")
        val PRIORITY_CONTACTS_JSON = stringPreferencesKey("priority_contacts_json")
        val PRIORITY_LAST_PULLED_AT = longPreferencesKey("priority_last_pulled_at")
        val PRIORITY_APP_PACKAGES_JSON = stringPreferencesKey("priority_app_packages_json")
        val PRIORITY_REPEAT_SENDER_ESCALATION = booleanPreferencesKey("priority_repeat_sender_escalation")
    }

    val sessionOpenedAtFlow: Flow<Long> = context.pulseSessionDataStore.data.map { prefs ->
        prefs[Keys.SESSION_OPENED_AT] ?: 0L
    }.distinctUntilChanged()

    val bannerDismissedFlow: Flow<Boolean> = context.pulseSessionDataStore.data.map { prefs ->
        prefs[Keys.BANNER_DISMISSED] ?: false
    }

    val localAlertsEnabledFlow: Flow<Boolean> = context.pulseSessionDataStore.data.map { prefs ->
        prefs[Keys.LOCAL_ALERTS_ENABLED] ?: false
    }

    val defaultShadeModeFlow: Flow<ShadeMode> = context.pulseSessionDataStore.data.map { prefs ->
        parseShadeMode(prefs[Keys.DEFAULT_SHADE_MODE])
    }

    val perAppShadeModesFlow: Flow<Map<String, ShadeMode>> = context.pulseSessionDataStore.data.map { prefs ->
        decodeShadeModeMap(prefs[Keys.PER_APP_SHADE_MODES])
    }

    val observedAppsFlow: Flow<Map<String, String>> = context.pulseSessionDataStore.data.map { prefs ->
        decodeStringMap(prefs[Keys.OBSERVED_APPS])
    }

    val optedOutAppsFlow: Flow<Set<String>> = context.pulseSessionDataStore.data.map { prefs ->
        decodeStringSet(prefs[Keys.OPTED_OUT_APPS])
    }

    val updateGithubRepoFlow: Flow<String> = context.pulseSessionDataStore.data.map { prefs ->
        prefs[Keys.UPDATE_GITHUB_REPO].orEmpty()
    }.distinctUntilChanged()

    val pinnedShortcutsFlow: Flow<List<String>> = context.pulseSessionDataStore.data.map { prefs ->
        decodeStringList(prefs[Keys.PINNED_SHORTCUTS_JSON])
    }.distinctUntilChanged()

    val shortcutsCustomizedFlow: Flow<Boolean> = context.pulseSessionDataStore.data.map { prefs ->
        prefs[Keys.SHORTCUTS_CUSTOMIZED] ?: false
    }.distinctUntilChanged()

    val weatherPrefsFlow: Flow<StoredWeatherPrefs> = context.pulseSessionDataStore.data.map { prefs ->
        val latLonParts = prefs[Keys.WEATHER_LAT_LON]?.split(",")
        val lat = latLonParts?.getOrNull(0)?.toDoubleOrNull()
        val lon = latLonParts?.getOrNull(1)?.toDoubleOrNull()
        val cacheJson = prefs[Keys.WEATHER_CACHE_JSON]?.let { raw ->
            runCatching { JSONObject(raw) }.getOrNull()
        }
        StoredWeatherPrefs(
            locationName = prefs[Keys.WEATHER_LOCATION_NAME].orEmpty(),
            latitude = lat,
            longitude = lon,
            useFahrenheit = prefs[Keys.WEATHER_USE_FAHRENHEIT] ?: StoredWeatherPrefs.defaultUseFahrenheit(),
            shortcutPackage = prefs[Keys.WEATHER_SHORTCUT_PACKAGE]?.takeIf { it.isNotBlank() },
            cachedTempC = cacheJson?.optDouble("tempC")?.takeIf { !it.isNaN() },
            cachedHighC = cacheJson?.optDouble("highC")?.takeIf { !it.isNaN() },
            cachedLowC = cacheJson?.optDouble("lowC")?.takeIf { !it.isNaN() },
            cachedWeatherCode = if (cacheJson?.has("code") == true) cacheJson.optInt("code") else null,
            cachedIsDay = cacheJson?.optBoolean("isDay", true) ?: true,
            cachedUpdatedAt = cacheJson?.optLong("updatedAt", 0L) ?: 0L
        )
    }.distinctUntilChanged()

    val preferredMusicPackageFlow: Flow<String?> = context.pulseSessionDataStore.data.map { prefs ->
        prefs[Keys.PREFERRED_MUSIC_PACKAGE]?.takeIf { it.isNotBlank() }
    }.distinctUntilChanged()

    val homeSectionsFlow: Flow<HomeSectionPrefs> = context.pulseSessionDataStore.data.map { prefs ->
        val rawOrder = decodeStringList(prefs[Keys.HOME_SECTION_ORDER_JSON])
        val decodedOrder = rawOrder
            .mapNotNull { name -> runCatching { HomeSectionId.valueOf(name) }.getOrNull() }
        val decodedMinimized = decodeStringSet(prefs[Keys.HOME_MINIMIZED_SECTIONS_JSON])
            .mapNotNull { name -> runCatching { HomeSectionId.valueOf(name) }.getOrNull() }
            .toSet()
        HomeSectionPrefs(
            showClock = prefs[Keys.HOME_SHOW_CLOCK] ?: true,
            showMusic = prefs[Keys.HOME_SHOW_MUSIC] ?: true,
            showCalendar = prefs[Keys.HOME_SHOW_CALENDAR] ?: true,
            showTasks = prefs[Keys.HOME_SHOW_TASKS] ?: true,
            showInbox = prefs[Keys.HOME_SHOW_INBOX] ?: true,
            showQuotes = prefs[Keys.HOME_SHOW_QUOTES] ?: true,
            showAppDrawer = prefs[Keys.HOME_SHOW_APP_DRAWER] ?: true,
            showShortcutDock = prefs[Keys.HOME_SHOW_SHORTCUT_DOCK] ?: true,
            sectionOrder = HomeSectionId.normalizeOrder(decodedOrder),
            minimizedSections = decodedMinimized,
            entryOrder = rawOrder,
            widgetIds = decodeStringList(prefs[Keys.HOSTED_WIDGET_IDS_JSON]).mapNotNull { it.toIntOrNull() }
        )
    }.distinctUntilChanged()

    val calmVisualPrefsFlow: Flow<CalmVisualPrefs> = context.pulseSessionDataStore.data.map { prefs ->
        CalmVisualPrefs(
            calmPaletteEnabled = prefs[Keys.CALM_PALETTE_ENABLED] ?: true,
            monochromeIcons = prefs[Keys.CALM_MONOCHROME_ICONS] ?: true,
            hideUnreadCounts = prefs[Keys.CALM_HIDE_UNREAD_COUNTS] ?: true,
            lightingStyle = parseEnum(prefs[Keys.CALM_LIGHTING_STYLE], CalmLightingStyle.BREATHING_SWEEP),
            glowIntensity = parseEnum(prefs[Keys.CALM_GLOW_INTENSITY], CalmGlowIntensity.BALANCED),
            animationPace = parseEnum(prefs[Keys.CALM_ANIMATION_PACE], CalmAnimationPace.SERENE),
            backdropStyle = parseEnum(prefs[Keys.CALM_BACKDROP_STYLE], CalmBackdropStyle.SOFT_AURORA),
            starlightParticlesEnabled = prefs[Keys.CALM_STARLIGHT_PARTICLES_ENABLED] ?: true,
            touchRipplesEnabled = prefs[Keys.CALM_TOUCH_RIPPLES_ENABLED] ?: true,
            accentRed = (prefs[Keys.CALM_ACCENT_RED] ?: (143f / 255f)).coerceIn(0f, 1f),
            accentGreen = (prefs[Keys.CALM_ACCENT_GREEN] ?: (168f / 255f)).coerceIn(0f, 1f),
            accentBlue = (prefs[Keys.CALM_ACCENT_BLUE] ?: (184f / 255f)).coerceIn(0f, 1f),
            customAccentEnabled = prefs[Keys.CALM_ACCENT_CUSTOMIZED] ?: false,
            backgroundRed = (prefs[Keys.CALM_BG_RED] ?: 0f).coerceIn(0f, 1f),
            backgroundGreen = (prefs[Keys.CALM_BG_GREEN] ?: 0f).coerceIn(0f, 1f),
            backgroundBlue = (prefs[Keys.CALM_BG_BLUE] ?: 0f).coerceIn(0f, 1f),
            customBackgroundEnabled = prefs[Keys.CALM_BG_CUSTOMIZED] ?: false,
            drawerOpacity = (prefs[Keys.CALM_DRAWER_OPACITY] ?: 1f).coerceIn(0.1f, 1f),
            effectRed = (prefs[Keys.CALM_FX_RED] ?: (143f / 255f)).coerceIn(0f, 1f),
            effectGreen = (prefs[Keys.CALM_FX_GREEN] ?: (168f / 255f)).coerceIn(0f, 1f),
            effectBlue = (prefs[Keys.CALM_FX_BLUE] ?: (184f / 255f)).coerceIn(0f, 1f),
            customEffectColorEnabled = prefs[Keys.CALM_FX_CUSTOMIZED] ?: false,
            artworkColorsEnabled = prefs[Keys.CALM_ARTWORK_COLORS_ENABLED] ?: true,
            musicVisualsEnabled = prefs[Keys.CALM_MUSIC_VISUALS_ENABLED] ?: true,
            gameBoyMode = prefs[Keys.GAME_BOY_MODE] ?: false,
            gameBoyBrightness = (prefs[Keys.GAME_BOY_BRIGHTNESS] ?: 0.65f).coerceIn(0.3f, 1f),
            gameBoyBgColor = (prefs[Keys.GAME_BOY_BG_COLOR] ?: -1f).coerceIn(-1f, 1f),
            gameBoyInkColor = (prefs[Keys.GAME_BOY_INK_COLOR] ?: -1f).coerceIn(-1f, 1f),
            albumArtColor = (prefs[Keys.ALBUM_ART_COLOR] ?: 0f).coerceIn(0f, 1f)
        )
    }.distinctUntilChanged()

    val priorityShieldPrefsFlow: Flow<PriorityShieldPrefs> = context.pulseSessionDataStore.data.map { prefs ->
        PriorityShieldPrefs(
            enabled = prefs[Keys.PRIORITY_SHIELD_ENABLED] ?: true,
            contacts = decodePriorityContacts(prefs[Keys.PRIORITY_CONTACTS_JSON]),
            lastPulledAtMillis = prefs[Keys.PRIORITY_LAST_PULLED_AT] ?: 0L,
            priorityAppPackages = decodeStringSet(prefs[Keys.PRIORITY_APP_PACKAGES_JSON]),
            repeatSenderEscalation = prefs[Keys.PRIORITY_REPEAT_SENDER_ESCALATION] ?: false
        )
    }.distinctUntilChanged()

    suspend fun getPriorityShieldPrefs(): PriorityShieldPrefs = priorityShieldPrefsFlow.first()

    suspend fun setPriorityShieldEnabled(enabled: Boolean) {
        context.pulseSessionDataStore.edit { prefs ->
            prefs[Keys.PRIORITY_SHIELD_ENABLED] = enabled
        }
    }

    suspend fun setRepeatSenderEscalation(enabled: Boolean) {
        context.pulseSessionDataStore.edit { prefs ->
            prefs[Keys.PRIORITY_REPEAT_SENDER_ESCALATION] = enabled
        }
    }

    suspend fun addPriorityContact(
        channel: PriorityChannel,
        query: String,
        label: String = ""
    ): PriorityContact? {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return null
        val cleanLabel = label.trim()
        val queryDigits = if (channel == PriorityChannel.MESSAGES && PriorityShieldPolicy.isPhoneLikeQuery(cleanQuery)) {
            PriorityShieldPolicy.normalizePhoneDigits(cleanQuery)
        } else {
            ""
        }
        var created: PriorityContact? = null
        context.pulseSessionDataStore.edit { prefs ->
            val existing = decodePriorityContacts(prefs[Keys.PRIORITY_CONTACTS_JSON]).toMutableList()
            val duplicateIdx = existing.indexOfFirst { saved ->
                if (saved.channel != channel) return@indexOfFirst false
                if (saved.query.equals(cleanQuery, ignoreCase = true)) return@indexOfFirst true
                if (queryDigits.length >= 7 && PriorityShieldPolicy.isPhoneLikeQuery(saved.query)) {
                    PriorityShieldPolicy.normalizePhoneDigits(saved.query) == queryDigits
                } else {
                    false
                }
            }
            if (duplicateIdx >= 0) {
                val existingEntry = existing[duplicateIdx]
                if (cleanLabel.isNotEmpty() && existingEntry.label.isBlank()) {
                    val enriched = existingEntry.copy(label = cleanLabel)
                    existing[duplicateIdx] = enriched
                    prefs[Keys.PRIORITY_CONTACTS_JSON] = encodePriorityContacts(existing)
                    created = enriched
                } else {
                    created = existingEntry
                }
            } else {
                val entry = PriorityContact(
                    id = UUID.randomUUID().toString(),
                    channel = channel,
                    query = cleanQuery,
                    label = cleanLabel
                )
                existing.add(0, entry)
                prefs[Keys.PRIORITY_CONTACTS_JSON] = encodePriorityContacts(existing)
                created = entry
            }
        }
        return created
    }

    suspend fun removePriorityContact(contactId: String) {
        context.pulseSessionDataStore.edit { prefs ->
            val existing = decodePriorityContacts(prefs[Keys.PRIORITY_CONTACTS_JSON])
            val updated = existing.filterNot { it.id == contactId }
            prefs[Keys.PRIORITY_CONTACTS_JSON] = encodePriorityContacts(updated)
        }
    }

    suspend fun markMessagesPulled(timestampMillis: Long = System.currentTimeMillis()): Long {
        var applied = timestampMillis
        context.pulseSessionDataStore.edit { prefs ->
            val current = prefs[Keys.PRIORITY_LAST_PULLED_AT] ?: 0L
            applied = maxOf(current, timestampMillis)
            prefs[Keys.PRIORITY_LAST_PULLED_AT] = applied
        }
        return applied
    }

    suspend fun setAppPriority(packageName: String, isPriority: Boolean) {
        val cleanPkg = packageName.trim()
        if (cleanPkg.isEmpty()) return
        context.pulseSessionDataStore.edit { prefs ->
            val current = decodeStringSet(prefs[Keys.PRIORITY_APP_PACKAGES_JSON]).toMutableSet()
            if (isPriority) {
                current.add(cleanPkg)
                // If this app was previously blocked, switch its shade mode out of BLOCKED so it comes through cleanly
                val modes = decodeShadeModeMap(prefs[Keys.PER_APP_SHADE_MODES]).toMutableMap()
                if (modes[cleanPkg] == ShadeMode.BLOCKED) {
                    modes[cleanPkg] = ShadeMode.NEPHO_ALERT
                    prefs[Keys.PER_APP_SHADE_MODES] = encodeShadeModeMap(modes)
                }
            } else {
                current.remove(cleanPkg)
            }
            prefs[Keys.PRIORITY_APP_PACKAGES_JSON] = encodeStringSet(current)
        }
    }

    suspend fun setHomeSections(sections: HomeSectionPrefs) {
        val normalizedKeys = sections.normalizedEntries.map { it.key }
        context.pulseSessionDataStore.edit { prefs ->
            prefs[Keys.HOME_SHOW_CLOCK] = sections.showClock
            prefs[Keys.HOME_SHOW_MUSIC] = sections.showMusic
            prefs[Keys.HOME_SHOW_CALENDAR] = sections.showCalendar
            prefs[Keys.HOME_SHOW_TASKS] = sections.showTasks
            prefs[Keys.HOME_SHOW_INBOX] = sections.showInbox
            prefs[Keys.HOME_SHOW_QUOTES] = sections.showQuotes
            prefs[Keys.HOME_SHOW_APP_DRAWER] = sections.showAppDrawer
            prefs[Keys.HOME_SHOW_SHORTCUT_DOCK] = sections.showShortcutDock
            prefs[Keys.HOME_SECTION_ORDER_JSON] = encodeStringList(normalizedKeys)
            prefs[Keys.HOME_MINIMIZED_SECTIONS_JSON] = encodeStringSet(sections.minimizedSections.map { it.name }.toSet())
        }
    }

    suspend fun setCalmVisualPrefs(calmPrefs: CalmVisualPrefs) {
        context.pulseSessionDataStore.edit { prefs ->
            prefs[Keys.CALM_PALETTE_ENABLED] = calmPrefs.calmPaletteEnabled
            prefs[Keys.CALM_MONOCHROME_ICONS] = calmPrefs.monochromeIcons
            prefs[Keys.CALM_HIDE_UNREAD_COUNTS] = calmPrefs.hideUnreadCounts
            prefs[Keys.CALM_LIGHTING_STYLE] = calmPrefs.lightingStyle.name
            prefs[Keys.CALM_GLOW_INTENSITY] = calmPrefs.glowIntensity.name
            prefs[Keys.CALM_ANIMATION_PACE] = calmPrefs.animationPace.name
            prefs[Keys.CALM_BACKDROP_STYLE] = calmPrefs.backdropStyle.name
            prefs[Keys.CALM_STARLIGHT_PARTICLES_ENABLED] = calmPrefs.starlightParticlesEnabled
            prefs[Keys.CALM_TOUCH_RIPPLES_ENABLED] = calmPrefs.touchRipplesEnabled
            prefs[Keys.CALM_ACCENT_RED] = calmPrefs.accentRed.coerceIn(0f, 1f)
            prefs[Keys.CALM_ACCENT_GREEN] = calmPrefs.accentGreen.coerceIn(0f, 1f)
            prefs[Keys.CALM_ACCENT_BLUE] = calmPrefs.accentBlue.coerceIn(0f, 1f)
            prefs[Keys.CALM_ACCENT_CUSTOMIZED] = calmPrefs.customAccentEnabled
            prefs[Keys.CALM_BG_RED] = calmPrefs.backgroundRed.coerceIn(0f, 1f)
            prefs[Keys.CALM_BG_GREEN] = calmPrefs.backgroundGreen.coerceIn(0f, 1f)
            prefs[Keys.CALM_BG_BLUE] = calmPrefs.backgroundBlue.coerceIn(0f, 1f)
            prefs[Keys.CALM_BG_CUSTOMIZED] = calmPrefs.customBackgroundEnabled
            prefs[Keys.CALM_DRAWER_OPACITY] = calmPrefs.drawerOpacity.coerceIn(0.1f, 1f)
            prefs[Keys.CALM_FX_RED] = calmPrefs.effectRed.coerceIn(0f, 1f)
            prefs[Keys.CALM_FX_GREEN] = calmPrefs.effectGreen.coerceIn(0f, 1f)
            prefs[Keys.CALM_FX_BLUE] = calmPrefs.effectBlue.coerceIn(0f, 1f)
            prefs[Keys.CALM_FX_CUSTOMIZED] = calmPrefs.customEffectColorEnabled
            prefs[Keys.CALM_ARTWORK_COLORS_ENABLED] = calmPrefs.artworkColorsEnabled
            prefs[Keys.CALM_MUSIC_VISUALS_ENABLED] = calmPrefs.musicVisualsEnabled
            prefs[Keys.GAME_BOY_MODE] = calmPrefs.gameBoyMode
            prefs[Keys.GAME_BOY_BRIGHTNESS] = calmPrefs.gameBoyBrightness.coerceIn(0.3f, 1f)
            prefs[Keys.GAME_BOY_BG_COLOR] = calmPrefs.gameBoyBgColor.coerceIn(-1f, 1f)
            prefs[Keys.GAME_BOY_INK_COLOR] = calmPrefs.gameBoyInkColor.coerceIn(-1f, 1f)
            prefs[Keys.ALBUM_ART_COLOR] = calmPrefs.albumArtColor.coerceIn(0f, 1f)
        }
    }

    suspend fun ensureSessionOpenedAt(): Long {
        val current = context.pulseSessionDataStore.data.first()[Keys.SESSION_OPENED_AT]
        if (current != null && current > 0L) {
            return current
        }
        val now = System.currentTimeMillis()
        context.pulseSessionDataStore.edit { prefs ->
            prefs[Keys.SESSION_OPENED_AT] = now
        }
        return now
    }

    suspend fun resetSessionOpenedAt(now: Long = System.currentTimeMillis()): Long {
        context.pulseSessionDataStore.edit { prefs ->
            prefs[Keys.SESSION_OPENED_AT] = now
        }
        return now
    }

    suspend fun getLastAutoRestartAtMillis(): Long {
        return context.pulseSessionDataStore.data.first()[Keys.LAST_AUTO_RESTART_AT] ?: 0L
    }

    suspend fun setLastAutoRestartAtMillis(timestampMillis: Long) {
        context.pulseSessionDataStore.edit { prefs ->
            prefs[Keys.LAST_AUTO_RESTART_AT] = timestampMillis
        }
    }

    suspend fun setBannerDismissed(dismissed: Boolean) {
        context.pulseSessionDataStore.edit { prefs ->
            prefs[Keys.BANNER_DISMISSED] = dismissed
        }
    }

    suspend fun setLocalAlertsEnabled(enabled: Boolean) {
        context.pulseSessionDataStore.edit { prefs ->
            prefs[Keys.LOCAL_ALERTS_ENABLED] = enabled
        }
    }

    suspend fun setDefaultShadeMode(mode: ShadeMode) {
        context.pulseSessionDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_SHADE_MODE] = mode.name
        }
    }

    suspend fun setAppShadeMode(packageName: String, mode: ShadeMode) {
        context.pulseSessionDataStore.edit { prefs ->
            val current = decodeShadeModeMap(prefs[Keys.PER_APP_SHADE_MODES]).toMutableMap()
            current[packageName] = mode
            prefs[Keys.PER_APP_SHADE_MODES] = encodeShadeModeMap(current)
            if (mode == ShadeMode.BLOCKED) {
                val priorityApps = decodeStringSet(prefs[Keys.PRIORITY_APP_PACKAGES_JSON]).toMutableSet()
                if (priorityApps.remove(packageName)) {
                    prefs[Keys.PRIORITY_APP_PACKAGES_JSON] = encodeStringSet(priorityApps)
                }
            }
        }
    }

    suspend fun setAppOptedIn(packageName: String, optedIn: Boolean) {
        context.pulseSessionDataStore.edit { prefs ->
            val current = decodeStringSet(prefs[Keys.OPTED_OUT_APPS]).toMutableSet()
            if (optedIn) {
                current.remove(packageName)
            } else {
                current.add(packageName)
            }
            prefs[Keys.OPTED_OUT_APPS] = encodeStringSet(current)
        }
    }

    suspend fun isAppOptedIn(packageName: String): Boolean {
        val prefs = context.pulseSessionDataStore.data.first()
        val optedOut = decodeStringSet(prefs[Keys.OPTED_OUT_APPS])
        return packageName !in optedOut
    }

    suspend fun recordObservedApp(packageName: String, appLabel: String) {
        if (packageName.isBlank() || appLabel.isBlank()) return
        context.pulseSessionDataStore.edit { prefs ->
            val current = decodeStringMap(prefs[Keys.OBSERVED_APPS]).toMutableMap()
            if (current[packageName] != appLabel) {
                current[packageName] = appLabel
                prefs[Keys.OBSERVED_APPS] = encodeStringMap(current)
            }
        }
    }

    suspend fun getEffectiveShadeMode(packageName: String): ShadeMode {
        val prefs = context.pulseSessionDataStore.data.first()
        val perApp = decodeShadeModeMap(prefs[Keys.PER_APP_SHADE_MODES])
        return perApp[packageName] ?: parseShadeMode(prefs[Keys.DEFAULT_SHADE_MODE])
    }

    suspend fun setUpdateGithubRepo(repoSlug: String) {
        context.pulseSessionDataStore.edit { prefs ->
            prefs[Keys.UPDATE_GITHUB_REPO] = repoSlug.trim()
        }
    }

    val gesturePrefsFlow: Flow<com.example.data.GesturePrefs> = context.pulseSessionDataStore.data.map { prefs ->
        var result = com.example.data.GesturePrefs()
        for (gesture in com.example.data.HomeGesture.values()) {
            val action = prefs[Keys.gestureKey(gesture)]?.let { name ->
                com.example.data.GestureAction.values().firstOrNull { it.name == name }
            } ?: continue
            result = result.with(gesture, action)
        }
        for (gesture in com.example.data.HomeGesture.values()) {
            prefs[Keys.gestureAppKey(gesture)]?.let { result = result.withPackage(gesture, it) }
        }
        result
    }

    suspend fun setGestureAction(
        gesture: com.example.data.HomeGesture,
        action: com.example.data.GestureAction,
        packageName: String? = null
    ) {
        context.pulseSessionDataStore.edit { prefs ->
            prefs[Keys.gestureKey(gesture)] = action.name
            if (packageName != null) prefs[Keys.gestureAppKey(gesture)] = packageName
        }
    }

    val drawerHeightsFlow: Flow<Map<String, Float>> = context.pulseSessionDataStore.data.map { prefs ->
        runCatching {
            val obj = JSONObject(prefs[Keys.HOME_DRAWER_HEIGHTS_JSON] ?: "{}")
            obj.keys().asSequence().associateWith { obj.getDouble(it).toFloat() }
        }.getOrDefault(emptyMap())
    }

    suspend fun setDrawerHeight(key: String, heightDp: Float?) {
        context.pulseSessionDataStore.edit { prefs ->
            val obj = runCatching { JSONObject(prefs[Keys.HOME_DRAWER_HEIGHTS_JSON] ?: "{}") }
                .getOrDefault(JSONObject())
            if (heightDp == null) obj.remove(key) else obj.put(key, heightDp.toDouble())
            prefs[Keys.HOME_DRAWER_HEIGHTS_JSON] = obj.toString()
        }
    }

    val hostedWidgetIdsFlow: Flow<List<Int>> = context.pulseSessionDataStore.data.map { prefs ->
        decodeStringList(prefs[Keys.HOSTED_WIDGET_IDS_JSON]).mapNotNull { it.toIntOrNull() }
    }

    suspend fun removeHostedWidgetId(id: Int) {
        context.pulseSessionDataStore.edit { prefs ->
            val current = decodeStringList(prefs[Keys.HOSTED_WIDGET_IDS_JSON])
            prefs[Keys.HOSTED_WIDGET_IDS_JSON] = encodeStringList(current - id.toString())
        }
    }

    suspend fun setPinnedShortcuts(packages: List<String>, markCustomized: Boolean = true) {
        val cleaned = packages.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        context.pulseSessionDataStore.edit { prefs ->
            prefs[Keys.PINNED_SHORTCUTS_JSON] = encodeStringList(cleaned)
            if (markCustomized) {
                prefs[Keys.SHORTCUTS_CUSTOMIZED] = true
            }
        }
    }

    suspend fun setWeatherLocation(name: String, latitude: Double, longitude: Double) {
        context.pulseSessionDataStore.edit { prefs ->
            prefs[Keys.WEATHER_LOCATION_NAME] = name.trim()
            prefs[Keys.WEATHER_LAT_LON] = "$latitude,$longitude"
        }
    }

    suspend fun setWeatherUseFahrenheit(useFahrenheit: Boolean) {
        context.pulseSessionDataStore.edit { prefs ->
            prefs[Keys.WEATHER_USE_FAHRENHEIT] = useFahrenheit
        }
    }

    suspend fun setWeatherShortcutPackage(packageName: String?) {
        context.pulseSessionDataStore.edit { prefs ->
            if (packageName.isNullOrBlank()) {
                prefs.remove(Keys.WEATHER_SHORTCUT_PACKAGE)
            } else {
                prefs[Keys.WEATHER_SHORTCUT_PACKAGE] = packageName.trim()
            }
        }
    }

    suspend fun setPreferredMusicPackage(packageName: String?) {
        context.pulseSessionDataStore.edit { prefs ->
            if (packageName.isNullOrBlank()) {
                prefs.remove(Keys.PREFERRED_MUSIC_PACKAGE)
            } else {
                prefs[Keys.PREFERRED_MUSIC_PACKAGE] = packageName.trim()
            }
        }
    }

    suspend fun saveWeatherSnapshot(
        tempC: Double,
        highC: Double?,
        lowC: Double?,
        weatherCode: Int,
        isDay: Boolean,
        updatedAt: Long = System.currentTimeMillis()
    ) {
        val json = JSONObject().apply {
            put("tempC", tempC)
            if (highC != null) put("highC", highC)
            if (lowC != null) put("lowC", lowC)
            put("code", weatherCode)
            put("isDay", isDay)
            put("updatedAt", updatedAt)
        }
        context.pulseSessionDataStore.edit { prefs ->
            prefs[Keys.WEATHER_CACHE_JSON] = json.toString()
        }
    }

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, fallback: T): T {
        if (raw.isNullOrBlank()) return fallback
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }

    private fun parseShadeMode(raw: String?): ShadeMode {
        return raw?.let { runCatching { ShadeMode.valueOf(it) }.getOrNull() } ?: ShadeMode.SILENT
    }

    private fun encodeShadeModeMap(map: Map<String, ShadeMode>): String {
        val json = JSONObject()
        map.forEach { (pkg, mode) -> json.put(pkg, mode.name) }
        return json.toString()
    }

    private fun decodeShadeModeMap(raw: String?): Map<String, ShadeMode> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val json = JSONObject(raw)
            val result = LinkedHashMap<String, ShadeMode>()
            val keys = json.keys()
            while (keys.hasNext()) {
                val pkg = keys.next()
                result[pkg] = parseShadeMode(json.optString(pkg))
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun encodeStringMap(map: Map<String, String>): String {
        val json = JSONObject()
        map.forEach { (k, v) -> json.put(k, v) }
        return json.toString()
    }

    private fun decodeStringMap(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val json = JSONObject(raw)
            val result = LinkedHashMap<String, String>()
            val keys = json.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = json.optString(k)
                if (v.isNotBlank()) result[k] = v
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun encodeStringSet(items: Set<String>): String {
        val array = org.json.JSONArray()
        items.forEach { array.put(it) }
        return array.toString()
    }

    private fun decodeStringSet(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return try {
            val array = org.json.JSONArray(raw)
            val result = LinkedHashSet<String>()
            for (i in 0 until array.length()) {
                val value = array.optString(i)
                if (value.isNotBlank()) result.add(value)
            }
            result
        } catch (_: Exception) {
            emptySet()
        }
    }

    private fun encodeStringList(items: List<String>): String {
        val array = org.json.JSONArray()
        items.forEach { array.put(it) }
        return array.toString()
    }

    private fun decodeStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = org.json.JSONArray(raw)
            val result = ArrayList<String>(array.length())
            for (i in 0 until array.length()) {
                val value = array.optString(i)
                if (value.isNotBlank()) result.add(value)
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodePriorityContacts(contacts: List<PriorityContact>): String {
        val array = org.json.JSONArray()
        contacts.forEach { contact ->
            array.put(
                JSONObject().apply {
                    put("id", contact.id)
                    put("channel", contact.channel.name)
                    put("query", contact.query)
                    if (contact.label.isNotBlank()) put("label", contact.label)
                }
            )
        }
        return array.toString()
    }

    private fun decodePriorityContacts(raw: String?): List<PriorityContact> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = org.json.JSONArray(raw)
            val result = ArrayList<PriorityContact>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { UUID.randomUUID().toString() }
                val channel = runCatching {
                    PriorityChannel.valueOf(obj.optString("channel"))
                }.getOrNull() ?: continue
                val query = obj.optString("query").trim()
                if (query.isEmpty()) continue
                val label = obj.optString("label").trim()
                result.add(PriorityContact(id = id, channel = channel, query = query, label = label))
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }
}
