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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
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
        val providers = remember { HostedWidgets.installedProviders(context) }
        AlertDialog(
            onDismissRequest = { pickerVisible = false },
            title = { Text(stringResource(R.string.widget_picker_title)) },
            text = {
                LazyColumn {
                    items(providers, key = { it.provider.flattenToString() }) { info ->
                        Text(
                            text = info.loadLabel(context.packageManager),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    pickerVisible = false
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
                                .padding(vertical = 12.dp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pickerVisible = false }) {
                    Text(stringResource(R.string.widget_picker_cancel))
                }
            }
        )
    }

    return remember { WidgetAddFlow(showPicker = { pickerVisible = true }) }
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

fun LazyListScope.hostedWidgetSectionItems(
    widgetIds: List<Int>,
    onAddWidget: () -> Unit,
    onRemoveWidget: (Int) -> Unit
) {
    items(widgetIds, key = { "hosted_widget_$it" }) { id ->
        HostedWidgetDrawer(widgetId = id, onRemove = { onRemoveWidget(id) })
    }
    item(key = "hosted_widget_add") {
        val palette = LocalNephoPalette.current
        Surface(
            color = palette.surface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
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
private fun HostedWidgetDrawer(widgetId: Int, onRemove: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalNephoPalette.current
    val info = remember(widgetId) { HostedWidgets.manager(context).getAppWidgetInfo(widgetId) }
    var collapsed by rememberSaveable(widgetId) { mutableStateOf(false) }
    val title = info?.loadLabel(context.packageManager) ?: stringResource(R.string.widget_unavailable)

    Surface(
        color = palette.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier
            .fillMaxWidth()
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
                IconButton(onClick = onRemove) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.widget_remove, title),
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
    val heightDp = (info.minHeight / context.resources.displayMetrics.density).coerceAtLeast(56f)
    AndroidView(
        modifier = modifier.height(heightDp.dp),
        factory = { ctx -> HostedWidgets.host(ctx).createView(ctx, widgetId, info) },
        update = { view ->
            if (Build.VERSION.SDK_INT >= 34) applyPaletteColors(view, palette)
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
private fun applyPaletteColors(view: AppWidgetHostView, palette: NephoPalette) {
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
    view.setColorResources(mapping)
}
