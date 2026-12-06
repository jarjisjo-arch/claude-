package app.hourglass.logic

import app.hourglass.data.TaskItem
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** The Tasks tab's sections. */
data class TaskGroups(
    val overdue: List<TaskItem>,
    val today: List<TaskItem>,
    val upcoming: List<TaskItem>,
    val someday: List<TaskItem>,
    val done: List<TaskItem>,
) {
    /** What the tab's badge counts: what's due today or already late. */
    val dueNowCount: Int get() = overdue.size + today.size
}

private val byDateThenTime = compareBy<TaskItem>({ it.dueEpochDay }, { it.dueMinute ?: Int.MAX_VALUE }, { it.createdAt })

fun groupTasks(tasks: List<TaskItem>, today: LocalDate): TaskGroups {
    val day = today.toEpochDay()
    val open = tasks.filter { !it.isDone }
    return TaskGroups(
        overdue = open.filter { it.dueEpochDay != null && it.dueEpochDay < day }.sortedWith(byDateThenTime),
        today = open.filter { it.dueEpochDay == day }.sortedWith(byDateThenTime),
        upcoming = open.filter { it.dueEpochDay != null && it.dueEpochDay > day }.sortedWith(byDateThenTime),
        someday = open.filter { it.dueEpochDay == null }.sortedBy { it.createdAt },
        done = tasks.filter { it.isDone }.sortedByDescending { it.doneAt },
    )
}

/** When the task's reminder goes off: its date at its time on the local clock, or null without both. */
fun TaskItem.reminderAt(zone: ZoneId): Long? {
    val day = dueEpochDay ?: return null
    val minute = dueMinute ?: return null
    return LocalDate.ofEpochDay(day).atTime(LocalTime.of(minute / 60 % 24, minute % 60))
        .atZone(zone).toInstant().toEpochMilli()
}
