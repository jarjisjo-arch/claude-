package app.hourglass

import app.hourglass.data.AppData
import app.hourglass.data.FreeTime
import app.hourglass.data.FreeTimeMode
import app.hourglass.data.Goal
import app.hourglass.data.Segment
import app.hourglass.data.Session
import app.hourglass.data.Settings
import app.hourglass.data.TargetChange
import app.hourglass.logic.FitMode
import app.hourglass.logic.HOUR
import app.hourglass.logic.MINUTE
import app.hourglass.logic.apportion
import app.hourglass.logic.fitTargets
import app.hourglass.logic.weekPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class WeekPlanTest {
    private val utc = ZoneId.of("UTC")
    private fun at(dateTime: String): Long = LocalDateTime.parse(dateTime).atZone(utc).toInstant().toEpochMilli()

    private fun goal(id: String, hours: Int) = Goal(
        id = id,
        name = id,
        targets = listOf(TargetChange(LocalDate.parse("2026-11-01").toEpochDay(), hours * 60)),
        createdAt = at("2026-11-01T09:00"),
    )

    private fun session(id: String, goalId: String, from: String, to: String) =
        Session(id, goalId, listOf(Segment(at(from), at(to))))

    // Weekdays 2h, weekend 4h: 18h in all. The week runs Monday 30 Nov to Sunday 6 Dec.
    private val freeTime = FreeTime(FreeTimeMode.EACH_DAY, listOf(120, 120, 120, 120, 120, 240, 240))

    private fun data(
        goals: List<Goal> = listOf(goal("spanish", 6), goal("guitar", 3)),
        sessions: List<Session> = listOf(
            session("a", "spanish", "2026-11-30T18:00", "2026-11-30T19:00"),
            session("b", "spanish", "2026-12-01T18:00", "2026-12-01T19:00"),
            session("c", "guitar", "2026-11-30T20:00", "2026-11-30T20:30"),
        ),
        free: FreeTime? = freeTime,
    ) = AppData(goals = goals, sessions = sessions, settings = Settings(freeTime = free))

    private val wednesdayMorning = at("2026-12-02T08:00")

    @Test
    fun noPlanUntilFreeTimeIsSet() {
        assertNull(data(free = null).weekPlan(wednesdayMorning, DayOfWeek.MONDAY, utc))
    }

    @Test
    fun sharesTheWeeksFreeTimeBetweenGoals() {
        val plan = data().weekPlan(wednesdayMorning, DayOfWeek.MONDAY, utc)!!
        assertEquals(18 * HOUR, plan.freeMs)
        assertEquals(9 * HOUR, plan.plannedMs)
        assertEquals(9 * HOUR, plan.unplannedMs)
        assertEquals(14 * HOUR, plan.freeLeftMs)
        assertEquals((4 * 60 + 150) * MINUTE, plan.neededLeftMs)
        assertEquals(listOf("spanish", "guitar"), plan.shares.map { it.goal.id })
        assertEquals(2 * HOUR, plan.shares[0].doneMs)
    }

    @Test
    fun pastDaysShowWhatWasDone() {
        val plan = data().weekPlan(wednesdayMorning, DayOfWeek.MONDAY, utc)!!
        val monday = plan.days[0]
        assertTrue(monday.isPast)
        assertEquals(mapOf("spanish" to HOUR, "guitar" to 30 * MINUTE), monday.items.associate { it.goal.id to it.ms })
        assertEquals(LocalDate.parse("2026-12-02"), plan.today!!.date)
    }

    @Test
    fun whatsLeftIsSpreadByEachDaysFreeTime() {
        val plan = data().weekPlan(wednesdayMorning, DayOfWeek.MONDAY, utc)!!
        // Spanish has 4h left over 14h of free time; today has 2h of it, so 2/14 of 4h ≈ 35m.
        fun planFor(goalId: String) = plan.days.drop(2).map { day -> day.items.firstOrNull { it.goal.id == goalId }?.ms ?: 0L }
        assertEquals(listOf(35L, 35, 35, 70, 65).map { it * MINUTE }, planFor("spanish"))
        assertEquals(listOf(20L, 20, 20, 45, 45).map { it * MINUTE }, planFor("guitar"))
        // Every minute still to do is planned somewhere.
        assertEquals(4 * HOUR, planFor("spanish").sum())
        assertEquals(150 * MINUTE, planFor("guitar").sum())
        assertFalse(plan.days.any { it.isOver })
    }

    @Test
    fun todaysPlanStaysPutWhileYouWorkAndTheRestMovesOn() {
        val withToday = data().let { d ->
            d.copy(sessions = d.sessions + session("d", "spanish", "2026-12-02T08:00", "2026-12-02T09:00"))
        }
        val plan = withToday.weekPlan(at("2026-12-02T10:00"), DayOfWeek.MONDAY, utc)!!
        val spanishToday = plan.today!!.items.first { it.goal.id == "spanish" }
        assertEquals(35 * MINUTE, spanishToday.ms)
        assertEquals(HOUR, spanishToday.doneMs)
        // 4h were left this morning, an hour is done, so 3h are planned for the later days.
        val later = plan.days.drop(3).sumOf { day -> day.items.filter { it.goal.id == "spanish" }.sumOf { it.ms } }
        assertEquals(3 * HOUR, later)
    }

    @Test
    fun goalsThatAskForMoreThanTheFreeTimeShowAsOver() {
        val plan = data(goals = listOf(goal("spanish", 15), goal("guitar", 10)), sessions = emptyList())
            .weekPlan(wednesdayMorning, DayOfWeek.MONDAY, utc)!!
        assertEquals(-7 * HOUR, plan.unplannedMs)
        assertTrue(plan.today!!.isOver)
    }

    @Test
    fun noFreeTimeLeftMeansNothingIsPlanned() {
        val mondayOnly = FreeTime(FreeTimeMode.EACH_DAY, listOf(180, 0, 0, 0, 0, 0, 0))
        val plan = data(free = mondayOnly).weekPlan(wednesdayMorning, DayOfWeek.MONDAY, utc)!!
        assertEquals(0L, plan.freeLeftMs)
        assertTrue(plan.days.drop(2).all { it.items.isEmpty() })
        assertTrue(plan.neededLeftMs > 0)
    }

    @Test
    fun oneWeeklyTotalIsSpreadEvenlyOverTheDays() {
        val total = FreeTime(FreeTimeMode.WEEK_TOTAL, weekMinutes = 14 * 60)
        val plan = data(free = total).weekPlan(wednesdayMorning, DayOfWeek.MONDAY, utc)!!
        assertEquals(14 * HOUR, plan.freeMs)
        assertTrue(plan.days.all { it.freeMs == 2 * HOUR })
        assertEquals(14 * 60, total.weekTotalMinutes)
        assertEquals(18 * 60, freeTime.weekTotalMinutes)
    }

    @Test
    fun weekStartingOnSundayKeepsEachDaysOwnFreeTime() {
        val plan = data().weekPlan(wednesdayMorning, DayOfWeek.SUNDAY, utc)!!
        assertEquals(DayOfWeek.SUNDAY, plan.days[0].date.dayOfWeek)
        assertEquals(4 * HOUR, plan.days[0].freeMs)
        assertEquals(2 * HOUR, plan.days[1].freeMs)
    }

    @Test
    fun apportionAddsUpExactly() {
        assertEquals(listOf(4L, 3, 3), apportion(10, listOf(1.0, 1.0, 1.0)))
        assertEquals(listOf(3L, 2), apportion(5, listOf(0.0, 0.0)))
        assertEquals(listOf(0L, 7), apportion(7, listOf(0.0, 2.0)))
        assertEquals(listOf(0L, 0), apportion(0, listOf(1.0, 2.0)))
    }

    @Test
    fun fittingGoalsToTheFreeTime() {
        val shares = data().weekPlan(wednesdayMorning, DayOfWeek.MONDAY, utc)!!.shares
        assertEquals(mapOf("spanish" to 720, "guitar" to 360), fitTargets(shares, 18 * 60, FitMode.KEEP_BALANCE))
        assertEquals(mapOf("spanish" to 540, "guitar" to 540), fitTargets(shares, 18 * 60, FitMode.SHARE_EVENLY))
        // Shrinking keeps every goal on the list.
        assertEquals(mapOf("spanish" to 15, "guitar" to 15), fitTargets(shares, 20, FitMode.KEEP_BALANCE))
        // Quarter hours, and never more than the free time when there's room for every goal.
        val odd = fitTargets(shares, 10 * 60 + 7, FitMode.KEEP_BALANCE)
        assertTrue(odd.values.all { it % 15 == 0 })
        assertTrue(odd.values.sum() <= 10 * 60 + 7)
    }
}
