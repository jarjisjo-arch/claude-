package app.hourglass.focus

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

/** What focus mode and the timer are allowed to do right now. */
data class PermissionState(
    val appBlocking: Boolean,
    val quietMode: Boolean,
    val notifications: Boolean,
) {
    companion object {
        fun read(ctx: Context) = PermissionState(
            appBlocking = Permissions.appBlockingEnabled(ctx),
            quietMode = QuietMode.hasAccess(ctx),
            notifications = NotificationManagerCompat.from(ctx).areNotificationsEnabled(),
        )
    }
}

object Permissions {
    fun appBlockingEnabled(ctx: Context): Boolean {
        val enabled = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?: return false
        val me = ComponentName(ctx, BlockerService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it.trim()) == me }
    }

    fun openAccessibilitySettings(ctx: Context) =
        launch(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    fun openAppInfo(ctx: Context) =
        launch(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)))

    fun openQuietModeAccess(ctx: Context) =
        launch(ctx, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))

    fun openNotificationSettings(ctx: Context) =
        launch(ctx, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))

    private fun launch(ctx: Context, intent: Intent) {
        try {
            ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            // Some phones lack a specific settings page; fall back to the app's info page.
            try {
                ctx.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            } catch (_: Exception) {
            }
        }
    }
}
