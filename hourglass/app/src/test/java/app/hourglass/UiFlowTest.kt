package app.hourglass

import android.provider.Settings
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import app.hourglass.TestData.goal
import app.hourglass.TestData.grantAppBlocking
import app.hourglass.TestData.startedActivities
import app.hourglass.data.AppMode
import app.hourglass.data.RepeatEvery
import app.hourglass.data.TaskRepeat
import app.hourglass.logic.toDate
import app.hourglass.ui.HourglassRoot
import app.hourglass.ui.theme.HourglassTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** Taps through the real app the way a person would. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h852dp-xxhdpi")
class UiFlowTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun setUp() {
        // The test moves time forward itself. (Scrolling to a node with a paused clock never ends,
        // so taps use the click action directly instead of scrolling first.)
        compose.mainClock.autoAdvance = false
    }

    private fun open() {
        compose.setContent { HourglassTheme { HourglassRoot() } }
        settle()
    }

    private fun settle() {
        compose.waitForIdle() // deliver the state change, like a real tap does
        compose.mainClock.advanceTimeBy(1_500) // let screen transitions finish
        compose.waitForIdle()
    }

    private fun tap(text: String) {
        compose.onNodeWithText(text).performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    private fun tapIcon(description: String) {
        compose.onNodeWithContentDescription(description).performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    /** The bug the user hit: type into a new goal, visit another screen, come back. Nothing may be lost. */
    @Test
    fun typedInfoSurvivesGoingToAnotherScreenAndBack() {
        open()
        tap("Add your first goal")
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("Read a book")
        settle()
        tap("Focus mode")
        tap("Block apps")
        tap("App blocking needs a one-time setup ›")
        compose.onNodeWithText("Focus mode setup").assertExists()
        tapIcon("Back")
        // Back on the goal screen: the name and the focus choice are still there.
        compose.onNodeWithText("Read a book").assertExists()
        compose.onNodeWithText("No apps picked yet").assertExists()
        // Leaving the new goal saves it.
        tapIcon("Save and go back")
        compose.onNodeWithText("This week").assertExists()
        compose.onNodeWithText("Read a book").assertExists()
        assertEquals("Read a book", Graph.repo.data.goals.single().name)
        Screenshots.save(compose, "13-after-saving-new-goal", compose.onRoot())
    }

    /** Enter free time, see the goals don't fit, fit them, then nudge one with +. */
    @Test
    fun planTheWeeksHours() {
        Graph.repo.update { it.copy(goals = listOf(goal("spanish"), goal("guitar").copy(colorIndex = 2))) }
        open()
        tap("Plan your hours")
        // The free time sheet opens straight away: weekdays 2h, the weekend 4h.
        compose.onNodeWithText("18h free in a week").assertExists()
        tapIcon("More time for Monday")
        compose.onNodeWithText("18h 30m free in a week").assertExists()
        tap("Save")
        val free = Graph.repo.data.settings.freeTime!!
        assertEquals(150, free.dayMinutes[0])
        assertEquals(18 * 60 + 30, free.weekTotalMinutes)

        // Two 10h goals ask for 20h of the 18h 30m.
        compose.onNodeWithText("1h 30m more than your free time").assertExists()
        tap("Fit goals to 18h 30m")
        tap("Apply")
        fun targets() = Graph.repo.data.goals.associate { g -> g.id to g.targets.maxBy { it.fromEpochDay }.targetMinutes }
        assertEquals(mapOf("spanish" to 555, "guitar" to 555), targets())
        compose.onNodeWithText("Your goals fit your free time exactly").assertExists()

        tapIcon("More time for Spanish")
        assertEquals(570, targets()["spanish"])
        compose.onNodeWithText("15m more than your free time").assertExists()
        Screenshots.save(compose, "38-plan-after-fitting", compose.onRoot())
    }

    /** Add a task on the Tasks tab, then tick it off. */
    @Test
    fun addAndFinishATask() {
        open()
        tap("Tasks")
        tap("Add a task")
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("Read chapter 4")
        settle()
        tap("Today")
        tap("Add task")
        compose.onNodeWithText("Read chapter 4").assertExists()
        compose.onNodeWithText("1 task to do today").assertExists()
        assertEquals(listOf("Read chapter 4"), Graph.repo.data.tasks.filter { !it.isDone }.map { it.title })
        compose.onAllNodes(isToggleable())[0].performSemanticsAction(SemanticsActions.OnClick)
        settle()
        compose.onNodeWithText("Done (1)").assertExists()
        assertTrue(Graph.repo.data.tasks.single { it.title == "Read chapter 4" }.isDone)
        Screenshots.save(compose, "18-task-done", compose.onRoot())
    }

    /** A task for any day this week; then made to come back every week, and ticked off. */
    @Test
    fun addATaskForThisWeekThatRepeats() {
        startTheWeekToday()
        open()
        tap("Tasks")
        tap("Add a task")
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("Clean the bathroom")
        settle()
        tap("This week")
        tap("Add task")

        compose.onNodeWithText("This week").assertExists()
        compose.onNodeWithText("Nothing due today · 1 task this week").assertExists()
        compose.onNodeWithText("Any day this week").assertExists()
        val task = Graph.repo.data.tasks.single()
        assertTrue(task.wholeWeek)
        assertNull(task.repeat)

        // Make it come back every week.
        tap("Clean the bathroom")
        tap("Every week")
        compose.onNodeWithText("Every week, any day. Ticking it off moves it to next week.").assertExists()
        // The sheet is a window of its own, on top.
        Screenshots.save(compose, "20-task-sheet-this-week", compose.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().size - 1] })
        tap("Save")
        assertEquals(TaskRepeat(RepeatEvery.WEEK), Graph.repo.data.tasks.single().repeat)
        compose.onNodeWithText("Every week", substring = true).assertExists()

        // Done for this week: it comes back next week.
        compose.onAllNodes(isToggleable())[0].performSemanticsAction(SemanticsActions.OnClick)
        settle()
        compose.onNodeWithText("Later").assertExists()
        compose.onNodeWithText("Next week", substring = true).assertExists()
        compose.onNodeWithText("Done (1)").assertExists()
        Screenshots.save(compose, "21-repeating-task-next-week", compose.onRoot())
    }

    /** "Pick days": the date's weekday starts chosen, and more days can be added. */
    @Test
    fun pickDaysForARepeatingTask() {
        val today = toDate(System.currentTimeMillis(), ZoneId.systemDefault())
        val tomorrow = today.plusDays(1).dayOfWeek
        open()
        tap("Tasks")
        tap("Add a task")
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("Gym")
        settle()
        tap("Today")
        tap("Pick days")
        tapIcon(tomorrow.getDisplayName(TextStyle.FULL, Locale.getDefault()) + ", off")
        tap("Add task")
        val task = Graph.repo.data.tasks.single()
        assertEquals(today.toEpochDay(), task.dueEpochDay)
        assertEquals(listOf(today.dayOfWeek.value, tomorrow.value).sorted(), task.repeat!!.days)
    }

    /** Puts the first day of the week on today, so "this week" has days left whatever day the test runs. */
    private fun startTheWeekToday() {
        val today = toDate(System.currentTimeMillis(), ZoneId.systemDefault())
        Graph.repo.update { it.copy(settings = it.settings.copy(weekStart = today.dayOfWeek.value)) }
    }

    /** Settings → Turn off app blocking, then the phone's pages to take Hourglass's access back. */
    @Test
    fun turnOffAppBlockingInSettings() {
        Graph.repo.update { it.copy(goals = listOf(goal(appMode = AppMode.BLOCK))) }
        grantAppBlocking()
        open()
        tapIcon("Settings")
        startedActivities() // ignore the screens opened so far

        tap("Turn off app blocking")
        tap("Turn off")

        assertEquals(AppMode.OFF, Graph.repo.data.goals.single().focus.appMode)
        assertEquals(
            "the phone's Usage access page opens, to switch Hourglass off there",
            listOf(Settings.ACTION_USAGE_ACCESS_SETTINGS),
            startedActivities().map { it.action },
        )
        // Both pages are listed, each with a button, until Hourglass is switched off on them.
        compose.onAllNodesWithText("Switch off").assertCountEquals(2)
        compose.onAllNodesWithText("Switch off")[1].performSemanticsAction(SemanticsActions.OnClick)
        settle()
        assertEquals(listOf(Settings.ACTION_MANAGE_OVERLAY_PERMISSION), startedActivities().map { it.action })
        Screenshots.save(compose, "19-settings-app-blocking-off", compose.onRoot())
    }

    /**
     * The user's request: a session that can't be stopped before its time is up, so a blocked app
     * stays blocked. Start it locked, then look for any way to stop it in the app.
     */
    @Test
    fun aLockedSessionHasNoWayToStopItEarly() {
        Graph.repo.update { it.copy(goals = listOf(goal(appMode = AppMode.BLOCK))) }
        grantAppBlocking()
        open()
        tapIcon("Start Spanish")
        tap("15m")
        tap("Lock until the time is up")
        compose.onNodeWithText("No pausing or stopping before", substring = true).assertExists()
        tap("Start locked · 15m")
        // Asked once more, with the time it unlocks.
        compose.onNodeWithText("Lock 15m of Spanish?").assertExists()
        tap("Start locked")

        val active = Graph.repo.data.active!!
        assertTrue(active.isLocked(System.currentTimeMillis()))
        assertEquals(15 * 60_000L, active.plannedMs)
        assertTrue("remembered for next time", Graph.repo.data.goals.single().focus.lockSessions)

        // The timer: no Pause, no Stop.
        compose.onNodeWithText("Locked until", substring = true).assertExists()
        compose.onNodeWithText("Pause").assertDoesNotExist()
        compose.onNodeWithText("Stop").assertDoesNotExist()
        Screenshots.save(compose, "28-locked-session", compose.onRoot())

        // The home screen: the same.
        tapIcon("Back to your goals")
        compose.onNodeWithText("Locked until", substring = true).assertExists()
        compose.onNodeWithText("Stop").assertDoesNotExist()

        // Settings can't turn the blocking off meanwhile.
        tapIcon("Settings")
        compose.onNodeWithText("Turn off app blocking").assertIsNotEnabled()
        compose.onNodeWithText("Your locked session blocks apps until", substring = true).assertExists()
        tapIcon("Back")
        assertTrue(Graph.repo.data.active!!.isLocked(System.currentTimeMillis()))
    }

    /** The goal's own screen, if it's open during its locked session: changes wait, and it can't be deleted. */
    @Test
    fun theGoalScreenDuringALockedSession() {
        Graph.repo.update { it.copy(goals = listOf(goal(appMode = AppMode.BLOCK))) }
        grantAppBlocking()
        app.hourglass.session.SessionController.start(TestData.app, "spanish", 15 * 60_000L, locked = true)
        compose.setContent {
            HourglassTheme {
                val data by Graph.repo.state.collectAsState()
                app.hourglass.ui.GoalEditorScreen("spanish", data, System.currentTimeMillis(), app.hourglass.ui.Nav({}, {}))
            }
        }
        settle()
        compose.onNodeWithText("Delete goal").assertIsNotEnabled()
        compose.onNodeWithText("You can delete this goal after its locked session ends", substring = true).assertExists()
        // The focus section is already open, since this goal uses focus mode.
        compose.onNodeWithText("Changes here apply from the next session", substring = true).assertExists()
    }
}
