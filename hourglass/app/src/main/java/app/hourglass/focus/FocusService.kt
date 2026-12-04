package app.hourglass.focus

import android.annotation.SuppressLint
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.hourglass.Graph
import app.hourglass.session.Notifier
import app.hourglass.ui.MainActivity

/**
 * Runs only while a session that blocks apps is running. Every ~0.7 seconds it checks which app
 * was most recently opened (Usage access: just the last few seconds of app switches, never screen
 * content) and covers a blocked app with [BlockActivity]. The session notification is this
 * service's notification, so there's still only one notification.
 */
class FocusService : Service() {
    private lateinit var thread: HandlerThread
    private lateinit var worker: Handler
    private val main = Handler(Looper.getMainLooper())

    @Volatile private var foregroundPkg: String? = null
    private var lastEventAt = 0L
    private var lastBlockedPkg: String? = null
    private var lastBlockAt = 0L
    private var overlay: View? = null

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        thread = HandlerThread("hourglass-focus").apply { start() }
        worker = Handler(thread.looper)
        instance = this
        running = true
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
            stopSelf()
            return START_NOT_STICKY
        }
        checkNow()
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        instance = null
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
    private fun checkOnce(): Long {
        val rules = FocusRules.current(this)
        if (rules == null || !Permissions.canBlockApps(this)) return 0
        if (getSystemService(PowerManager::class.java)?.isInteractive == false) return 3_000
        updateForegroundApp()
        val pkg = foregroundPkg ?: return POLL_MS
        if (rules.blocks(pkg)) block(pkg) else main.post { hideOverlay() }
        return POLL_MS
    }

    /** The app of the most recent "screen opened" event is the one in front. */
    private fun updateForegroundApp() {
        val usage = getSystemService(UsageStatsManager::class.java) ?: return
        val now = System.currentTimeMillis()
        val from = if (lastEventAt == 0L) now - 60 * 60_000L else lastEventAt - 2_000
        val events = usage.queryEvents(from, now)
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED && event.timeStamp >= lastEventAt) {
                foregroundPkg = event.packageName
                lastEventAt = event.timeStamp
            }
        }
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

    private fun showOverlay(pkg: String) {
        if (overlay != null || !Permissions.overlay(this)) return
        val wm = getSystemService(WindowManager::class.java) ?: return
        val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val background = if (dark) 0xFF141218.toInt() else 0xFFFFFBFE.toInt()
        val textColor = if (dark) 0xFFE6E1E5.toInt() else 0xFF1C1B1F.toInt()
        val goal = FocusRules.current(this)?.goalName ?: "your goal"

        val root = object : LinearLayout(this) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (event.action == KeyEvent.ACTION_UP) goHome()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }
        root.orientation = LinearLayout.VERTICAL
        root.gravity = Gravity.CENTER
        root.setBackgroundColor(background)
        root.setPadding(dp(32), dp(32), dp(32), dp(32))
        root.addView(
            TextView(this).apply {
                text = "${AppCatalog.label(this@FocusService, pkg)} is blocked"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
                setTextColor(textColor)
                gravity = Gravity.CENTER
            },
        )
        root.addView(
            TextView(this).apply {
                text = "You're focusing on $goal. It opens again when you pause or stop the session."
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setTextColor(textColor)
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, dp(28))
            },
        )
        root.addView(Button(this).apply { text = "Go to home screen"; setOnClickListener { goHome() } })
        root.addView(Button(this).apply { text = "Open Hourglass"; setOnClickListener { openHourglass() } })

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        )
        try {
            wm.addView(root, params)
            overlay = root
        } catch (e: Exception) {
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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val TAG = "HourglassFocus"
        private const val POLL_MS = 700L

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
            val intent = Intent(ctx, FocusService::class.java)
            val current = instance
            if (needed && current != null) {
                current.main.post { current.checkNow() }
            } else if (needed) {
                try {
                    ContextCompat.startForegroundService(ctx, intent)
                } catch (e: Exception) {
                    // For example Android refusing a start from the background; the next time the
                    // app is opened it tries again.
                    Log.w(TAG, "Could not start app blocking", e)
                }
            } else if (running) {
                ctx.stopService(intent)
            }
        }
    }
}
