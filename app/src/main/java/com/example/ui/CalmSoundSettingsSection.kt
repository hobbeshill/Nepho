package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AmbientNoiseType
import com.example.data.local.AmbientPreset
import com.example.data.local.AmbientSoundSettings
import com.example.ui.theme.LocalNephoPalette
import kotlin.math.roundToInt

/** Which page's sound menu is being shown. */
enum class CalmSoundMode { HOME, MEDITATION }

/**
 * Sound menu for a single page (home screen or meditation): mute, plus an individual
 * octave and volume for every sound on that page — pads, noise layer, and touch sounds.
 * The meditation soundscape keeps playing with the screen off, so Nepho doubles as a
 * sleep sound machine.
 */
@Composable
fun CalmSoundDialog(
    mode: CalmSoundMode,
    settings: AmbientSoundSettings,
    onSetSettings: (AmbientSoundSettings) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalNephoPalette.current
    val home = mode == CalmSoundMode.HOME
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.GraphicEq,
                    contentDescription = null,
                    tint = palette.calmBlue,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(
                        if (home) R.string.calm_sound_home_header else R.string.calm_sound_meditation_header
                    ),
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag(if (home) "calm_sound_home_menu" else "calm_sound_meditation_menu")
            ) {
                AmbientModeSoundControls(
                    sleepMode = home,
                    padsDescription = stringResource(
                        if (home) R.string.calm_sound_home_pads_desc else R.string.calm_sound_meditation_pads_desc
                    ),
                    settings = settings,
                    testTagPrefix = if (home) "calm_sound_home" else "calm_sound_meditation",
                    onSetSettings = onSetSettings
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("calm_sound_done_button")
            ) {
                Text(stringResource(R.string.action_done))
            }
        }
    )
}

@Composable
private fun AmbientModeSoundControls(
    sleepMode: Boolean,
    padsDescription: String,
    settings: AmbientSoundSettings,
    testTagPrefix: String,
    onSetSettings: (AmbientSoundSettings) -> Unit
) {
    val octaveLabel = stringResource(R.string.calm_sound_octave_label, settings.octaveShift)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        CalmSelectorGroup(
            title = stringResource(
                if (sleepMode) R.string.calm_sound_presets_sleep else R.string.calm_sound_presets_meditation
            )
        ) {
            AmbientPreset.forMode(sleepMode).forEach { preset ->
                CalmOptionPill(
                    label = stringResource(presetLabel(preset)),
                    selected = preset.matches(settings),
                    testTag = "${testTagPrefix}_preset_${preset.name.lowercase()}",
                    onClick = { onSetSettings(preset.applyTo(settings)) }
                )
            }
        }

        SoundSlider(
            label = octaveLabel,
            description = stringResource(R.string.calm_sound_octave_desc),
            value = settings.octaveShift.coerceIn(-2, 2).toFloat(),
            range = -2f..2f,
            steps = 3,
            testTag = "${testTagPrefix}_octave_slider",
            onValueChange = { onSetSettings(settings.copy(octaveShift = it.roundToInt())) }
        )

        CalmEffectToggleRow(
            title = stringResource(R.string.calm_sound_mute_label),
            subtitle = stringResource(R.string.calm_sound_mute_desc),
            checked = settings.muted,
            testTag = "${testTagPrefix}_mute_switch",
            onCheckedChange = { onSetSettings(settings.copy(muted = it)) }
        )

        CalmEffectToggleRow(
            title = stringResource(R.string.calm_sound_pads_label),
            subtitle = padsDescription,
            checked = settings.padsEnabled,
            testTag = "${testTagPrefix}_pads_switch",
            onCheckedChange = { onSetSettings(settings.copy(padsEnabled = it)) }
        )

        if (settings.padsEnabled) {
            val padVolumePercent = (settings.padVolume.coerceIn(0f, 2f) * 100).roundToInt()
            val padVolumeLabel =
                stringResource(R.string.calm_sound_pad_volume_label, padVolumePercent)
            val padOctaveLabel =
                stringResource(R.string.calm_sound_pad_octave_label, settings.padOctaveShift)
            SoundSlider(
                label = padOctaveLabel,
                description = stringResource(R.string.calm_sound_pad_octave_desc),
                value = settings.padOctaveShift.coerceIn(-2, 2).toFloat(),
                range = -2f..2f,
                steps = 3,
                testTag = "${testTagPrefix}_pad_octave_slider",
                onValueChange = { onSetSettings(settings.copy(padOctaveShift = it.roundToInt())) }
            )
            Text(
                text = padVolumeLabel,
                style = MaterialTheme.typography.labelMedium
            )
            Text(
                text = stringResource(R.string.calm_sound_pad_volume_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Slider(
                value = settings.padVolume.coerceIn(0f, 2f),
                onValueChange = { onSetSettings(settings.copy(padVolume = it)) },
                valueRange = 0f..2f,
                modifier = Modifier
                    .semantics { contentDescription = padVolumeLabel }
                    .testTag("${testTagPrefix}_pad_volume_slider")
            )
        }

        val touchOctaveLabel =
            stringResource(R.string.calm_sound_touch_octave_label, settings.touchOctaveShift)
        val touchVolumeLabel = stringResource(
            R.string.calm_sound_touch_volume_label,
            (settings.touchVolume.coerceIn(0f, 2f) * 100).roundToInt()
        )
        Text(
            text = stringResource(R.string.calm_sound_touch_label),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
        )
        SoundSlider(
            label = touchOctaveLabel,
            description = stringResource(R.string.calm_sound_touch_octave_desc),
            value = settings.touchOctaveShift.coerceIn(-2, 2).toFloat(),
            range = -2f..2f,
            steps = 3,
            testTag = "${testTagPrefix}_touch_octave_slider",
            onValueChange = { onSetSettings(settings.copy(touchOctaveShift = it.roundToInt())) }
        )
        SoundSlider(
            label = touchVolumeLabel,
            description = stringResource(R.string.calm_sound_touch_volume_desc),
            value = settings.touchVolume.coerceIn(0f, 2f),
            range = 0f..2f,
            steps = 0,
            testTag = "${testTagPrefix}_touch_volume_slider",
            onValueChange = { onSetSettings(settings.copy(touchVolume = it)) }
        )

        CalmEffectToggleRow(
            title = stringResource(R.string.calm_sound_bowls_label),
            subtitle = stringResource(R.string.calm_sound_bowls_desc),
            checked = settings.bowlsEnabled,
            testTag = "${testTagPrefix}_bowls_switch",
            onCheckedChange = { onSetSettings(settings.copy(bowlsEnabled = it)) }
        )
        if (settings.bowlsEnabled) {
            SoundSlider(
                label = stringResource(
                    R.string.calm_sound_bowl_volume_label,
                    (settings.bowlVolume.coerceIn(0f, 2f) * 100).roundToInt()
                ),
                description = stringResource(R.string.calm_sound_bowl_volume_desc),
                value = settings.bowlVolume.coerceIn(0f, 2f),
                range = 0f..2f,
                steps = 0,
                testTag = "${testTagPrefix}_bowl_volume_slider",
                onValueChange = { onSetSettings(settings.copy(bowlVolume = it)) }
            )
        }

        CalmSelectorGroup(
            title = stringResource(R.string.calm_sound_noise_label)
        ) {
            AmbientNoiseType.entries.forEach { noise ->
                val labelRes = when (noise) {
                    AmbientNoiseType.OFF -> R.string.calm_sound_noise_off
                    AmbientNoiseType.WHITE -> R.string.calm_sound_noise_white
                    AmbientNoiseType.BROWN -> R.string.calm_sound_noise_brown
                    AmbientNoiseType.PINK -> R.string.calm_sound_noise_pink
                    AmbientNoiseType.RAIN -> R.string.calm_sound_noise_rain
                    AmbientNoiseType.OCEAN -> R.string.calm_sound_noise_ocean
                    AmbientNoiseType.WIND -> R.string.calm_sound_noise_wind
                }
                CalmOptionPill(
                    label = stringResource(labelRes),
                    selected = settings.noiseType == noise,
                    testTag = "${testTagPrefix}_noise_${noise.name.lowercase()}",
                    onClick = { onSetSettings(settings.copy(noiseType = noise)) }
                )
            }
        }

        if (settings.noiseType != AmbientNoiseType.OFF) {
            val noiseOctaveLabel =
                stringResource(R.string.calm_sound_noise_octave_label, settings.noiseOctaveShift)
            Text(
                text = noiseOctaveLabel,
                style = MaterialTheme.typography.labelMedium
            )
            Text(
                text = stringResource(R.string.calm_sound_noise_octave_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Slider(
                value = settings.noiseOctaveShift.coerceIn(-2, 2).toFloat(),
                onValueChange = { onSetSettings(settings.copy(noiseOctaveShift = it.roundToInt())) },
                valueRange = -2f..2f,
                steps = 3,
                modifier = Modifier
                    .semantics { contentDescription = noiseOctaveLabel }
                    .testTag("${testTagPrefix}_noise_octave_slider")
            )

            val noiseVolumePercent = (settings.noiseVolume.coerceIn(0f, 2f) * 100).roundToInt()
            val noiseVolumeLabel =
                stringResource(R.string.calm_sound_noise_volume_label, noiseVolumePercent)
            Text(
                text = noiseVolumeLabel,
                style = MaterialTheme.typography.labelMedium
            )
            Text(
                text = stringResource(R.string.calm_sound_noise_volume_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Slider(
                value = settings.noiseVolume.coerceIn(0f, 2f),
                onValueChange = { onSetSettings(settings.copy(noiseVolume = it)) },
                valueRange = 0f..2f,
                modifier = Modifier
                    .semantics { contentDescription = noiseVolumeLabel }
                    .testTag("${testTagPrefix}_noise_volume_slider")
            )
        }
    }
}

private fun presetLabel(preset: AmbientPreset): Int = when (preset) {
    AmbientPreset.DEEP_SLEEP -> R.string.calm_sound_preset_deep_sleep
    AmbientPreset.RAINY_NIGHT -> R.string.calm_sound_preset_rainy_night
    AmbientPreset.OCEAN_DRIFT -> R.string.calm_sound_preset_ocean_drift
    AmbientPreset.FOREST_WIND -> R.string.calm_sound_preset_forest_wind
    AmbientPreset.SOFT_STATIC -> R.string.calm_sound_preset_soft_static
    AmbientPreset.SINGING_BOWLS -> R.string.calm_sound_preset_singing_bowls
    AmbientPreset.CALM_SHORE -> R.string.calm_sound_preset_calm_shore
    AmbientPreset.MOUNTAIN_AIR -> R.string.calm_sound_preset_mountain_air
    AmbientPreset.GENTLE_RAIN -> R.string.calm_sound_preset_gentle_rain
    AmbientPreset.PURE_STILLNESS -> R.string.calm_sound_preset_pure_stillness
}

@Composable
private fun SoundSlider(
    label: String,
    description: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    testTag: String,
    onValueChange: (Float) -> Unit
) {
    Text(text = label, style = MaterialTheme.typography.labelMedium)
    Text(
        text = description,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Slider(
        value = value,
        onValueChange = onValueChange,
        valueRange = range,
        steps = steps,
        modifier = Modifier
            .semantics { contentDescription = label }
            .testTag(testTag)
    )
}
