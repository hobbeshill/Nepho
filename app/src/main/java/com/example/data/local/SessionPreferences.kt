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

/** Optional low-frequency noise or synthesized nature texture layered beneath ambient pads. */
enum class AmbientNoiseType {
    OFF,
    BROWN,
    PINK,
    RAIN,
    OCEAN,
    WIND,
    WHITE
}

/** Continuous ambient soundscape settings for one playback profile. */
data class AmbientSoundSettings(
    val padsEnabled: Boolean = true,
    val padVolume: Float = 1f,
    val noiseType: AmbientNoiseType = AmbientNoiseType.BROWN,
    val octaveShift: Int = 0,
    val noiseOctaveShift: Int = 0,
    val noiseVolume: Float = 1f,
    val muted: Boolean = false,
    val padOctaveShift: Int = 0,
    val touchOctaveShift: Int = 0,
    val touchVolume: Float = 1f,
    val bowlsEnabled: Boolean = false,
    val bowlVolume: Float = 1f
) {
    val frequencyMultiplier: Float
        get() = 2f.pow(octaveShift.coerceIn(-2, 2))

    /** Pads start one octave below the original voicing; follow the all-sound octave plus their own shift. */
    val tonalFrequencyMultiplier: Float
        get() = 0.5f * frequencyMultiplier * 2f.pow(padOctaveShift.coerceIn(-2, 2))

    /** Touch tones and touch chords follow the all-sound octave plus their own shift. */
    val touchFrequencyMultiplier: Float
        get() = 0.5f * frequencyMultiplier * 2f.pow(touchOctaveShift.coerceIn(-2, 2))

    /** Touch sound level scaling, clamped to the slider's 0–200% range. */
    val touchGain: Float
        get() = touchVolume.coerceIn(0f, 2f)

    /** Noise spectrum follows the all-sound octave plus its own extra shift. */
    val noiseFrequencyMultiplier: Float
        get() = frequencyMultiplier * 2f.pow(noiseOctaveShift.coerceIn(-2, 2))

    /** Noise level scaling, clamped to the slider's 0–200% range. */
    val noiseGain: Float
        get() = noiseVolume.coerceIn(0f, 2f)

    /** Singing-bowl level scaling, clamped to the slider's 0–200% range. */
    val bowlGain: Float
        get() = bowlVolume.coerceIn(0f, 2f)

    /** Pad level scaling, clamped to the slider's 0–200% range. */
    val padGain: Float
        get() = padVolume.coerceIn(0f, 2f)

    /** True when this mode produces any continuous sound at all. */
    val isAudible: Boolean
        get() = !muted &&
            ((padsEnabled && padGain > 0f) ||
                (noiseType != AmbientNoiseType.OFF && noiseGain > 0f) ||
                (bowlsEnabled && bowlGain > 0f))
}

/** One-tap soundscape recipes tuned for a quiet home screen. */
enum class AmbientPreset(
    val forSleep: Boolean,
    private val padsEnabled: Boolean,
    private val padVolume: Float,
    private val noiseType: AmbientNoiseType,
    private val noiseVolume: Float,
    private val octaveShift: Int,
    private val bowlsEnabled: Boolean,
    private val bowlVolume: Float
) {
    DEEP_SLEEP(true, true, 0.55f, AmbientNoiseType.BROWN, 1.1f, -1, false, 1f),
    RAINY_NIGHT(true, true, 0.35f, AmbientNoiseType.RAIN, 1.2f, 0, false, 1f),
    OCEAN_DRIFT(true, true, 0.45f, AmbientNoiseType.OCEAN, 1.2f, -1, false, 1f),
    FOREST_WIND(true, true, 0.4f, AmbientNoiseType.WIND, 1.1f, 0, false, 1f),
    SOFT_STATIC(true, false, 1f, AmbientNoiseType.PINK, 1f, 0, false, 1f),
    SINGING_BOWLS(false, true, 0.7f, AmbientNoiseType.OFF, 1f, 0, true, 1.2f),
    CALM_SHORE(false, true, 0.6f, AmbientNoiseType.OCEAN, 0.9f, 0, true, 0.7f),
    MOUNTAIN_AIR(false, true, 0.8f, AmbientNoiseType.WIND, 0.8f, 0, true, 0.8f),
    GENTLE_RAIN(false, true, 0.5f, AmbientNoiseType.RAIN, 0.9f, 0, true, 0.6f),
    PURE_STILLNESS(false, true, 1f, AmbientNoiseType.OFF, 1f, 0, false, 1f);

    /** Applies this recipe while keeping the user's mute state and touch-sound settings. */
    fun applyTo(settings: AmbientSoundSettings): AmbientSoundSettings = settings.copy(
        padsEnabled = padsEnabled,
        padVolume = padVolume,
        noiseType = noiseType,
        noiseVolume = noiseVolume,
        octaveShift = octaveShift,
        noiseOctaveShift = 0,
        padOctaveShift = 0,
        bowlsEnabled = bowlsEnabled,
        bowlVolume = bowlVolume
    )

    /** True while the recipe-controlled settings still equal this preset. */
    fun matches(settings: AmbientSoundSettings): Boolean {
        val applied = applyTo(settings)
        return applied.padsEnabled == settings.padsEnabled &&
            applied.padVolume == settings.padVolume &&
            applied.noiseType == settings.noiseType &&
            applied.noiseVolume == settings.noiseVolume &&
            applied.octaveShift == settings.octaveShift &&
            applied.noiseOctaveShift == settings.noiseOctaveShift &&
            applied.padOctaveShift == settings.padOctaveShift &&
            applied.bowlsEnabled == settings.bowlsEnabled &&
            applied.bowlVolume == settings.bowlVolume
    }

    companion object {
        fun forMode(sleep: Boolean): List<AmbientPreset> = entries.filter { it.forSleep == sleep }
    }
}

/** Per-screen ambient soundscape preferences. */
data class CalmSoundPrefs(
    val home: AmbientSoundSettings = AmbientSoundSettings(),
    val meditation: AmbientSoundSettings = AmbientSoundSettings()
)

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
    val touchSoundsEnabled: Boolean = true,
    val accentRed: Float = 143f / 255f,
    val accentGreen: Float = 168f / 255f,
    val accentBlue: Float = 184f / 255f,
    val customAccentEnabled: Boolean = false,
    val artworkColorsEnabled: Boolean = true,
    val musicVisualsEnabled: Boolean = true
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
    val minimizedSections: Set<HomeSectionId> = emptySet()
) {
    val normalizedOrder: List<HomeSectionId>
        get() = HomeSectionId.normalizeOrder(sectionOrder)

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

    fun moveSection(id: HomeSectionId, delta: Int): HomeSectionPrefs {
        val list = normalizedOrder.toMutableList()
        val index = list.indexOf(id)
        if (index < 0) return this
        val target = (index + delta).coerceIn(0, list.lastIndex)
        if (target == index) return this
        list.removeAt(index)
        list.add(target, id)
        return copy(sectionOrder = list)
    }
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
        val CALM_TOUCH_RIPPLES_ENABLED = booleanPreferencesKey("calm_touch_ripples_enabled")
        val CALM_TOUCH_SOUNDS_ENABLED = booleanPreferencesKey("calm_touch_sounds_enabled")
        val CALM_ACCENT_RED = floatPreferencesKey("calm_accent_red")
        val CALM_ACCENT_GREEN = floatPreferencesKey("calm_accent_green")
        val CALM_ACCENT_BLUE = floatPreferencesKey("calm_accent_blue")
        val CALM_ACCENT_CUSTOMIZED = booleanPreferencesKey("calm_accent_customized")
        val CALM_SOUND_HOME_PADS_ENABLED = booleanPreferencesKey("calm_sound_home_pads_enabled")
        val CALM_SOUND_HOME_PAD_VOLUME = floatPreferencesKey("calm_sound_home_pad_volume")
        val CALM_SOUND_HOME_NOISE_TYPE = stringPreferencesKey("calm_sound_home_noise_type")
        val CALM_SOUND_HOME_PAD_REGISTER = stringPreferencesKey("calm_sound_home_pad_register")
        val CALM_SOUND_HOME_OCTAVE = intPreferencesKey("calm_sound_home_octave")
        val CALM_SOUND_HOME_NOISE_OCTAVE = intPreferencesKey("calm_sound_home_noise_octave")
        val CALM_SOUND_HOME_PAD_OCTAVE = intPreferencesKey("calm_sound_home_pad_octave")
        val CALM_SOUND_HOME_TOUCH_OCTAVE = intPreferencesKey("calm_sound_home_touch_octave")
        val CALM_SOUND_HOME_TOUCH_VOLUME = floatPreferencesKey("calm_sound_home_touch_volume")
        val CALM_SOUND_HOME_NOISE_VOLUME = floatPreferencesKey("calm_sound_home_noise_volume")
        val CALM_SOUND_HOME_MUTED = booleanPreferencesKey("calm_sound_home_muted")
        val CALM_SOUND_HOME_BOWLS_ENABLED = booleanPreferencesKey("calm_sound_home_bowls_enabled")
        val CALM_SOUND_HOME_BOWL_VOLUME = floatPreferencesKey("calm_sound_home_bowl_volume")
        val CALM_SOUND_MEDITATION_PADS_ENABLED = booleanPreferencesKey("calm_sound_meditation_pads_enabled")
        val CALM_SOUND_MEDITATION_PAD_VOLUME = floatPreferencesKey("calm_sound_meditation_pad_volume")
        val CALM_SOUND_MEDITATION_NOISE_TYPE = stringPreferencesKey("calm_sound_meditation_noise_type")
        val CALM_SOUND_MEDITATION_PAD_REGISTER = stringPreferencesKey("calm_sound_meditation_pad_register")
        val CALM_SOUND_MEDITATION_OCTAVE = intPreferencesKey("calm_sound_meditation_octave")
        val CALM_SOUND_MEDITATION_NOISE_OCTAVE = intPreferencesKey("calm_sound_meditation_noise_octave")
        val CALM_SOUND_MEDITATION_PAD_OCTAVE = intPreferencesKey("calm_sound_meditation_pad_octave")
        val CALM_SOUND_MEDITATION_TOUCH_OCTAVE = intPreferencesKey("calm_sound_meditation_touch_octave")
        val CALM_SOUND_MEDITATION_TOUCH_VOLUME = floatPreferencesKey("calm_sound_meditation_touch_volume")
        val CALM_SOUND_MEDITATION_NOISE_VOLUME = floatPreferencesKey("calm_sound_meditation_noise_volume")
        val CALM_SOUND_MEDITATION_MUTED = booleanPreferencesKey("calm_sound_meditation_muted")
        val CALM_SOUND_MEDITATION_BOWLS_ENABLED = booleanPreferencesKey("calm_sound_meditation_bowls_enabled")
        val CALM_SOUND_MEDITATION_BOWL_VOLUME = floatPreferencesKey("calm_sound_meditation_bowl_volume")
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
        val decodedOrder = decodeStringList(prefs[Keys.HOME_SECTION_ORDER_JSON])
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
            minimizedSections = decodedMinimized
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
            touchSoundsEnabled = prefs[Keys.CALM_TOUCH_SOUNDS_ENABLED] ?: true,
            accentRed = (prefs[Keys.CALM_ACCENT_RED] ?: (143f / 255f)).coerceIn(0f, 1f),
            accentGreen = (prefs[Keys.CALM_ACCENT_GREEN] ?: (168f / 255f)).coerceIn(0f, 1f),
            accentBlue = (prefs[Keys.CALM_ACCENT_BLUE] ?: (184f / 255f)).coerceIn(0f, 1f),
            customAccentEnabled = prefs[Keys.CALM_ACCENT_CUSTOMIZED] ?: false,
            artworkColorsEnabled = prefs[Keys.CALM_ARTWORK_COLORS_ENABLED] ?: true,
            musicVisualsEnabled = prefs[Keys.CALM_MUSIC_VISUALS_ENABLED] ?: true
        )
    }.distinctUntilChanged()

    val calmSoundPrefsFlow: Flow<CalmSoundPrefs> = context.pulseSessionDataStore.data.map { prefs ->
        CalmSoundPrefs(
            home = AmbientSoundSettings(
                padsEnabled = prefs[Keys.CALM_SOUND_HOME_PADS_ENABLED] ?: true,
                padVolume = (prefs[Keys.CALM_SOUND_HOME_PAD_VOLUME] ?: 1f).coerceIn(0f, 2f),
                noiseType = parseEnum(prefs[Keys.CALM_SOUND_HOME_NOISE_TYPE], AmbientNoiseType.BROWN),
                octaveShift = (prefs[Keys.CALM_SOUND_HOME_OCTAVE]
                    ?: legacyOctave(prefs[Keys.CALM_SOUND_HOME_PAD_REGISTER])).coerceIn(-2, 2),
                noiseOctaveShift = (prefs[Keys.CALM_SOUND_HOME_NOISE_OCTAVE] ?: 0).coerceIn(-2, 2),
                noiseVolume = (prefs[Keys.CALM_SOUND_HOME_NOISE_VOLUME] ?: 1f).coerceIn(0f, 2f),
                muted = prefs[Keys.CALM_SOUND_HOME_MUTED] ?: false,
                padOctaveShift = (prefs[Keys.CALM_SOUND_HOME_PAD_OCTAVE] ?: 0).coerceIn(-2, 2),
                touchOctaveShift = (prefs[Keys.CALM_SOUND_HOME_TOUCH_OCTAVE] ?: 0).coerceIn(-2, 2),
                touchVolume = (prefs[Keys.CALM_SOUND_HOME_TOUCH_VOLUME] ?: 1f).coerceIn(0f, 2f),
                bowlsEnabled = prefs[Keys.CALM_SOUND_HOME_BOWLS_ENABLED] ?: false,
                bowlVolume = (prefs[Keys.CALM_SOUND_HOME_BOWL_VOLUME] ?: 1f).coerceIn(0f, 2f)
            ),
            meditation = AmbientSoundSettings(
                padsEnabled = prefs[Keys.CALM_SOUND_MEDITATION_PADS_ENABLED] ?: true,
                padVolume = (prefs[Keys.CALM_SOUND_MEDITATION_PAD_VOLUME] ?: 1f).coerceIn(0f, 2f),
                noiseType = parseEnum(prefs[Keys.CALM_SOUND_MEDITATION_NOISE_TYPE], AmbientNoiseType.BROWN),
                octaveShift = (prefs[Keys.CALM_SOUND_MEDITATION_OCTAVE]
                    ?: legacyOctave(prefs[Keys.CALM_SOUND_MEDITATION_PAD_REGISTER])).coerceIn(-2, 2),
                noiseOctaveShift = (prefs[Keys.CALM_SOUND_MEDITATION_NOISE_OCTAVE] ?: 0).coerceIn(-2, 2),
                noiseVolume = (prefs[Keys.CALM_SOUND_MEDITATION_NOISE_VOLUME] ?: 1f).coerceIn(0f, 2f),
                muted = prefs[Keys.CALM_SOUND_MEDITATION_MUTED] ?: false,
                padOctaveShift = (prefs[Keys.CALM_SOUND_MEDITATION_PAD_OCTAVE] ?: 0).coerceIn(-2, 2),
                touchOctaveShift = (prefs[Keys.CALM_SOUND_MEDITATION_TOUCH_OCTAVE] ?: 0).coerceIn(-2, 2),
                touchVolume = (prefs[Keys.CALM_SOUND_MEDITATION_TOUCH_VOLUME] ?: 1f).coerceIn(0f, 2f),
                bowlsEnabled = prefs[Keys.CALM_SOUND_MEDITATION_BOWLS_ENABLED] ?: false,
                bowlVolume = (prefs[Keys.CALM_SOUND_MEDITATION_BOWL_VOLUME] ?: 1f).coerceIn(0f, 2f)
            )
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
        val normalized = sections.normalizedOrder
        context.pulseSessionDataStore.edit { prefs ->
            prefs[Keys.HOME_SHOW_CLOCK] = sections.showClock
            prefs[Keys.HOME_SHOW_MUSIC] = sections.showMusic
            prefs[Keys.HOME_SHOW_CALENDAR] = sections.showCalendar
            prefs[Keys.HOME_SHOW_TASKS] = sections.showTasks
            prefs[Keys.HOME_SHOW_INBOX] = sections.showInbox
            prefs[Keys.HOME_SHOW_QUOTES] = sections.showQuotes
            prefs[Keys.HOME_SHOW_APP_DRAWER] = sections.showAppDrawer
            prefs[Keys.HOME_SHOW_SHORTCUT_DOCK] = sections.showShortcutDock
            prefs[Keys.HOME_SECTION_ORDER_JSON] = encodeStringList(normalized.map { it.name })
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
            prefs[Keys.CALM_TOUCH_SOUNDS_ENABLED] = calmPrefs.touchSoundsEnabled
            prefs[Keys.CALM_ACCENT_RED] = calmPrefs.accentRed.coerceIn(0f, 1f)
            prefs[Keys.CALM_ACCENT_GREEN] = calmPrefs.accentGreen.coerceIn(0f, 1f)
            prefs[Keys.CALM_ACCENT_BLUE] = calmPrefs.accentBlue.coerceIn(0f, 1f)
            prefs[Keys.CALM_ACCENT_CUSTOMIZED] = calmPrefs.customAccentEnabled
            prefs[Keys.CALM_ARTWORK_COLORS_ENABLED] = calmPrefs.artworkColorsEnabled
            prefs[Keys.CALM_MUSIC_VISUALS_ENABLED] = calmPrefs.musicVisualsEnabled
        }
    }

    suspend fun setCalmSoundPrefs(soundPrefs: CalmSoundPrefs) {
        context.pulseSessionDataStore.edit { prefs ->
            prefs[Keys.CALM_SOUND_HOME_PADS_ENABLED] = soundPrefs.home.padsEnabled
            prefs[Keys.CALM_SOUND_HOME_PAD_VOLUME] = soundPrefs.home.padVolume.coerceIn(0f, 2f)
            prefs[Keys.CALM_SOUND_HOME_NOISE_TYPE] = soundPrefs.home.noiseType.name
            prefs[Keys.CALM_SOUND_HOME_OCTAVE] = soundPrefs.home.octaveShift.coerceIn(-2, 2)
            prefs[Keys.CALM_SOUND_HOME_NOISE_OCTAVE] = soundPrefs.home.noiseOctaveShift.coerceIn(-2, 2)
            prefs[Keys.CALM_SOUND_HOME_NOISE_VOLUME] = soundPrefs.home.noiseVolume.coerceIn(0f, 2f)
            prefs[Keys.CALM_SOUND_HOME_MUTED] = soundPrefs.home.muted
            prefs[Keys.CALM_SOUND_HOME_PAD_OCTAVE] = soundPrefs.home.padOctaveShift.coerceIn(-2, 2)
            prefs[Keys.CALM_SOUND_HOME_TOUCH_OCTAVE] = soundPrefs.home.touchOctaveShift.coerceIn(-2, 2)
            prefs[Keys.CALM_SOUND_HOME_TOUCH_VOLUME] = soundPrefs.home.touchVolume.coerceIn(0f, 2f)
            prefs[Keys.CALM_SOUND_HOME_BOWLS_ENABLED] = soundPrefs.home.bowlsEnabled
            prefs[Keys.CALM_SOUND_HOME_BOWL_VOLUME] = soundPrefs.home.bowlVolume.coerceIn(0f, 2f)
            prefs[Keys.CALM_SOUND_MEDITATION_PADS_ENABLED] = soundPrefs.meditation.padsEnabled
            prefs[Keys.CALM_SOUND_MEDITATION_PAD_VOLUME] = soundPrefs.meditation.padVolume.coerceIn(0f, 2f)
            prefs[Keys.CALM_SOUND_MEDITATION_NOISE_TYPE] = soundPrefs.meditation.noiseType.name
            prefs[Keys.CALM_SOUND_MEDITATION_OCTAVE] = soundPrefs.meditation.octaveShift.coerceIn(-2, 2)
            prefs[Keys.CALM_SOUND_MEDITATION_NOISE_OCTAVE] = soundPrefs.meditation.noiseOctaveShift.coerceIn(-2, 2)
            prefs[Keys.CALM_SOUND_MEDITATION_NOISE_VOLUME] = soundPrefs.meditation.noiseVolume.coerceIn(0f, 2f)
            prefs[Keys.CALM_SOUND_MEDITATION_MUTED] = soundPrefs.meditation.muted
            prefs[Keys.CALM_SOUND_MEDITATION_PAD_OCTAVE] = soundPrefs.meditation.padOctaveShift.coerceIn(-2, 2)
            prefs[Keys.CALM_SOUND_MEDITATION_TOUCH_OCTAVE] = soundPrefs.meditation.touchOctaveShift.coerceIn(-2, 2)
            prefs[Keys.CALM_SOUND_MEDITATION_TOUCH_VOLUME] = soundPrefs.meditation.touchVolume.coerceIn(0f, 2f)
            prefs[Keys.CALM_SOUND_MEDITATION_BOWLS_ENABLED] = soundPrefs.meditation.bowlsEnabled
            prefs[Keys.CALM_SOUND_MEDITATION_BOWL_VOLUME] = soundPrefs.meditation.bowlVolume.coerceIn(0f, 2f)
        }
    }

    private fun legacyOctave(register: String?): Int = when (register) {
        "DEEP" -> -1
        "DEEPEST" -> -2
        else -> 0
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
