package app.hourglass.logic

import app.hourglass.data.AppData
import app.hourglass.data.Goal
import app.hourglass.data.Reminder
import app.hourglass.data.Segment
import app.hourglass.data.Session
import app.hourglass.data.Settings
import app.hourglass.data.TargetChange
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

const val MINUTE = 60_000L
const val HOUR = 60 * MINUTE

/** A calendar week in the phone's time zone, starting at midnight of [startDate]. */
data class Week(val startDate: LocalDate, val zone: ZoneId) {
    val startMs: Long = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
    val endMs: Long = startDate.plusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()
    val lastDate: LocalDate get() = startDate.plusDays(6)
    val days: List<LocalDate> get() = (0L..6L).map { startDate.plusDays(it) }

    fun prev() = Week(startDate.minusWeeks(1), zone)
    fun next() = Week(startDate.plusWeeks(1), zone)
    fun plusWeeks(n: Long) = Week(startDate.plusWeeks(n), zone)

    operator fun contains(ms: Long): Boolean = ms >= startMs && ms < endMs
}

fun firstDayOf(settings: Settings, locale: Locale = Locale.getDefault()): DayOfWeek =
    if (settings.weekStart in 1..7) DayOfWeek.of(settings.weekStart)
    else WeekFields.of(locale).firstDayOfWeek

fun toDate(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

fun dayStartMs(date: LocalDate, zone: ZoneId): Long = date.atStartOfDay(zone).toInstant().toEpochMilli()

fun weekOfDate(date: LocalDate, firstDay: DayOfWeek, zone: ZoneId): Week =
    Week(date.with(TemporalAdjusters.previousOrSame(firstDay)), zone)

fun weekOf(ms: Long, firstDay: DayOfWeek, zone: ZoneId): Week = weekOfDate(toDate(ms, zone), firstDay, zone)

fun overlapMs(s: Segment, from: Long, to: Long): Long = (min(s.end, to) - max(s.start, from)).coerceAtLeast(0)

/** Total time per calendar day, splitting segments that cross midnight. */
fun dailyTotals(segments: Iterable<Segment>, zone: ZoneId): Map<LocalDate, Long> {
    val totals = HashMap<LocalDate, Long>()
    for (s in segments) {
        var t = s.start
        while (t < s.end) {
            val date = toDate(t, zone)
            val pieceEnd = min(s.end, dayStartMs(date.plusDays(1), zone))
            totals.merge(date, pieceEnd - t, Long::plus)
            t = pieceEnd
        }
    }
    return totals
}

/** Total time per week, keyed by the week's first day. */
fun weeklyTotals(segments: Iterable<Segment>, firstDay: DayOfWeek, zone: ZoneId): Map<LocalDate, Long> {
    val totals = HashMap<LocalDate, Long>()
    for ((date, ms) in dailyTotals(segments, zone)) {
        totals.merge(date.with(TemporalAdjusters.previousOrSame(firstDay)), ms, Long::plus)
    }
    return totals
}

/** Total time for each hour of the day (0-23). */
fun hourOfDayTotals(segments: Iterable<Segment>, zone: ZoneId): LongArray {
    val totals = LongArray(24)
    for (s in segments) {
        var t = s.start
        while (t < s.end) {
            val zdt = Instant.ofEpochMilli(t).atZone(zone)
            val nextHour = zdt.truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant().toEpochMilli()
            val pieceEnd = min(s.end, nextHour)
            totals[zdt.hour] += pieceEnd - t
            t = pieceEnd
        }
    }
    return totals
}

/** The target that applied during [week]: the latest change made on or before the week's last day. */
fun Goal.targetFor(week: Week): TargetChange {
    val lastDay = week.lastDate.toEpochDay()
    return targets.filter { it.fromEpochDay <= lastDay }.maxByOrNull { it.fromEpochDay }
        ?: targets.minBy { it.fromEpochDay }
}

/** Returns this goal with a new target that applies from [today] (and so to the current week). */
fun Goal.withTarget(targetMinutes: Int, minimumMinutes: Int?, today: LocalDate): Goal {
    val day = today.toEpochDay()
    val kept = targets.filter { it.fromEpochDay != day }
    val latest = kept.maxByOrNull { it.fromEpochDay }
    if (latest != null && latest.targetMinutes == targetMinutes && latest.minimumMinutes == minimumMinutes) {
        return copy(targets = kept)
    }
    return copy(targets = (kept + TargetChange(day, targetMinutes, minimumMinutes)).sortedBy { it.fromEpochDay })
}

enum class PaceStatus { REACHED, AHEAD, ON_TRACK, BEHIND }

data class Pace(
    val doneMs: Long,
    val targetMs: Long,
    val minimumMs: Long?,
    /** Days left in the week, counting today. */
    val daysLeft: Int,
    /** How much should be done by the start of today to be exactly on pace. */
    val expectedMs: Long,
    val status: PaceStatus,
) {
    val remainingMs: Long get() = (targetMs - doneMs).coerceAtLeast(0)
    val extraMs: Long get() = (doneMs - targetMs).coerceAtLeast(0)
    /** Positive when ahead of pace, negative when behind. */
    val diffMs: Long get() = doneMs - expectedMs
    val perDayMs: Long get() = if (remainingMs == 0L) 0L else (remainingMs + daysLeft - 1) / daysLeft
    val minimumReached: Boolean get() = minimumMs != null && doneMs >= minimumMs
}

/**
 * Pace is measured against whole days: on the first day nothing is expected yet, and by the
 * start of each later day a matching share of the target should be done. A goal created
 * part-way through the week is measured from the day it was created, so a goal made today
 * is never "behind" today.
 */
fun pace(doneMs: Long, target: TargetChange, week: Week, now: Long, createdAt: Long? = null): Pace {
    val today = toDate(now, week.zone)
    val created = createdAt?.let { toDate(it, week.zone) }
    val firstDay = if (created != null && created.isAfter(week.startDate) && !created.isAfter(week.lastDate)) {
        created
    } else {
        week.startDate
    }
    val totalDays = ChronoUnit.DAYS.between(firstDay, week.lastDate).toInt() + 1
    val dayIndex = ChronoUnit.DAYS.between(firstDay, today).toInt().coerceIn(0, totalDays - 1)
    val targetMs = target.targetMs
    val expected = targetMs * dayIndex / totalDays
    val tolerance = max(15 * MINUTE, targetMs * 3 / 100)
    val diff = doneMs - expected
    val status = when {
        doneMs >= targetMs -> PaceStatus.REACHED
        diff >= tolerance -> PaceStatus.AHEAD
        diff <= -tolerance -> PaceStatus.BEHIND
        else -> PaceStatus.ON_TRACK
    }
    return Pace(doneMs, targetMs, target.minimumMs, totalDays - dayIndex, expected, status)
}

/** The next time a reminder goes off after [after], or null if it has no days or is off. */
fun nextReminderAt(reminder: Reminder, after: Long, zone: ZoneId): Long? {
    if (!reminder.enabled || reminder.days.isEmpty()) return null
    val startDate = toDate(after, zone)
    for (offset in 0L..7L) {
        val date = startDate.plusDays(offset)
        if (date.dayOfWeek.value !in reminder.days) continue
        // The local clock time on that day, so a daylight-saving change doesn't shift it by an hour.
        val time = java.time.LocalTime.of(reminder.minuteOfDay / 60 % 24, reminder.minuteOfDay % 60)
        val at = date.atTime(time).atZone(zone).toInstant().toEpochMilli()
        if (at > after) return at
    }
    return null
}

enum class WeekResult { REACHED, MINIMUM, MISSED, IN_PROGRESS }

fun weekResult(doneMs: Long, target: TargetChange, finished: Boolean): WeekResult = when {
    doneMs >= target.targetMs -> WeekResult.REACHED
    !finished -> WeekResult.IN_PROGRESS
    target.minimumMs?.let { doneMs >= it } == true -> WeekResult.MINIMUM
    else -> WeekResult.MISSED
}

/**
 * Weeks in a row where the goal's minimum (or the target, if there's no minimum) was met.
 * The current week counts once it's met; an unfinished current week doesn't break the streak.
 */
fun streak(goal: Goal, weekly: Map<LocalDate, Long>, current: Week, firstDay: DayOfWeek): Int {
    fun met(week: Week): Boolean {
        val t = goal.targetFor(week)
        val need = t.minimumMs ?: t.targetMs
        return (weekly[week.startDate] ?: 0L) >= need
    }
    val createdWeekStart = weekOf(goal.createdAt, firstDay, current.zone).startDate
    var count = if (met(current)) 1 else 0
    var week = current.prev()
    while (!week.startDate.isBefore(createdWeekStart)) {
        if (!met(week)) break
        count++
        week = week.prev()
    }
    return count
}

// ---- Queries over the saved data -------------------------------------------------------------

/** Every counted segment for a goal, including the running session up to [now]. */
fun AppData.segmentsFor(goalId: String, now: Long): List<Segment> {
    val result = ArrayList<Segment>()
    for (s in sessions) if (s.goalId == goalId) result.addAll(s.segments)
    active?.takeIf { it.goalId == goalId }?.let { result.addAll(it.liveSegments(now)) }
    return result
}

fun AppData.allSegments(now: Long): List<Segment> {
    val result = ArrayList<Segment>()
    for (s in sessions) result.addAll(s.segments)
    active?.let { result.addAll(it.liveSegments(now)) }
    return result
}

fun AppData.msInRange(goalId: String, from: Long, to: Long, now: Long): Long =
    segmentsFor(goalId, now).sumOf { overlapMs(it, from, to) }

fun AppData.msInWeek(goalId: String, week: Week, now: Long): Long = msInRange(goalId, week.startMs, week.endMs, now)

/** The most recent session for a goal that has notes. */
fun AppData.lastNoteFor(goalId: String): Session? =
    sessions.filter { it.goalId == goalId && it.hasNote }.maxByOrNull { it.end }

data class GoalProgress(
    val goal: Goal,
    val target: TargetChange,
    val pace: Pace,
    val streak: Int,
    val lastNote: Session?,
) {
    val doneMs: Long get() = pace.doneMs
}

fun AppData.progressFor(goal: Goal, now: Long, firstDay: DayOfWeek, zone: ZoneId): GoalProgress {
    val week = weekOf(now, firstDay, zone)
    val weekly = weeklyTotals(segmentsFor(goal.id, now), firstDay, zone)
    val target = goal.targetFor(week)
    val done = weekly[week.startDate] ?: 0L
    return GoalProgress(
        goal = goal,
        target = target,
        pace = pace(done, target, week, now, goal.createdAt),
        streak = streak(goal, weekly, week, firstDay),
        lastNote = lastNoteFor(goal.id),
    )
}
