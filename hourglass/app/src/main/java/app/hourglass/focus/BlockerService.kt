package app.hourglass.focus

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

/**
 * Notices when an app comes to the front and, during a focus session, covers blocked apps
 * with [BlockActivity]. It is configured (res/xml/accessibility_service_config.xml) to receive
 * only "a window changed" events with the app's package name, and it cannot read screen content.
 */
class BlockerService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var foregroundPkg: String? = null
    private var lastBlockedPkg: String? = null
    private var lastBlockAt = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onInterrupt() = Unit

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (!isActivityWindow(pkg, event.className?.toString())) return
        foregroundPkg = pkg
        enforce(pkg)
    }

    /** Re-checks the app in front, e.g. right after a session starts or resumes. */
    fun enforceNow() {
        handler.post { foregroundPkg?.let { enforce(it) } }
    }

    private fun enforce(pkg: String) {
        val rules = try {
            FocusRules.current(this)
        } catch (e: Exception) {
            Log.w(TAG, "Could not read focus rules", e)
            null
        } ?: return
        if (!rules.blocks(pkg)) return
        val now = SystemClock.elapsedRealtime()
        if (pkg == lastBlockedPkg && now - lastBlockAt < 1000) return
        lastBlockedPkg = pkg
        lastBlockAt = now
        showBlockScreen(pkg)
    }

    private fun showBlockScreen(pkg: String) {
        val launchedAt = SystemClock.elapsedRealtime()
        try {
            startActivity(
                Intent(this, BlockActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                    .putExtra(BlockActivity.EXTRA_PKG, pkg),
            )
        } catch (e: Exception) {
            Log.w(TAG, "Could not open the block screen", e)
        }
        // If Android didn't let the block screen open, fall back to the home screen.
        handler.postDelayed({
            if (BlockActivity.lastResumedAt < launchedAt) {
                performGlobalAction(GLOBAL_ACTION_HOME)
                Toast.makeText(this, "${AppCatalog.label(this, pkg)} is blocked while you focus", Toast.LENGTH_SHORT).show()
            }
        }, 800)
    }

    /** Ignores pop-ups, keyboards and overlays: only real app screens count. */
    private fun isActivityWindow(pkg: String, cls: String?): Boolean {
        if (cls == null) return false
        if (pkg == packageName) return true
        return try {
            val component = ComponentName(pkg, cls)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getActivityInfo(component, PackageManager.ComponentInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getActivityInfo(component, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    companion object {
        private const val TAG = "HourglassBlocker"

        @Volatile
        var instance: BlockerService? = null
            private set
    }
}
