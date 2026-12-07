package app.hourglass

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.view.KeyEvent
import android.view.WindowManager
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import app.hourglass.TestData.INSTAGRAM
import app.hourglass.TestData.app
import app.hourglass.TestData.blockingSession
import app.hourglass.TestData.grantAppBlocking
import app.hourglass.focus.FocusService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowWindowManagerImpl

/**
 * When Android doesn't let the block screen open, FocusService covers the blocked app with the
 * same screen in an overlay window. The test rule holds the running sand still, as on the others.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
class BlockOverlayTest {
    @get:Rule
    val compose = createComposeRule()

    /** The overlay windows on screen (the test rule's own activity has a window too). */
    private val overlays
        get() = Shadow.extract<ShadowWindowManagerImpl>(app.getSystemService(WindowManager::class.java)).views
            .filter { (it.layoutParams as? WindowManager.LayoutParams)?.type == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY }

    @Before
    fun setUp() {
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
        grantAppBlocking()
        blockingSession(minutesAgo = 25, plannedMinutes = 60)
        compose.mainClock.autoAdvance = false
    }

    @Test
    fun coversTheAppWithTheSameScreenAndBackGoesHome() {
        val service = Robolectric.buildService(FocusService::class.java).create()
        try {
            service.get().showOverlay(INSTAGRAM)
            compose.waitForIdle()
            assertEquals(1, overlays.size)
            compose.onNodeWithText("Instagram is blocked").assertExists()
            compose.onNodeWithText("Go to home screen").assertExists()
            compose.onNodeWithText("Open Hourglass").assertExists()
            Screenshots.save(compose, "31-block-overlay", compose.onNodeWithText("Instagram is blocked"))

            val overlay = overlays.single()
            overlay.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
            overlay.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
            assertTrue("back closes it", overlays.isEmpty())
            assertEquals("and goes to the home screen", setOf(Intent.CATEGORY_HOME), shadowOf(app).nextStartedActivity?.categories)

            service.get().showOverlay(INSTAGRAM)
            compose.waitForIdle()
            assertEquals("it can cover the app again", 1, overlays.size)
        } finally {
            service.destroy()
        }
        assertTrue("it goes away when blocking stops", overlays.isEmpty())
    }
}
