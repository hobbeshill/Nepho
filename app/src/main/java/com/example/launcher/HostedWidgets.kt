package com.example.launcher

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Build

/** Shared [AppWidgetHost] so third-party home screen widgets can be placed inside Nepho drawers. */
object HostedWidgets {
    private const val HOST_ID = 0x4E50

    @Volatile
    private var host: AppWidgetHost? = null

    fun host(context: Context): AppWidgetHost =
        host ?: synchronized(this) {
            host ?: AppWidgetHost(context.applicationContext, HOST_ID).also { host = it }
        }

    fun manager(context: Context): AppWidgetManager = AppWidgetManager.getInstance(context)

    fun installedProviders(context: Context): List<AppWidgetProviderInfo> =
        manager(context).installedProviders
            .filter { (it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) != 0 }
            .filter {
                // Same rule launchers use: honor widgets that ask not to be offered in the picker.
                Build.VERSION.SDK_INT < Build.VERSION_CODES.P ||
                    (it.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER) == 0
            }
            .sortedBy { it.loadLabel(context.packageManager).lowercase() }
}
