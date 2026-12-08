package app.hourglass.session

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import app.hourglass.data.AppData
import app.hourglass.data.Settings
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.msInWeek
import app.hourglass.logic.nextReminderAt
import app.hourglass.logic.reminderAt
import app.hourglass.logic.targetFor
import app.hourglass.logic.weekOf
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

object Alarms {
    const val SESSION_END = "app.hourglass.action.SESSION_END"
    const val GOAL_REACHED = "app.hourglass.action.GOAL_REACHED"
    const val WEEK_ROLLOVER = "app.hourglass.action.WEEK_ROLLOVER"
    const val DAILY_CHECK = "app.hourglass.action.DAILY_CHECK"

    private fun alarmManager(ctx: Context) = ctx.getSystemService(AlarmManager::class.java)

    private fun intent(ctx: Context, action: String) = Intent(ctx, AlarmReceiver::class.java).setAction(action)

    private fun pending(ctx: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
        ctx,
        action.hashCode(),
        intent(ctx, action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun setExact(ctx: Context, action: String, at: Long) = setExact(ctx, pending(ctx, action), at)

    private fun setExact(ctx: Context, pi: PendingIntent, at: Long) {
        val am = alarmManager(ctx)
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    // ---- "Time for <goal>" reminders ------------------------------------------------------

    const val GOAL_REMINDER = "app.hourglass.action.GOAL_REMINDER"
    const val EXTRA_GOAL = "goal"
    const val EXTRA_SNOOZED = "snoozed"

    /** One alarm per goal (and one for a snoozed reminder); the data URI keeps them apart. */
    private fun reminderPending(ctx: Context, goalId: String, snoozed: Boolean, flags: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            ctx,
            ("reminder:$goalId:$snoozed").hashCode(),
            Intent(ctx, AlarmReceiver::class.java)
                .setAction(GOAL_REMINDER)
                .setData(Uri.parse("hourglass://reminder/$goalId/${if (snoozed) "later" else "regular"}"))
                .putExtra(EXTRA_GOAL, goalId)
                .putExtra(EXTRA_SNOOZED, snoozed),
            PendingIntent.FLAG_IMMUTABLE or flags,
        )

    /** Sets (or clears) each goal's next reminder. Safe to call any time. */
    fun scheduleReminders(ctx: Context, data: AppData, now: Long = System.currentTimeMillis()) {
        val zone = ZoneId.systemDefault()
        for (goal in data.goals) {
            val at = goal.reminder?.let { nextReminderAt(it, now, zone) }
            if (at == null) {
                cancelReminder(ctx, goal.id)
            } else {
                reminderPending(ctx, goal.id, snoozed = false, PendingIntent.FLAG_UPDATE_CURRENT)?.let { setExact(ctx, it, at) }
            }
        }
    }

    fun cancelReminder(ctx: Context, goalId: String) {
        val am = alarmManager(ctx)
        for (snoozed in listOf(false, true)) {
            reminderPending(ctx, goalId, snoozed, PendingIntent.FLAG_NO_CREATE)?.let {
                am.cancel(it)
                it.cancel()
            }
        }
    }

    /** "Later" on a reminder: ask again in [delayMs]. */
    fun snoozeReminder(ctx: Context, goalId: String, delayMs: Long) {
        reminderPending(ctx, goalId, snoozed = true, PendingIntent.FLAG_UPDATE_CURRENT)
            ?.let { setExact(ctx, it, System.currentTimeMillis() + delayMs) }
    }

    // ---- Task reminders ------------------------------------------------------------------

    const val TASK_REMINDER = "app.hourglass.action.TASK_REMINDER"
    const val EXTRA_TASK = "task"

    private fun taskPending(ctx: Context, taskId: String, snoozed: Boolean, flags: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            ctx,
            ("task:$taskId:$snoozed").hashCode(),
            Intent(ctx, AlarmReceiver::class.java)
                .setAction(TASK_REMINDER)
                .setData(Uri.parse("hourglass://task/$taskId/${if (snoozed) "later" else "regular"}"))
                .putExtra(EXTRA_TASK, taskId),
            PendingIntent.FLAG_IMMUTABLE or flags,
        )

    /** Sets an alarm for every open task whose time is still ahead; clears the rest. */
    fun scheduleTaskReminders(ctx: Context, data: AppData, now: Long = System.currentTimeMillis()) {
        val zone = ZoneId.systemDefault()
        for (task in data.tasks) {
            if (task.isDone) continue // ticking a task off cancels its alarms (TaskActions.setDone)
            val at = task.reminderAt(zone)
            if (at == null || at <= now) {
                cancelTaskReminder(ctx, task.id, includeSnoozed = false)
            } else {
                taskPending(ctx, task.id, snoozed = false, PendingIntent.FLAG_UPDATE_CURRENT)?.let { setExact(ctx, it, at) }
            }
        }
    }

    fun cancelTaskReminder(ctx: Context, taskId: String, includeSnoozed: Boolean = true) {
        val am = alarmManager(ctx)
        for (snoozed in if (includeSnoozed) listOf(false, true) else listOf(false)) {
            taskPending(ctx, taskId, snoozed, PendingIntent.FLAG_NO_CREATE)?.let {
                am.cancel(it)
                it.cancel()
            }
        }
    }

    fun snoozeTask(ctx: Context, taskId: String, delayMs: Long) {
        taskPending(ctx, taskId, snoozed = true, PendingIntent.FLAG_UPDATE_CURRENT)
            ?.let { setExact(ctx, it, System.currentTimeMillis() + delayMs) }
    }

    // ---- Keeping app blocking on ------------------------------------------------------------

    const val FOCUS_CHECK = "app.hourglass.action.FOCUS_CHECK"
    const val FOCUS_CHECK_MS = 60_000L

    /**
     * While a session blocks apps: a check in [delayMs] that blocking is still on, restarting it if
     * the phone stopped Hourglass in the background. It never wakes the phone: with the screen off
     * it waits, and runs as soon as the phone is in use again.
     */
    fun scheduleFocusCheck(ctx: Context, delayMs: Long = FOCUS_CHECK_MS) {
        val am = alarmManager(ctx)
        val pi = pending(ctx, FOCUS_CHECK)
        val at = SystemClock.elapsedRealtime() + delayMs
        try {
            // An exact alarm also lets Android restart blocking from the background.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME, at, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME, at, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME, at, pi)
        }
    }

    fun cancelFocusCheck(ctx: Context) = alarmManager(ctx).cancel(pending(ctx, FOCUS_CHECK))

    fun cancelSession(ctx: Context) {
        val am = alarmManager(ctx)
        listOf(SESSION_END, GOAL_REACHED, WEEK_ROLLOVER).forEach { am.cancel(pending(ctx, it)) }
    }

    /** Wakes the app when the session's planned time ends, when the weekly goal is reached and when the week rolls over. */
    fun rescheduleSession(ctx: Context, data: AppData, now: Long) {
        cancelSession(ctx)
        val active = data.active ?: return
        val week = weekOf(now, firstDayOf(data.settings), ZoneId.systemDefault())
        setExact(ctx, WEEK_ROLLOVER, week.endMs + 1000)
        if (!active.isRunning) return
        active.plannedEndAt()?.let { setExact(ctx, SESSION_END, it) }
        val goal = data.goal(active.goalId) ?: return
        val remaining = goal.targetFor(week).targetMs - data.msInWeek(goal.id, week, now)
        if (remaining > 0) setExact(ctx, GOAL_REACHED, now + remaining)
    }

    /**
     * The daily reminder check. Without [force] an already-scheduled alarm is left alone, so
     * the app restarting late in the day doesn't push today's check to tomorrow.
     */
    fun scheduleDaily(ctx: Context, settings: Settings, force: Boolean = false) {
        val am = alarmManager(ctx)
        if (!settings.remindersEnabled) {
            val existing = PendingIntent.getBroadcast(
                ctx,
                DAILY_CHECK.hashCode(),
                intent(ctx, DAILY_CHECK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
            )
            existing?.let {
                am.cancel(it)
                it.cancel()
            }
            return
        }
        if (!force) {
            val existing = PendingIntent.getBroadcast(
                ctx,
                DAILY_CHECK.hashCode(),
                intent(ctx, DAILY_CHECK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
            )
            if (existing != null) return
        }
        val zone = ZoneId.systemDefault()
        val time = java.time.LocalTime.of(settings.reminderMinute / 60 % 24, settings.reminderMinute % 60)
        var next = LocalDate.now(zone).atTime(time).atZone(zone)
        if (!next.toInstant().isAfter(Instant.now())) next = next.plusDays(1)
        am.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            next.toInstant().toEpochMilli(),
            AlarmManager.INTERVAL_DAY,
            pending(ctx, DAILY_CHECK),
        )
    }
}
