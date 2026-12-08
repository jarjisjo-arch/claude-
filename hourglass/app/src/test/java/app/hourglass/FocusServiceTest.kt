package app.hourglass

import android.app.AlarmManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.os.SystemClock
import app.hourglass.TestData.INSTAGRAM
import app.hourglass.TestData.app
import app.hourglass.TestData.blockingSession
import app.hourglass.TestData.grantAppBlocking
import app.hourglass.TestData.startedServices
import app.hourglass.TestData.stoppedServices
import app.hourglass.data.AppMode
import app.hourglass.focus.FocusRules
import app.hourglass.focus.FocusService
import app.hourglass.focus.ForegroundAppTracker
import app.hourglass.focus.PermissionState
import app.hourglass.logic.MINUTE
import app.hourglass.session.AlarmReceiver
import app.hourglass.session.Alarms
import app.hourglass.session.SessionController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager

/** App blocking runs only when it should, and reads as little as it can. */
@RunWith(RobolectricTestRunner::class)
class FocusServiceTest {
    private fun focusServiceStarts() = startedServices().map { it.component?.className } == listOf(FocusService::class.java.name)

    @Test
    fun startsOnlyDuringARunningSessionThatBlocksAppsWithBothSwitchesOn() {
        FocusService.sync(app)
        assertTrue("no session: doesn't start", startedServices().isEmpty())

        blockingSession(running = false)
        grantAppBlocking()
        FocusService.sync(app)
        assertTrue("paused session: doesn't start", startedServices().isEmpty())

        blockingSession(running = true)
        grantAppBlocking(usageAccess = false)
        FocusService.sync(app)
        assertTrue("Usage access off: doesn't start", startedServices().isEmpty())

        grantAppBlocking(overlay = false)
        FocusService.sync(app)
        assertTrue("Display over other apps off: doesn't start", startedServices().isEmpty())

        grantAppBlocking()
        FocusService.sync(app)
        assertTrue(focusServiceStarts())
    }

    @Test
    fun stopsWhenTheSessionPausesOrStops() {
        for (end in listOf<() -> Unit>(
            { SessionController.pause(app) },
            { SessionController.stop(app, SessionController.StopReason.IN_APP) },
        )) {
            grantAppBlocking()
            blockingSession()
            val service = Robolectric.buildService(FocusService::class.java).create()
            try {
                end()
                assertEquals(listOf(FocusService::class.java.name), stoppedServices().map { it.component?.className })
            } finally {
                service.destroy()
            }
        }
    }

    @Test
    fun turningOffAppBlockingInSettingsStopsItAndClearsEveryGoal() {
        grantAppBlocking()
        blockingSession()
        val service = Robolectric.buildService(FocusService::class.java).create()
        try {
            SessionController.turnOffAppBlocking(app)
            assertEquals(listOf(FocusService::class.java.name), stoppedServices().map { it.component?.className })
        } finally {
            service.destroy()
        }
        assertTrue(Graph.repo.data.goals.all { it.focus.appMode == AppMode.OFF })
        assertNull("nothing is blocked any more", FocusRules.current(app))
        assertTrue("the session itself keeps running", Graph.repo.data.active?.isRunning == true)
        FocusService.sync(app)
        assertFalse("and blocking doesn't come back", focusServiceStarts())
    }

    private fun focusChecks() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms
        .filter { alarm -> alarm.operation?.let { shadowOf(it).savedIntent.action } == Alarms.FOCUS_CHECK }

    @Test
    fun whileAppsAreBlockedACheckEveryMinuteKeepsBlockingOn() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true) // as on a phone: Hourglass declares USE_EXACT_ALARM
        try {
            checkEveryMinute()
        } finally {
            ShadowAlarmManager.setCanScheduleExactAlarms(false)
        }
    }

    private fun checkEveryMinute() {
        grantAppBlocking()
        blockingSession()
        FocusService.sync(app)
        val check = focusChecks().single()
        assertEquals("exact, which lets Android restart blocking from the background", ShadowAlarmManager.WINDOW_EXACT, check.windowLengthMs)
        assertEquals("doesn't wake the phone", AlarmManager.ELAPSED_REALTIME, check.type)
        assertTrue("within a minute", check.triggerAtMs - SystemClock.elapsedRealtime() in 1..Alarms.FOCUS_CHECK_MS)
        startedServices()

        // The phone stopped Hourglass in the background: the check starts blocking again.
        AlarmReceiver().onReceive(app, Intent(Alarms.FOCUS_CHECK))
        assertTrue("blocking starts again", focusServiceStarts())
        assertEquals("and the next check is set", 1, focusChecks().size)

        SessionController.pause(app)
        assertTrue("a break: no more checks", focusChecks().isEmpty())
        AlarmReceiver().onReceive(app, Intent(Alarms.FOCUS_CHECK))
        assertTrue("and a late one starts nothing", startedServices().isEmpty())
    }

    @Test
    fun checksTheMomentTheScreenTurnsOnOrThePhoneIsUnlocked() {
        grantAppBlocking()
        blockingSession()
        fun listening(action: String) = shadowOf(app).registeredReceivers.any { it.intentFilter.hasAction(action) }
        val service = Robolectric.buildService(FocusService::class.java).create()
        try {
            assertTrue("screen on", listening(Intent.ACTION_SCREEN_ON))
            assertTrue("unlocked", listening(Intent.ACTION_USER_PRESENT))
        } finally {
            service.destroy()
        }
        assertFalse("stops listening with the session", listening(Intent.ACTION_SCREEN_ON))
    }

    @Test
    fun swipingHourglassAwayBringsBlockingBackWithinSeconds() {
        grantAppBlocking()
        blockingSession()
        val service = Robolectric.buildService(FocusService::class.java).create()
        try {
            service.get().onTaskRemoved(null)
            assertTrue(focusChecks().single().triggerAtMs - SystemClock.elapsedRealtime() <= 2_000)
        } finally {
            service.destroy()
        }
    }

    @Test
    fun setupAsksForBackgroundRunningUntilItIsAllowed() {
        grantAppBlocking(background = false)
        val before = PermissionState.read(app)
        assertTrue("blocking works", before.appBlocking)
        assertFalse("but isn't set up all the way", before.appBlockingReady)
        grantAppBlocking()
        assertTrue(PermissionState.read(app).appBlockingReady)
    }

    @Test
    fun turningTheClockBackDoesntStopBlocking() {
        val usage = app.getSystemService(UsageStatsManager::class.java)
        val now = System.currentTimeMillis()
        shadowOf(usage).addEvent("com.android.settings", now - 1_000, UsageEvents.Event.ACTIVITY_RESUMED)
        val tracker = ForegroundAppTracker(usage)
        tracker.update(now)
        assertEquals("com.android.settings", tracker.packageName)

        // The clock goes back an hour, then Instagram opens.
        val later = now - 60 * MINUTE + 5_000
        tracker.update(later - 2_000)
        shadowOf(usage).addEvent(INSTAGRAM, later - 1_000, UsageEvents.Event.ACTIVITY_RESUMED)
        tracker.update(later)
        assertEquals("picked up straight away, not an hour later", INSTAGRAM, tracker.packageName)
    }

    @Test
    fun readsAtMostTheLast15MinutesOfAppSwitches() {
        val usage = app.getSystemService(UsageStatsManager::class.java)
        val now = System.currentTimeMillis()
        shadowOf(usage).addEvent(INSTAGRAM, now - 20 * MINUTE, UsageEvents.Event.ACTIVITY_RESUMED)
        val tracker = ForegroundAppTracker(usage)

        tracker.update(now)
        assertNull("an app opened 20 minutes ago isn't read", tracker.packageName)

        shadowOf(usage).addEvent("com.android.chrome", now - 10 * MINUTE, UsageEvents.Event.ACTIVITY_RESUMED)
        tracker.update(now)
        assertEquals("com.android.chrome", tracker.packageName)

        shadowOf(usage).addEvent(INSTAGRAM, now + 1_000, UsageEvents.Event.ACTIVITY_RESUMED)
        tracker.update(now + 2_000)
        assertEquals("the next switch is picked up", INSTAGRAM, tracker.packageName)
    }

    @Test
    fun eachCheckStartsReadingNoMoreThan15MinutesBack() {
        val now = 1_000_000_000_000L
        assertEquals("first check", now - 15 * MINUTE, ForegroundAppTracker.readFrom(now, lastEventAt = 0))
        assertEquals("since the last switch", now - 5 * MINUTE - 2_000, ForegroundAppTracker.readFrom(now, now - 5 * MINUTE))
        assertEquals("never further back", now - 15 * MINUTE, ForegroundAppTracker.readFrom(now, now - 3 * 60 * MINUTE))
    }
}
