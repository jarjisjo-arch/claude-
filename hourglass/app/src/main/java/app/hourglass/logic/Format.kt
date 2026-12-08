package app.hourglass.logic

import java.util.Locale

/** Hour and minute marks for short durations, by language: "2h 30m", "٢ س ٣٠ د". */
private fun units(locale: Locale): Pair<String, String> = when (locale.language) {
    "ar" -> " س" to " د"
    else -> "h" to "m"
}

/** A whole number in the language's own digits (Arabic can use ٠١٢٣…). */
fun formatNumber(n: Long, locale: Locale = Locale.getDefault()): String = String.format(locale, "%d", n)

/** Whole hours: "0h", "3h" (in Arabic "٣ س"). */
fun formatHours(h: Long, locale: Locale = Locale.getDefault()): String = formatNumber(h, locale) + units(locale).first

/** Hours with one decimal: "3.4h" (in Arabic "٣٫٤ س"). */
fun formatHoursDecimal(ms: Long, locale: Locale = Locale.getDefault()): String =
    String.format(locale, "%.1f", ms.toDouble() / HOUR) + units(locale).first

/** "12h 30m", "45m", "2h" (in Arabic "١٢ س ٣٠ د"). Rounds down to the minute. */
fun formatDuration(ms: Long, locale: Locale = Locale.getDefault()): String {
    val totalMin = ms.coerceAtLeast(0) / MINUTE
    val h = totalMin / 60
    val m = totalMin % 60
    val (hourMark, minuteMark) = units(locale)
    val hours = formatNumber(h, locale) + hourMark
    val minutes = formatNumber(m, locale) + minuteMark
    return when {
        h == 0L -> minutes
        m == 0L -> hours
        else -> "$hours $minutes"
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
