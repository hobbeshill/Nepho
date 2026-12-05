package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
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
import com.example.data.local.AmbientSoundSettings
import com.example.data.local.CalmSoundPrefs
import com.example.ui.theme.LocalNephoPalette
import kotlin.math.roundToInt

/**
 * Soundscape & Sleep Sounds settings embedded inside the Home Layout & Calm Appearance
 * dialog. Offers per-mode (home screen / meditation) controls for the deep ambient pad
 * chords with their own volume, the noise layer with its own octave and volume,
 * mute, and the octave of all sounds. The meditation
 * soundscape keeps playing with the screen off, so Nepho doubles as a sleep sound
 * machine; everything here can also be switched fully off.
 */
@Composable
fun CalmSoundSettingsSection(
    soundPrefs: CalmSoundPrefs,
    onSetSoundPrefs: (CalmSoundPrefs) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalNephoPalette.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("calm_sound_settings_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HorizontalDivider(
            color = palette.border,
            modifier = Modifier.padding(top = 4.dp)
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.GraphicEq,
                contentDescription = null,
                tint = palette.calmBlue,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = stringResource(R.string.calm_sound_title),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = palette.accent
            )
        }

        AmbientModeSoundControls(
            header = stringResource(R.string.calm_sound_home_header),
            padsDescription = stringResource(R.string.calm_sound_home_pads_desc),
            settings = soundPrefs.home,
            testTagPrefix = "calm_sound_home",
            onSetSettings = { onSetSoundPrefs(soundPrefs.copy(home = it)) }
        )

        HorizontalDivider(color = palette.border)

        AmbientModeSoundControls(
            header = stringResource(R.string.calm_sound_meditation_header),
            padsDescription = stringResource(R.string.calm_sound_meditation_pads_desc),
            settings = soundPrefs.meditation,
            testTagPrefix = "calm_sound_meditation",
            onSetSettings = { onSetSoundPrefs(soundPrefs.copy(meditation = it)) }
        )
    }
}

@Composable
private fun AmbientModeSoundControls(
    header: String,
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
        Text(
            text = header,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )

        Text(
            text = octaveLabel,
            style = MaterialTheme.typography.labelMedium
        )
        Text(
            text = stringResource(R.string.calm_sound_octave_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = settings.octaveShift.coerceIn(-2, 2).toFloat(),
            onValueChange = { onSetSettings(settings.copy(octaveShift = it.roundToInt())) },
            valueRange = -2f..2f,
            steps = 3,
            modifier = Modifier
                .semantics { contentDescription = octaveLabel }
                .testTag("${testTagPrefix}_octave_slider")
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

        CalmSelectorGroup(
            title = stringResource(R.string.calm_sound_noise_label)
        ) {
            AmbientNoiseType.entries.forEach { noise ->
                val labelRes = when (noise) {
                    AmbientNoiseType.OFF -> R.string.calm_sound_noise_off
                    AmbientNoiseType.WHITE -> R.string.calm_sound_noise_white
                    AmbientNoiseType.BROWN -> R.string.calm_sound_noise_brown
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
