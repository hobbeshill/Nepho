package com.example.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.example.R
import com.example.launcher.LauncherAppInfo

/**
 * Long-press actions for an app: uninstall, clear data (via the system App info screen,
 * since Android does not let third-party apps clear other apps' data), and notification settings.
 */
@Composable
fun AppActionsDialog(
    app: LauncherAppInfo,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(app.label) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                ActionRow(R.string.app_action_uninstall, "app_action_uninstall") {
                    startSafely(context, Intent(Intent.ACTION_DELETE, packageUri(app)))
                    onDismiss()
                }
                ActionRow(R.string.app_action_clear_data, "app_action_clear_data") {
                    startSafely(context, appDetailsIntent(app))
                    onDismiss()
                }
                ActionRow(R.string.app_action_notifications, "app_action_notifications") {
                    startSafely(
                        context,
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, app.packageName)
                    )
                    onDismiss()
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.tasks_edit_cancel)) }
        }
    )
}

@Composable
private fun ActionRow(labelRes: Int, tag: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().testTag(tag)
    ) {
        Text(
            text = stringResource(labelRes),
            textAlign = TextAlign.Start,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun packageUri(app: LauncherAppInfo): Uri = Uri.fromParts("package", app.packageName, null)

private fun appDetailsIntent(app: LauncherAppInfo): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(app))

private fun startSafely(context: Context, intent: Intent) {
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
