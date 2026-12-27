package com.example.ui

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.util.SparseIntArray
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.launcher.HostedWidgets
import com.example.ui.theme.LocalNephoPalette
import com.example.ui.theme.NephoPalette

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Runs the pick -> bind -> configure flow and reports the new widget id via [onWidgetAdded]. */
class WidgetAddFlow internal constructor(
    val showPicker: () -> Unit
)

@Composable
fun rememberWidgetAddFlow(onWidgetAdded: (Int) -> Unit): WidgetAddFlow {
    val context = LocalContext.current
    val host = remember { HostedWidgets.host(context) }
    val manager = remember { HostedWidgets.manager(context) }
    var pickerVisible by rememberSaveable { mutableStateOf(false) }
    var pendingId by rememberSaveable { mutableStateOf(-1) }

    fun finish(id: Int) {
        pendingId = -1
        onWidgetAdded(id)
        val info = manager.getAppWidgetInfo(id)
        val activity = context.findActivity()
        if (info?.configure != null && activity != null) {
            runCatching {
                host.startAppWidgetConfigureActivityForResult(activity, id, 0, id, null)
            }
        }
    }

    fun discard(id: Int) {
        if (id != -1) host.deleteAppWidgetId(id)
        pendingId = -1
    }

    val bindLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = pendingId
        if (id == -1) return@rememberLauncherForActivityResult
        if (result.resultCode == Activity.RESULT_OK) finish(id) else discard(id)
    }

    if (pickerVisible) {
        val pm = context.packageManager
        val providers = remember { HostedWidgets.installedProviders(context) }
        val appGroups = remember(providers) {
            providers.groupBy { it.provider.packageName }
                .map { (pkg, list) ->
                    val label = runCatching {
                        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                    }.getOrDefault(pkg)
                    Triple(pkg, label, list)
                }
                .sortedBy { it.second.lowercase() }
        }
        var selectedPackage by rememberSaveable { mutableStateOf<String?>(null) }
        val selectedGroup = appGroups.firstOrNull { it.first == selectedPackage }

        fun addWidget(info: AppWidgetProviderInfo) {
            pickerVisible = false
            selectedPackage = null
            val id = host.allocateAppWidgetId()
            pendingId = id
            if (manager.bindAppWidgetIdIfAllowed(id, info.provider)) {
                finish(id)
            } else {
                bindLauncher.launch(
                    Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                )
            }
        }

        AlertDialog(
            onDismissRequest = {
                pickerVisible = false
                selectedPackage = null
            },
            title = {
                Text(selectedGroup?.second ?: stringResource(R.string.widget_picker_title))
            },
            text = {
                LazyColumn {
                    if (selectedGroup == null) {
                        items(appGroups, key = { it.first }) { (pkg, label, list) ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedPackage = pkg }
                                    .padding(vertical = 10.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = pluralStringResource(R.plurals.widget_picker_count, list.size, list.size),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(selectedGroup.third, key = { it.provider.flattenToString() }) { info ->
                            val density = context.resources.displayMetrics.density
                            val cellsW = ((info.minWidth / density + 30f) / 70f).toInt().coerceAtLeast(1)
                            val cellsH = ((info.minHeight / density + 30f) / 70f).toInt().coerceAtLeast(1)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { addWidget(info) }
                                    .padding(vertical = 10.dp)
                            ) {
                                Text(
                                    text = info.loadLabel(pm),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "$cellsW × $cellsH",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                WidgetPreviewImage(info = info)
                            }
                        }
                    }
                }
            },
            dismissButton = if (selectedGroup != null) {
                {
                    TextButton(onClick = { selectedPackage = null }) {
                        Text(stringResource(R.string.widget_picker_back))
                    }
                }
            } else {
                null
            },
            confirmButton = {
                TextButton(onClick = {
                    pickerVisible = false
                    selectedPackage = null
                }) {
                    Text(stringResource(R.string.widget_picker_cancel))
                }
            }
        )
    }

    return remember { WidgetAddFlow(showPicker = { pickerVisible = true }) }
}

@Composable
private fun WidgetPreviewImage(info: AppWidgetProviderInfo) {
    val context = LocalContext.current
    val palette = LocalNephoPalette.current
    val preview by produceState<ImageBitmap?>(initialValue = null, info) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val drawable = info.loadPreviewImage(context, 0) ?: info.loadIcon(context, 0)
                val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: 256
                val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: 256
                // Cap very large previews to keep the picker light.
                val scale = minOf(1f, 512f / maxOf(w, h))
                drawable.toBitmap((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                    .asImageBitmap()
            }.getOrNull()
        }
    }
    val bitmap = preview ?: return
    Image(
        bitmap = bitmap,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .heightIn(max = 140.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.elevatedSurface)
            .padding(8.dp)
    )
}

/** Starts listening for widget updates while the home screen is composed. */
@Composable
fun HostedWidgetListeningEffect(active: Boolean) {
    val context = LocalContext.current
    DisposableEffect(active) {
        val host = HostedWidgets.host(context)
        if (active) host.startListening()
        onDispose { if (active) host.stopListening() }
    }
}

fun LazyListScope.hostedWidgetItem(widgetId: Int) {
    item(key = "hosted_widget_$widgetId") {
        HostedWidgetDrawer(widgetId = widgetId)
    }
}

fun LazyListScope.hostedWidgetAddItem(onAddWidget: () -> Unit) {
    item(key = "hosted_widget_add") {
        val palette = LocalNephoPalette.current
        Surface(
            color = palette.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .calmingLitBorder(accentColor = palette.accent, cornerRadius = 16.dp, strokeWidth = 1.1.dp)
                .clickable(onClick = onAddWidget)
                .testTag("home_add_widget")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
                Text(
                    text = stringResource(R.string.widget_add_drawer),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun HostedWidgetDrawer(widgetId: Int) {
    val context = LocalContext.current
    val palette = LocalNephoPalette.current
    val info = remember(widgetId) { HostedWidgets.manager(context).getAppWidgetInfo(widgetId) }
    var collapsed by rememberSaveable(widgetId) { mutableStateOf(false) }
    val title = info?.loadLabel(context.packageManager) ?: stringResource(R.string.widget_unavailable)

    Surface(
        color = palette.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .calmingLitBorder(accentColor = palette.accent, cornerRadius = 16.dp, strokeWidth = 1.1.dp)
            .testTag("hosted_widget_$widgetId")
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { collapsed = !collapsed }) {
                    Icon(
                        imageVector = if (collapsed) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                        contentDescription = stringResource(
                            if (collapsed) R.string.widget_expand else R.string.widget_collapse,
                            title
                        ),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            if (!collapsed && info != null) {
                HostedWidgetView(
                    widgetId = widgetId,
                    info = info,
                    palette = palette,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun HostedWidgetView(
    widgetId: Int,
    info: AppWidgetProviderInfo,
    palette: NephoPalette,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val heightDp = (info.minHeight / context.resources.displayMetrics.density).coerceAtLeast(56f)
    AndroidView(
        // Wrap the widget's own content (never clip it); minHeight only guards collapsed list-style widgets.
        modifier = modifier.heightIn(min = heightDp.dp),
        factory = { ctx -> HostedWidgets.host(ctx).createView(ctx, widgetId, info) },
        update = { view ->
            if (Build.VERSION.SDK_INT >= 34) applyPaletteColors(view, palette, colorScheme)
            val density = view.resources.displayMetrics.density
            val w = (view.width / density).toInt().coerceAtLeast(info.minWidth.coerceAtLeast(1))
            val h = (view.height / density).toInt().coerceAtLeast(heightDp.toInt())
            view.updateAppWidgetSize(null, w, h, w, h)
        }
    )
}

/**
 * Remaps the Material You system color ramps that dynamic-color widgets read, so hosted widgets
 * pick up the Nepho theme (including calm mode and custom/artwork accents).
 */
@androidx.annotation.RequiresApi(34)
private fun applyPaletteColors(view: AppWidgetHostView, palette: NephoPalette, scheme: ColorScheme) {
    val tones = intArrayOf(0, 10, 50, 100, 200, 300, 400, 500, 600, 700, 800, 900, 1000)
    val mapping = SparseIntArray()
    fun ramp(name: String, base: Color, dark: Boolean) {
        tones.forEach { tone ->
            val id = android.content.res.Resources.getSystem()
                .getIdentifier("system_${name}_$tone", "color", "android")
            if (id == 0) return@forEach
            val color = if (dark) {
                // Neutral ramps: tone 900 is the widget surface, so anchor it at the Nepho surface.
                if (tone >= 900) lerp(base, Color.Black, (tone - 900) / 100f)
                else lerp(Color.White, base, tone / 900f)
            } else {
                if (tone <= 500) lerp(Color.White, base, tone / 500f)
                else lerp(base, Color.Black, (tone - 500) / 500f)
            }
            mapping.put(id, color.toArgb())
        }
    }
    ramp("accent1", palette.accent, dark = false)
    ramp("accent2", palette.secondaryAccent, dark = false)
    ramp("accent3", palette.amber, dark = false)
    ramp("neutral1", palette.surface, dark = true)
    ramp("neutral2", palette.elevatedSurface, dark = true)
    // Material-role colors read by newer dynamic-color widgets. Nepho is always dark, so both
    // the light and dark variants resolve to the same Nepho colors.
    val roles = mapOf(
        "primary" to scheme.primary,
        "on_primary" to scheme.onPrimary,
        "primary_container" to scheme.primaryContainer,
        "on_primary_container" to scheme.onPrimaryContainer,
        "secondary" to scheme.secondary,
        "on_secondary" to scheme.onSecondary,
        "secondary_container" to scheme.secondaryContainer,
        "on_secondary_container" to scheme.onSecondaryContainer,
        "tertiary" to scheme.tertiary,
        "on_tertiary" to scheme.onTertiary,
        "tertiary_container" to scheme.tertiaryContainer,
        "on_tertiary_container" to scheme.onTertiaryContainer,
        "background" to scheme.surface,
        "on_background" to scheme.onSurface,
        "surface" to scheme.surface,
        "on_surface" to scheme.onSurface,
        "surface_variant" to scheme.surfaceVariant,
        "on_surface_variant" to scheme.onSurfaceVariant,
        "surface_container" to scheme.surfaceContainer,
        "surface_container_low" to scheme.surfaceContainerLow,
        "surface_container_high" to scheme.surfaceContainerHigh,
        "surface_container_lowest" to scheme.surfaceContainerLow,
        "surface_container_highest" to scheme.surfaceContainerHigh,
        "surface_bright" to scheme.surfaceContainerHigh,
        "surface_dim" to scheme.surface,
        "outline" to scheme.outline,
        "outline_variant" to scheme.outlineVariant,
        "error" to scheme.error,
        "on_error" to scheme.onError,
        "error_container" to scheme.errorContainer,
        "on_error_container" to scheme.onErrorContainer
    )
    roles.forEach { (role, color) ->
        listOf("light", "dark").forEach { mode ->
            val id = android.content.res.Resources.getSystem()
                .getIdentifier("system_${role}_$mode", "color", "android")
            if (id != 0) mapping.put(id, color.toArgb())
        }
    }
    view.setColorResources(mapping)
}
