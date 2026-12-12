package app.hourglass.focus

import android.annotation.SuppressLint
import android.app.Service
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.annotation.VisibleForTesting
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.hourglass.Graph
import app.hourglass.session.Alarms
import app.hourglass.session.Notifier
import app.hourglass.ui.MainActivity
import app.hourglass.ui.theme.HourglassTheme

/**
 * Runs only while a session that blocks apps is running. Every ~0.7 seconds it checks which app
 * was most recently opened (Usage access: the app switches since the last check, never more than
 * the last 15 minutes and never screen content, see [ForegroundAppTracker]) and covers a blocked
 * app with [BlockActivity]. The session notification is this service's notification, so there's
 * still only one notification.
 *
 * It checks again the moment the screen turns on or the phone is unlocked. If the phone stops it in
 * the background, an alarm once a minute ([Alarms.scheduleFocusCheck]) starts it again. If the
 * phone paused it instead (Samsung's battery saving does, screen off), a blocked app opened
 * meanwhile is read late, and [BlockingGaps] tells the person what happened and how to stop it.
 */
class FocusService : Service() {
    private lateinit var thread: HandlerThread
    private lateinit var worker: Handler
    private val main = Handler(Looper.getMainLooper())

    @Volatile private var foregroundPkg: String? = null
    private var tracker: ForegroundAppTracker? = null
    private var lastBlockedPkg: String? = null
    private var lastBlockAt = 0L
    private var overlay: View? = null
    private var overlayOwner: OverlayOwner? = null

    /** Whether the screen was on at the last check; see [checkOnce]. */
    private var screenWasOn = true

    override fun onBind(intent: Intent?) = null

    /**
     * The screen turning on or the phone being unlocked: check straight away, not after the pause
     * the screen-off checks take. The screen turning off: read the app switches up to then.
     */
    private val wakeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = checkNow()
    }

    override fun onCreate() {
        super.onCreate()
        thread = HandlerThread("hourglass-focus").apply { start() }
        worker = Handler(thread.looper)
        instance = this
        running = true
        val wake = IntentFilter(Intent.ACTION_SCREEN_ON).apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(this, wakeReceiver, wake, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    /**
     * Some phones end an app when it's swiped away from the recent apps, blocking with it. If this
     * one does, the check alarm brings blocking back in a couple of seconds instead of a minute.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        Alarms.scheduleFocusCheck(this, delayMs = 2_000)
    }

    /** Checks the app in front right away (a session just started, resumed or changed). */
    private fun checkNow() {
        worker.removeCallbacks(poll)
        worker.post(poll)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = Notifier.buildSession(this, Graph.repo.data, System.currentTimeMillis())
            ?: Notifier.focusPlaceholder(this)
        try {
            ServiceCompat.startForeground(
                this,
                Notifier.ID_SESSION,
                notification,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                } else {
                    0
                },
            )
        } catch (e: Exception) {
            Log.w(TAG, "Could not start app blocking", e)
            BlockingGaps.blockingStopped(this)
            stopSelf()
            return START_NOT_STICKY
        }
        BlockingGaps.blockingRuns(this)
        checkNow()
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        instance = null
        try {
            unregisterReceiver(wakeReceiver)
        } catch (_: Exception) {
        }
        worker.removeCallbacksAndMessages(null)
        thread.quitSafely()
        main.removeCallbacksAndMessages(null)
        hideOverlay()
        // Keep the notification, then let Notifier update it (paused) or remove it (session over).
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
        Notifier.showSession(this, Graph.repo.data, System.currentTimeMillis())
        super.onDestroy()
    }

    private val poll = object : Runnable {
        override fun run() {
            val next = try {
                checkOnce()
            } catch (e: Exception) {
                Log.w(TAG, "App check failed", e)
                1_000L
            }
            if (next > 0) worker.postDelayed(this, next) else main.post { stopSelf() }
        }
    }

    /** Returns how long to wait before the next check, or 0 when blocking is no longer needed. */
    @VisibleForTesting
    internal fun checkOnce(): Long {
        val rules = FocusRules.current(this)
        if (rules == null || !Permissions.canBlockApps(this)) return 0
        if (getSystemService(PowerManager::class.java)?.isInteractive == false) {
            // Reads the switches up to the screen going off once, so an app opened just before it
            // isn't later taken for one opened while Hourglass was paused.
            if (screenWasOn) updateForegroundApp(rules)
            screenWasOn = false
            return 3_000
        }
        screenWasOn = true
        updateForegroundApp(rules)
        val pkg = foregroundPkg ?: return POLL_MS
        if (rules.blocks(pkg)) block(pkg) else main.post { hideOverlay() }
        return POLL_MS
    }

    /**
     * The app of the most recent "screen opened" event is the one in front. A blocked app opened
     * long before this check read it was open uncovered: the phone had paused Hourglass.
     */
    private fun updateForegroundApp(rules: FocusRules) {
        val reader = tracker ?: getSystemService(UsageStatsManager::class.java)?.let(::ForegroundAppTracker) ?: return
        tracker = reader
        val now = clock()
        val opened = reader.update(now)
        foregroundPkg = reader.packageName
        BlockingGaps.missed(opened, rules, now)?.let { BlockingGaps.appOpened(this, it.pkg, it.at) }
    }

    private fun block(pkg: String) {
        val now = SystemClock.elapsedRealtime()
        if (pkg == lastBlockedPkg && now - lastBlockAt < 1_500) return
        lastBlockedPkg = pkg
        lastBlockAt = now
        main.post {
            try {
                startActivity(
                    Intent(this, BlockActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                        .putExtra(BlockActivity.EXTRA_PKG, pkg),
                )
            } catch (e: Exception) {
                Log.w(TAG, "Could not open the block screen", e)
            }
            // If Android didn't let the block screen open, cover the app with an overlay instead.
            main.postDelayed({
                if (BlockActivity.lastResumedAt < now && FocusRules.current(this)?.blocks(foregroundPkg ?: "") == true) {
                    showOverlay(pkg)
                }
            }, 1_000)
        }
    }

    /** Covers [pkg] with the same "you're focusing" screen, in a window of its own. */
    @VisibleForTesting
    internal fun showOverlay(pkg: String) {
        if (overlay != null || !Permissions.overlay(this)) return
        val wm = getSystemService(WindowManager::class.java) ?: return
        val owner = OverlayOwner()
        val root = object : FrameLayout(this) {
            // Back goes to the home screen, like the screen's own button.
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (event.action == KeyEvent.ACTION_UP) goHome()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }
        root.setViewTreeLifecycleOwner(owner)
        root.setViewTreeSavedStateRegistryOwner(owner)
        root.addView(
            ComposeView(this).apply {
                setContent {
                    HourglassTheme { LiveBlockScreen(pkg, onHome = ::goHome, onOpenHourglass = ::openHourglass) }
                }
            },
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        )
        try {
            owner.resume()
            wm.addView(root, params)
            overlay = root
            overlayOwner = owner
        } catch (e: Exception) {
            owner.destroy()
            Log.w(TAG, "Could not show the block overlay", e)
        }
    }

    private fun hideOverlay() {
        val view = overlay ?: return
        overlay = null
        try {
            getSystemService(WindowManager::class.java)?.removeView(view)
        } catch (_: Exception) {
        }
        overlayOwner?.destroy()
        overlayOwner = null
    }

    private fun goHome() {
        try {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
        hideOverlay()
    }

    private fun openHourglass() {
        try {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
        hideOverlay()
    }

    companion object {
        private const val TAG = "HourglassFocus"
        private const val POLL_MS = 700L

        /** The phone's clock, which app switches are timed by. */
        @VisibleForTesting
        internal var clock: () -> Long = System::currentTimeMillis

        @Volatile
        var running = false
            private set

        // Cleared in onDestroy, so it never outlives the service.
        @SuppressLint("StaticFieldLeak")
        @Volatile
        private var instance: FocusService? = null

        /** Starts or stops app blocking so it matches the current session. */
        fun sync(ctx: Context) {
            val needed = FocusRules.current(ctx) != null && Permissions.canBlockApps(ctx)
            // The next check that blocking is still on (and the way back if anything below fails).
            if (needed) Alarms.scheduleFocusCheck(ctx) else Alarms.cancelFocusCheck(ctx)
            val intent = Intent(ctx, FocusService::class.java)
            val current = instance
            if (needed && current != null) {
                current.main.post { current.checkNow() }
            } else if (needed) {
                try {
                    ContextCompat.startForegroundService(ctx, intent)
                } catch (e: Exception) {
                    // For example Android refusing a start from the background; the check alarm
                    // tries again within a minute, and so does opening the app, which the
                    // notification this posts asks for.
                    Log.w(TAG, "Could not start app blocking", e)
                    BlockingGaps.blockingStopped(ctx)
                }
            } else if (running) {
                ctx.stopService(intent)
            }
        }
    }
}

/**
 * The overlay has no activity, so this gives its screen the lifecycle and saved state that Compose
 * needs: running from when it's shown until it's taken away.
 */
private class OverlayOwner : SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    fun resume() {
        savedState.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
        registry.currentState = Lifecycle.State.DESTROYED
    }
}
