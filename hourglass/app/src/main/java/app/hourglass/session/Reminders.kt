package app.hourglass.session

import android.content.Context
import app.hourglass.Graph
import app.hourglass.R
import app.hourglass.data.Goal
import app.hourglass.logic.HOUR
import app.hourglass.logic.Pace
import app.hourglass.logic.PaceStatus
import app.hourglass.logic.WeekResult
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.formatDuration
import app.hourglass.logic.msInWeek
import app.hourglass.logic.progressFor
import app.hourglass.logic.targetFor
import app.hourglass.logic.toDate
import app.hourglass.logic.weekOf
import app.hourglass.logic.weekResult
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Runs once a day: last week's summary (once per week) and a nudge for goals that fall behind. */
object Reminders {
    /** A goal's "Time for ..." reminder went off. */
    fun onGoalReminder(ctx: Context, goalId: String, snoozed: Boolean) {
        val data = Graph.repo.data
        if (!snoozed) Alarms.scheduleReminders(ctx, data) // line up the next one
        val goal = data.goal(goalId) ?: return
        if (data.active?.goalId == goalId) return // already doing it
        val now = System.currentTimeMillis()
        val progress = data.progressFor(goal, now, firstDayOf(data.settings), ZoneId.systemDefault())
        if (progress.pace.status == PaceStatus.REACHED) return // this week's goal is done
        Notifier.showGoalReminder(ctx, goal, progress.pace.remainingMs)
    }

    fun dailyCheck(ctx: Context) {
        val repo = Graph.repo
        val data = repo.data
        if (!data.settings.remindersEnabled) return
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val firstDay = firstDayOf(data.settings)
        val week = weekOf(now, firstDay, zone)

        // 1. Last week's results, sent once.
        val lastWeek = week.prev()
        val lastWeekKey = lastWeek.startDate.toEpochDay()
        val goalsLastWeek = data.goals.filter { it.createdAt < lastWeek.endMs }
        if (goalsLastWeek.isNotEmpty() && data.lastSummaryWeek != lastWeekKey) {
            var reached = 0
            val lines = goalsLastWeek.map { goal ->
                val done = data.msInWeek(goal.id, lastWeek, now)
                val target = goal.targetFor(lastWeek)
                val result = weekResult(done, target, finished = true)
                if (result == WeekResult.REACHED) reached++
                val mark = when (result) {
                    WeekResult.REACHED -> "✓"
                    WeekResult.MINIMUM -> "◐"
                    else -> "✗"
                }
                "$mark " + ctx.getString(R.string.summary_line, goal.name, formatDuration(done), formatDuration(target.targetMs))
            }
            val title = if (reached == goalsLastWeek.size) {
                ctx.getString(R.string.summary_all_reached)
            } else {
                ctx.resources.getQuantityString(R.plurals.summary_reached_of, goalsLastWeek.size, reached, goalsLastWeek.size)
            }
            Notifier.showWeeklySummary(ctx, title, lines)
            repo.update { it.copy(lastSummaryWeek = lastWeekKey) }
        }

        // 2. Behind-schedule nudge, from the third day of the week on, and never mid-session.
        if (data.active?.isRunning == true) return
        val dayIndex = ChronoUnit.DAYS.between(week.startDate, toDate(now, zone))
        if (dayIndex < 2) return
        val behind: List<Pair<Goal, Pace>> = data.goals.mapNotNull { goal ->
            val pace = data.progressFor(goal, now, firstDay, zone).pace
            val bigGap = -pace.diffMs >= maxOf(HOUR, pace.targetMs / 10)
            if (pace.status == PaceStatus.BEHIND && bigGap) goal to pace else null
        }
        if (behind.isNotEmpty()) Notifier.showBehind(ctx, behind)
    }
}
