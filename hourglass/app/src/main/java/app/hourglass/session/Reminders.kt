package app.hourglass.session

import android.content.Context
import app.hourglass.Graph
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
                "$mark ${goal.name}: ${formatDuration(done)} of ${formatDuration(target.targetMs)}"
            }
            val title = if (reached == goalsLastWeek.size) {
                "Last week: every goal reached 🎉"
            } else {
                "Last week: $reached of ${goalsLastWeek.size} goals reached"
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
