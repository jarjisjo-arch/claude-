package app.hourglass.logic

import android.content.res.Resources
import app.hourglass.R
import app.hourglass.data.RepeatEvery
import app.hourglass.data.TaskDraft
import app.hourglass.data.TaskItem
import app.hourglass.data.TaskRepeat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** The Tasks tab's sections. */
data class TaskGroups(
    val overdue: List<TaskItem>,
    val today: List<TaskItem>,
    /** Due after today but before the week is over, including "any day this week" tasks. */
    val thisWeek: List<TaskItem>,
    val later: List<TaskItem>,
    val someday: List<TaskItem>,
    val done: List<TaskItem>,
) {
    /** What the tab's badge counts: what's due today or already late. */
    val dueNowCount: Int get() = overdue.size + today.size
}

fun weekStartOf(date: LocalDate, firstDay: DayOfWeek): LocalDate = date.with(TemporalAdjusters.previousOrSame(firstDay))

fun weekEndOf(date: LocalDate, firstDay: DayOfWeek): LocalDate = weekStartOf(date, firstDay).plusDays(6)

/**
 * The last day the task is due on: its date, or for a whole-week task the last day of its week.
 * A whole-week task's week is the one around the middle of the week it was saved for, so it stays
 * in nearly the same days if the first day of the week is changed in Settings.
 */
fun TaskItem.deadline(firstDay: DayOfWeek): LocalDate? = deadlineOf(dueEpochDay, wholeWeek, firstDay)

fun TaskDraft.deadline(firstDay: DayOfWeek): LocalDate? = deadlineOf(dueEpochDay, wholeWeek, firstDay)

private fun deadlineOf(dueEpochDay: Long?, wholeWeek: Boolean, firstDay: DayOfWeek): LocalDate? {
    val date = LocalDate.ofEpochDay(dueEpochDay ?: return null)
    return if (wholeWeek) weekEndOf(date.minusDays(3), firstDay) else date
}

/** By date; on the same day, tasks with that exact date first, then by time, then oldest first. */
private fun order(firstDay: DayOfWeek) = compareBy<TaskItem>(
    { it.deadline(firstDay) },
    { it.wholeWeek },
    { it.dueMinute ?: Int.MAX_VALUE },
    { it.createdAt },
)

fun groupTasks(tasks: List<TaskItem>, today: LocalDate, firstDay: DayOfWeek): TaskGroups {
    val weekEnd = weekEndOf(today, firstDay)
    val open = tasks.filter { !it.isDone }
    val dated = open.mapNotNull { task -> task.deadline(firstDay)?.let { task to it } }
    fun dueWhen(test: (LocalDate) -> Boolean) = dated.filter { test(it.second) }.map { it.first }.sortedWith(order(firstDay))
    return TaskGroups(
        overdue = dueWhen { it < today },
        // A whole-week task joins Today on the last day of its week.
        today = dueWhen { it == today },
        thisWeek = dueWhen { it > today && it <= weekEnd },
        later = dueWhen { it > weekEnd },
        someday = open.filter { it.dueEpochDay == null }.sortedBy { it.createdAt },
        done = tasks.filter { it.isDone }.sortedByDescending { it.doneAt },
    )
}

/** For a whole-week task: 0 for this week, -1 for last week, 1 for next week and so on. */
fun TaskItem.weeksFromNow(today: LocalDate, firstDay: DayOfWeek): Long? =
    if (wholeWeek) deadline(firstDay)?.let { weeksBetween(today, it, firstDay) } else null

fun TaskDraft.weeksFromNow(today: LocalDate, firstDay: DayOfWeek): Long? =
    if (wholeWeek) deadline(firstDay)?.let { weeksBetween(today, it, firstDay) } else null

private fun weeksBetween(today: LocalDate, weekEnd: LocalDate, firstDay: DayOfWeek): Long =
    ChronoUnit.WEEKS.between(weekEndOf(today, firstDay), weekEnd)

/** When the task's reminder goes off: its date at its time on the local clock, or null without both. */
fun TaskItem.reminderAt(zone: ZoneId): Long? {
    if (wholeWeek) return null
    val day = dueEpochDay ?: return null
    val minute = dueMinute ?: return null
    return LocalDate.ofEpochDay(day).atTime(LocalTime.of(minute / 60 % 24, minute % 60))
        .atZone(zone).toInstant().toEpochMilli()
}

/**
 * Where a repeating task moves when it's ticked off on [today]: the first date of its pattern after
 * both its own date and today. So a late task skips the days that were missed, and one ticked off
 * early moves past its own date. Null if it doesn't repeat.
 */
fun TaskItem.nextDue(today: LocalDate, firstDay: DayOfWeek): LocalDate? {
    val rule = repeat ?: return null
    val due = deadline(firstDay) ?: return null
    if (wholeWeek) {
        // The week after this one, or after the task's own week if that's later.
        return weekEndOf(maxOf(due, weekEndOf(today, firstDay)).plusDays(1), firstDay)
    }
    val after = maxOf(due, today)
    return when (rule.every) {
        RepeatEvery.DAY -> after.plusDays(1)
        RepeatEvery.WEEK -> {
            val days = rule.days.filter { it in 1..7 }.ifEmpty { listOf(due.dayOfWeek.value) }
            (1L..7L).map { after.plusDays(it) }.first { it.dayOfWeek.value in days }
        }
        RepeatEvery.MONTH -> {
            val dayOfMonth = rule.monthDay.takeIf { it in 1..31 } ?: due.dayOfMonth
            generateSequence(YearMonth.from(after)) { it.plusMonths(1) }
                .map { it.atDay(minOf(dayOfMonth, it.lengthOfMonth())) }
                .first { it > after }
        }
    }
}

// ---- The task sheet's choices, kept consistent with each other ----------------------------------

/** The repeat choices in the task sheet. */
enum class RepeatChoice { NEVER, DAY, DAYS, WEEK, MONTH }

val TaskDraft.repeatChoice: RepeatChoice
    get() {
        val rule = repeat ?: return RepeatChoice.NEVER
        return when (rule.every) {
            RepeatEvery.DAY -> RepeatChoice.DAY
            RepeatEvery.WEEK -> if (rule.days.isEmpty() || wholeWeek) RepeatChoice.WEEK else RepeatChoice.DAYS
            RepeatEvery.MONTH -> RepeatChoice.MONTH
        }
    }

/** "Today", "Tomorrow" or a picked date. A monthly repeat follows the new date's day of the month. */
fun TaskDraft.onDay(date: LocalDate): TaskDraft = copy(
    dueEpochDay = date.toEpochDay(),
    wholeWeek = false,
    repeat = repeat?.let { if (it.every == RepeatEvery.MONTH) it.copy(monthDay = date.dayOfMonth) else it },
)

/** Any day of the current week. Such a task has no reminder time and can only repeat weekly. */
fun TaskDraft.thisWeek(today: LocalDate, firstDay: DayOfWeek): TaskDraft = copy(
    dueEpochDay = weekEndOf(today, firstDay).toEpochDay(),
    dueMinute = null,
    wholeWeek = true,
    repeat = repeat?.let { TaskRepeat(RepeatEvery.WEEK) },
)

/** No date: nothing to repeat on, so it stops repeating too. */
fun TaskDraft.noDate(): TaskDraft = copy(dueEpochDay = null, dueMinute = null, wholeWeek = false, repeat = null)

/**
 * Picks how the task repeats. Repeating needs a date: without one, "Every week" means any day of
 * this week and the others start today. Only "Every week" fits a whole-week task, so the others
 * move it to today.
 */
fun TaskDraft.repeating(choice: RepeatChoice, today: LocalDate, firstDay: DayOfWeek): TaskDraft {
    if (choice == repeatChoice) return this
    if (choice == RepeatChoice.NEVER) return copy(repeat = null)
    if (choice == RepeatChoice.WEEK) {
        val dated = if (dueEpochDay == null) thisWeek(today, firstDay) else this
        return dated.copy(repeat = TaskRepeat(RepeatEvery.WEEK))
    }
    val dated = if (dueEpochDay == null || wholeWeek) onDay(today) else this
    val date = LocalDate.ofEpochDay(dated.dueEpochDay!!)
    return dated.copy(
        repeat = when (choice) {
            RepeatChoice.DAY -> TaskRepeat(RepeatEvery.DAY)
            RepeatChoice.DAYS -> TaskRepeat(RepeatEvery.WEEK, days = listOf(date.dayOfWeek.value))
            else -> TaskRepeat(RepeatEvery.MONTH, monthDay = date.dayOfMonth)
        },
    )
}

/**
 * The days for "Pick days" (ISO, 1 = Monday). At least one stays chosen. If the task's date isn't
 * one of them any more, it moves to the next chosen day.
 */
fun TaskDraft.withRepeatDays(days: List<Int>, today: LocalDate): TaskDraft {
    val chosen = days.filter { it in 1..7 }.distinct().sorted()
    val due = dueEpochDay
    if (chosen.isEmpty() || due == null || wholeWeek) return this
    val current = LocalDate.ofEpochDay(due)
    val date = if (current.dayOfWeek.value in chosen) {
        current
    } else {
        val from = maxOf(current, today)
        (0L..6L).map { from.plusDays(it) }.first { it.dayOfWeek.value in chosen }
    }
    return copy(dueEpochDay = date.toEpochDay(), repeat = TaskRepeat(RepeatEvery.WEEK, days = chosen))
}

/** Makes a draft's choices fit together before it's saved, whatever the screen did. */
fun TaskDraft.normalized(): TaskDraft {
    val due = dueEpochDay ?: return noDate()
    val rule = repeat
    return when {
        wholeWeek -> copy(dueMinute = null, repeat = rule?.let { TaskRepeat(RepeatEvery.WEEK) })
        rule == null -> this
        rule.every == RepeatEvery.WEEK -> copy(repeat = rule.copy(days = rule.days.filter { it in 1..7 }.distinct().sorted(), monthDay = 0))
        rule.every == RepeatEvery.MONTH && rule.monthDay !in 1..31 ->
            copy(repeat = rule.copy(monthDay = LocalDate.ofEpochDay(due).dayOfMonth, days = emptyList()))
        else -> copy(repeat = rule.copy(days = emptyList(), monthDay = if (rule.every == RepeatEvery.MONTH) rule.monthDay else 0))
    }
}

// ---- Words ---------------------------------------------------------------------------------------

private val weekdays = listOf(1, 2, 3, 4, 5)

/** "Mon, Wed, Fri", in the order the week starts. */
private fun dayList(days: List<Int>, firstDay: DayOfWeek, locale: Locale, style: TextStyle): List<String> =
    (0L until 7L).map { firstDay.plus(it) }.filter { it.value in days }.map { it.getDisplayName(style, locale) }

/** "Mon, Wed and Fri" */
private fun joinAnd(res: Resources, parts: List<String>): String =
    if (parts.size <= 1) {
        parts.joinToString()
    } else {
        res.getString(R.string.join_and, parts.dropLast(1).joinToString(res.getString(R.string.list_separator)), parts.last())
    }

/** "1st", "2nd", "3rd", "4th" (in Arabic just the number). */
fun ordinal(res: Resources, n: Int): String = res.getString(
    when {
        n % 100 in 11..13 -> R.string.ordinal_th
        n % 10 == 1 -> R.string.ordinal_st
        n % 10 == 2 -> R.string.ordinal_nd
        n % 10 == 3 -> R.string.ordinal_rd
        else -> R.string.ordinal_th
    },
    n,
)

private fun Resources.locale(): Locale = configuration.locales[0]

/** For a task's row: "Every day", "Every week", "Weekdays", "Mon, Wed, Fri", "Every month". */
fun TaskRepeat.shortText(res: Resources, firstDay: DayOfWeek): String = when (every) {
    RepeatEvery.DAY -> res.getString(R.string.every_day)
    RepeatEvery.MONTH -> res.getString(R.string.every_month)
    RepeatEvery.WEEK -> when (val chosen = days.distinct().sorted()) {
        emptyList<Int>() -> res.getString(R.string.every_week)
        (1..7).toList() -> res.getString(R.string.every_day)
        weekdays -> res.getString(R.string.weekdays_short)
        else -> dayList(chosen, firstDay, res.locale(), TextStyle.SHORT).joinToString(res.getString(R.string.list_separator))
    }
}

/**
 * For the task sheet: "Every day", "Every Sunday", "Every week, any day", "Every Mon, Wed and Fri",
 * "Every month on the 6th". Null when it doesn't repeat.
 */
fun TaskDraft.repeatSentence(res: Resources, firstDay: DayOfWeek): String? {
    val rule = repeat ?: return null
    val date = dueEpochDay?.let(LocalDate::ofEpochDay)
    val locale = res.locale()
    return when (rule.every) {
        RepeatEvery.DAY -> res.getString(R.string.every_day)
        RepeatEvery.WEEK -> when {
            wholeWeek -> res.getString(R.string.every_week_any_day)
            rule.days.isEmpty() -> date?.let { res.getString(R.string.every_weekday_x, it.dayOfWeek.getDisplayName(TextStyle.FULL, locale)) }
                ?: res.getString(R.string.every_week)
            rule.days.toSet() == (1..7).toSet() -> res.getString(R.string.every_day)
            rule.days.toSet() == weekdays.toSet() -> res.getString(R.string.every_weekday_mon_fri)
            rule.days.size == 1 -> res.getString(R.string.every_weekday_x, dayList(rule.days, firstDay, locale, TextStyle.FULL).single())
            else -> res.getString(R.string.every_days_x, joinAnd(res, dayList(rule.days, firstDay, locale, TextStyle.SHORT)))
        }
        RepeatEvery.MONTH -> {
            val day = rule.monthDay.takeIf { it in 1..31 } ?: date?.dayOfMonth ?: 1
            res.getString(if (day > 28) R.string.every_month_on_or_last else R.string.every_month_on, ordinal(res, day))
        }
    }
}
