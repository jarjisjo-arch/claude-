package app.hourglass

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import app.hourglass.TestData.INSTAGRAM
import app.hourglass.TestData.app
import app.hourglass.TestData.blockingSession
import app.hourglass.TestData.grantAppBlocking
import app.hourglass.TestData.startedActivities
import app.hourglass.focus.BlockingGaps
import app.hourglass.ui.HomeScreen
import app.hourglass.ui.Nav
import app.hourglass.ui.SessionScreen
import app.hourglass.ui.theme.HourglassTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * What Hourglass says about the phone pausing it: once per session it asks to keep running in the
 * background (when it may not yet), and after a blocked app opened while it was paused it says
 * so, with what stops it happening again.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h852dp-xxhdpi")
class BlockingPausedTest {
    @get:Rule
    val compose = createComposeRule()

    private val nav = Nav(push = {}, back = {})
    private var shown by mutableStateOf(true)

    @Before
    fun setUp() {
        compose.mainClock.autoAdvance = false
        // So it says "Instagram" rather than the app's package name.
        shadowOf(app.packageManager).installPackage(
            PackageInfo().apply {
                packageName = INSTAGRAM
                applicationInfo = ApplicationInfo().apply {
                    packageName = INSTAGRAM
                    nonLocalizedLabel = "Instagram"
                }
            },
        )
        blockingSession()
    }

    private fun settle() {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()
    }

    /** The screen, which [leaveAndComeBack] closes and opens again (reading the permissions again). */
    private fun open(screen: String) {
        compose.setContent {
            HourglassTheme {
                if (shown) {
                    val now = System.currentTimeMillis()
                    if (screen == "session") SessionScreen(Graph.repo.data, now, nav) else HomeScreen(Graph.repo.data, now, nav)
                }
            }
        }
        settle()
    }

    private fun leaveAndComeBack() {
        shown = false
        settle()
        shown = true
        settle()
    }

    private fun tap(text: String) {
        compose.onNodeWithText(text).performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    private fun showing(text: String, substring: Boolean = false) =
        compose.onAllNodes(androidx.compose.ui.test.hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()

    private fun askedForBackgroundRunning() {
        val asked = startedActivities().last()
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, asked.action)
        assertEquals("package:" + app.packageName, asked.dataString)
    }

    @Test
    fun aSessionThatBlocksAppsAsksOnceToKeepRunning() {
        grantAppBlocking(background = false)
        open("session")
        assertEquals(true, showing("Keep blocking on when the screen is off?"))
        tap("Let it keep running")
        askedForBackgroundRunning()
        assertEquals(false, showing("Keep blocking on when the screen is off?"))

        leaveAndComeBack()
        assertEquals("once per session", false, showing("Keep blocking on when the screen is off?"))
        assertEquals("the line under the timer still says it", true, showing("Blocking can stop when the screen is off. Fix this ›"))
    }

    @Test
    fun noQuestionWhenItMayAlreadyKeepRunningOrBlockingIsntOn() {
        grantAppBlocking()
        open("session")
        assertEquals(false, showing("Keep blocking on when the screen is off?"))

        grantAppBlocking(usageAccess = false, background = false) // the setup link covers this
        leaveAndComeBack()
        assertEquals(false, showing("Keep blocking on when the screen is off?"))
        assertEquals(true, showing("Focus mode needs a one-time setup ›"))
    }

    @Test
    fun afterAPauseTheSessionSaysWhatHappenedAndHowToStopIt() {
        grantAppBlocking(background = false)
        BlockingGaps.appOpened(app, INSTAGRAM, System.currentTimeMillis() - 30_000)
        open("session")
        assertEquals(true, showing("Your phone paused Hourglass, so Instagram opened without being blocked.", substring = true))
        assertEquals(true, showing("Let Hourglass keep running in the background", substring = true))
        assertEquals("one dialog at a time", false, showing("Keep blocking on when the screen is off?"))
        tap("Not now")
        assertNull(BlockingGaps.last.value)
        assertEquals("and no second question straight after", false, showing("Keep blocking on when the screen is off?"))
    }

    @Test
    fun theWeekTabSaysItTooUntilItsFixed() {
        grantAppBlocking(background = false)
        BlockingGaps.appOpened(app, INSTAGRAM, System.currentTimeMillis() - 30_000)
        open("home")
        assertEquals(true, showing("Blocking was paused"))
        tap("Let it keep running")
        askedForBackgroundRunning()

        grantAppBlocking() // Allow, in Android's dialog
        leaveAndComeBack()
        assertEquals("fixed: gone", false, showing("Blocking was paused"))
    }

    @Test
    fun whenItMayAlreadyKeepRunningItSaysWhatElseToTurnOff() {
        grantAppBlocking()
        BlockingGaps.blockingStopped(app)
        open("home")
        assertEquals(true, showing("Your phone stopped Hourglass, so app blocking was off for a while.", substring = true))
        assertEquals(true, showing("Never auto sleeping apps", substring = true))
        tap("OK")
        assertNull(BlockingGaps.last.value)
        assertEquals(false, showing("Blocking was paused"))
    }
}
