package app.hourglass

import app.hourglass.data.TaskItem
import app.hourglass.logic.groupTasks
import app.hourglass.logic.reminderAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class TasksTest {
    private val today = LocalDate.parse("2026-12-06")
    private val day = today.toEpochDay()

    private fun task(id: String, due: Long? = null, minute: Int? = null, created: Long = 0, doneAt: Long? = null) =
        TaskItem(id = id, title = id, dueEpochDay = due, dueMinute = minute, createdAt = created, doneAt = doneAt)

    @Test
    fun tasksLandInTheRightSections() {
        val groups = groupTasks(
            listOf(
                task("late", due = day - 2),
                task("today-evening", due = day, minute = 18 * 60),
                task("today-any-time", due = day),
                task("today-morning", due = day, minute = 9 * 60),
                task("next-week", due = day + 7),
                task("tomorrow", due = day + 1),
                task("someday-2", created = 2),
                task("someday-1", created = 1),
                task("finished-earlier", due = day, doneAt = 100),
                task("finished-later", doneAt = 200),
            ),
            today,
        )
        assertEquals(listOf("late"), groups.overdue.map { it.id })
        // Timed tasks in time order, then the ones without a time.
        assertEquals(listOf("today-morning", "today-evening", "today-any-time"), groups.today.map { it.id })
        assertEquals(listOf("tomorrow", "next-week"), groups.upcoming.map { it.id })
        assertEquals(listOf("someday-1", "someday-2"), groups.someday.map { it.id })
        assertEquals(listOf("finished-later", "finished-earlier"), groups.done.map { it.id })
        assertEquals("the badge counts late and today's open tasks", 4, groups.dueNowCount)
    }

    @Test
    fun aReminderNeedsBothADateAndATime() {
        val zone = ZoneId.of("UTC")
        assertNull(task("no-date", minute = 600).reminderAt(zone))
        assertNull(task("no-time", due = day).reminderAt(zone))
        val at = task("both", due = day, minute = 18 * 60 + 15).reminderAt(zone)
        assertEquals(LocalDateTime.parse("2026-12-06T18:15").atZone(zone).toInstant().toEpochMilli(), at)
    }

    @Test
    fun aReminderKeepsItsClockTimeOnDaylightSavingDays() {
        val berlin = ZoneId.of("Europe/Berlin")
        val springForward = LocalDate.parse("2026-03-29").toEpochDay()
        val at = task("dst", due = springForward, minute = 9 * 60).reminderAt(berlin)
        assertEquals(LocalDateTime.parse("2026-03-29T09:00").atZone(berlin).toInstant().toEpochMilli(), at)
    }
}
