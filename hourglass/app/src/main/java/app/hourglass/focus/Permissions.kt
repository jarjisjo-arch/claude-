package app.hourglass.focus

import android.Manifest
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

/** What focus mode and the timer are allowed to do right now. */
data class PermissionState(
    /** Usage access: lets Hourglass see which app is open. */
    val usageAccess: Boolean,
    /** Display over other apps: lets Hourglass show the block screen over another app. */
    val overlay: Boolean,
    val quietMode: Boolean,
    val notifications: Boolean,
    /** The phone's battery saving leaves Hourglass running, so blocking isn't stopped mid-session. */
    val background: Boolean = true,
) {
    /** Both switches app blocking needs to work. */
    val appBlocking: Boolean get() = usageAccess && overlay

    /** App blocking works and also stays on for the whole session. */
    val appBlockingReady: Boolean get() = appBlocking && background

    companion object {
        fun read(ctx: Context) = PermissionState(
            usageAccess = Permissions.usageAccess(ctx),
            overlay = Permissions.overlay(ctx),
            quietMode = QuietMode.hasAccess(ctx),
            notifications = NotificationManagerCompat.from(ctx).areNotificationsEnabled(),
            background = Permissions.background(ctx),
        )
    }
}

object Permissions {
    fun usageAccess(ctx: Context): Boolean {
        val appOps = ctx.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        return if (mode == AppOpsManager.MODE_DEFAULT) {
            ctx.checkSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    }

    fun overlay(ctx: Context): Boolean = Settings.canDrawOverlays(ctx)

    fun canBlockApps(ctx: Context): Boolean = usageAccess(ctx) && overlay(ctx)

    /** True when the phone's battery saving leaves Hourglass running in the background. */
    fun background(ctx: Context): Boolean =
        ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) ?: true

    /**
     * Asks, in Android's own dialog, for Hourglass to keep running in the background. Without it
     * phones (Samsung's especially) can stop Hourglass to save battery, and app blocking with it.
     */
    @SuppressLint("BatteryLife") // App blocking only works while Hourglass runs; installed from a link, not Google Play.
    fun allowBackground(ctx: Context) {
        val ask = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.fromParts("package", ctx.packageName, null))
        // Without that dialog, Hourglass's own app info page has the setting (under Battery), which
        // is easier to find than the phone's list of every app.
        if (!tryLaunch(ctx, ask)) openAppInfo(ctx)
    }

    /** Opens Hourglass's own Usage access switch where the phone supports it, otherwise the list. */
    fun openUsageAccess(ctx: Context) {
        val direct = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
        if (!tryLaunch(ctx, direct)) launch(ctx, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    fun openOverlaySettings(ctx: Context) {
        val direct = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", ctx.packageName, null))
        if (!tryLaunch(ctx, direct)) launch(ctx, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
    }

    fun openAppInfo(ctx: Context) =
        launch(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)))

    fun openQuietModeAccess(ctx: Context) =
        launch(ctx, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))

    fun openNotificationSettings(ctx: Context) =
        launch(ctx, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))

    private fun tryLaunch(ctx: Context, intent: Intent): Boolean = try {
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: Exception) {
        false
    }

    private fun launch(ctx: Context, intent: Intent) {
        // Some phones lack a specific settings page; fall back to the app's info page.
        if (!tryLaunch(ctx, intent)) {
            tryLaunch(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)))
        }
    }
}
