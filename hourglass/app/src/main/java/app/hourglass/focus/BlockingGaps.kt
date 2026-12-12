package app.hourglass.focus

import android.content.Context
import android.os.SystemClock
import androidx.annotation.VisibleForTesting
import app.hourglass.session.Notifier
import app.hourglass.ui.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Times the phone paused or stopped Hourglass in the background (to save battery) while apps were
 * blocked, so the person can be told what happened and how to stop it, instead of finding blocked
 * apps opening for no clear reason.
 *
 * A paused Hourglass runs no code, so it can't notice at the time. It notices afterwards: while
 * the screen is on it reads app switches every 0.7 seconds, so a blocked app's switch read more
 * than [LATE_MS] after it happened means Hourglass wasn't running, and the app opened uncovered.
 * Kept in memory only, like the rest of what app blocking reads.
 */
object BlockingGaps {
    /**
     * [pkg] opened at [at] (the phone's clock) while Hourglass was paused; null [pkg]: Android
     * didn't let blocking start again ([blockingStopped]). [backgroundAllowed]: Hourglass was
     * already allowed to keep running in the background then, so that alone doesn't fix it.
     */
    data class Gap(val pkg: String?, val at: Long, val backgroundAllowed: Boolean)

    /** Read this late, an app switch happened while Hourglass wasn't running. */
    const val LATE_MS = 10_000L

    /** At most one notification of each kind per half hour; the app itself shows each gap. */
    private const val NOTIFY_EVERY_MS = 30 * 60_000L

    private val _last = MutableStateFlow<Gap?>(null)

    /** The latest gap not yet dismissed. */
    val last: StateFlow<Gap?> = _last.asStateFlow()

    @Volatile private var pausedNotifiedAt: Long? = null
    @Volatile private var stoppedNotifiedAt: Long? = null

    /** Sessions already asked about background running, so each asks at most once. */
    private val asked = mutableSetOf<String>()

    /** The latest of [opened] that a running Hourglass would have covered, but that was read too late to. */
    fun missed(opened: List<ForegroundAppTracker.Opened>, rules: FocusRules, now: Long): ForegroundAppTracker.Opened? {
        val since = rules.runningSince ?: return null
        return opened.lastOrNull { now - it.at > LATE_MS && it.at >= since && rules.blocks(it.pkg) }
    }

    /** [pkg] opened at [at] and stayed uncovered because the phone had paused Hourglass. */
    fun appOpened(ctx: Context, pkg: String, at: Long) {
        _last.value = Gap(pkg, at, Permissions.background(ctx))
        // Someone looking at Hourglass sees it there.
        if (MainActivity.inFront || recently(pausedNotifiedAt)) return
        pausedNotifiedAt = SystemClock.elapsedRealtime()
        Notifier.showBlockingPaused(ctx, AppCatalog.label(ctx, pkg))
    }

    /** The phone stopped Hourglass, and Android didn't let blocking start again from the background. */
    fun blockingStopped(ctx: Context) {
        _last.value = Gap(null, System.currentTimeMillis(), Permissions.background(ctx))
        if (recently(stoppedNotifiedAt)) return
        stoppedNotifiedAt = SystemClock.elapsedRealtime()
        Notifier.showBlockingStopped(ctx)
    }

    /** Blocking runs again: "blocking stopped" no longer holds. */
    fun blockingRuns(ctx: Context) {
        stoppedNotifiedAt = null
        Notifier.cancel(ctx, Notifier.ID_BLOCKING_STOPPED)
    }

    private fun recently(at: Long?) = at != null && SystemClock.elapsedRealtime() - at < NOTIFY_EVERY_MS

    /** "Not now" or "OK" on what the app shows. */
    fun dismiss() {
        _last.value = null
    }

    /** True the first time it's called for [sessionId]. */
    fun firstAskFor(sessionId: String): Boolean = synchronized(asked) { asked.add(sessionId) }

    /** A new process starts with none of this; tests start each one the same way. */
    @VisibleForTesting
    fun reset() {
        _last.value = null
        pausedNotifiedAt = null
        stoppedNotifiedAt = null
        synchronized(asked) { asked.clear() }
    }
}
