package app.hourglass.logic

import app.hourglass.data.AppData
import app.hourglass.data.FreeTime
import app.hourglass.data.Goal
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.floor
import kotlin.math.roundToLong

/** Plans are made in steps of this size, so they read as "1h 25m", never "1h 23m". */
const val PLAN_STEP_MS = 5 * MINUTE

/** How much of the week's free time one goal asks for, and how much of it is done. */
data class GoalShare(val goal: Goal, val targetMs: Long, val doneMs: Long) {
    val leftMs: Long get() = (targetMs - doneMs).coerceAtLeast(0)
}

/**
 * One goal on one day. For a past day [ms] is what was done; for today and later days it's the
 * plan, and [doneMs] is what's been done towards it so far.
 */
data class PlanItem(val goal: Goal, val ms: Long, val doneMs: Long)

data class PlanDay(
    val date: LocalDate,
    val freeMs: Long,
    val isPast: Boolean,
    val isToday: Boolean,
    val items: List<PlanItem>,
) {
    val plannedMs: Long get() = items.sumOf { it.ms }
    val doneMs: Long get() = items.sumOf { it.doneMs }
    val isOver: Boolean get() = !isPast && plannedMs > freeMs
}

/** How the week's free time is shared between goals, and a plan for each day. */
data class WeekPlan(
    val week: Week,
    val freeTime: FreeTime,
    /** Free time in the whole week. */
    val freeMs: Long,
    val shares: List<GoalShare>,
    val days: List<PlanDay>,
    /** Free time from the start of today to the end of the week. */
    val freeLeftMs: Long,
) {
    /** What all the goals' weekly targets add up to. */
    val plannedMs: Long get() = shares.sumOf { it.targetMs }
    /** Free time no goal asks for; negative when the goals ask for more than there is. */
    val unplannedMs: Long get() = freeMs - plannedMs
    /** Goal time still to do this week. */
    val neededLeftMs: Long get() = shares.sumOf { it.leftMs }
    val today: PlanDay? get() = days.firstOrNull { it.isToday }
}

/** The free time on one calendar day. */
fun FreeTime.msOn(date: LocalDate): Long = (minutesOn(date.dayOfWeek.value) * MINUTE).roundToLong()

/**
 * The plan for the week that holds [now], or null until the free time has been set.
 *
 * Each goal's time still to do (as of the start of today) is spread over the days left in
 * proportion to their free time. Today's share is fixed for the day, so it doesn't move while
 * you work; whatever today doesn't cover moves on to the later days.
 */
fun AppData.weekPlan(now: Long, firstDay: DayOfWeek, zone: ZoneId): WeekPlan? {
    val free = settings.freeTime ?: return null
    val week = weekOf(now, firstDay, zone)
    val today = toDate(now, zone)
    val days = week.days
    val freeByDay = days.map { free.msOn(it) }
    val todayIndex = days.indexOf(today)
    val freeToday = freeByDay[todayIndex]
    val freeLeft = freeByDay.drop(todayIndex).sum()
    val freeLater = freeLeft - freeToday
    val laterWeights = freeByDay.drop(todayIndex + 1).map { it.toDouble() }

    val goals = goals.filter { it.createdAt < week.endMs }
    val shares = ArrayList<GoalShare>()
    // Per goal: what was done each day, then the plan for today and later days.
    val perDay = Array(7) { ArrayList<PlanItem>() }
    for (goal in goals) {
        val target = goal.targetFor(week).targetMs
        val daily = dailyTotals(segmentsFor(goal.id, now).filter { it.end > week.startMs && it.start < week.endMs }, zone)
        val doneBeforeToday = days.take(todayIndex).sumOf { daily[it] ?: 0L }
        val doneToday = daily[today] ?: 0L
        shares += GoalShare(goal, target, doneBeforeToday + doneToday)

        for (i in 0 until todayIndex) {
            val done = daily[days[i]] ?: 0L
            if (done > 0) perDay[i] += PlanItem(goal, done, done)
        }

        val leftAtDayStart = (target - doneBeforeToday).coerceAtLeast(0)
        val todayPlan = if (freeLeft > 0) roundToStep(leftAtDayStart.toDouble() * freeToday / freeLeft) else 0L
        if (todayPlan > 0 || doneToday > 0) perDay[todayIndex] += PlanItem(goal, todayPlan, doneToday)

        val leftLater = (leftAtDayStart - maxOf(todayPlan, doneToday)).coerceAtLeast(0)
        if (leftLater > 0 && freeLater > 0) {
            val steps = apportion(roundToStep(leftLater.toDouble()) / PLAN_STEP_MS, laterWeights)
            steps.forEachIndexed { j, n ->
                if (n > 0) perDay[todayIndex + 1 + j] += PlanItem(goal, n * PLAN_STEP_MS, 0L)
            }
        }
    }
    val planDays = days.mapIndexed { i, date ->
        PlanDay(date, freeByDay[i], isPast = i < todayIndex, isToday = i == todayIndex, items = perDay[i])
    }
    return WeekPlan(week, free, freeByDay.sum(), shares, planDays, freeLeft)
}

private fun roundToStep(ms: Double): Long = (ms / PLAN_STEP_MS).roundToLong() * PLAN_STEP_MS

/**
 * Splits [units] whole units in proportion to [weights] so the parts add up to exactly [units]
 * (the largest-remainder method). All-zero weights split evenly.
 */
fun apportion(units: Long, weights: List<Double>): List<Long> {
    if (weights.isEmpty()) return emptyList()
    if (units <= 0) return weights.map { 0L }
    val w = if (weights.all { it <= 0.0 }) weights.map { 1.0 } else weights.map { it.coerceAtLeast(0.0) }
    val sum = w.sum()
    val exact = w.map { units * it / sum }
    val parts = exact.map { floor(it).toLong() }.toMutableList()
    var left = units - parts.sum()
    // Hand the leftover units to the biggest remainders; ties go to the earlier one.
    val order = exact.indices.sortedWith(compareByDescending<Int> { exact[it] - parts[it] }.thenBy { it })
    for (i in order) {
        if (left <= 0) break
        if (w[i] > 0.0) {
            parts[i]++
            left--
        }
    }
    return parts
}

enum class FitMode {
    /** Every goal grows or shrinks by the same factor, so their balance stays as it is. */
    KEEP_BALANCE,

    /** Every goal gets the same time. */
    SHARE_EVENLY,
}

/** Targets are fitted in steps of this many minutes. */
const val FIT_STEP_MINUTES = 15

/**
 * New weekly targets (in minutes, by goal id) that share exactly [freeMinutes] between [shares],
 * rounded to quarter hours. Every goal keeps at least one quarter hour.
 */
fun fitTargets(shares: List<GoalShare>, freeMinutes: Int, mode: FitMode): Map<String, Int> {
    if (shares.isEmpty()) return emptyMap()
    val units = (freeMinutes / FIT_STEP_MINUTES).toLong()
    val weights = when (mode) {
        FitMode.KEEP_BALANCE -> shares.map { it.targetMs.toDouble() }
        FitMode.SHARE_EVENLY -> shares.map { 1.0 }
    }
    // One quarter hour each first, then the rest by weight.
    val extra = apportion((units - shares.size).coerceAtLeast(0), weights)
    return shares.mapIndexed { i, s -> s.goal.id to ((1 + extra[i]) * FIT_STEP_MINUTES).toInt() }.toMap()
}
