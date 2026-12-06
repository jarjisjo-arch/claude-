package app.hourglass.session

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.hourglass.R
import app.hourglass.data.AppData
import app.hourglass.data.Goal
import app.hourglass.data.Session
import app.hourglass.logic.Pace
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.formatDuration
import app.hourglass.logic.formatDurationRoundedUp
import app.hourglass.logic.msInWeek
import app.hourglass.logic.plural
import app.hourglass.logic.targetFor
import app.hourglass.logic.weekOf
import app.hourglass.ui.MainActivity
import app.hourglass.ui.ReminderStartActivity
import app.hourglass.ui.theme.GoalPalette
import java.time.ZoneId
import java.util.Date

object Notifier {
    const val CH_SESSION = "session"
    const val CH_ALERTS = "alerts"
    const val CH_REMINDERS = "reminders"
    const val CH_TASKS = "tasks"

    const val ID_SESSION = 1
    const val ID_SESSION_DONE = 2
    const val ID_BEHIND = 3
    const val ID_SUMMARY = 4
    const val ID_SAVE_PROBLEM = 5
    private const val ID_GOAL_REMINDER_BASE = 2000
    private const val ID_TASK_BASE = 100_000
    private const val ID_GOAL_REACHED_BASE = 1000

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CH_SESSION, "Running session", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shows the countdown while a session runs"
                    setShowBadge(false)
                },
                NotificationChannel(CH_ALERTS, "Session alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "When a session's time is up or you reach a weekly goal"
                },
                NotificationChannel(CH_TASKS, "Task reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "At the time you set on a task"
                },
                NotificationChannel(CH_REMINDERS, "Reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "A nudge when a goal falls behind, and last week's results"
                },
            ),
        )
    }

    fun cancel(ctx: Context, id: Int) = NotificationManagerCompat.from(ctx).cancel(id)

    @SuppressLint("MissingPermission") // checked with areNotificationsEnabled()
    private fun post(ctx: Context, id: Int, notification: Notification) {
        val manager = NotificationManagerCompat.from(ctx)
        if (!manager.areNotificationsEnabled()) return
        try {
            manager.notify(id, notification)
        } catch (_: SecurityException) {
        }
    }

    private fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx,
        0,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun button(ctx: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
        ctx,
        action.hashCode(),
        Intent(ctx, ActionReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun timeOfDay(ctx: Context, ms: Long): String = DateFormat.getTimeFormat(ctx).format(Date(ms))

    private fun base(ctx: Context, channel: String) = NotificationCompat.Builder(ctx, channel)
        .setSmallIcon(R.drawable.ic_stat_hourglass)
        .setContentIntent(openApp(ctx))

    /** Posts (or removes) the ongoing session notification. */
    fun showSession(ctx: Context, data: AppData, now: Long) {
        val notification = buildSession(ctx, data, now)
        if (notification == null) cancel(ctx, ID_SESSION) else post(ctx, ID_SESSION, notification)
    }

    /** Only used if app blocking ever runs without a session (it then stops at once). */
    fun focusPlaceholder(ctx: Context): Notification = base(ctx, CH_SESSION)
        .setContentTitle("Hourglass focus mode")
        .setOngoing(true)
        .setSilent(true)
        .build()

    /** The ongoing notification: the header clock counts down the time left this week. */
    fun buildSession(ctx: Context, data: AppData, now: Long): Notification? {
        val active = data.active ?: return null
        val goal = data.goal(active.goalId) ?: return null
        val week = weekOf(now, firstDayOf(data.settings), ZoneId.systemDefault())
        val done = data.msInWeek(goal.id, week, now)
        val target = goal.targetFor(week).targetMs
        val builder = base(ctx, CH_SESSION)
            .setColor(GoalPalette.argb(goal.colorIndex))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        // A locked session has no Pause or Stop until its time is up.
        val locked = active.isLocked(now)
        if (active.isRunning) {
            if (done < target) {
                builder.setContentTitle("${goal.displayName()}: time left this week")
                    .setWhen(now + (target - done))
                    .setUsesChronometer(true)
                    .setChronometerCountDown(true)
                    .setShowWhen(true)
            } else {
                builder.setContentTitle("${goal.displayName()}: weekly goal reached 🎉")
                    .setWhen(now - active.elapsedMs(now))
                    .setUsesChronometer(true)
                    .setShowWhen(true)
            }
            val end = active.plannedEndAt()
            builder.setContentText(
                when {
                    end != null && locked -> "Locked until ${timeOfDay(ctx, end)}"
                    end != null -> "Session ends at ${timeOfDay(ctx, end)}"
                    else -> "Session started at ${timeOfDay(ctx, active.startedAt)} · no time limit"
                },
            )
            if (!locked) builder.addAction(0, "Pause", button(ctx, ActionReceiver.PAUSE))
        } else {
            builder.setContentTitle("${goal.displayName()}: paused")
                .setShowWhen(false)
                .setContentText(
                    if (done < target) "${formatDuration(target - done)} left this week" else "Weekly goal reached",
                )
            builder.addAction(0, "Resume", button(ctx, ActionReceiver.RESUME))
        }
        if (!locked) builder.addAction(0, "Stop", button(ctx, ActionReceiver.STOP))
        return builder.build()
    }

    fun showSessionSaved(ctx: Context, goal: Goal, session: Session, doneMs: Long, targetMs: Long, completed: Boolean) {
        val title = if (completed) {
            "Session complete: ${formatDuration(session.totalMs)} of ${goal.name}"
        } else {
            "Saved ${formatDuration(session.totalMs)} of ${goal.name}"
        }
        val notification = base(ctx, if (completed) CH_ALERTS else CH_SESSION)
            .setColor(GoalPalette.argb(goal.colorIndex))
            .setContentTitle(title)
            .setContentText("This week: ${formatDuration(doneMs)} of ${formatDuration(targetMs)}. Tap to add a note.")
            .setAutoCancel(true)
            .build()
        post(ctx, ID_SESSION_DONE, notification)
    }

    fun showGoalReached(ctx: Context, goal: Goal, targetMs: Long) {
        val notification = base(ctx, CH_ALERTS)
            .setColor(GoalPalette.argb(goal.colorIndex))
            .setContentTitle("Weekly goal reached 🎉")
            .setContentText("You've done ${formatDuration(targetMs)} of ${goal.name} this week. Anything more is a bonus.")
            .setAutoCancel(true)
            .build()
        post(ctx, ID_GOAL_REACHED_BASE + (goal.id.hashCode() and 0xffff), notification)
    }

    fun showBehind(ctx: Context, behind: List<Pair<Goal, Pace>>) {
        val builder = base(ctx, CH_REMINDERS).setAutoCancel(true)
        if (behind.size == 1) {
            val (goal, pace) = behind.first()
            val text = "About ${formatDurationRoundedUp(pace.perDayMs)} a day for the next " +
                "${plural(pace.daysLeft, "day")} gets you to ${formatDuration(pace.targetMs)}."
            builder.setColor(GoalPalette.argb(goal.colorIndex))
                .setContentTitle("You're ${formatDuration(-pace.diffMs)} behind on ${goal.name}")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
        } else {
            val style = NotificationCompat.InboxStyle()
            behind.forEach { (goal, pace) ->
                style.addLine(
                    "${goal.name}: ${formatDuration(-pace.diffMs)} behind · about " +
                        "${formatDurationRoundedUp(pace.perDayMs)} a day",
                )
            }
            builder.setContentTitle("${behind.size} goals are behind this week")
                .setContentText(behind.joinToString { it.first.name })
                .setStyle(style)
        }
        post(ctx, ID_BEHIND, builder.build())
    }

    private fun reminderId(goalId: String) = ID_GOAL_REMINDER_BASE + (goalId.hashCode() and 0xffff)

    /** "Time for Reading": Start opens the app with the timer running; Later asks again in 30 minutes. */
    fun showGoalReminder(ctx: Context, goal: Goal, remainingMs: Long) {
        val start = PendingIntent.getActivity(
            ctx,
            ("start:${goal.id}").hashCode(),
            // Not exported: only this notification can start a session from outside the app.
            Intent(ctx, ReminderStartActivity::class.java)
                .setData(Uri.parse("hourglass://start/${goal.id}"))
                .putExtra(ReminderStartActivity.EXTRA_GOAL, goal.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val later = PendingIntent.getBroadcast(
            ctx,
            ("later:${goal.id}").hashCode(),
            Intent(ctx, ActionReceiver::class.java)
                .setAction(ActionReceiver.REMIND_LATER)
                .setData(Uri.parse("hourglass://later/${goal.id}"))
                .putExtra(Alarms.EXTRA_GOAL, goal.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = "Time for ${goal.displayName()}"
        val text = if (remainingMs > 0) "${formatDuration(remainingMs)} left this week. Ready?" else "Ready to start?"
        val notification = base(ctx, CH_ALERTS)
            .setColor(GoalPalette.argb(goal.colorIndex))
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(start)
            .setAutoCancel(true)
            .addAction(0, "Start", start)
            .addAction(0, "Later", later)
            .build()
        post(ctx, reminderId(goal.id), notification)
    }

    fun cancelGoalReminder(ctx: Context, goalId: String) = cancel(ctx, reminderId(goalId))

    private fun taskNotificationId(taskId: String) = ID_TASK_BASE + (taskId.hashCode() and 0xffff)

    /** A task's time has come: Done ticks it off, Later asks again in 30 minutes. */
    fun showTaskReminder(ctx: Context, task: app.hourglass.data.TaskItem, goal: Goal?) {
        val open = PendingIntent.getActivity(
            ctx,
            ("open-task:${task.id}").hashCode(),
            Intent(ctx, MainActivity::class.java)
                .setAction(MainActivity.ACTION_OPEN_TASKS)
                .setData(Uri.parse("hourglass://tasks/${task.id}"))
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        fun taskButton(action: String) = PendingIntent.getBroadcast(
            ctx,
            ("$action:${task.id}").hashCode(),
            Intent(ctx, ActionReceiver::class.java)
                .setAction(action)
                .setData(Uri.parse("hourglass://task-action/${task.id}/$action"))
                .putExtra(Alarms.EXTRA_TASK, task.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = base(ctx, CH_TASKS)
            .setContentTitle(task.title)
            .setContentText(goal?.let { "For ${it.displayName()}" } ?: "Task reminder")
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, "Done", taskButton(ActionReceiver.TASK_DONE))
            .addAction(0, "Later", taskButton(ActionReceiver.TASK_LATER))
        goal?.let { builder.setColor(GoalPalette.argb(it.colorIndex)) }
        post(ctx, taskNotificationId(task.id), builder.build())
    }

    fun cancelTaskReminder(ctx: Context, taskId: String) = cancel(ctx, taskNotificationId(taskId))

    /** A save failed (usually a full phone). Removed again as soon as a save works. */
    fun showSaveProblem(ctx: Context) {
        val text = "Your latest changes aren't saved yet, maybe because your phone is out of storage. " +
            "Free up some space, then open Hourglass to save them."
        val notification = base(ctx, CH_ALERTS)
            .setContentTitle("Hourglass couldn't save")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .build()
        post(ctx, ID_SAVE_PROBLEM, notification)
    }

    fun showWeeklySummary(ctx: Context, title: String, lines: List<String>) {
        val style = NotificationCompat.InboxStyle()
        lines.forEach(style::addLine)
        val notification = base(ctx, CH_REMINDERS)
            .setContentTitle(title)
            .setContentText(lines.firstOrNull() ?: "")
            .setStyle(style)
            .setAutoCancel(true)
            .build()
        post(ctx, ID_SUMMARY, notification)
    }
}
