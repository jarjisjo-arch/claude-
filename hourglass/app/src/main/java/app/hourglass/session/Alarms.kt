package app.hourglass.session

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import app.hourglass.data.AppData
import app.hourglass.data.Settings
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.msInWeek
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

    private fun setExact(ctx: Context, action: String, at: Long) {
        val am = alarmManager(ctx)
        val pi = pending(ctx, action)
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
        var next = LocalDate.now(zone).atStartOfDay(zone).plusMinutes(settings.reminderMinute.toLong())
        if (!next.toInstant().isAfter(Instant.now())) next = next.plusDays(1)
        am.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            next.toInstant().toEpochMilli(),
            AlarmManager.INTERVAL_DAY,
            pending(ctx, DAILY_CHECK),
        )
    }
}
