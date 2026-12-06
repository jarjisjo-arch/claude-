package app.hourglass

import android.app.AlarmManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ComponentInfo
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.content.pm.ServiceInfo
import app.hourglass.TestData.app
import app.hourglass.TestData.goal
import app.hourglass.data.Reminder
import app.hourglass.session.Alarms
import app.hourglass.session.BootReceiver
import app.hourglass.ui.MainActivity
import app.hourglass.ui.ReminderStartActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** What other apps on the phone can and can't make Hourglass do. */
@RunWith(RobolectricTestRunner::class)
class EntryPointTest {
    @Test
    fun otherAppsCantStartASessionThroughTheMainScreen() {
        Graph.repo.update { it.copy(goals = listOf(goal())) }
        // What any app could send to the launcher screen, including what older versions accepted.
        val actions = listOf("app.hourglass.action.START_GOAL", MainActivity.ACTION_OPEN_SESSION, MainActivity.ACTION_OPEN_START, null)
        for (action in actions) {
            val intent = Intent(app, MainActivity::class.java).setAction(action).putExtra("goal", "spanish")
            Robolectric.buildActivity(MainActivity::class.java, intent).setup().destroy()
        }
        assertNull("no session was started", Graph.repo.data.active)
    }

    @Test
    fun theRemindersStartButtonStartsTheSessionAndOpensTheTimer() {
        Graph.repo.update { it.copy(goals = listOf(goal())) }
        val intent = Intent(app, ReminderStartActivity::class.java).putExtra(ReminderStartActivity.EXTRA_GOAL, "spanish")
        val activity = Robolectric.buildActivity(ReminderStartActivity::class.java, intent).create().get()

        assertEquals("spanish", Graph.repo.data.active?.goalId)
        assertTrue("it closes itself without showing anything", activity.isFinishing)
        val opened = shadowOf(activity).nextStartedActivity
        assertEquals(MainActivity::class.java.name, opened.component?.className)
        assertEquals(MainActivity.ACTION_OPEN_SESSION, opened.action)
    }

    @Test
    fun theRemindersStartScreenIsPrivateToHourglass() {
        val info = app.packageManager.getActivityInfo(ComponentName(app, ReminderStartActivity::class.java), 0)
        assertFalse(info.exported)
    }

    @Test
    fun onlyTheLauncherScreenAndTheRestartReceiverAreOpenToOtherApps() {
        val flags = PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS
        val info = app.packageManager.getPackageInfo(app.packageName, flags)
        val components = emptyList<ComponentInfo>() + info.activities.orEmpty() + info.services.orEmpty() +
            info.receivers.orEmpty() + info.providers.orEmpty()
        val open = components.filter { it.exported && it.requiredPermission() == null }.map { it.name }.toSet()
        assertEquals(
            setOf(
                MainActivity::class.java.name,
                BootReceiver::class.java.name,
                // Debug builds only (androidx.compose.ui:ui-test-manifest): the empty screen UI tests use.
                // The published APK is a release build, which doesn't contain it.
                "androidx.activity.ComponentActivity",
            ),
            open,
        )
    }

    @Test
    fun theRestartReceiverIgnoresAnythingButTheSystemsRestartMessages() {
        // A goal with a daily reminder whose alarm isn't set yet.
        val everyDay = Reminder(days = (1..7).toList(), minuteOfDay = 9 * 60)
        Graph.repo.update { it.copy(goals = listOf(goal().copy(reminder = everyDay))) }

        BootReceiver().onReceive(app, Intent("com.example.ANYTHING").putExtra("goal", "spanish"))
        assertTrue("another app's message changes nothing", reminderAlarms().isEmpty())
        assertNull(Graph.repo.data.active)

        // The phone restarting (only the system can send this) puts the reminder alarms back.
        BootReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(1, reminderAlarms().size)
    }

    private fun reminderAlarms() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms
        .filter { alarm -> alarm.operation?.let { shadowOf(it).savedIntent.action } == Alarms.GOAL_REMINDER }

    private fun ComponentInfo.requiredPermission(): String? = when (this) {
        is ActivityInfo -> permission
        is ServiceInfo -> permission
        is ProviderInfo -> readPermission ?: writePermission
        else -> null
    }
}
