package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CalmAnimationPace
import com.example.data.local.CalmBackdropStyle
import com.example.data.local.CalmGlowIntensity
import com.example.data.local.CalmLightingStyle
import com.example.data.local.CalmVisualPrefs
import com.example.ui.theme.LocalNephoPalette
import kotlin.math.roundToInt

/**
 * Interactive Calm Lighting & Motion Studio embedded inside the Home Layout & Calm Appearance
 * dialog. Displays a live synchronized preview card (with interactive touch ripples and starlight
 * bokeh) alongside selectors for border lighting style, glow intensity, animation pace,
 * ambient home backdrop, and tactile ambient effects.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalmAtmosphereSettingsSection(
    calmPrefs: CalmVisualPrefs,
    onSetCalmPrefs: (CalmVisualPrefs) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalNephoPalette.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("calm_atmosphere_settings_section"),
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
                imageVector = Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = palette.calmBlue,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = stringResource(R.string.calm_atmosphere_title),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = palette.accent
            )
        }

        // Live preview card synced directly to the currently chosen calmPrefs
        ProvideCalmLightingClock(calmPrefs = calmPrefs) {
            val previewShape = RoundedCornerShape(16.dp)
            val previewPhase = LocalCalmLightingPhase.current
            val previewRipples = rememberCalmTouchRippleController()
            Surface(
                shape = previewShape,
                color = palette.background,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(previewShape)
                    .ambientCalmBackdrop(
                        palette = palette,
                        backdropOverride = calmPrefs.backdropStyle,
                        starlightOverride = calmPrefs.starlightParticlesEnabled
                    )
                    .calmTouchRippleOverlay(
                        controller = previewRipples,
                        palette = palette,
                        enabledOverride = calmPrefs.touchRipplesEnabled
                    )
                    .calmingLitBorder(
                        accentColor = palette.calmBlue,
                        cornerRadius = 16.dp,
                        strokeWidth = 1.4.dp,
                        intensity = CalmBorderIntensity.ACTIVE
                    )
                    .testTag("calm_atmosphere_preview")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .drawBehind {
                                drawCircle(
                                    color = palette.calmBlue.copy(
                                        alpha = (0.14f + 0.16f * previewPhase.breath).coerceIn(0.10f, 0.34f)
                                    )
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = palette.calmBlueBright,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.calm_preview_title),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(
                                if (calmPrefs.touchRipplesEnabled) {
                                    R.string.calm_preview_tap_subtitle
                                } else {
                                    R.string.calm_preview_subtitle
                                }
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        CalmSelectorGroup(title = stringResource(R.string.calm_color_title)) {
            CalmColorSlider(
                labelRes = R.string.calm_color_red,
                value = calmPrefs.accentRed,
                testTag = "calm_color_red_slider",
                onValueChange = {
                    onSetCalmPrefs(calmPrefs.copy(accentRed = it, customAccentEnabled = true))
                }
            )
            CalmColorSlider(
                labelRes = R.string.calm_color_green,
                value = calmPrefs.accentGreen,
                testTag = "calm_color_green_slider",
                onValueChange = {
                    onSetCalmPrefs(calmPrefs.copy(accentGreen = it, customAccentEnabled = true))
                }
            )
            CalmColorSlider(
                labelRes = R.string.calm_color_blue,
                value = calmPrefs.accentBlue,
                testTag = "calm_color_blue_slider",
                onValueChange = {
                    onSetCalmPrefs(calmPrefs.copy(accentBlue = it, customAccentEnabled = true))
                }
            )
            CalmColorSwatch(
                color = Color(calmPrefs.accentRed.coerceIn(0f, 1f), calmPrefs.accentGreen.coerceIn(0f, 1f), calmPrefs.accentBlue.coerceIn(0f, 1f)),
                testTag = "calm_accent_swatch"
            )
        }

        CalmSelectorGroup(title = stringResource(R.string.calm_background_title)) {
            CalmColorSlider(
                labelRes = R.string.calm_color_red,
                value = calmPrefs.backgroundRed,
                testTag = "calm_bg_red_slider",
                onValueChange = {
                    onSetCalmPrefs(calmPrefs.copy(backgroundRed = it, customBackgroundEnabled = true))
                }
            )
            CalmColorSlider(
                labelRes = R.string.calm_color_green,
                value = calmPrefs.backgroundGreen,
                testTag = "calm_bg_green_slider",
                onValueChange = {
                    onSetCalmPrefs(calmPrefs.copy(backgroundGreen = it, customBackgroundEnabled = true))
                }
            )
            CalmColorSlider(
                labelRes = R.string.calm_color_blue,
                value = calmPrefs.backgroundBlue,
                testTag = "calm_bg_blue_slider",
                onValueChange = {
                    onSetCalmPrefs(calmPrefs.copy(backgroundBlue = it, customBackgroundEnabled = true))
                }
            )
            CalmColorSwatch(
                color = Color(calmPrefs.backgroundRed.coerceIn(0f, 1f), calmPrefs.backgroundGreen.coerceIn(0f, 1f), calmPrefs.backgroundBlue.coerceIn(0f, 1f)),
                testTag = "calm_bg_swatch"
            )
            if (calmPrefs.customBackgroundEnabled) {
                TextButton(
                    onClick = {
                        onSetCalmPrefs(
                            calmPrefs.copy(
                                backgroundRed = 0f,
                                backgroundGreen = 0f,
                                backgroundBlue = 0f,
                                customBackgroundEnabled = false
                            )
                        )
                    },
                    modifier = Modifier.testTag("calm_bg_reset_button")
                ) {
                    Text(stringResource(R.string.calm_background_reset))
                }
            }
            val opacityPercent = (calmPrefs.drawerOpacity.coerceIn(0.1f, 1f) * 100).roundToInt()
            val opacityLabel = stringResource(R.string.calm_drawer_opacity, opacityPercent)
            Text(text = opacityLabel, style = MaterialTheme.typography.labelMedium)
            Slider(
                value = calmPrefs.drawerOpacity.coerceIn(0.1f, 1f),
                onValueChange = { onSetCalmPrefs(calmPrefs.copy(drawerOpacity = it)) },
                valueRange = 0.1f..1f,
                modifier = Modifier
                    .semantics { contentDescription = opacityLabel }
                    .testTag("calm_drawer_opacity_slider")
            )
        }

        CalmSelectorGroup(title = stringResource(R.string.calm_effect_color_title)) {
            CalmColorSlider(
                labelRes = R.string.calm_color_red,
                value = calmPrefs.effectRed,
                testTag = "calm_fx_red_slider",
                onValueChange = {
                    onSetCalmPrefs(calmPrefs.copy(effectRed = it, customEffectColorEnabled = true))
                }
            )
            CalmColorSlider(
                labelRes = R.string.calm_color_green,
                value = calmPrefs.effectGreen,
                testTag = "calm_fx_green_slider",
                onValueChange = {
                    onSetCalmPrefs(calmPrefs.copy(effectGreen = it, customEffectColorEnabled = true))
                }
            )
            CalmColorSlider(
                labelRes = R.string.calm_color_blue,
                value = calmPrefs.effectBlue,
                testTag = "calm_fx_blue_slider",
                onValueChange = {
                    onSetCalmPrefs(calmPrefs.copy(effectBlue = it, customEffectColorEnabled = true))
                }
            )
            CalmColorSwatch(
                color = Color(calmPrefs.effectRed.coerceIn(0f, 1f), calmPrefs.effectGreen.coerceIn(0f, 1f), calmPrefs.effectBlue.coerceIn(0f, 1f)),
                testTag = "calm_fx_swatch"
            )
            if (calmPrefs.customEffectColorEnabled) {
                TextButton(
                    onClick = { onSetCalmPrefs(calmPrefs.copy(customEffectColorEnabled = false)) },
                    modifier = Modifier.testTag("calm_fx_reset_button")
                ) {
                    Text(stringResource(R.string.calm_effect_color_reset))
                }
            }
        }

        // 1. Border Lighting Style
        CalmSelectorGroup(
            title = stringResource(R.string.calm_lighting_style_label)
        ) {
            CalmLightingStyle.entries.forEach { style ->
                val labelRes = when (style) {
                    CalmLightingStyle.BREATHING_SWEEP -> R.string.calm_lighting_style_breathing_sweep
                    CalmLightingStyle.AURORA_SHIMMER -> R.string.calm_lighting_style_aurora
                    CalmLightingStyle.MOONLIGHT_HALO -> R.string.calm_lighting_style_moonlight
                    CalmLightingStyle.TIDE_WAVE -> R.string.calm_lighting_style_tide
                    CalmLightingStyle.STILL_MIST -> R.string.calm_lighting_style_still_mist
                    CalmLightingStyle.OFF -> R.string.calm_lighting_style_off
                }
                CalmOptionPill(
                    label = stringResource(labelRes),
                    selected = calmPrefs.lightingStyle == style,
                    testTag = "calm_lighting_style_${style.name.lowercase()}",
                    onClick = { onSetCalmPrefs(calmPrefs.copy(lightingStyle = style)) }
                )
            }
        }

        // 2. Glow Intensity
        CalmSelectorGroup(
            title = stringResource(R.string.calm_glow_intensity_label)
        ) {
            CalmGlowIntensity.entries.forEach { intensity ->
                val labelRes = when (intensity) {
                    CalmGlowIntensity.WHISPER -> R.string.calm_glow_whisper
                    CalmGlowIntensity.BALANCED -> R.string.calm_glow_balanced
                    CalmGlowIntensity.RADIANT -> R.string.calm_glow_radiant
                }
                CalmOptionPill(
                    label = stringResource(labelRes),
                    selected = calmPrefs.glowIntensity == intensity,
                    testTag = "calm_glow_intensity_${intensity.name.lowercase()}",
                    onClick = { onSetCalmPrefs(calmPrefs.copy(glowIntensity = intensity)) }
                )
            }
        }

        // 3. Animation Pace
        CalmSelectorGroup(
            title = stringResource(R.string.calm_animation_pace_label)
        ) {
            CalmAnimationPace.entries.forEach { pace ->
                val labelRes = when (pace) {
                    CalmAnimationPace.DRIFT -> R.string.calm_pace_drift
                    CalmAnimationPace.SERENE -> R.string.calm_pace_serene
                    CalmAnimationPace.FLOW -> R.string.calm_pace_flow
                    CalmAnimationPace.STILL -> R.string.calm_pace_still
                }
                CalmOptionPill(
                    label = stringResource(labelRes),
                    selected = calmPrefs.animationPace == pace,
                    testTag = "calm_animation_pace_${pace.name.lowercase()}",
                    onClick = { onSetCalmPrefs(calmPrefs.copy(animationPace = pace)) }
                )
            }
        }

        // 4. Ambient Backdrop
        CalmSelectorGroup(
            title = stringResource(R.string.calm_backdrop_label)
        ) {
            CalmBackdropStyle.entries.forEach { backdrop ->
                val labelRes = when (backdrop) {
                    CalmBackdropStyle.SOFT_AURORA -> R.string.calm_backdrop_soft_aurora
                    CalmBackdropStyle.MIDNIGHT_HORIZON -> R.string.calm_backdrop_horizon
                    CalmBackdropStyle.BREATHING_MIST -> R.string.calm_backdrop_mist
                    CalmBackdropStyle.OFF -> R.string.calm_backdrop_off
                }
                CalmOptionPill(
                    label = stringResource(labelRes),
                    selected = calmPrefs.backdropStyle == backdrop,
                    testTag = "calm_backdrop_style_${backdrop.name.lowercase()}",
                    onClick = { onSetCalmPrefs(calmPrefs.copy(backdropStyle = backdrop)) }
                )
            }
        }

        CalmEffectToggleRow(
            title = stringResource(R.string.calm_artwork_colors_label),
            subtitle = stringResource(R.string.calm_artwork_colors_desc),
            checked = calmPrefs.artworkColorsEnabled,
            testTag = "calm_artwork_colors_switch",
            onCheckedChange = { enabled ->
                onSetCalmPrefs(calmPrefs.copy(artworkColorsEnabled = enabled))
            }
        )
        CalmEffectToggleRow(
            title = stringResource(R.string.calm_music_visuals_label),
            subtitle = stringResource(R.string.calm_music_visuals_desc),
            checked = calmPrefs.musicVisualsEnabled,
            testTag = "calm_music_visuals_switch",
            onCheckedChange = { enabled ->
                onSetCalmPrefs(calmPrefs.copy(musicVisualsEnabled = enabled))
            }
        )

        // 5. Starlight Bokeh & Gentle Touch Ripples toggles
        CalmEffectToggleRow(
            title = stringResource(R.string.calm_starlight_label),
            subtitle = stringResource(R.string.calm_starlight_desc),
            checked = calmPrefs.starlightParticlesEnabled,
            testTag = "calm_starlight_particles_switch",
            onCheckedChange = { enabled ->
                onSetCalmPrefs(calmPrefs.copy(starlightParticlesEnabled = enabled))
            }
        )
        CalmEffectToggleRow(
            title = stringResource(R.string.calm_touch_ripples_label),
            subtitle = stringResource(R.string.calm_touch_ripples_desc),
            checked = calmPrefs.touchRipplesEnabled,
            testTag = "calm_touch_ripples_switch",
            onCheckedChange = { enabled ->
                onSetCalmPrefs(calmPrefs.copy(touchRipplesEnabled = enabled))
            }
        )
    }
}

@Composable
private fun CalmColorSwatch(color: Color, testTag: String) {
    val hex = "#%06X".format(color.toArgb() and 0xFFFFFF)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(color)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                .semantics { contentDescription = hex }
                .testTag(testTag)
        )
        Text(text = hex, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun CalmColorSlider(
    labelRes: Int,
    value: Float,
    testTag: String,
    onValueChange: (Float) -> Unit
) {
    val label = stringResource(labelRes, (value.coerceIn(0f, 1f) * 255).roundToInt())
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(text = label, style = MaterialTheme.typography.labelMedium)
        Slider(
            value = value.coerceIn(0f, 1f),
            onValueChange = onValueChange,
            valueRange = 0f..1f,
            steps = 254,
            modifier = Modifier
                .semantics { contentDescription = label }
                .testTag(testTag)
        )
    }
}

@Composable
internal fun CalmEffectToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CalmSelectorGroup(
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            content()
        }
    }
}

@Composable
internal fun CalmOptionPill(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val palette = LocalNephoPalette.current
    val lightingPhase = LocalCalmLightingPhase.current
    val durationMs = lightingPhase.transitionDurationMs
    val pillShape = RoundedCornerShape(12.dp)

    val containerColor by animateColorAsState(
        targetValue = if (selected) palette.accentContainer else palette.elevatedSurface,
        animationSpec = tween(durationMillis = durationMs),
        label = "calm_option_container_$testTag"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = durationMs),
        label = "calm_option_content_$testTag"
    )

    Surface(
        shape = pillShape,
        color = containerColor,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(pillShape)
            .calmingLitBorder(
                accentColor = if (selected) palette.calmBlue else palette.accent,
                cornerRadius = 12.dp,
                strokeWidth = if (selected) 1.25.dp else 0.9.dp,
                intensity = if (selected) CalmBorderIntensity.ACTIVE else CalmBorderIntensity.SUBTLE
            )
            .semantics { this.selected = selected }
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = contentColor
            )
        }
    }
}
