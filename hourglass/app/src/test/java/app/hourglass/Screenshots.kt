package app.hourglass

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import java.io.File

/** Writes screens to PNG files in app/build/screenshots, only when run with -Pscreenshots=true. */
object Screenshots {
    val enabled: Boolean get() = System.getProperty("screenshots") == "true"

    fun save(compose: ComposeContentTestRule, name: String, node: SemanticsNodeInteraction) {
        if (!enabled) return
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        // Draw the whole window that holds this node straight into a bitmap.
        saveView((node.fetchSemanticsNode().root as ViewRootForTest).view.rootView, name)
    }

    fun saveView(root: View, name: String) {
        if (!enabled) return
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        val dir = File(System.getProperty("screenshotDir")!!).apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
