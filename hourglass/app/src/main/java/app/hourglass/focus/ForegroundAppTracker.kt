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

    fun update(now: Long) {
        val events = usage.queryEvents(readFrom(now, lastEventAt), now) ?: return
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED && event.timeStamp >= lastEventAt) {
                packageName = event.packageName
                lastEventAt = event.timeStamp
            }
        }
    }

    companion object {
        const val LOOKBACK_MS = 15 * 60_000L

        /** Where a check starts reading: just before the last app switch seen, but at most 15 minutes back. */
        fun readFrom(now: Long, lastEventAt: Long): Long =
            if (lastEventAt == 0L) now - LOOKBACK_MS else maxOf(now - LOOKBACK_MS, lastEventAt - 2_000)
    }
}
