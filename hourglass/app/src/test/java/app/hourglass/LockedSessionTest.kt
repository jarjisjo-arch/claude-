package app.hourglass

import android.app.AlarmManager
import android.content.Intent
import app.hourglass.TestData.INSTAGRAM
import app.hourglass.TestData.app
import app.hourglass.TestData.blockingSession
import app.hourglass.TestData.goal
import app.hourglass.TestData.grantAppBlocking
import app.hourglass.TestData.setBootCount
import app.hourglass.TestData.startedServices
import app.hourglass.TestData.stoppedServices
import app.hourglass.data.AppMode
import app.hourglass.data.GoalDraft
import app.hourglass.focus.FocusRules
import app.hourglass.focus.FocusService
import app.hourglass.logic.MINUTE
import app.hourglass.session.ActionReceiver
import app.hourglass.session.AlarmReceiver
import app.hourglass.session.Alarms
import app.hourglass.session.BootReceiver
import app.hourglass.session.Notifier
import app.hourglass.session.SessionController
import app.hourglass.ui.MainActivity
import app.hourglass.ui.ReminderStartActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlin.math.abs

/** A locked session can't be paused, stopped or undone until its time is up, whatever is tried. */
@RunWith(RobolectricTestRunner::class)
class LockedSessionTest {
    private val active get() = Graph.repo.data.active

    @Before
    fun setUp() {
        setBootCount(5)
        grantAppBlocking()
    }

    /** "Spanish" blocks Instagram; its session is started locked for 30 minutes, as the start screen does. */
    private fun startLocked(minutes: Long = 30) {
        Graph.repo.update { it.copy(goals = listOf(goal(appMode = AppMode.BLOCK))) }
        SessionController.start(app, "spanish", minutes * MINUTE, locked = true)
        startedServices() // forget the blocking service starting; tests look at what happens next
    }

    private fun stillLockedAndBlocking() {
        assertNotNull(active)
        val a = active!!
        assertTrue("still running", a.isRunning)
        assertTrue("still locked", a.isLocked(System.currentTimeMillis()))
        assertEquals("Instagram is still blocked", true, FocusRules.current(app)?.blocks(INSTAGRAM))
    }

    private fun sessionEndAlarm() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms
        .singleOrNull { alarm -> alarm.operation?.let { shadowOf(it).savedIntent.action } == Alarms.SESSION_END }

    @Test
    fun pauseAndStopDoNothingInTheAppOrOnTheNotification() {
        startLocked()
        val service = Robolectric.buildService(FocusService::class.java).create()
        try {
            SessionController.pause(app)
            SessionController.stop(app, SessionController.StopReason.IN_APP)
            ActionReceiver().onReceive(app, Intent(ActionReceiver.PAUSE))
            ActionReceiver().onReceive(app, Intent(ActionReceiver.STOP))
            stillLockedAndBlocking()
            assertTrue("app blocking wasn't stopped", stoppedServices().isEmpty())
            assertTrue("nothing was saved", Graph.repo.data.sessions.isEmpty())
        } finally {
            service.destroy()
        }
    }

    @Test
    fun theNotificationHasNoPauseOrStopUntilTheTimeIsUp() {
        startLocked()
        val now = System.currentTimeMillis()
        val locked = Notifier.buildSession(app, Graph.repo.data, now)!!
        assertEquals("no buttons", 0, locked.actions?.size ?: 0)
        assertTrue(
            locked.extras.getCharSequence("android.text").toString().startsWith("Locked until "),
        )

        // An unlocked session has both buttons.
        val unlocked = Graph.repo.data.let { it.copy(active = it.active!!.copy(lock = null)) }
        assertEquals(listOf("Pause", "Stop"), Notifier.buildSession(app, unlocked, now)!!.actions.map { it.title.toString() })
    }

    @Test
    fun itEndsByItselfWhenTheTimeIsUpAndThenNothingIsBlocked() {
        blockingSession(minutesAgo = 31, plannedMinutes = 30, locked = true)
        assertFalse("its time is up", active!!.isLocked(System.currentTimeMillis()))
        AlarmReceiver().onReceive(app, Intent(Alarms.SESSION_END))
        assertNull("the session ended", active)
        assertTrue("and was kept", Graph.repo.data.sessions.single().totalMs >= 30 * MINUTE)
        assertNull("nothing is blocked any more", FocusRules.current(app))
    }

    @Test
    fun changingTheGoalDuringTheSessionOnlyCountsFromTheNextOne() {
        startLocked()
        val goal = Graph.repo.data.goal("spanish")!!
        val unblocked = GoalDraft(
            name = goal.name,
            targetMinutes = 10 * 60,
            focus = goal.focus.copy(appMode = AppMode.OFF, blockedApps = emptyList(), lockSessions = false),
        )
        SessionController.updateGoal(app, "spanish", unblocked)
        assertEquals("the change is saved", AppMode.OFF, Graph.repo.data.goal("spanish")!!.focus.appMode)
        stillLockedAndBlocking()

        // Once this session is over, the next one follows the new settings.
        Graph.repo.update { it.copy(active = null) }
        SessionController.start(app, "spanish", 30 * MINUTE)
        assertNull(FocusRules.current(app))
    }

    @Test
    fun turningOffAppBlockingInSettingsWaitsForTheLockedSession() {
        startLocked()
        val service = Robolectric.buildService(FocusService::class.java).create()
        try {
            SessionController.turnOffAppBlocking(app)
            stillLockedAndBlocking()
            assertTrue(stoppedServices().isEmpty())
        } finally {
            service.destroy()
        }
    }

    @Test
    fun theGoalCantBeDeletedWhileItsSessionIsLocked() {
        startLocked()
        SessionController.deleteGoal(app, "spanish")
        assertNotNull(Graph.repo.data.goal("spanish"))
        stillLockedAndBlocking()
    }

    @Test
    fun noOtherSessionCanBeStartedMeanwhile() {
        startLocked()
        Graph.repo.update { it.copy(goals = it.goals + goal(id = "guitar")) }
        SessionController.start(app, "guitar", 15 * MINUTE)
        assertEquals("spanish", active!!.goalId)
        stillLockedAndBlocking()
    }

    @Test
    fun settingThePhonesClockForwardDoesntEndItEarly() {
        startLocked()
        val startedAt = active!!.runningSince!!
        // As if the phone's clock had been set an hour ahead just after the start: everything saved
        // reads an hour earlier than the clock does now, while the time since start-up hasn't moved.
        val hour = 60 * MINUTE
        Graph.repo.update { d ->
            val a = d.active!!
            d.copy(active = a.copy(startedAt = a.startedAt - hour, runningSince = startedAt - hour, clock = a.clock!!.copy(wallMs = a.clock!!.wallMs - hour)))
        }
        assertFalse("taken at face value, the time would be up", active!!.isLocked(System.currentTimeMillis()))

        // The planned end's alarm goes off at once, because its time has passed on the clock...
        AlarmReceiver().onReceive(app, Intent(Alarms.SESSION_END))
        // ...and the phone tells Hourglass the clock changed.
        BootReceiver().onReceive(app, Intent(Intent.ACTION_TIME_CHANGED))

        stillLockedAndBlocking()
        assertTrue("its start moved with the clock", abs(active!!.runningSince!! - startedAt) < 5_000)
        val alarm = sessionEndAlarm()!!
        assertTrue("it ends 30 minutes after it started", abs(alarm.triggerAtTime - (startedAt + 30 * MINUTE)) < 5_000)
        assertTrue("nothing was saved", Graph.repo.data.sessions.isEmpty())
    }

    @Test
    fun restartingThePhoneBringsBackTheBlockingAndTheLock() {
        startLocked()
        val startedAt = active!!.runningSince!!
        setBootCount(6) // the phone restarted
        BootReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))

        stillLockedAndBlocking()
        assertEquals("app blocking starts again", listOf(FocusService::class.java.name), startedServices().map { it.component?.className })
        assertEquals("the time the phone was off still counts", startedAt, active!!.runningSince)
        assertEquals(6, active!!.clock!!.boot)
        assertTrue(abs(sessionEndAlarm()!!.triggerAtTime - (startedAt + 30 * MINUTE)) < 5_000)
    }

    @Test
    fun aLockNeedsATimeLimitAndIsRememberedForTheGoal() {
        Graph.repo.update { it.copy(goals = listOf(goal(appMode = AppMode.BLOCK))) }
        SessionController.start(app, "spanish", plannedMs = null, locked = true)
        assertNull("no time limit, so it isn't locked", active!!.lock)
        assertFalse(active!!.isLocked(System.currentTimeMillis()))
        assertFalse(Graph.repo.data.goal("spanish")!!.focus.lockSessions)
        SessionController.stop(app, SessionController.StopReason.IN_APP)

        SessionController.start(app, "spanish", 30 * MINUTE, locked = true)
        assertTrue("next time the start screen starts with the lock on", Graph.repo.data.goal("spanish")!!.focus.lockSessions)
        Graph.repo.update { it.copy(active = null) }
        SessionController.start(app, "spanish", 30 * MINUTE, locked = false)
        assertFalse(Graph.repo.data.goal("spanish")!!.focus.lockSessions)
    }

    @Test
    fun aRemindersStartOpensTheStartScreenInsteadOfLockingStraightAway() {
        val locking = goal(appMode = AppMode.BLOCK).let { it.copy(focus = it.focus.copy(lockSessions = true)) }
        Graph.repo.update { it.copy(goals = listOf(locking)) }
        val intent = Intent(app, ReminderStartActivity::class.java).putExtra(ReminderStartActivity.EXTRA_GOAL, "spanish")
        val activity = Robolectric.buildActivity(ReminderStartActivity::class.java, intent).create().get()

        assertNull("nothing started yet", active)
        val opened = shadowOf(activity).nextStartedActivity
        assertEquals(MainActivity.ACTION_OPEN_START, opened.action)
        assertEquals("spanish", opened.getStringExtra(MainActivity.EXTRA_GOAL))
    }
}
