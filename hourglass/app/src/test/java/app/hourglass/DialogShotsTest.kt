package app.hourglass

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import app.hourglass.data.AppData
import app.hourglass.data.Goal
import app.hourglass.data.Segment
import app.hourglass.data.Session
import app.hourglass.data.Settings
import app.hourglass.data.TargetChange
import app.hourglass.logic.HOUR
import app.hourglass.logic.MINUTE
import app.hourglass.ui.ManualLogDialog
import app.hourglass.ui.NoteDialog
import app.hourglass.ui.theme.HourglassTheme
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone

/**
 * Pictures of the two pop-ups with typing boxes (only with -Pscreenshots=true).
 *
 * Under Robolectric, Compose's test rule never sees a dialog holding a text field as idle, even
 * Material's own AlertDialog with a TextField, although it composes once and then stays still. So
 * these are drawn from a plain activity, running frames by hand, without the test rule.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
class DialogShotsTest {
    private val zone = ZoneId.of("UTC")

    @Before
    fun setUp() {
        assumeTrue(Screenshots.enabled)
        TimeZone.setDefault(TimeZone.getTimeZone(zone))
        Locale.setDefault(Locale.UK)
    }

    private fun at(dateTime: String) = LocalDateTime.parse(dateTime).atZone(zone).toInstant().toEpochMilli()

    private val spanish = Goal(
        id = "spanish",
        name = "Spanish",
        colorIndex = 0,
        targets = listOf(TargetChange(LocalDate.parse("2026-10-01").toEpochDay(), 20 * 60)),
        createdAt = at("2026-10-01T09:00"),
        emoji = "🗣️",
    )
    private val guitar = Goal(
        id = "guitar",
        name = "Guitar",
        emoji = "🎸",
        colorIndex = 2,
        targets = listOf(TargetChange(LocalDate.parse("2026-10-01").toEpochDay(), 5 * 60)),
        createdAt = at("2026-10-01T09:00"),
    )

    private fun shootDialog(name: String, content: @Composable () -> Unit) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { HourglassTheme { content() } }
        val looper = shadowOf(Looper.getMainLooper())
        repeat(120) { looper.idleFor(Duration.ofMillis(16)) }
        Screenshots.saveView(ShadowDialog.getLatestDialog().window!!.decorView, name)
    }

    @Test
    @Config(qualifiers = "+night")
    fun noteDialog() = shootDialog("29-note-dialog") {
        val start = at("2026-12-03T17:00")
        NoteDialog(
            session = Session(
                "s1", "spanish", listOf(Segment(start, start + 75 * MINUTE)),
                did = "Lesson 12: past tense", next = "Review irregular verbs",
            ),
            goal = spanish,
            weekDoneMs = 7 * HOUR,
            weekTargetMs = 20 * HOUR,
            justFinished = true,
            onSave = { _, _ -> },
            onDismiss = {},
            onDelete = {},
        )
    }

    @Test
    fun manualLogDialog() = shootDialog("30-manual-log") {
        ManualLogDialog(AppData(goals = listOf(spanish, guitar), settings = Settings(weekStart = 1)), "guitar", onDismiss = {})
    }
}
