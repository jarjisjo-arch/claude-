package app.hourglass.session

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.hourglass.Graph
import app.hourglass.focus.FocusService

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Alarms.SESSION_END -> SessionController.onPlannedEnd(context)
            Alarms.GOAL_REACHED -> SessionController.onGoalReached(context)
            Alarms.WEEK_ROLLOVER -> SessionController.resync(context, reapplyFocus = false)
            Alarms.FOCUS_CHECK -> FocusService.sync(context)
            Alarms.DAILY_CHECK -> Reminders.dailyCheck(context)
            Alarms.GOAL_REMINDER -> intent.getStringExtra(Alarms.EXTRA_GOAL)?.let {
                Reminders.onGoalReminder(context, it, snoozed = intent.getBooleanExtra(Alarms.EXTRA_SNOOZED, false))
            }
            Alarms.TASK_REMINDER -> intent.getStringExtra(Alarms.EXTRA_TASK)?.let { TaskActions.onReminder(context, it) }
        }
    }
}

/** Buttons on the session notification. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            PAUSE -> SessionController.pause(context)
            RESUME -> SessionController.resume(context)
            STOP -> SessionController.stop(context, SessionController.StopReason.NOTIFICATION)
            REMIND_LATER -> intent.getStringExtra(Alarms.EXTRA_GOAL)?.let { goalId ->
                Alarms.snoozeReminder(context, goalId, 30 * 60_000L)
                Notifier.cancelGoalReminder(context, goalId)
            }
            TASK_DONE -> intent.getStringExtra(Alarms.EXTRA_TASK)?.let { TaskActions.setDone(context, it, done = true) }
            TASK_LATER -> intent.getStringExtra(Alarms.EXTRA_TASK)?.let { taskId ->
                Alarms.snoozeTask(context, taskId, 30 * 60_000L)
                Notifier.cancelTaskReminder(context, taskId)
            }
        }
    }

    companion object {
        const val PAUSE = "app.hourglass.action.PAUSE"
        const val RESUME = "app.hourglass.action.RESUME"
        const val STOP = "app.hourglass.action.STOP"
        const val REMIND_LATER = "app.hourglass.action.REMIND_LATER"
        const val TASK_DONE = "app.hourglass.action.TASK_DONE"
        const val TASK_LATER = "app.hourglass.action.TASK_LATER"
    }
}

/** Alarms are cleared when the phone restarts or the app updates; this puts them back. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in handled) return
        Alarms.scheduleDaily(context, Graph.repo.data.settings, force = true)
        Alarms.scheduleReminders(context, Graph.repo.data)
        Alarms.scheduleTaskReminders(context, Graph.repo.data)
        val restarted = action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED
        SessionController.resync(context, reapplyFocus = restarted)
    }

    private val handled = setOf(
        Intent.ACTION_BOOT_COMPLETED,
        Intent.ACTION_MY_PACKAGE_REPLACED,
        Intent.ACTION_TIME_CHANGED,
        Intent.ACTION_TIMEZONE_CHANGED,
    )
}
