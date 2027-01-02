package com.example.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.FilterQuality
import com.example.data.SupportedApp
import com.example.ui.theme.LocalCalmVisualPrefs
import com.example.ui.theme.toGameBoyPixels
import com.example.launcher.LauncherAppCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shows the real launcher icon of a messaging app (Gmail, Messages, GroupMe, ...) wherever
 * the feed references it, falling back to the app's colored short badge when the package
 * isn't installed or its icon can't be loaded.
 */
@Composable
fun SupportedAppIcon(
    app: SupportedApp,
    size: Dp,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = size / 4,
    packageName: String = app.packageName,
    colorFilter: ColorFilter? = null
) {
    val context = LocalContext.current
    val iconBitmap by produceState<ImageBitmap?>(initialValue = null, packageName) {
        value = withContext(Dispatchers.IO) {
            LauncherAppCatalog.loadAppIconBitmap(context, packageName)
        }
    }

    val loaded = iconBitmap
    if (loaded != null) {
        val gbPrefs = LocalCalmVisualPrefs.current
        val gameBoy = gbPrefs.gameBoyMode
        val shown = remember(loaded, gameBoy, gbPrefs.gameBoyBrightness, gbPrefs.gameBoyBgColor, gbPrefs.gameBoyInkColor) {
            if (gameBoy) {
                loaded.toGameBoyPixels(
                    com.example.ui.theme.gameBoyShades(
                        gbPrefs.gameBoyBrightness, gbPrefs.gameBoyBgColor, gbPrefs.gameBoyInkColor
                    )
                )
            } else loaded
        }
        Image(
            bitmap = shown,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            filterQuality = if (gameBoy) FilterQuality.None else FilterQuality.Low,
            colorFilter = if (gameBoy) null else colorFilter,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius))
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius))
                .background(app.accentColor.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = app.shortBadge,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = app.accentColor,
                maxLines = 1
            )
        }
    }
}
