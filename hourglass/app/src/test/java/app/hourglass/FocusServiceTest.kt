package app.hourglass

import android.app.AlarmManager
import android.app.ForegroundServiceStartNotAllowedException
import android.app.NotificationManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import app.hourglass.TestData.INSTAGRAM
import app.hourglass.TestData.app
import app.hourglass.TestData.blockingSession
import app.hourglass.TestData.grantAppBlocking
import app.hourglass.TestData.startedActivities
import app.hourglass.TestData.startedServices
import app.hourglass.TestData.stoppedServices
import app.hourglass.data.AppMode
import app.hourglass.focus.BlockActivity
import app.hourglass.focus.BlockingGaps
import app.hourglass.focus.FocusRules
import app.hourglass.focus.FocusService
import app.hourglass.focus.ForegroundAppTracker
import app.hourglass.focus.PermissionState
import app.hourglass.focus.Permissions
import app.hourglass.logic.MINUTE
import app.hourglass.session.AlarmReceiver
import app.hourglass.session.Alarms
import app.hourglass.session.Notifier
import app.hourglass.session.SessionController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** App blocking runs only when it should, and reads as little as it can. */
@RunWith(RobolectricTestRunner::class)
class FocusServiceTest {
    private companion object {
        const val LAUNCHER = "com.sec.android.app.launcher"
    }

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
    fun withoutAndroidsDialogTheSwitchIsOnHourglasssOwnAppInfoPage() {
        fun settingsPage(intent: Intent) = shadowOf(app.packageManager).addResolveInfoForIntent(
            intent,
            ResolveInfo().apply { activityInfo = ActivityInfo().apply { packageName = "com.android.settings"; name = intent.action } },
        )
        // The phone has the list of every app's battery setting and app info pages, but not the dialog.
        settingsPage(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        settingsPage(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.packageName, null)))
        shadowOf(app).checkActivities(true)
        try {
            Permissions.allowBackground(app)
        } finally {
            shadowOf(app).checkActivities(false)
        }
        val opened = startedActivities().single()
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened.action)
        assertEquals("package:" + app.packageName, opened.dataString)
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

    // ---- When the phone pauses Hourglass ------------------------------------------------------
    // Samsung phones pause apps soon after the screen goes off, foreground service or not. A paused
    // Hourglass can't block, so a blocked app opens; afterwards Hourglass reads that app switch
    // late, and says what happened and what stops it.

    private val usage get() = app.getSystemService(UsageStatsManager::class.java)

    private fun opened(pkg: String, at: Long) = shadowOf(usage).addEvent(pkg, at, UsageEvents.Event.ACTIVITY_RESUMED)

    private fun notification(id: Int) = shadowOf(app.getSystemService(NotificationManager::class.java)).getNotification(id)

    private fun coveredApp(): String? {
        shadowOf(Looper.getMainLooper()).idle()
        return startedActivities().lastOrNull { it.component?.className == BlockActivity::class.java.name }
            ?.getStringExtra(BlockActivity.EXTRA_PKG)
    }

    /** A service that checks the app in front each time the test asks it to, on a clock the test moves. */
    private fun withService(test: (FocusService) -> Unit) {
        val service = Robolectric.buildService(FocusService::class.java).create()
        try {
            test(service.get())
        } finally {
            service.destroy()
        }
    }

    private var now = System.currentTimeMillis()
    private val start = now

    private fun at(ms: Long) {
        now = ms
        FocusService.clock = { now }
    }

    @Test
    fun aBlockedAppThatOpenedWhileThePhoneHadPausedHourglassIsReported() {
        grantAppBlocking(background = false)
        blockingSession(minutesAgo = 5)
        at(start)
        opened(LAUNCHER, start - 60_000)
        withService { service ->
            service.checkOnce()
            assertNull("the home screen is in front", BlockingGaps.last.value)

            // The phone pauses Hourglass, Instagram opens, and 40 seconds later Hourglass runs again.
            opened(INSTAGRAM, start + 1_000)
            at(start + 41_000)
            service.checkOnce()
            val gap = BlockingGaps.last.value
            assertEquals(BlockingGaps.Gap(INSTAGRAM, start + 1_000, backgroundAllowed = false), gap)
            assertNotNull("says so in a notification", notification(Notifier.ID_BLOCKING_PAUSED))
            assertEquals("and covers Instagram now", INSTAGRAM, coveredApp())
        }
    }

    @Test
    fun aBlockedAppCoveredInTimeIsntReported() {
        grantAppBlocking(background = false)
        blockingSession()
        at(start)
        opened(LAUNCHER, start - 60_000)
        withService { service ->
            service.checkOnce()
            opened(INSTAGRAM, start + 1_000)
            at(start + 1_700) // the next check, 0.7 seconds later
            service.checkOnce()
            assertEquals(INSTAGRAM, coveredApp())

            // A slow check (a busy phone waking up) isn't a pause either, up to 10 seconds.
            opened(LAUNCHER, start + 3_000)
            at(start + 3_700)
            service.checkOnce()
            opened(INSTAGRAM, start + 5_000)
            at(start + 5_000 + BlockingGaps.LATE_MS)
            service.checkOnce()
        }
        assertNull(BlockingGaps.last.value)
        assertNull(notification(Notifier.ID_BLOCKING_PAUSED))
    }

    @Test
    fun appsOpenedBeforeTheSessionStartedArentReported() {
        grantAppBlocking(background = false)
        blockingSession(minutesAgo = 5)
        at(start)
        opened(INSTAGRAM, start - 6 * MINUTE) // open before the session started, still in front
        withService { service ->
            service.checkOnce()
            assertNull(BlockingGaps.last.value)
            assertEquals("but covered now", INSTAGRAM, coveredApp())
        }
    }

    @Test
    fun afterThePhoneStoppedHourglassTheAppInFrontIsReported() {
        grantAppBlocking(background = false)
        blockingSession(minutesAgo = 5)
        at(start)
        // Hourglass was stopped; Instagram opened 40 seconds ago; the check alarm starts blocking again.
        opened(INSTAGRAM, start - 40_000)
        withService { it.checkOnce() }
        assertEquals(INSTAGRAM, BlockingGaps.last.value?.pkg)
    }

    @Test
    fun afterARestartAppsCoveredBeforeArentReported() {
        grantAppBlocking(background = false)
        blockingSession(minutesAgo = 5)
        at(start)
        // Before Hourglass was stopped: Instagram opened and was covered, then the home screen.
        opened(INSTAGRAM, start - 3 * MINUTE)
        opened(app.packageName, start - 3 * MINUTE + 500)
        opened(LAUNCHER, start - 2 * MINUTE)
        withService { it.checkOnce() }
        assertNull(BlockingGaps.last.value)
    }

    @Test
    fun anAppOpenedJustBeforeTheScreenWentOffIsntReported() {
        grantAppBlocking(background = false)
        blockingSession()
        at(start)
        opened(LAUNCHER, start - 60_000)
        val power = shadowOf(app.getSystemService(PowerManager::class.java))
        withService { service ->
            service.checkOnce()
            opened(INSTAGRAM, start + 500)
            power.setIsInteractive(false) // the screen goes off before the next check
            at(start + 900)
            service.checkOnce()
            at(start + 10 * MINUTE) // and comes back on ten minutes later
            power.setIsInteractive(true)
            service.checkOnce()
        }
        assertNull(BlockingGaps.last.value)
    }

    @Test
    fun notifiesAtMostOnceEveryHalfHour() {
        grantAppBlocking(background = false)
        blockingSession(minutesAgo = 60)
        at(start)
        opened(LAUNCHER, start - 60_000)
        val manager = app.getSystemService(NotificationManager::class.java)
        withService { service ->
            service.checkOnce()
            opened(INSTAGRAM, start + 1_000)
            at(start + 41_000)
            service.checkOnce()
            assertNotNull(notification(Notifier.ID_BLOCKING_PAUSED))
            manager.cancel(Notifier.ID_BLOCKING_PAUSED) // swiped away

            opened(LAUNCHER, start + 50_000)
            opened(INSTAGRAM, start + 60_000)
            at(start + 100_000)
            service.checkOnce()
            assertEquals("the app shows the latest", start + 60_000, BlockingGaps.last.value?.at)
            assertNull("but there's no second notification so soon", notification(Notifier.ID_BLOCKING_PAUSED))

            ShadowSystemClock.advanceBy(Duration.ofMinutes(31))
            opened(LAUNCHER, start + 110_000)
            opened(INSTAGRAM, start + 120_000)
            at(start + 160_000)
            service.checkOnce()
            assertNotNull("half an hour later it says so again", notification(Notifier.ID_BLOCKING_PAUSED))
        }
    }

    @Test
    fun whenAndroidWontLetBlockingStartAgainItSaysSo() {
        grantAppBlocking(background = false)
        blockingSession()
        val refusing = object : ContextWrapper(app) {
            override fun startForegroundService(service: Intent): ComponentName =
                throw ForegroundServiceStartNotAllowedException("not from the background")
        }
        FocusService.sync(refusing)
        assertEquals(BlockingGaps.Gap(null, BlockingGaps.last.value!!.at, backgroundAllowed = false), BlockingGaps.last.value)
        assertNotNull("a notification asks to open Hourglass", notification(Notifier.ID_BLOCKING_STOPPED))
        assertEquals("and the check alarm tries again", 1, focusChecks().size)

        // Opening Hourglass starts blocking; once it runs, that notification goes.
        Robolectric.buildService(FocusService::class.java).create().startCommand(0, 1).destroy()
        assertNull(notification(Notifier.ID_BLOCKING_STOPPED))
    }

    @Test
    fun whatAGapNeedsFollowsWhetherHourglassMayKeepRunning() {
        val rules = FocusRules(AppMode.BLOCK, setOf(INSTAGRAM), emptySet(), "Spanish", null, runningSince = start - MINUTE)
        val late = ForegroundAppTracker.Opened(INSTAGRAM, start - 30_000)
        assertEquals(late, BlockingGaps.missed(listOf(late), rules, start))
        assertNull("in time", BlockingGaps.missed(listOf(late), rules, late.at + BlockingGaps.LATE_MS))
        assertNull("not blocked", BlockingGaps.missed(listOf(late.copy(pkg = LAUNCHER)), rules, start))
        assertNull("before the session", BlockingGaps.missed(listOf(late.copy(at = start - 2 * MINUTE)), rules, start))
        assertNull("on a break", BlockingGaps.missed(listOf(late), FocusRules(AppMode.BLOCK, setOf(INSTAGRAM), emptySet(), "Spanish", null), start))
    }

    @Test
    fun eachCheckReturnsOnlyTheNewAppSwitches() {
        opened(INSTAGRAM, start - 3 * MINUTE)
        opened(LAUNCHER, start - 2 * MINUTE)
        val tracker = ForegroundAppTracker(usage)
        val first = tracker.update(start)
        assertEquals("first check: only the app in front", listOf(ForegroundAppTracker.Opened(LAUNCHER, start - 2 * MINUTE)), first)
        assertEquals("nothing new", emptyList<ForegroundAppTracker.Opened>(), tracker.update(start + 700))
        opened(INSTAGRAM, start + 1_000)
        opened("com.android.chrome", start + 1_200)
        assertEquals(
            listOf(ForegroundAppTracker.Opened(INSTAGRAM, start + 1_000), ForegroundAppTracker.Opened("com.android.chrome", start + 1_200)),
            tracker.update(start + 1_400),
        )
        assertEquals("com.android.chrome", tracker.packageName)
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
