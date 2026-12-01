package app.hourglass.logic

import java.util.Locale

/** "12h 30m", "45m", "2h". Rounds down to the minute. */
fun formatDuration(ms: Long): String {
    val totalMin = ms.coerceAtLeast(0) / MINUTE
    val h = totalMin / 60
    val m = totalMin % 60
    return when {
        h == 0L -> "${m}m"
        m == 0L -> "${h}h"
        else -> "${h}h ${m}m"
    }
}

/** Like [formatDuration] but rounds up to the next [stepMinutes], for "about X a day". */
fun formatDurationRoundedUp(ms: Long, stepMinutes: Long = 5): String {
    val step = stepMinutes * MINUTE
    return formatDuration((ms + step - 1) / step * step)
}

/** A clock face such as "18:42:10". Hours can go past 24. */
fun formatClock(ms: Long, roundUp: Boolean = false): String {
    val positive = ms.coerceAtLeast(0)
    val totalSec = if (roundUp) (positive + 999) / 1000 else positive / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return String.format(Locale.getDefault(), "%d:%02d:%02d", h, m, s)
}

fun plural(n: Int, one: String, many: String = one + "s"): String = "$n ${if (n == 1) one else many}"
