package app.hourglass.session

import android.content.Context
import android.widget.Toast
import app.hourglass.Graph
import app.hourglass.data.ActiveSession
import app.hourglass.data.AppData
import app.hourglass.data.AppMode
import app.hourglass.data.FocusConfig
import app.hourglass.data.Goal
import app.hourglass.data.GoalDraft
import app.hourglass.data.Repository
import app.hourglass.data.Segment
import app.hourglass.data.Session
import app.hourglass.data.Settings
import app.hourglass.data.TargetChange
import app.hourglass.focus.FocusService
import app.hourglass.focus.QuietMode
import app.hourglass.logic.MINUTE
import app.hourglass.logic.dayStartMs
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.msInWeek
import app.hourglass.logic.targetFor
import app.hourglass.logic.toDate
import app.hourglass.logic.weekOf
import app.hourglass.logic.withTarget
import java.time.LocalDate
import java.time.ZoneId

/**
 * Starts, pauses and stops sessions, and keeps everything that depends on the running session
 * in step: the notification, the alarms, quiet mode and app blocking.
 */
object SessionController {
    private const val MIN_SESSION_MS = 60_000L
    private val repo get() = Graph.repo

    enum class StopReason { IN_APP, NOTIFICATION, COMPLETED }

    fun start(ctx: Context, goalId: String, plannedMs: Long?) {
        val now = System.currentTimeMillis()
        val data = repo.update { d ->
            if (d.active != null || d.goal(goalId) == null) {
                d
            } else {
                d.copy(
                    active = ActiveSession(
                        id = Repository.newId(),
                        goalId = goalId,
                        startedAt = now,
                        runningSince = now,
                        plannedMs = plannedMs,
                    ),
                    settings = d.settings.copy(lastPlannedMinutes = plannedMs?.let { (it / MINUTE).toInt() }),
                )
            }
        }
        if (data.active?.goalId != goalId) return
        applyFocus(ctx, data)
        afterChange(ctx)
    }

    fun pause(ctx: Context) {
        val now = System.currentTimeMillis()
        repo.update { d ->
            val a = d.active
            val since = a?.runningSince
            if (a == null || since == null) {
                d
            } else {
                d.copy(active = a.copy(segments = a.segments + Segment(since, maxOf(since, now)), runningSince = null))
            }
        }
        QuietMode.deactivate(ctx)
        afterChange(ctx)
    }

    fun resume(ctx: Context) {
        val now = System.currentTimeMillis()
        val data = repo.update { d ->
            val a = d.active
            if (a == null || a.isRunning) d else d.copy(active = a.copy(runningSince = now))
        }
        applyFocus(ctx, data)
        afterChange(ctx)
    }

    /** Ends the session and saves it. Returns the saved session, or null if it was under a minute. */
    fun stop(ctx: Context, reason: StopReason): Session? {
        val now = System.currentTimeMillis()
        val hadSession = repo.data.active != null
        var saved: Session? = null
        val data = repo.update { d ->
            val a = d.active ?: return@update d
            val segments = a.liveSegments(now).filter { it.ms > 0 }
            if (segments.sumOf { it.ms } < MIN_SESSION_MS) {
                d.copy(active = null)
            } else {
                val session = Session(id = a.id, goalId = a.goalId, segments = segments)
                saved = session
                d.copy(active = null, sessions = d.sessions + session, pendingNoteSessionId = session.id)
            }
        }
        QuietMode.deactivate(ctx)
        Alarms.cancelSession(ctx)
        Notifier.cancel(ctx, Notifier.ID_SESSION)
        FocusService.sync(ctx)
        val session = saved
        if (session == null) {
            if (hadSession) {
                Toast.makeText(ctx.applicationContext, "Sessions under a minute aren't saved.", Toast.LENGTH_SHORT).show()
            }
        } else if (reason != StopReason.IN_APP) {
            data.goal(session.goalId)?.let { goal ->
                val week = weekOf(now, firstDayOf(data.settings), ZoneId.systemDefault())
                Notifier.showSessionSaved(
                    ctx,
                    goal,
                    session,
                    doneMs = data.msInWeek(goal.id, week, now),
                    targetMs = goal.targetFor(week).targetMs,
                    completed = reason == StopReason.COMPLETED,
                )
            }
        }
        return session
    }

    /** Alarm: the planned session time is up. */
    fun onPlannedEnd(ctx: Context) {
        val end = repo.data.active?.plannedEndAt() ?: return
        if (System.currentTimeMillis() + 1500 < end) {
            afterChange(ctx) // fired early (for example the clock changed): reschedule
            return
        }
        stop(ctx, StopReason.COMPLETED)
    }

    /** Alarm: the weekly target should have just been reached. */
    fun onGoalReached(ctx: Context) {
        val now = System.currentTimeMillis()
        val data = repo.data
        val active = data.active ?: return
        if (!active.isRunning) return
        val goal = data.goal(active.goalId) ?: return
        val week = weekOf(now, firstDayOf(data.settings), ZoneId.systemDefault())
        val target = goal.targetFor(week).targetMs
        if (data.msInWeek(goal.id, week, now) >= target) Notifier.showGoalReached(ctx, goal, target)
        afterChange(ctx)
    }

    /** Makes the notification, alarms and (optionally) quiet mode match the saved state. */
    fun resync(ctx: Context, reapplyFocus: Boolean) {
        val active = repo.data.active
        if (active == null) {
            Notifier.cancel(ctx, Notifier.ID_SESSION)
            Alarms.cancelSession(ctx)
            FocusService.sync(ctx)
            if (reapplyFocus) QuietMode.deactivate(ctx)
            return
        }
        if (reapplyFocus) {
            if (active.isRunning) applyFocus(ctx, repo.data) else QuietMode.deactivate(ctx)
        }
        afterChange(ctx)
    }

    private fun applyFocus(ctx: Context, data: AppData) {
        val active = data.active ?: return
        if (!active.isRunning) return
        val goal = data.goal(active.goalId) ?: return
        if (goal.focus.quiet) QuietMode.activate(ctx, goal.focus, goal.name) else QuietMode.deactivate(ctx)
    }

    private fun afterChange(ctx: Context) {
        val data = repo.data
        val now = System.currentTimeMillis()
        Alarms.rescheduleSession(ctx, data, now)
        Notifier.showSession(ctx, data, now)
        FocusService.sync(ctx)
    }

    // ---- Notes and history ----------------------------------------------------------------

    fun saveNote(ctx: Context, sessionId: String, did: String, next: String) {
        repo.update { d ->
            d.copy(
                sessions = d.sessions.map { if (it.id == sessionId) it.copy(did = did.trim(), next = next.trim()) else it },
                pendingNoteSessionId = d.pendingNoteSessionId.takeUnless { it == sessionId },
            )
        }
        Notifier.cancel(ctx, Notifier.ID_SESSION_DONE)
    }

    fun dismissNotePrompt(ctx: Context) {
        repo.update { it.copy(pendingNoteSessionId = null) }
        Notifier.cancel(ctx, Notifier.ID_SESSION_DONE)
    }

    fun deleteSession(ctx: Context, sessionId: String) {
        repo.update { d ->
            d.copy(
                sessions = d.sessions.filterNot { it.id == sessionId },
                pendingNoteSessionId = d.pendingNoteSessionId.takeUnless { it == sessionId },
            )
        }
        Notifier.cancel(ctx, Notifier.ID_SESSION_DONE)
        if (repo.data.active != null) afterChange(ctx)
    }

    /** Adds time done without the timer, e.g. "1h 30m this morning". */
    fun logManual(ctx: Context, goalId: String, date: LocalDate, durationMs: Long, did: String) {
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val dayStart = dayStartMs(date, zone)
        val dayEnd = dayStartMs(date.plusDays(1), zone)
        val duration = durationMs.coerceIn(MINUTE, dayEnd - dayStart)
        // Today: the time ends now. Earlier days: it's placed around midday.
        val end = if (date == toDate(now, zone)) now else minOf(dayEnd, dayStart + 12 * 60 * MINUTE + duration)
        val start = maxOf(dayStart, end - duration)
        val session = Session(
            id = Repository.newId(),
            goalId = goalId,
            segments = listOf(Segment(start, start + duration)),
            manual = true,
            did = did.trim(),
        )
        repo.update { it.copy(sessions = it.sessions + session) }
        if (repo.data.active != null) afterChange(ctx)
    }

    // ---- Goals and settings --------------------------------------------------------------

    fun createGoal(ctx: Context, draft: GoalDraft): Goal {
        val goal = Goal(
            id = Repository.newId(),
            name = draft.name.trim(),
            colorIndex = draft.colorIndex,
            targets = listOf(TargetChange(LocalDate.now().toEpochDay(), draft.targetMinutes, draft.minimumMinutes)),
            createdAt = System.currentTimeMillis(),
            focus = draft.focus,
            emoji = draft.emoji,
            reminder = draft.reminder,
        )
        repo.update { it.copy(goals = it.goals + goal) }
        Alarms.scheduleReminders(ctx, repo.data)
        return goal
    }

    /** Saves the goal screen's changes; called as you edit, so nothing is lost when you leave. */
    fun updateGoal(ctx: Context, id: String, draft: GoalDraft) {
        val before = repo.data.goal(id) ?: return
        val today = LocalDate.now()
        repo.update { d ->
            d.copy(
                goals = d.goals.map { g ->
                    if (g.id != id) {
                        g
                    } else {
                        g.copy(
                            name = draft.name.trim().ifEmpty { g.name },
                            colorIndex = draft.colorIndex,
                            focus = draft.focus,
                            emoji = draft.emoji,
                            reminder = draft.reminder,
                        ).withTarget(draft.targetMinutes.coerceAtLeast(5), draft.minimumMinutes, today)
                    }
                },
            )
        }
        val after = repo.data.goal(id) ?: return
        if (before.reminder != after.reminder) Alarms.scheduleReminders(ctx, repo.data)
        if (repo.data.active?.goalId == id && (before.focus != after.focus || before.targets != after.targets)) {
            resync(ctx, reapplyFocus = true)
        }
    }

    fun deleteGoal(ctx: Context, id: String) {
        Alarms.cancelReminder(ctx, id)
        Notifier.cancelGoalReminder(ctx, id)
        if (repo.data.active?.goalId == id) {
            repo.update { it.copy(active = null) }
            QuietMode.deactivate(ctx)
            Alarms.cancelSession(ctx)
            Notifier.cancel(ctx, Notifier.ID_SESSION)
            FocusService.sync(ctx)
        }
        repo.update { d ->
            val pendingGoal = d.session(d.pendingNoteSessionId)?.goalId
            d.copy(
                goals = d.goals.filterNot { it.id == id },
                sessions = d.sessions.filterNot { it.goalId == id },
                tasks = d.tasks.map { if (it.goalId == id) it.copy(goalId = null) else it },
                pendingNoteSessionId = if (pendingGoal == id) null else d.pendingNoteSessionId,
            )
        }
    }

    fun updateSettings(ctx: Context, transform: (Settings) -> Settings) {
        val data = repo.update { it.copy(settings = transform(it.settings)) }
        Alarms.scheduleDaily(ctx, data.settings, force = true)
        resync(ctx, reapplyFocus = false)
    }

    /** Settings → Turn off app blocking: no goal blocks apps any more, starting right now. */
    fun turnOffAppBlocking(ctx: Context) {
        repo.update { d ->
            d.copy(
                goals = d.goals.map { g ->
                    if (g.focus.appMode == AppMode.OFF) g else g.copy(focus = g.focus.copy(appMode = AppMode.OFF))
                },
            )
        }
        // Stops the blocking service (and its view of which app is open) if a session is running.
        resync(ctx, reapplyFocus = false)
    }
}
