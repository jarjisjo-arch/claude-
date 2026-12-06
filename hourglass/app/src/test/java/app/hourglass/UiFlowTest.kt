package app.hourglass

import android.provider.Settings
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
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
}
