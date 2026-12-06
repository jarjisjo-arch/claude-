package app.hourglass

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import app.hourglass.data.ActiveSession
import app.hourglass.data.AppData
import app.hourglass.data.AppMode
import app.hourglass.data.FocusConfig
import app.hourglass.data.Goal
import app.hourglass.data.People
import app.hourglass.data.Segment
import app.hourglass.data.Session
import app.hourglass.data.Settings
import app.hourglass.data.TargetChange
import app.hourglass.focus.BlockScreen
import app.hourglass.focus.PermissionState
import app.hourglass.logic.HOUR
import app.hourglass.logic.MINUTE
import app.hourglass.ui.GoalEditorScreen
import app.hourglass.ui.HomeScreen
import app.hourglass.ui.Nav
import app.hourglass.ui.ReviewScreen
import app.hourglass.ui.SessionScreen
import app.hourglass.ui.SettingsScreen
import app.hourglass.ui.StartSessionSheet
import app.hourglass.ui.theme.HourglassTheme
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone
import kotlin.random.Random

/** Renders the main screens to PNG files in app/build/screenshots. Run with -Pscreenshots=true. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
class ScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val zone = ZoneId.of("UTC")
    private val now = LocalDateTime.parse("2026-12-03T18:30:00").atZone(zone).toInstant().toEpochMilli()
    private val nav = Nav(push = {}, back = {})

    @Before
    fun setUp() {
        assumeTrue(System.getProperty("screenshots") == "true")
        TimeZone.setDefault(TimeZone.getTimeZone(zone))
        Locale.setDefault(Locale.UK)
    }

    private fun at(dateTime: String) = LocalDateTime.parse(dateTime).atZone(zone).toInstant().toEpochMilli()

    private fun sample(withActive: Boolean = true): AppData {
        val spanish = Goal(
            id = "spanish",
            name = "Spanish",
            colorIndex = 0,
            targets = listOf(TargetChange(LocalDate.parse("2026-10-01").toEpochDay(), 20 * 60, 15 * 60)),
            createdAt = at("2026-10-01T09:00"),
            emoji = "🗣️",
            reminder = app.hourglass.data.Reminder(days = listOf(1, 3, 5), minuteOfDay = 19 * 60),
            focus = FocusConfig(
                appMode = AppMode.BLOCK,
                blockedApps = listOf("com.instagram.android", "com.google.android.youtube", "com.zhiliaoapp.musically"),
                quiet = true,
                calls = People.FAVORITES,
                messages = People.FAVORITES,
            ),
        )
        val guitar = Goal(
            id = "guitar",
            name = "Guitar",
            emoji = "🎸",
            colorIndex = 2,
            targets = listOf(TargetChange(LocalDate.parse("2026-10-01").toEpochDay(), 5 * 60)),
            createdAt = at("2026-10-01T09:00"),
        )
        val coding = Goal(
            id = "coding",
            name = "Read a book",
            emoji = "📖",
            colorIndex = 1,
            targets = listOf(TargetChange(LocalDate.parse("2026-12-03").toEpochDay(), 5 * 60)),
            createdAt = at("2026-12-03T09:00"),
        )
        val random = Random(7)
        val sessions = ArrayList<Session>()
        var date = LocalDate.parse("2026-10-01")
        val today = LocalDate.parse("2026-12-03")
        var n = 0
        while (date.isBefore(today)) {
            fun add(goal: Goal, startHour: Int, minutes: Int) {
                val start = date.atTime(startHour, random.nextInt(0, 50)).atZone(zone).toInstant().toEpochMilli()
                sessions += Session("s${n++}", goal.id, listOf(Segment(start, start + minutes * MINUTE)))
            }
            if (random.nextInt(10) < 8) add(spanish, 18 + random.nextInt(3), 90 + random.nextInt(100))
            if (random.nextInt(10) < 5) add(guitar, 7, 30 + random.nextInt(40))
            date = date.plusDays(1)
        }
        val last = sessions.indexOfLast { it.goalId == "guitar" }
        sessions[last] = sessions[last].copy(did = "Learned the intro riff", next = "Practice the F to C chord change")
        val lastSpanish = sessions.indexOfLast { it.goalId == "spanish" }
        sessions[lastSpanish] = sessions[lastSpanish].copy(did = "Lesson 12: past tense", next = "Review irregular verbs")
        return AppData(
            goals = listOf(spanish, guitar, coding),
            sessions = sessions,
            active = if (withActive) {
                ActiveSession(
                    id = "now",
                    goalId = "spanish",
                    startedAt = now - 25 * MINUTE,
                    runningSince = now - 25 * MINUTE,
                    plannedMs = HOUR,
                )
            } else {
                null
            },
            settings = Settings(weekStart = 1),
            tasks = sampleTasks(),
        )
    }

    private fun sampleTasks(): List<app.hourglass.data.TaskItem> {
        val today = LocalDate.parse("2026-12-03").toEpochDay()
        fun t(id: String, title: String, due: Long? = null, minute: Int? = null, goal: String? = null, done: Long? = null) =
            app.hourglass.data.TaskItem(id = id, title = title, dueEpochDay = due, dueMinute = minute, goalId = goal, createdAt = at("2026-12-01T09:00"), doneAt = done)
        return listOf(
            t("t1", "Return the library book", due = today - 1),
            t("t2", "Read chapter 4", due = today, minute = 20 * 60, goal = "coding"),
            t("t3", "Practice the F to C chord change", due = today, goal = "guitar"),
            t("t4", "Review irregular verbs", due = today + 1, minute = 18 * 60 + 30, goal = "spanish"),
            t("t5", "Buy a notebook for Spanish", due = today + 4),
            t("t6", "Find a book club"),
            t("t7", "Watch the grammar video", due = today, goal = "spanish", done = at("2026-12-03T08:00")),
        )
    }

    private fun save(name: String, node: SemanticsNodeInteraction) {
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        // Draw the whole window that holds this node straight into a bitmap.
        val root = (node.fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest).view.rootView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bitmap))
        val dir = File(System.getProperty("screenshotDir")!!).apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun shoot(name: String, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { HourglassTheme { content() } }
        save(name, compose.onRoot())
    }

    /** For dialogs and sheets, which open in their own window. */
    private fun shootTopWindow(name: String, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { HourglassTheme { content() } }
        compose.mainClock.advanceTimeBy(2_000)
        save(name, compose.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().size - 1] })
    }

    @Test
    fun home() = shoot("01-home") { HomeScreen(sample(withActive = false), now, nav) }

    @Test
    @Config(qualifiers = "+night")
    fun homeDark() = shoot("02-home-dark") { HomeScreen(sample(withActive = false), now, nav) }

    @Test
    @Config(qualifiers = "+night")
    fun homeRunningDark() = shoot("03-home-running-dark") { HomeScreen(sample(), now, nav) }

    @Test
    @Config(qualifiers = "+night")
    fun sessionDark() = shoot("04-session-dark") { SessionScreen(sample(), now, nav) }

    @Test
    fun session() = shoot("05-session-light") { SessionScreen(sample(), now, nav) }

    @Test
    @Config(qualifiers = "+night")
    fun startSheet() = shootTopWindow("06-start-sheet-dark") {
        val data = sample(withActive = false)
        StartSessionSheet(
            goal = data.goals[2],
            data = data,
            now = now,
            perms = PermissionState(usageAccess = true, overlay = true, quietMode = true, notifications = true),
            onDismiss = {},
            onSetup = {},
            onStart = {},
        )
    }

    @Test
    @Config(qualifiers = "+night")
    fun editorExisting() = shoot("07-editor-dark") { GoalEditorScreen("spanish", sample(), now, nav) }

    @Test
    fun editorNew() = shoot("08-editor-new") { GoalEditorScreen(null, sample(), now, nav) }

    @Test
    @Config(qualifiers = "+night")
    fun homeEmpty() = shoot("09-home-empty-dark") { HomeScreen(AppData(settings = Settings(weekStart = 1)), now, nav) }

    @Test
    @Config(qualifiers = "+night")
    fun review() = shoot("10-review-dark") { ReviewScreen(sample(), now, 0, nav) }

    @Test
    @Config(qualifiers = "+night")
    fun settings() = shoot("11-settings-dark") { SettingsScreen(sample(), nav) }

    @Test
    @Config(qualifiers = "+night")
    fun blockScreen() = shoot("12-block-dark") {
        BlockScreen(
            appName = "Instagram",
            goalName = "Spanish",
            timeLeftMs = 34 * MINUTE + 12_000,
            stillBlocked = true,
            onHome = {},
            onOpenHourglass = {},
        )
    }

    /** The bug the user hit: type into a new goal, visit another screen, come back. Nothing may be lost. */
    @Test
    fun typedInfoSurvivesGoingToAnotherScreenAndBack() {
        val log = File(System.getProperty("screenshotDir")!!, "ui-steps.log").apply { parentFile!!.mkdirs(); writeText("") }
        fun step(text: String) = log.appendText(text + "\n")
        compose.mainClock.autoAdvance = false
        step("1: compose.mainClock.autoAdvance = false")
        compose.setContent { HourglassTheme { app.hourglass.ui.HourglassRoot() } }
        step("2: compose.setContent { HourglassTheme { app.hourglass.ui.Hourg")
        fun settle() {
            compose.waitForIdle() // deliver the state change, like a real tap does
            compose.mainClock.advanceTimeBy(1_500) // let screen transitions finish
            compose.waitForIdle()
        }
        settle()
        step("3: settle()")
        compose.onNodeWithText("Add your first goal").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        step("4: compose.onNodeWithText('Add your first goal').performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)")
        settle()
        step("5: settle()")
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("Read a book")
        step("6: compose.onAllNodes(hasSetTextAction())[0].performTextReplace")
        settle()
        step("7: settle()")
        compose.onNodeWithText("Focus mode").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        step("8: compose.onNodeWithText('Focus mode').performScrollTo().perfo")
        settle()
        step("9: settle()")
        compose.onNodeWithText("Block apps").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        step("10: compose.onNodeWithText('Block').performScrollTo().performCli")
        settle()
        step("11: settle()")
        compose.onNodeWithText("App blocking needs a one-time setup ›").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        step("12: compose.onNodeWithText('App blocking needs a one-time setup ")
        settle()
        step("13: settle()")
        compose.onNodeWithText("Focus mode setup").assertExists()
        step("14: compose.onNodeWithText('Focus mode setup').assertExists()")
        compose.onNodeWithContentDescription("Back").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        step("15: compose.onNodeWithContentDescription('Back').performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)")
        settle()
        step("16: settle()")
        // Back on the goal screen: the name and the focus choice are still there.
        compose.onNodeWithText("Read a book").assertExists()
        step("17: compose.onNodeWithText('Read a book').assertExists()")
        compose.onNodeWithText("No apps picked yet").assertExists()
        step("18: compose.onNodeWithText('No apps picked yet').assertExists()")
        // Leaving the new goal saves it.
        compose.onNodeWithContentDescription("Save and go back").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        step("19: compose.onNodeWithContentDescription('Save and go back').per")
        settle()
        step("20: settle()")
        compose.onNodeWithText("This week").assertExists()
        step("21: compose.onNodeWithText('This week').assertExists()")
        compose.onNodeWithText("Read a book").assertExists()
        step("22: compose.onNodeWithText('Read a book').assertExists()")
        org.junit.Assert.assertEquals("Read a book", app.hourglass.Graph.repo.data.goals.single().name)
        step("23: org.junit.Assert.assertEquals('Read a book', app.hourglass.G")
        save("13-after-saving-new-goal", compose.onRoot())
    }

    @Test
    @Config(qualifiers = "+night")
    fun tasksTabDark() = shoot("14-tasks-dark") { app.hourglass.ui.MainTabs(sample(withActive = false), now, nav, openTasksRequests = 1) }

    @Test
    fun tasksTab() = shoot("15-tasks-light") { app.hourglass.ui.MainTabs(sample(withActive = false), now, nav, openTasksRequests = 1) }

    @Test
    fun goalsTabWithBottomBar() = shoot("16-goals-tab") { app.hourglass.ui.MainTabs(sample(withActive = false), now, nav) }

    @Test
    @Config(qualifiers = "+night")
    fun editTaskSheet() = shootTopWindow("17-edit-task-dark") {
        val data = sample(withActive = false)
        app.hourglass.ui.TaskSheet(
            existing = data.tasks[1],
            data = data,
            today = LocalDate.parse("2026-12-03"),
            onDismiss = {},
        )
    }

    /** Add a task on the Tasks tab, then tick it off. */
    @Test
    fun addAndFinishATask() {
        compose.mainClock.autoAdvance = false
        compose.setContent { HourglassTheme { app.hourglass.ui.HourglassRoot() } }
        fun settle() {
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(1_500)
            compose.waitForIdle()
        }
        val click = androidx.compose.ui.semantics.SemanticsActions.OnClick
        settle()
        compose.onNodeWithText("Tasks").performSemanticsAction(click)
        settle()
        compose.onNodeWithText("Add a task").performSemanticsAction(click)
        settle()
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("Read chapter 4")
        settle()
        compose.onNodeWithText("Today").performSemanticsAction(click)
        settle()
        compose.onNodeWithText("Add task").performSemanticsAction(click)
        settle()
        compose.onNodeWithText("Read chapter 4").assertExists()
        compose.onNodeWithText("1 task to do today").assertExists()
        org.junit.Assert.assertEquals(
            listOf("Read chapter 4"),
            app.hourglass.Graph.repo.data.tasks.filter { !it.isDone }.map { it.title },
        )
        compose.onAllNodes(androidx.compose.ui.test.isToggleable())[0].performSemanticsAction(click)
        settle()
        compose.onNodeWithText("Done (1)").assertExists()
        org.junit.Assert.assertTrue(app.hourglass.Graph.repo.data.tasks.single { it.title == "Read chapter 4" }.isDone)
        save("18-task-done", compose.onRoot())
    }
}
