package app.hourglass.focus

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager

/**
 * Which app is in front, worked out from Usage access's "app opened" events. Each check reads only
 * the app switches since the previous one, and never more than the last [LOOKBACK_MS]. Nothing is
 * saved: the app's name lives in memory only while a session that blocks apps is running.
 */
class ForegroundAppTracker(private val usage: UsageStatsManager) {
    /** The app in front, or null until one has been opened within the last [LOOKBACK_MS]. */
    var packageName: String? = null
        private set
    private var lastEventAt = 0L

    /** [pkg] was opened at [at] (the phone's clock). */
    data class Opened(val pkg: String, val at: Long)

    /**
     * Reads the app switches since the last check and returns the apps opened since then, oldest
     * first. The first check returns only the app in front: the ones before it can't be told apart
     * from apps that were opened, and covered in time, before Hourglass was last stopped.
     */
    fun update(now: Long): List<Opened> {
        // The phone's clock was turned back: app switches from now on carry earlier times than the
        // last one seen, so start counting from the new time instead of ignoring them until the
        // clock catches up (which, with the clock turned back an hour, would stop blocking for an hour).
        if (lastEventAt > now + CLOCK_SLACK_MS) lastEventAt = now
        val first = lastEventAt == 0L
        val seenUpTo = lastEventAt
        val events = usage.queryEvents(readFrom(now, lastEventAt), now) ?: return emptyList()
        val opened = mutableListOf<Opened>()
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED && event.timeStamp >= lastEventAt) {
                packageName = event.packageName
                lastEventAt = event.timeStamp
                // Each check reads again from just before the last switch, so only later ones are new.
                if (first || event.timeStamp > seenUpTo) opened += Opened(event.packageName, event.timeStamp)
            }
        }
        return if (first) opened.takeLast(1) else opened
    }

    companion object {
        const val LOOKBACK_MS = 15 * 60_000L

        /** Android can time an app switch up to about 2 seconds off the clock; more than that is a clock change. */
        private const val CLOCK_SLACK_MS = 3_000L

        /** Where a check starts reading: just before the last app switch seen, but at most 15 minutes back. */
        fun readFrom(now: Long, lastEventAt: Long): Long =
            if (lastEventAt == 0L) now - LOOKBACK_MS else maxOf(now - LOOKBACK_MS, lastEventAt - 2_000)
    }
}
