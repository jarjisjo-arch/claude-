package app.hourglass

import app.hourglass.data.ActiveSession
import app.hourglass.data.AppData
import app.hourglass.data.Goal
import app.hourglass.data.Segment
import app.hourglass.data.Session
import app.hourglass.data.TargetChange
import app.hourglass.logic.HOUR
import app.hourglass.logic.MINUTE
import app.hourglass.logic.PaceStatus
import app.hourglass.logic.WeekResult
import app.hourglass.logic.dailyTotals
import app.hourglass.logic.formatClock
import app.hourglass.logic.formatDuration
import app.hourglass.logic.formatDurationRoundedUp
import app.hourglass.logic.hourOfDayTotals
import app.hourglass.logic.msInWeek
import app.hourglass.logic.pace
import app.hourglass.logic.progressFor
import app.hourglass.logic.streak
import app.hourglass.logic.targetFor
import app.hourglass.logic.weekOf
import app.hourglass.logic.weekResult
import app.hourglass.logic.weeklyTotals
import app.hourglass.logic.withTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class TimeMathTest {
    private val utc = ZoneId.of("UTC")
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun at(dateTime: String, zone: ZoneId = utc): Long =
        LocalDateTime.parse(dateTime).atZone(zone).toInstant().toEpochMilli()

    private fun day(s: String) = LocalDate.parse(s)

    private fun goal(targetHours: Int, minimumHours: Int? = null, created: String = "2026-11-01T09:00") = Goal(
        id = "g",
        name = "Spanish",
        targets = listOf(TargetChange(day(created.take(10)).toEpochDay(), targetHours * 60, minimumHours?.times(60))),
        createdAt = at(created),
    )

    @Test
    fun weekStartsOnTheChosenDay() {
        val wednesday = at("2026-12-02T15:00")
        assertEquals(day("2026-11-30"), weekOf(wednesday, DayOfWeek.MONDAY, utc).startDate)
        assertEquals(day("2026-11-29"), weekOf(wednesday, DayOfWeek.SUNDAY, utc).startDate)
        assertEquals(day("2026-11-28"), weekOf(wednesday, DayOfWeek.SATURDAY, utc).startDate)
    }

    @Test
    fun midnightBelongsToTheNewWeek() {
        val week = weekOf(at("2026-11-30T00:00"), DayOfWeek.MONDAY, utc)
        assertEquals(day("2026-11-30"), week.startDate)
        assertTrue(at("2026-11-30T00:00") in week)
        assertFalse(at("2026-12-07T00:00") in week)
        assertTrue(at("2026-12-06T23:59") in week)
    }

    @Test
    fun daylightSavingWeekIsOneHourShorter() {
        // Clocks go forward in Berlin on Sunday 29 March 2026.
        val week = weekOf(at("2026-03-25T12:00", berlin), DayOfWeek.MONDAY, berlin)
        assertEquals(167 * HOUR, week.endMs - week.startMs)
    }

    @Test
    fun segmentsAreSplitAtMidnightAndAtWeekBoundaries() {
        // Sunday 23:30 to Monday 00:45: 30 minutes in one week, 45 in the next.
        val segment = Segment(at("2026-11-29T23:30"), at("2026-11-30T00:45"))
        val daily = dailyTotals(listOf(segment), utc)
        assertEquals(30 * MINUTE, daily[day("2026-11-29")])
        assertEquals(45 * MINUTE, daily[day("2026-11-30")])
        val weekly = weeklyTotals(listOf(segment), DayOfWeek.MONDAY, utc)
        assertEquals(30 * MINUTE, weekly[day("2026-11-23")])
        assertEquals(45 * MINUTE, weekly[day("2026-11-30")])
    }

    @Test
    fun hourTotalsSplitAcrossHours() {
        val hours = hourOfDayTotals(listOf(Segment(at("2026-12-01T18:40"), at("2026-12-01T20:10"))), utc)
        assertEquals(20 * MINUTE, hours[18])
        assertEquals(60 * MINUTE, hours[19])
        assertEquals(10 * MINUTE, hours[20])
    }

    @Test
    fun weeklyTimeIncludesTheRunningSession() {
        val data = AppData(
            goals = listOf(goal(20)),
            sessions = listOf(Session("s1", "g", listOf(Segment(at("2026-11-30T10:00"), at("2026-11-30T11:00"))))),
            active = ActiveSession(
                id = "a",
                goalId = "g",
                startedAt = at("2026-12-01T09:00"),
                segments = listOf(Segment(at("2026-12-01T09:00"), at("2026-12-01T09:20"))),
                runningSince = at("2026-12-01T09:30"),
            ),
        )
        val now = at("2026-12-01T10:00")
        val week = weekOf(now, DayOfWeek.MONDAY, utc)
        // 1h finished + 20m before the break + 30m running now.
        assertEquals(HOUR + 50 * MINUTE, data.msInWeek("g", week, now))
        assertEquals(50 * MINUTE, data.active!!.elapsedMs(now))
    }

    @Test
    fun plannedEndAccountsForBreaks() {
        val active = ActiveSession(
            id = "a",
            goalId = "g",
            startedAt = at("2026-12-01T09:00"),
            segments = listOf(Segment(at("2026-12-01T09:00"), at("2026-12-01T09:20"))),
            runningSince = at("2026-12-01T09:30"),
            plannedMs = HOUR,
        )
        assertEquals(at("2026-12-01T10:10"), active.plannedEndAt())
        assertEquals(null, active.copy(runningSince = null).plannedEndAt())
    }

    @Test
    fun nothingIsExpectedOnTheFirstDay() {
        val target = TargetChange(0, 20 * 60)
        val week = weekOf(at("2026-11-30T20:00"), DayOfWeek.MONDAY, utc)
        val p = pace(0, target, week, at("2026-11-30T20:00"))
        assertEquals(PaceStatus.ON_TRACK, p.status)
        assertEquals(7, p.daysLeft)
        assertEquals(20 * HOUR / 7 + 1, p.perDayMs) // rounded up
    }

    @Test
    fun behindOnThursday() {
        val target = TargetChange(0, 20 * 60)
        val now = at("2026-12-03T12:00") // Thursday: Monday-Wednesday are done
        val week = weekOf(now, DayOfWeek.MONDAY, utc)
        val p = pace(6 * HOUR, target, week, now)
        assertEquals(PaceStatus.BEHIND, p.status)
        assertEquals(4, p.daysLeft)
        assertEquals(20 * HOUR * 3 / 7, p.expectedMs)
        assertEquals(14 * HOUR, p.remainingMs)
        assertEquals(3 * HOUR + 30 * MINUTE, p.perDayMs)
    }

    @Test
    fun aheadAndReached() {
        val target = TargetChange(0, 10 * 60, 6 * 60)
        val now = at("2026-12-01T12:00") // Tuesday
        val week = weekOf(now, DayOfWeek.MONDAY, utc)
        assertEquals(PaceStatus.AHEAD, pace(4 * HOUR, target, week, now).status)
        val reached = pace(11 * HOUR, target, week, now)
        assertEquals(PaceStatus.REACHED, reached.status)
        assertEquals(HOUR, reached.extraMs)
        assertTrue(reached.minimumReached)
    }

    @Test
    fun weekResults() {
        val target = TargetChange(0, 10 * 60, 6 * 60)
        assertEquals(WeekResult.REACHED, weekResult(10 * HOUR, target, finished = true))
        assertEquals(WeekResult.MINIMUM, weekResult(7 * HOUR, target, finished = true))
        assertEquals(WeekResult.MISSED, weekResult(5 * HOUR, target, finished = true))
        assertEquals(WeekResult.IN_PROGRESS, weekResult(5 * HOUR, target, finished = false))
    }

    @Test
    fun changingTheTargetKeepsPastWeeks() {
        val original = goal(10, created = "2026-11-02T09:00")
        val changed = original.withTarget(20 * 60, null, day("2026-11-18")) // a Wednesday
        val oldWeek = weekOf(at("2026-11-10T12:00"), DayOfWeek.MONDAY, utc)
        val changeWeek = weekOf(at("2026-11-16T12:00"), DayOfWeek.MONDAY, utc)
        val laterWeek = weekOf(at("2026-11-30T12:00"), DayOfWeek.MONDAY, utc)
        assertEquals(10 * 60, changed.targetFor(oldWeek).targetMinutes)
        assertEquals(20 * 60, changed.targetFor(changeWeek).targetMinutes)
        assertEquals(20 * 60, changed.targetFor(laterWeek).targetMinutes)
        // Changing it back the same day removes the change instead of stacking entries.
        val reverted = changed.withTarget(10 * 60, null, day("2026-11-18"))
        assertEquals(original.targets, reverted.targets)
    }

    @Test
    fun streakCountsWeeksThatMetTheMinimum() {
        val g = goal(10, minimumHours = 6, created = "2026-11-02T09:00")
        val weekly = mapOf(
            day("2026-11-02") to 10 * HOUR, // reached
            day("2026-11-09") to 4 * HOUR, // missed: breaks the streak
            day("2026-11-16") to 7 * HOUR, // minimum
            day("2026-11-23") to 12 * HOUR, // reached
            day("2026-11-30") to 1 * HOUR, // current week, not met yet: doesn't break it
        )
        val current = weekOf(at("2026-12-01T12:00"), DayOfWeek.MONDAY, utc)
        assertEquals(2, streak(g, weekly, current, DayOfWeek.MONDAY))
        val currentMet = weekly + (day("2026-11-30") to 6 * HOUR)
        assertEquals(3, streak(g, currentMet, current, DayOfWeek.MONDAY))
    }

    @Test
    fun streakStopsAtTheWeekTheGoalWasCreated() {
        val g = goal(2, created = "2026-11-25T09:00")
        val weekly = mapOf(day("2026-11-23") to 3 * HOUR, day("2026-11-16") to 3 * HOUR)
        val current = weekOf(at("2026-12-01T12:00"), DayOfWeek.MONDAY, utc)
        assertEquals(1, streak(g, weekly, current, DayOfWeek.MONDAY))
    }

    @Test
    fun progressPutsItTogether() {
        val data = AppData(
            goals = listOf(goal(5, created = "2026-11-20T09:00")),
            sessions = listOf(
                Session("a", "g", listOf(Segment(at("2026-11-24T10:00"), at("2026-11-24T16:00")))),
                Session("b", "g", listOf(Segment(at("2026-11-30T10:00"), at("2026-11-30T12:00"))), next = "Chapter 4"),
            ),
        )
        val p = data.progressFor(data.goals.first(), at("2026-12-01T12:00"), DayOfWeek.MONDAY, utc)
        assertEquals(2 * HOUR, p.doneMs)
        assertEquals(1, p.streak)
        assertEquals("Chapter 4", p.lastNote?.next)
    }

    @Test
    fun aGoalCreatedTodayIsNeverBehind() {
        val target = TargetChange(0, 5 * 60)
        val now = at("2026-12-06T12:00") // Sunday, last day of a Monday week
        val week = weekOf(now, DayOfWeek.MONDAY, utc)
        val fresh = pace(0, target, week, now, createdAt = at("2026-12-06T09:00"))
        assertEquals(PaceStatus.ON_TRACK, fresh.status)
        assertEquals(1, fresh.daysLeft)
        // The same goal, had it existed all week, would be behind.
        assertEquals(PaceStatus.BEHIND, pace(0, target, week, now).status)
    }

    @Test
    fun aGoalCreatedMidWeekIsMeasuredFromItsFirstDay() {
        val target = TargetChange(0, 4 * 60)
        val now = at("2026-12-05T12:00") // Saturday
        val week = weekOf(now, DayOfWeek.MONDAY, utc)
        // Created Thursday: Thu-Sun is 4 days, Thu and Fri are done, so half the target is expected.
        val p = pace(0, target, week, now, createdAt = at("2026-12-03T20:00"))
        assertEquals(2 * HOUR, p.expectedMs)
        assertEquals(2, p.daysLeft)
    }

    @Test
    fun remindersGoOffOnTheChosenDaysAndTime() {
        val reminder = app.hourglass.data.Reminder(days = listOf(1, 3), minuteOfDay = 19 * 60 + 30) // Mon, Wed 19:30
        // Tuesday afternoon: next is Wednesday 19:30.
        assertEquals(at("2026-12-02T19:30"), app.hourglass.logic.nextReminderAt(reminder, at("2026-12-01T15:00"), utc))
        // Wednesday 19:30 exactly: the next one is Monday.
        assertEquals(at("2026-12-07T19:30"), app.hourglass.logic.nextReminderAt(reminder, at("2026-12-02T19:30"), utc))
        // Turned off, or no days picked: no reminder.
        assertEquals(null, app.hourglass.logic.nextReminderAt(reminder.copy(enabled = false), at("2026-12-01T15:00"), utc))
        assertEquals(null, app.hourglass.logic.nextReminderAt(reminder.copy(days = emptyList()), at("2026-12-01T15:00"), utc))
    }

    @Test
    fun remindersKeepTheirClockTimeAcrossDaylightSaving() {
        val reminder = app.hourglass.data.Reminder(days = listOf(7), minuteOfDay = 9 * 60) // Sundays 09:00
        val next = app.hourglass.logic.nextReminderAt(reminder, at("2026-03-28T12:00", berlin), berlin)
        assertEquals(at("2026-03-29T09:00", berlin), next)
    }

    @Test
    fun formatting() {
        assertEquals("0m", formatDuration(0))
        assertEquals("45m", formatDuration(45 * MINUTE + 59_000))
        assertEquals("2h", formatDuration(2 * HOUR))
        assertEquals("12h 30m", formatDuration(12 * HOUR + 30 * MINUTE))
        assertEquals("1h 55m", formatDurationRoundedUp(HOUR + 51 * MINUTE))
        assertEquals("18:42:10", formatClock(18 * HOUR + 42 * MINUTE + 10_000))
        assertEquals("0:00:01", formatClock(1, roundUp = true))
        assertEquals("0:00:00", formatClock(-5_000))
    }
}
