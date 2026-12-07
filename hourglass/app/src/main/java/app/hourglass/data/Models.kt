package app.hourglass.data

import kotlinx.serialization.Serializable
import kotlin.math.abs

/** One stretch of counted time, in epoch milliseconds. */
@Serializable
data class Segment(val start: Long, val end: Long) {
    val ms: Long get() = (end - start).coerceAtLeast(0)
}

/** A finished session (or a manually logged one). Pauses split it into several segments. */
@Serializable
data class Session(
    val id: String,
    val goalId: String,
    val segments: List<Segment>,
    val manual: Boolean = false,
    val did: String = "",
    val next: String = "",
) {
    val totalMs: Long get() = segments.sumOf { it.ms }
    val start: Long get() = segments.minOfOrNull { it.start } ?: 0L
    val end: Long get() = segments.maxOfOrNull { it.end } ?: 0L
    val hasNote: Boolean get() = did.isNotBlank() || next.isNotBlank()
}

/** The session that is running (or paused) right now. */
@Serializable
data class ActiveSession(
    val id: String,
    val goalId: String,
    val startedAt: Long,
    val segments: List<Segment> = emptyList(),
    /** When the current run began; null while paused. */
    val runningSince: Long? = null,
    /** Planned focus time for this session; null means no time limit. */
    val plannedMs: Long? = null,
    /**
     * Set for a locked session: it can't be paused or stopped until [plannedMs] is up, and it keeps
     * the focus settings it started with.
     */
    val lock: SessionLock? = null,
    /** Where the phone's clocks stood when [runningSince] was last checked; see [checkedAgainst]. */
    val clock: ClockCheck? = null,
) {
    val isRunning: Boolean get() = runningSince != null

    /** True while a locked session's time isn't up: until then it can't be paused or stopped. */
    fun isLocked(now: Long): Boolean {
        val planned = plannedMs ?: return false
        return lock != null && elapsedMs(now) < planned
    }

    /** What focus mode does during this session: a locked session keeps the settings it started with. */
    fun focus(goal: Goal): FocusConfig = lock?.focus ?: goal.focus

    /**
     * Keeps the running time real when the phone's clock is changed. Measured against the time since
     * the phone started, which changing the clock doesn't move, a jump of the clock since the last
     * check moves [runningSince] by the same amount. So setting the clock forward doesn't end a session
     * early or add time to it, and setting it back doesn't make it longer. Across a restart this can't
     * be measured: the time the phone was off counts by the clock, as it always has.
     */
    fun checkedAgainst(current: ClockCheck): ActiveSession {
        val since = runningSince ?: return this
        val last = clock ?: return copy(clock = current)
        if (last.boot < 0 || current.boot < 0) return this // can't tell a restart from a clock change
        if (current.boot != last.boot || current.uptimeMs < last.uptimeMs) return copy(clock = current)
        val jump = (current.wallMs - last.wallMs) - (current.uptimeMs - last.uptimeMs)
        if (abs(jump) < CLOCK_JUMP_MS) return this
        return copy(
            startedAt = if (segments.isEmpty()) startedAt + jump else startedAt,
            runningSince = since + jump,
            clock = current,
        )
    }

    fun completedMs(): Long = segments.sumOf { it.ms }

    fun elapsedMs(now: Long): Long =
        completedMs() + (runningSince?.let { (now - it).coerceAtLeast(0) } ?: 0L)

    fun liveSegments(now: Long): List<Segment> {
        val since = runningSince ?: return segments
        return segments + Segment(since, maxOf(since, now))
    }

    /** When the planned time runs out, if the session is running and has a plan. */
    fun plannedEndAt(): Long? {
        val since = runningSince ?: return null
        val planned = plannedMs ?: return null
        return since + (planned - completedMs()).coerceAtLeast(0)
    }

    companion object {
        /** Smaller differences between the two clocks are ignored (the phone fine-tunes its clock now and then). */
        const val CLOCK_JUMP_MS = 2_000L
    }
}

/** The terms of a locked session, fixed when it starts. */
@Serializable
data class SessionLock(
    /** The goal's focus settings at the start. Changing the goal only applies from the next session. */
    val focus: FocusConfig,
)

/** Where the phone's clocks stood at one moment. */
@Serializable
data class ClockCheck(
    /** How many times the phone has started (Settings.Global.BOOT_COUNT), or -1 if unknown. */
    val boot: Int,
    /** SystemClock.elapsedRealtime(): time since the phone started, which changing the clock doesn't move. */
    val uptimeMs: Long,
    /** System.currentTimeMillis(): the phone's clock. */
    val wallMs: Long,
)

/**
 * A weekly target that applies from [fromEpochDay] onward. Goals keep a history so that
 * changing a target today doesn't rewrite whether past weeks were reached.
 */
@Serializable
data class TargetChange(
    val fromEpochDay: Long,
    val targetMinutes: Int,
    val minimumMinutes: Int? = null,
) {
    val targetMs: Long get() = targetMinutes * 60_000L
    val minimumMs: Long? get() = minimumMinutes?.let { it * 60_000L }
}

@Serializable
enum class AppMode { OFF, BLOCK, ALLOW_ONLY }

@Serializable
enum class People { EVERYONE, CONTACTS, FAVORITES, NOBODY }

/** What focus mode does while a session for this goal is running. */
@Serializable
data class FocusConfig(
    val appMode: AppMode = AppMode.OFF,
    val blockedApps: List<String> = emptyList(),
    val allowedApps: List<String> = emptyList(),
    val quiet: Boolean = false,
    val calls: People = People.FAVORITES,
    val messages: People = People.FAVORITES,
    val repeatCallers: Boolean = true,
    /** Start this goal's sessions locked: no pausing or stopping until the chosen time is up. */
    val lockSessions: Boolean = false,
) {
    /** True when app blocking would actually block something. */
    val blocksApps: Boolean
        get() = when (appMode) {
            AppMode.OFF -> false
            AppMode.BLOCK -> blockedApps.isNotEmpty()
            AppMode.ALLOW_ONLY -> true
        }

    val isOn: Boolean get() = blocksApps || quiet
}

/** "Remind me to do this": on these days, at this time. */
@Serializable
data class Reminder(
    /** ISO days of the week: 1 = Monday ... 7 = Sunday. */
    val days: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7),
    /** Minutes after midnight. */
    val minuteOfDay: Int = 19 * 60,
    val enabled: Boolean = true,
)

@Serializable
data class Goal(
    val id: String,
    val name: String,
    val colorIndex: Int = 0,
    val targets: List<TargetChange>,
    val createdAt: Long,
    val focus: FocusConfig = FocusConfig(),
    val emoji: String = "",
    val reminder: Reminder? = null,
) {
    fun displayName(): String = if (emoji.isBlank()) name else "$emoji $name"
}

@Serializable
data class Settings(
    /** 0 = phone default, otherwise ISO day of week (1 = Monday ... 7 = Sunday). */
    val weekStart: Int = 0,
    val remindersEnabled: Boolean = true,
    /** Minutes after midnight for the daily reminder check. */
    val reminderMinute: Int = 19 * 60,
    /** The session length picked last time; null means "no limit". */
    val lastPlannedMinutes: Int? = 60,
    /** How much free time there is for goals each week, typed in by hand; null until it's set. */
    val freeTime: FreeTime? = null,
)

@Serializable
enum class FreeTimeMode { EACH_DAY, WEEK_TOTAL }

/**
 * The free time to share between goals: either so much on each day of the week, or one total for
 * the whole week (spread evenly over its days when planning a day).
 */
@Serializable
data class FreeTime(
    val mode: FreeTimeMode = FreeTimeMode.EACH_DAY,
    /** Minutes free on each day: index 0 = Monday ... 6 = Sunday. */
    val dayMinutes: List<Int> = listOf(120, 120, 120, 120, 120, 240, 240),
    /** Minutes free in the whole week, for [FreeTimeMode.WEEK_TOTAL]. */
    val weekMinutes: Int = 18 * 60,
) {
    /** Minutes free on [isoDay] (1 = Monday ... 7 = Sunday); a weekly total is spread evenly, so this can be fractional. */
    fun minutesOn(isoDay: Int): Double = when (mode) {
        FreeTimeMode.EACH_DAY -> dayMinutes.getOrElse(isoDay - 1) { 0 }.toDouble()
        FreeTimeMode.WEEK_TOTAL -> weekMinutes / 7.0
    }

    val weekTotalMinutes: Int
        get() = when (mode) {
            FreeTimeMode.EACH_DAY -> dayMinutes.take(7).sum()
            FreeTimeMode.WEEK_TOTAL -> weekMinutes
        }
}

@Serializable
data class AppData(
    val goals: List<Goal> = emptyList(),
    val sessions: List<Session> = emptyList(),
    val active: ActiveSession? = null,
    val settings: Settings = Settings(),
    /** A session that just ended and hasn't had the "what did you do?" prompt yet. */
    val pendingNoteSessionId: String? = null,
    /** Epoch day of the week start whose summary notification was already sent. */
    val lastSummaryWeek: Long? = null,
    val tasks: List<TaskItem> = emptyList(),
) {
    fun goal(id: String?): Goal? = goals.firstOrNull { it.id == id }
    fun session(id: String?): Session? = sessions.firstOrNull { it.id == id }
    fun task(id: String?): TaskItem? = tasks.firstOrNull { it.id == id }
}

@Serializable
enum class RepeatEvery { DAY, WEEK, MONTH }

/** How a task comes back after it's ticked off. */
@Serializable
data class TaskRepeat(
    val every: RepeatEvery,
    /**
     * [RepeatEvery.WEEK] only: ISO days of the week (1 = Monday ... 7 = Sunday). Empty means the
     * weekday of the task's date, or any day of the week for a [TaskItem.wholeWeek] task.
     */
    val days: List<Int> = emptyList(),
    /** [RepeatEvery.MONTH] only: the day of the month (1-31); a shorter month uses its last day. 0 = the task date's day. */
    val monthDay: Int = 0,
)

/**
 * A to-do on the Tasks tab. A date and a time are both optional; a time also means a reminder.
 * A [wholeWeek] task is due any day of a week, and [dueEpochDay] is that week's last day.
 */
@Serializable
data class TaskItem(
    val id: String,
    val title: String,
    val dueEpochDay: Long? = null,
    /** Minutes after midnight; only used together with [dueEpochDay], never for a [wholeWeek] task. */
    val dueMinute: Int? = null,
    val goalId: String? = null,
    val createdAt: Long,
    val doneAt: Long? = null,
    val wholeWeek: Boolean = false,
    /** Set on a task that comes back: ticking it off keeps a done copy and moves it to its next date. */
    val repeat: TaskRepeat? = null,
    /** On a done copy of a repeating task: the id of the task it was ticked off from. */
    val repeatOf: String? = null,
) {
    val isDone: Boolean get() = doneAt != null
}

/** What the task sheet edits; saved with the sheet's state so nothing typed is lost. */
@Serializable
data class TaskDraft(
    val title: String = "",
    val dueEpochDay: Long? = null,
    val dueMinute: Int? = null,
    val goalId: String? = null,
    val wholeWeek: Boolean = false,
    val repeat: TaskRepeat? = null,
) {
    val isValid: Boolean get() = title.isNotBlank()
}

/** What the goal screen edits. Saved with the screen's state, so nothing typed is lost. */
@Serializable
data class GoalDraft(
    val name: String = "",
    val emoji: String = "",
    val colorIndex: Int = 0,
    val targetMinutes: Int = 5 * 60,
    val minimumMinutes: Int? = null,
    val focus: FocusConfig = FocusConfig(),
    val reminder: Reminder? = null,
) {
    val isValid: Boolean get() = name.isNotBlank() && targetMinutes >= 5
}
