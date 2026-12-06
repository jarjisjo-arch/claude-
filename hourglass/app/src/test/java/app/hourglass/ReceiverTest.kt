package app.hourglass

import android.content.Intent
import app.hourglass.TestData.app
import app.hourglass.TestData.blockingSession
import app.hourglass.data.TaskItem
import app.hourglass.session.ActionReceiver
import app.hourglass.session.AlarmReceiver
import app.hourglass.session.Alarms
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The parts that run in the background: alarms and the buttons on notifications. */
@RunWith(RobolectricTestRunner::class)
class ReceiverTest {
    @Test
    fun theEndOfAPlannedSessionStopsItAndKeepsTheTime() {
        blockingSession(minutesAgo = 31, plannedMinutes = 30)
        AlarmReceiver().onReceive(app, Intent(Alarms.SESSION_END))
        assertNull(Graph.repo.data.active)
        val saved = Graph.repo.data.sessions.single()
        assertTrue("about 31 minutes kept", saved.segments.sumOf { it.ms } in 30 * 60_000L..32 * 60_000L)
    }

    @Test
    fun anEarlySessionEndAlarmDoesntStopTheSession() {
        // For example after the phone's clock was changed.
        blockingSession(minutesAgo = 5, plannedMinutes = 30)
        AlarmReceiver().onReceive(app, Intent(Alarms.SESSION_END))
        assertNotNull(Graph.repo.data.active)
    }

    @Test
    fun pauseOnTheNotificationPausesTheSession() {
        blockingSession()
        ActionReceiver().onReceive(app, Intent(ActionReceiver.PAUSE))
        assertFalse(Graph.repo.data.active!!.isRunning)
        ActionReceiver().onReceive(app, Intent(ActionReceiver.RESUME))
        assertTrue(Graph.repo.data.active!!.isRunning)
    }

    @Test
    fun doneOnATaskReminderTicksItOff() {
        val task = TaskItem(id = "t1", title = "Read chapter 4", createdAt = System.currentTimeMillis())
        Graph.repo.update { it.copy(tasks = listOf(task)) }
        ActionReceiver().onReceive(app, Intent(ActionReceiver.TASK_DONE).putExtra(Alarms.EXTRA_TASK, "t1"))
        assertTrue(Graph.repo.data.task("t1")!!.isDone)
    }

    @Test
    fun unknownActionsDoNothing() {
        blockingSession()
        val before = Graph.repo.data
        AlarmReceiver().onReceive(app, Intent("com.example.ANYTHING"))
        ActionReceiver().onReceive(app, Intent("com.example.ANYTHING"))
        assertEquals(before, Graph.repo.data)
    }
}
