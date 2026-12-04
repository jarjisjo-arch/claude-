package app.hourglass

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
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
import app.hourglass.ui.FocusSetupScreen
import app.hourglass.ui.GoalEditorScreen
import app.hourglass.ui.HomeScreen
import app.hourglass.ui.Nav
import app.hourglass.ui.NoteDialog
import app.hourglass.ui.ReviewScreen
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
            colorIndex = 2,
            targets = listOf(TargetChange(LocalDate.parse("2026-10-01").toEpochDay(), 5 * 60)),
            createdAt = at("2026-10-01T09:00"),
        )
        val coding = Goal(
            id = "coding",
            name = "Coding course",
            colorIndex = 1,
            targets = listOf(TargetChange(LocalDate.parse("2026-11-10").toEpochDay(), 10 * 60)),
            createdAt = at("2026-11-10T09:00"),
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
            if (!date.isBefore(LocalDate.parse("2026-11-10")) && random.nextInt(10) < 6) add(coding, 13, 60 + random.nextInt(60))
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
        )
    }

    private fun save(name: String, node: SemanticsNodeInteraction) {
        compose.waitForIdle()
        val bitmap = node.captureToImage().asAndroidBitmap()
        val dir = File(System.getProperty("screenshotDir")!!).apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun shoot(name: String, content: @Composable () -> Unit) {
        compose.setContent { HourglassTheme { content() } }
        save(name, compose.onRoot())
    }

    /** For dialogs and sheets, which open in their own window. */
    private fun shootTopWindow(name: String, content: @Composable () -> Unit) {
        compose.setContent { HourglassTheme { content() } }
        compose.mainClock.advanceTimeBy(2_000)
        save(name, compose.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().size - 1] })
    }

    @Test
    fun home() = shoot("1-home") { HomeScreen(sample(), now, nav) }

    @Test
    fun homeNoSession() = shoot("2-home-idle") { HomeScreen(sample(withActive = false), now, nav) }

    @Test
    @Config(qualifiers = "+night")
    fun homeDark() = shoot("3-home-dark") { HomeScreen(sample(), now, nav) }

    @Test
    fun homeEmpty() = shoot("4-home-empty") { HomeScreen(AppData(settings = Settings(weekStart = 1)), now, nav) }

    @Test
    fun startSheet() = shootTopWindow("5-start-sheet") {
        val data = sample(withActive = false)
        StartSessionSheet(
            goal = data.goals[1],
            data = data,
            perms = PermissionState(usageAccess = true, overlay = true, quietMode = true, notifications = true),
            onDismiss = {},
            onSetup = {},
            onStart = {},
        )
    }

    @Test
    fun noteDialog() = shootTopWindow("6-note") {
        val data = sample(withActive = false)
        NoteDialog(
            session = data.sessions.last(),
            goal = data.goal(data.sessions.last().goalId),
            weekDoneMs = 9 * HOUR + 40 * MINUTE,
            weekTargetMs = 20 * HOUR,
            justFinished = true,
            onSave = { _, _ -> },
            onDismiss = {},
            onDelete = {},
        )
    }

    @Test
    fun editor() = shoot("7-editor") { GoalEditorScreen("spanish", sample(), now, nav) }

    @Test
    fun review() = shoot("8-review") { ReviewScreen(sample(), now, 0, nav) }

    @Test
    fun reviewLastWeek() = shoot("9-review-last-week") { ReviewScreen(sample(), now, -1, nav) }

    @Test
    fun focusSetup() = shoot("10-focus-setup") { FocusSetupScreen(nav) }

    @Test
    fun settings() = shoot("11-settings") { SettingsScreen(sample(), nav) }

    @Test
    fun blockScreen() = shoot("12-block") {
        BlockScreen(
            appName = "Instagram",
            goalName = "Spanish",
            timeLeftMs = 34 * MINUTE + 12_000,
            stillBlocked = true,
            onHome = {},
            onOpenHourglass = {},
        )
    }
}
