package app.hourglass.focus

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.SystemClock
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager

data class AppInfo(val pkg: String, val label: String)

object AppCatalog {
    /**
     * Apps that always work during a session, in every mode: the phone, Settings, the keyboard,
     * the home screen and the system screens other apps rely on (permission and share dialogs).
     * Settings stays reachable on purpose: focus mode is easy to leave, never a trap.
     */
    private val alwaysAllowed = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.samsung.android.dialer",
        "com.samsung.android.incallui",
        "com.android.incallui",
        "com.android.emergency",
        "com.google.android.apps.safetyhub",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.intentresolver",
        "com.android.documentsui",
        "com.google.android.documentsui",
        "com.google.android.gms",
        "com.android.stk",
    )

    @Volatile private var cachedEssentials: Set<String>? = null
    @Volatile private var cachedAt = 0L

    fun essentials(ctx: Context): Set<String> {
        val now = SystemClock.elapsedRealtime()
        cachedEssentials?.let { if (now - cachedAt < 60_000) return it }
        val set = HashSet(alwaysAllowed)
        set.add(ctx.packageName)
        try {
            queryActivities(ctx.packageManager, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
                .forEach { set.add(it.activityInfo.packageName) }
        } catch (_: Exception) {
        }
        try {
            ctx.getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let(set::add)
        } catch (_: Exception) {
        }
        try {
            ctx.getSystemService(InputMethodManager::class.java)?.enabledInputMethodList?.forEach { set.add(it.packageName) }
        } catch (_: Exception) {
        }
        cachedEssentials = set
        cachedAt = now
        return set
    }

    /** Apps with an icon in the app drawer, minus the essentials that can never be blocked. */
    fun launchableApps(ctx: Context): List<AppInfo> {
        val pm = ctx.packageManager
        val essentials = essentials(ctx)
        return queryActivities(pm, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
            .asSequence()
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .filter { it.first !in essentials }
            .distinctBy { it.first }
            .map { AppInfo(it.first, it.second) }
            .sortedBy { it.label.lowercase() }
            .toList()
    }

    fun label(ctx: Context, pkg: String): String = try {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) {
        pkg
    }

    fun icon(ctx: Context, pkg: String): Drawable? = try {
        ctx.packageManager.getApplicationIcon(pkg)
    } catch (_: Exception) {
        null
    }

    private fun queryActivities(pm: PackageManager, intent: Intent): List<ResolveInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
}
