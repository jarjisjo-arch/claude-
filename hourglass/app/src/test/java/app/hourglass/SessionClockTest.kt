package app.hourglass

import app.hourglass.data.ActiveSession
import app.hourglass.data.ClockCheck
import app.hourglass.data.FocusConfig
import app.hourglass.data.Segment
import app.hourglass.data.SessionLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a session is locked, and how its time stays real when the phone's clock is changed. */
class SessionClockTest {
    private val minute = 60_000L
    private val start = 1_800_000_000_000L // the phone's clock when the session started
    private val uptime = 5 * 60 * minute // the phone had been on for 5 hours then

    /** A 30-minute session, locked or not, checked against the clocks when it started (boot 7). */
    private fun session(locked: Boolean = true) = ActiveSession(
        id = "s",
        goalId = "g",
        startedAt = start,
        runningSince = start,
        plannedMs = 30 * minute,
        lock = if (locked) SessionLock(FocusConfig()) else null,
        clock = ClockCheck(boot = 7, uptimeMs = uptime, wallMs = start),
    )

    /** The clocks [realMinutes] after the start, with the phone's clock moved by [clockMovedBy]. */
    private fun clocksAfter(realMinutes: Long, clockMovedBy: Long = 0, boot: Int = 7) =
        ClockCheck(boot = boot, uptimeMs = uptime + realMinutes * minute, wallMs = start + realMinutes * minute + clockMovedBy)

    @Test
    fun aLockedSessionIsLockedUntilItsTimeIsUp() {
        val s = session()
        assertTrue(s.isLocked(start))
        assertTrue(s.isLocked(start + 29 * minute + 59_000))
        assertFalse("time's up", s.isLocked(start + 30 * minute))
        assertFalse("not locked", session(locked = false).isLocked(start + minute))
        assertFalse("no time limit, so nothing to lock", s.copy(plannedMs = null).isLocked(start + minute))
    }

    @Test
    fun movingTheClockForwardDoesntEndItEarly() {
        // 10 real minutes in, the clock is set an hour ahead.
        val now = clocksAfter(realMinutes = 10, clockMovedBy = 60 * minute)
        val checked = session().checkedAgainst(now)
        assertEquals("10 minutes done, not 70", 10 * minute, checked.elapsedMs(now.wallMs))
        assertTrue(checked.isLocked(now.wallMs))
        assertEquals("it ends 20 real minutes from now", now.wallMs + 20 * minute, checked.plannedEndAt())
        assertEquals(now, checked.clock)
    }

    @Test
    fun movingTheClockBackDoesntMakeItLonger() {
        val now = clocksAfter(realMinutes = 10, clockMovedBy = -2 * 60 * minute)
        val checked = session().checkedAgainst(now)
        assertEquals(10 * minute, checked.elapsedMs(now.wallMs))
        assertEquals(now.wallMs + 20 * minute, checked.plannedEndAt())
    }

    @Test
    fun smallCorrectionsAreIgnoredButAddUp() {
        val s = session()
        assertSame("1.5 seconds: the phone fine-tuning its clock", s, s.checkedAgainst(clocksAfter(5, clockMovedBy = 1_500)))
        // Two such nudges in a row are 3 seconds: that is corrected.
        val checked = s.checkedAgainst(clocksAfter(6, clockMovedBy = 3_000))
        assertEquals(start + 3_000, checked.runningSince)
    }

    @Test
    fun afterARestartTheTimeThePhoneWasOffCountsByTheClock() {
        // Restarted (boot 8) and the phone was off for a while: 12 minutes by the clock in all, and
        // the time since start-up began again from zero.
        val now = ClockCheck(boot = 8, uptimeMs = 2 * minute, wallMs = start + 12 * minute)
        val checked = session().checkedAgainst(now)
        assertEquals("nothing is moved", start, checked.runningSince)
        assertEquals(12 * minute, checked.elapsedMs(now.wallMs))
        assertEquals("checked against the new start-up from now on", now, checked.clock)

        // And a clock change after the restart is caught again.
        val later = ClockCheck(boot = 8, uptimeMs = 3 * minute, wallMs = start + 13 * minute + 60 * minute)
        assertEquals(13 * minute, checked.checkedAgainst(later).elapsedMs(later.wallMs))
    }

    @Test
    fun withoutARestartCountNothingIsMoved() {
        // Some phones may not say how many times they've started; then a restart and a clock change
        // look alike, so the clock is trusted as before.
        val s = session().copy(clock = ClockCheck(boot = -1, uptimeMs = uptime, wallMs = start))
        assertSame(s, s.checkedAgainst(ClockCheck(boot = -1, uptimeMs = uptime + minute, wallMs = start + 61 * minute)))
    }

    @Test
    fun aPausedSessionOrOneNeverCheckedIsLeftAsItIs() {
        val paused = session(locked = false).copy(runningSince = null, segments = listOf(Segment(start, start + 5 * minute)))
        assertSame(paused, paused.checkedAgainst(clocksAfter(10, clockMovedBy = 60 * minute)))

        // A session from before this check existed is checked from now on.
        val old = session().copy(clock = null)
        val now = clocksAfter(10, clockMovedBy = 60 * minute)
        assertEquals(start, old.checkedAgainst(now).runningSince)
        assertEquals(now, old.checkedAgainst(now).clock)
    }

    @Test
    fun theStartTimeMovesTooUnlessThereWasABreak() {
        val now = clocksAfter(realMinutes = 10, clockMovedBy = 60 * minute)
        assertEquals(start + 60 * minute, session().checkedAgainst(now).startedAt)

        val resumed = session(locked = false).copy(
            segments = listOf(Segment(start, start + 2 * minute)),
            runningSince = start + 4 * minute,
        )
        val checked = resumed.checkedAgainst(now)
        assertEquals("the first start was before the break", start, checked.startedAt)
        assertEquals(start + 4 * minute + 60 * minute, checked.runningSince)
    }
}
