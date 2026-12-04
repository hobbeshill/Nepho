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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AmbientNoiseType
import com.example.data.local.AmbientPadRegister
import com.example.data.local.AmbientSoundSettings
import com.example.data.local.CalmSoundPrefs
import com.example.ui.theme.LocalNephoPalette

/**
 * Soundscape & Sleep Sounds settings embedded inside the Home Layout & Calm Appearance
 * dialog. Offers per-mode (home screen / meditation) controls for the deep ambient pad
 * chords, the white/brown noise layer, and how low the pads are voiced. The home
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
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = header,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )

        CalmEffectToggleRow(
            title = stringResource(R.string.calm_sound_pads_label),
            subtitle = padsDescription,
            checked = settings.padsEnabled,
            testTag = "${testTagPrefix}_pads_switch",
            onCheckedChange = { onSetSettings(settings.copy(padsEnabled = it)) }
        )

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

        CalmSelectorGroup(
            title = stringResource(R.string.calm_sound_register_label)
        ) {
            AmbientPadRegister.entries.forEach { register ->
                val labelRes = when (register) {
                    AmbientPadRegister.LOW -> R.string.calm_sound_register_low
                    AmbientPadRegister.DEEP -> R.string.calm_sound_register_deep
                    AmbientPadRegister.DEEPEST -> R.string.calm_sound_register_deepest
                }
                CalmOptionPill(
                    label = stringResource(labelRes),
                    selected = settings.padRegister == register,
                    testTag = "${testTagPrefix}_register_${register.name.lowercase()}",
                    onClick = { onSetSettings(settings.copy(padRegister = register)) }
                )
            }
        }
    }
}
