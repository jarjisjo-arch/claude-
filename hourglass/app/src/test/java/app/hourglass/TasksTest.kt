package app.hourglass

import app.hourglass.data.RepeatEvery
import app.hourglass.data.TaskDraft
import app.hourglass.data.TaskItem
import app.hourglass.data.TaskRepeat
import app.hourglass.logic.RepeatChoice
import app.hourglass.logic.deadline
import app.hourglass.logic.groupTasks
import app.hourglass.logic.nextDue
import app.hourglass.logic.noDate
import app.hourglass.logic.normalized
import app.hourglass.logic.onDay
import app.hourglass.logic.ordinal
import app.hourglass.logic.reminderAt
import app.hourglass.logic.repeatChoice
import app.hourglass.logic.repeatSentence
import app.hourglass.logic.repeating
import app.hourglass.logic.shortText
import app.hourglass.logic.thisWeek
import app.hourglass.logic.weeksFromNow
import app.hourglass.logic.withRepeatDays
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SUNDAY
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

class TasksTest {
    // A Wednesday. With Monday as the first day, this week is Mon 7 - Sun 13 December.
    private val today = LocalDate.parse("2026-12-09")
    private val day = today.toEpochDay()
    private val sunday = LocalDate.parse("2026-12-13")
    private val en = Locale.ENGLISH

    private fun date(text: String) = LocalDate.parse(text)

    private fun task(
        id: String,
        due: Long? = null,
        minute: Int? = null,
        created: Long = 0,
        doneAt: Long? = null,
        wholeWeek: Boolean = false,
        repeat: TaskRepeat? = null,
    ) = TaskItem(
        id = id,
        title = id,
        dueEpochDay = due,
        dueMinute = minute,
        createdAt = created,
        doneAt = doneAt,
        wholeWeek = wholeWeek,
        repeat = repeat,
    )

    private fun on(date: String, repeat: TaskRepeat? = null) = task("t", due = date(date).toEpochDay(), repeat = repeat)

    private fun weekOf(lastDay: String, repeat: TaskRepeat? = null) =
        task("t", due = date(lastDay).toEpochDay(), wholeWeek = true, repeat = repeat)

    private val daily = TaskRepeat(RepeatEvery.DAY)
    private val weekly = TaskRepeat(RepeatEvery.WEEK)

    // ---- Sections ----------------------------------------------------------------------------

    @Test
    fun tasksLandInTheRightSections() {
        val groups = groupTasks(
            listOf(
                task("late", due = day - 2),
                task("last-week-any-day", due = day - 3, wholeWeek = true), // week ending Sun 6 Dec
                task("today-evening", due = day, minute = 18 * 60),
                task("today-any-time", due = day),
                task("today-morning", due = day, minute = 9 * 60),
                task("this-week-any-day", due = sunday.toEpochDay(), wholeWeek = true),
                task("sunday", due = sunday.toEpochDay()),
                task("tomorrow", due = day + 1),
                task("next-week-any-day", due = sunday.toEpochDay() + 7, wholeWeek = true),
                task("next-monday", due = sunday.toEpochDay() + 1),
                task("someday-2", created = 2),
                task("someday-1", created = 1),
                task("finished-earlier", due = day, doneAt = 100),
                task("finished-later", doneAt = 200),
            ),
            today,
            MONDAY,
        )
        // Last week's "any day" task was due by Sunday the 6th, before Monday's.
        assertEquals(listOf("last-week-any-day", "late"), groups.overdue.map { it.id })
        // Timed tasks in time order, then the ones without a time.
        assertEquals(listOf("today-morning", "today-evening", "today-any-time"), groups.today.map { it.id })
        // By date; "any day" comes after the tasks on the week's last day.
        assertEquals(listOf("tomorrow", "sunday", "this-week-any-day"), groups.thisWeek.map { it.id })
        assertEquals(listOf("next-monday", "next-week-any-day"), groups.later.map { it.id })
        assertEquals(listOf("someday-1", "someday-2"), groups.someday.map { it.id })
        assertEquals(listOf("finished-later", "finished-earlier"), groups.done.map { it.id })
        assertEquals("the badge counts late and today's open tasks", 5, groups.dueNowCount)
    }

    @Test
    fun anyDayThisWeekIsDueTodayOnTheWeeksLastDay() {
        val groups = groupTasks(listOf(weekOf("2026-12-13")), sunday, MONDAY)
        assertEquals(listOf("t"), groups.today.map { it.id })
        assertTrue(groups.thisWeek.isEmpty())
        // The day after, it's late.
        assertEquals(listOf("t"), groupTasks(listOf(weekOf("2026-12-13")), sunday.plusDays(1), MONDAY).overdue.map { it.id })
    }

    @Test
    fun theWeekFollowsTheFirstDayOfTheWeek() {
        // With Sunday first, this week is Sun 6 - Sat 12, so Sunday the 13th is next week.
        val groups = groupTasks(listOf(task("sunday", due = sunday.toEpochDay()), task("saturday", due = day + 3)), today, SUNDAY)
        assertEquals(listOf("saturday"), groups.thisWeek.map { it.id })
        assertEquals(listOf("sunday"), groups.later.map { it.id })
    }

    @Test
    fun anyDayTasksStayInTheirWeekWhenTheFirstDayChanges() {
        // Saved as "this week" with Monday first (Mon 7 - Sun 13), then Settings switches to Sunday:
        // it should be the overlapping week Sun 6 - Sat 12, not the one starting on the 13th.
        val saved = weekOf("2026-12-13")
        assertEquals(date("2026-12-12"), saved.deadline(SUNDAY))
        assertEquals(0L, saved.weeksFromNow(today, SUNDAY))
        assertEquals(date("2026-12-13"), saved.deadline(MONDAY))
    }

    @Test
    fun weeksFromNowNamesTheWeek() {
        assertEquals(0L, weekOf("2026-12-13").weeksFromNow(today, MONDAY))
        assertEquals(1L, weekOf("2026-12-20").weeksFromNow(today, MONDAY))
        assertEquals(-1L, weekOf("2026-12-06").weeksFromNow(today, MONDAY))
        assertNull("only for any-day tasks", on("2026-12-13").weeksFromNow(today, MONDAY))
    }

    // ---- Reminders ---------------------------------------------------------------------------

    @Test
    fun aReminderNeedsBothADateAndATime() {
        val zone = ZoneId.of("UTC")
        assertNull(task("no-date", minute = 600).reminderAt(zone))
        assertNull(task("no-time", due = day).reminderAt(zone))
        assertNull("any day of a week has no time", task("week", due = day, minute = 600, wholeWeek = true).reminderAt(zone))
        val at = task("both", due = day, minute = 18 * 60 + 15).reminderAt(zone)
        assertEquals(LocalDateTime.parse("2026-12-09T18:15").atZone(zone).toInstant().toEpochMilli(), at)
    }

    @Test
    fun aReminderKeepsItsClockTimeOnDaylightSavingDays() {
        val berlin = ZoneId.of("Europe/Berlin")
        val springForward = LocalDate.parse("2026-03-29").toEpochDay()
        val at = task("dst", due = springForward, minute = 9 * 60).reminderAt(berlin)
        assertEquals(LocalDateTime.parse("2026-03-29T09:00").atZone(berlin).toInstant().toEpochMilli(), at)
    }

    // ---- Where a repeating task goes next ----------------------------------------------------

    @Test
    fun aTaskThatDoesntRepeatHasNoNextDate() {
        assertNull(on("2026-12-09").nextDue(today, MONDAY))
    }

    @Test
    fun everyDay() {
        assertEquals("done on the day", date("2026-12-10"), on("2026-12-09", daily).nextDue(today, MONDAY))
        assertEquals("late: the missed days are skipped", date("2026-12-10"), on("2026-12-05", daily).nextDue(today, MONDAY))
        assertEquals("early: after its own date", date("2026-12-12"), on("2026-12-11", daily).nextDue(today, MONDAY))
    }

    @Test
    fun everyWeekOnTheTasksWeekday() {
        assertEquals(date("2026-12-16"), on("2026-12-09", weekly).nextDue(today, MONDAY))
        assertEquals("late by a week, still on Wednesdays", date("2026-12-16"), on("2026-12-02", weekly).nextDue(today, MONDAY))
        assertEquals("late, ticked off on a Thursday", date("2026-12-16"), on("2026-12-02", weekly).nextDue(date("2026-12-10"), MONDAY))
    }

    @Test
    fun pickedDays() {
        val monWedFri = TaskRepeat(RepeatEvery.WEEK, days = listOf(1, 3, 5))
        assertEquals(date("2026-12-11"), on("2026-12-09", monWedFri).nextDue(today, MONDAY))
        assertEquals("Friday to Monday", date("2026-12-14"), on("2026-12-11", monWedFri).nextDue(date("2026-12-11"), MONDAY))
    }

    @Test
    fun everyWeekAnyDay() {
        assertEquals("to next week", date("2026-12-20"), weekOf("2026-12-13", weekly).nextDue(today, MONDAY))
        // Last week's, ticked off this week: done for this week, so it comes back next week.
        assertEquals(date("2026-12-20"), weekOf("2026-12-06", weekly).nextDue(today, MONDAY))
        // Next week's, ticked off early: the week after that.
        assertEquals(date("2026-12-27"), weekOf("2026-12-20", weekly).nextDue(today, MONDAY))
    }

    @Test
    fun everyMonthKeepsItsDayEvenAfterAShortMonth() {
        val on31st = TaskRepeat(RepeatEvery.MONTH, monthDay = 31)
        val jan31 = on("2027-01-31", on31st)
        val feb = jan31.nextDue(date("2027-01-31"), MONDAY)!!
        assertEquals(date("2027-02-28"), feb)
        val march = jan31.copy(dueEpochDay = feb.toEpochDay()).nextDue(feb, MONDAY)
        assertEquals("back to the 31st", date("2027-03-31"), march)

        val on15th = TaskRepeat(RepeatEvery.MONTH, monthDay = 15)
        assertEquals("early", date("2027-01-15"), on("2026-12-15", on15th).nextDue(today, MONDAY))
        assertEquals("late", date("2026-12-15"), on("2026-11-15", on15th).nextDue(today, MONDAY))
    }

    // ---- The task sheet's choices ------------------------------------------------------------

    @Test
    fun thisWeekIsAnyDayWithoutATime() {
        val draft = TaskDraft(title = "Clean", dueEpochDay = day, dueMinute = 600, repeat = daily).thisWeek(today, MONDAY)
        assertEquals(sunday.toEpochDay(), draft.dueEpochDay)
        assertTrue(draft.wholeWeek)
        assertNull("no reminder time for any day", draft.dueMinute)
        assertEquals("only weekly fits a whole week", RepeatChoice.WEEK, draft.repeatChoice)
    }

    @Test
    fun choosingARepeatGivesTheTaskADate() {
        val undated = TaskDraft(title = "Clean")
        val weekly = undated.repeating(RepeatChoice.WEEK, today, MONDAY)
        assertTrue("every week without a day: any day this week", weekly.wholeWeek)
        assertEquals(sunday.toEpochDay(), weekly.dueEpochDay)

        val daily = undated.repeating(RepeatChoice.DAY, today, MONDAY)
        assertEquals(day, daily.dueEpochDay)
        assertFalse(daily.wholeWeek)

        val fromWholeWeek = weekly.repeating(RepeatChoice.MONTH, today, MONDAY)
        assertEquals("monthly needs a day: today", day, fromWholeWeek.dueEpochDay)
        assertFalse(fromWholeWeek.wholeWeek)
        assertEquals(9, fromWholeWeek.repeat!!.monthDay)

        val days = TaskDraft(title = "Gym", dueEpochDay = day).repeating(RepeatChoice.DAYS, today, MONDAY)
        assertEquals("starts with the date's weekday", listOf(3), days.repeat!!.days)
        assertEquals(RepeatChoice.DAYS, days.repeatChoice)

        assertNull(days.repeating(RepeatChoice.NEVER, today, MONDAY).repeat)
        assertEquals("picking the same choice again changes nothing", days, days.repeating(RepeatChoice.DAYS, today, MONDAY))
    }

    @Test
    fun pickedDaysMoveTheDateWhenItsDayIsTurnedOff() {
        val wednesdays = TaskDraft(title = "Gym", dueEpochDay = day, repeat = TaskRepeat(RepeatEvery.WEEK, days = listOf(3)))
        val friOnly = wednesdays.withRepeatDays(listOf(5), today)
        assertEquals(date("2026-12-11").toEpochDay(), friOnly.dueEpochDay)
        val wedAndFri = wednesdays.withRepeatDays(listOf(5, 3), today)
        assertEquals("still on its day", day, wedAndFri.dueEpochDay)
        assertEquals(listOf(3, 5), wedAndFri.repeat!!.days)
        assertEquals("the last day can't be turned off", wednesdays, wednesdays.withRepeatDays(emptyList(), today))
    }

    @Test
    fun aMonthlyRepeatFollowsANewDate() {
        val monthly = TaskDraft(title = "Rent", dueEpochDay = day).repeating(RepeatChoice.MONTH, today, MONDAY)
        assertEquals(20, monthly.onDay(date("2026-12-20")).repeat!!.monthDay)
    }

    @Test
    fun noDateStopsRepeating() {
        val draft = TaskDraft(title = "Gym", dueEpochDay = day, dueMinute = 600, repeat = daily).noDate()
        assertNull(draft.dueEpochDay)
        assertNull(draft.dueMinute)
        assertNull(draft.repeat)
    }

    @Test
    fun savingMakesTheChoicesFit() {
        val week = TaskDraft(title = "x", dueEpochDay = day, dueMinute = 600, wholeWeek = true, repeat = daily).normalized()
        assertNull(week.dueMinute)
        assertEquals(TaskRepeat(RepeatEvery.WEEK), week.repeat)
        assertNull(TaskDraft(title = "x", dueMinute = 600, repeat = daily).normalized().repeat)
        assertEquals(9, TaskDraft(title = "x", dueEpochDay = day, repeat = TaskRepeat(RepeatEvery.MONTH)).normalized().repeat!!.monthDay)
    }

    // ---- Words -------------------------------------------------------------------------------

    @Test
    fun repeatWords() {
        assertEquals("Every day", daily.shortText(MONDAY, en))
        assertEquals("Every week", weekly.shortText(MONDAY, en))
        assertEquals("Weekdays", TaskRepeat(RepeatEvery.WEEK, days = listOf(5, 1, 2, 3, 4)).shortText(MONDAY, en))
        assertEquals("Mon, Wed, Fri", TaskRepeat(RepeatEvery.WEEK, days = listOf(5, 3, 1)).shortText(MONDAY, en))
        assertEquals("in the order the week starts", "Sun, Wed", TaskRepeat(RepeatEvery.WEEK, days = listOf(3, 7)).shortText(SUNDAY, en))
        assertEquals("Every month", TaskRepeat(RepeatEvery.MONTH, monthDay = 3).shortText(MONDAY, en))

        fun sentence(draft: TaskDraft) = draft.repeatSentence(MONDAY, en)
        val wed = TaskDraft(title = "x", dueEpochDay = day)
        assertNull(sentence(wed))
        assertEquals("Every Wednesday", sentence(wed.copy(repeat = weekly)))
        assertEquals("Every week, any day", sentence(wed.copy(repeat = weekly, wholeWeek = true)))
        assertEquals("Every Mon, Wed and Fri", sentence(wed.copy(repeat = TaskRepeat(RepeatEvery.WEEK, days = listOf(1, 3, 5)))))
        assertEquals("Every weekday, Monday to Friday", sentence(wed.copy(repeat = TaskRepeat(RepeatEvery.WEEK, days = listOf(1, 2, 3, 4, 5)))))
        assertEquals("Every month on the 2nd", sentence(wed.copy(repeat = TaskRepeat(RepeatEvery.MONTH, monthDay = 2))))
        assertEquals(
            "Every month on the 31st, or the last day of shorter months",
            sentence(wed.copy(repeat = TaskRepeat(RepeatEvery.MONTH, monthDay = 31))),
        )
        assertEquals(
            listOf("1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "22nd", "23rd", "31st"),
            listOf(1, 2, 3, 4, 11, 12, 13, 21, 22, 23, 31).map(::ordinal),
        )
    }
}
