package app.hourglass

import android.app.AlarmManager
import android.content.Intent
import app.hourglass.TestData.app
import app.hourglass.data.RepeatEvery
import app.hourglass.data.TaskDraft
import app.hourglass.data.TaskItem
import app.hourglass.data.TaskRepeat
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.thisWeek
import app.hourglass.logic.toDate
import app.hourglass.logic.weekEndOf
import app.hourglass.session.ActionReceiver
import app.hourglass.session.Alarms
import app.hourglass.session.TaskActions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager.ScheduledAlarm
import java.time.LocalDate
import java.time.ZoneId

/** Ticking off tasks that come back: in the app and from the reminder's buttons. */
@RunWith(RobolectricTestRunner::class)
class RepeatingTasksTest {
    private val zone = ZoneId.systemDefault()
    private val today: LocalDate get() = toDate(System.currentTimeMillis(), zone)
    private val firstDay get() = firstDayOf(Graph.repo.data.settings)

    private fun add(draft: TaskDraft): TaskItem = TaskActions.add(app, draft)!!

    private fun task(id: String) = Graph.repo.data.task(id)!!

    private fun doneCopies(id: String) = Graph.repo.data.tasks.filter { it.repeatOf == id }

    /** Task reminder alarms; "later" ones are the 30-minute snoozes. */
    private fun taskAlarms(later: Boolean = false): List<ScheduledAlarm> =
        shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.filter { alarm ->
            val intent = alarm.operation?.let { shadowOf(it).savedIntent }
            intent?.action == Alarms.TASK_REMINDER && intent.data?.lastPathSegment == (if (later) "later" else "regular")
        }

    private fun at(date: LocalDate, hour: Int) = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun tickingOffADailyTaskMovesItToTomorrowAndKeepsADoneCopy() {
        val vitamins = add(
            TaskDraft(title = "Vitamins", dueEpochDay = today.toEpochDay(), dueMinute = 8 * 60, repeat = TaskRepeat(RepeatEvery.DAY)),
        )
        TaskActions.setDone(app, vitamins.id, done = true)

        val moved = task(vitamins.id)
        assertFalse("the repeating task stays open", moved.isDone)
        assertEquals(today.plusDays(1).toEpochDay(), moved.dueEpochDay)
        assertEquals(TaskRepeat(RepeatEvery.DAY), moved.repeat)

        val copy = doneCopies(vitamins.id).single()
        assertTrue(copy.isDone)
        assertEquals("Vitamins", copy.title)
        assertEquals("the copy is for the day that was done", today.toEpochDay(), copy.dueEpochDay)
        assertNull("the copy doesn't repeat itself", copy.repeat)

        val alarm = taskAlarms().single()
        assertEquals("the reminder moves to tomorrow at 8:00", at(today.plusDays(1), 8), alarm.triggerAtTime)
        assertEquals(vitamins.id, shadowOf(alarm.operation).savedIntent.getStringExtra(Alarms.EXTRA_TASK))
    }

    @Test
    fun doneOnTheReminderMovesAWeeklyTaskOnAndCancelsLater() {
        val gym = add(
            TaskDraft(title = "Gym", dueEpochDay = today.toEpochDay(), dueMinute = 7 * 60, repeat = TaskRepeat(RepeatEvery.WEEK)),
        )
        ActionReceiver().onReceive(app, Intent(ActionReceiver.TASK_LATER).putExtra(Alarms.EXTRA_TASK, gym.id))
        assertEquals("Later asks again in 30 minutes", 1, taskAlarms(later = true).size)

        ActionReceiver().onReceive(app, Intent(ActionReceiver.TASK_DONE).putExtra(Alarms.EXTRA_TASK, gym.id))
        assertEquals("same weekday next week", today.plusWeeks(1).toEpochDay(), task(gym.id).dueEpochDay)
        assertTrue("the 30-minute reminder is cancelled", taskAlarms(later = true).isEmpty())
        assertEquals(at(today.plusWeeks(1), 7), taskAlarms().single().triggerAtTime)
        assertEquals(1, doneCopies(gym.id).size)
    }

    @Test
    fun anyDayThisWeekComesBackNextWeekAndHasNoReminder() {
        val clean = add(TaskDraft(title = "Clean the bathroom", dueMinute = 9 * 60, repeat = TaskRepeat(RepeatEvery.WEEK)).thisWeek(today, firstDay))
        assertTrue(clean.wholeWeek)
        assertNull("no time for any day", clean.dueMinute)
        assertTrue(taskAlarms().isEmpty())

        TaskActions.setDone(app, clean.id, done = true)
        val nextWeekEnd = weekEndOf(weekEndOf(today, firstDay).plusDays(1), firstDay)
        assertEquals(nextWeekEnd.toEpochDay(), task(clean.id).dueEpochDay)
        assertTrue(task(clean.id).wholeWeek)
    }

    @Test
    fun untickingTheDoneCopyBringsThatDayBackAndLeavesTheRepeatAlone() {
        val vitamins = add(TaskDraft(title = "Vitamins", dueEpochDay = today.toEpochDay(), repeat = TaskRepeat(RepeatEvery.DAY)))
        TaskActions.setDone(app, vitamins.id, done = true)
        val copy = doneCopies(vitamins.id).single()

        TaskActions.setDone(app, copy.id, done = false)
        val reopened = task(copy.id)
        assertFalse(reopened.isDone)
        assertEquals("today's is open again", today.toEpochDay(), reopened.dueEpochDay)
        assertNull("as a one-off", reopened.repeat)
        assertEquals("the repeating one is still tomorrow", today.plusDays(1).toEpochDay(), task(vitamins.id).dueEpochDay)
    }

    @Test
    fun onlyTheLatestDoneCopiesAreKept() {
        val vitamins = add(TaskDraft(title = "Vitamins", dueEpochDay = today.toEpochDay(), repeat = TaskRepeat(RepeatEvery.DAY)))
        repeat(TaskActions.DONE_COPIES_KEPT + 5) { TaskActions.setDone(app, vitamins.id, done = true) }
        assertEquals(TaskActions.DONE_COPIES_KEPT, doneCopies(vitamins.id).size)
        assertEquals("each tick moved it one day on", today.plusDays(TaskActions.DONE_COPIES_KEPT + 5L).toEpochDay(), task(vitamins.id).dueEpochDay)
        val oldest = doneCopies(vitamins.id).minOf { it.dueEpochDay!! }
        assertEquals("the oldest copies were the ones removed", today.plusDays(5).toEpochDay(), oldest)
    }

    @Test
    fun aTaskThatDoesntRepeatIsSimplyDone() {
        val book = add(TaskDraft(title = "Return the book", dueEpochDay = today.toEpochDay()))
        TaskActions.setDone(app, book.id, done = true)
        assertTrue(task(book.id).isDone)
        assertEquals(1, Graph.repo.data.tasks.size)
    }
}
