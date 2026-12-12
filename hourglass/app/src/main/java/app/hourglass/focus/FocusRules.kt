package app.hourglass.focus

import android.content.Context
import app.hourglass.Graph
import app.hourglass.data.AppMode

/** The app-blocking rules in force right now, or null when nothing should be blocked. */
class FocusRules(
    val mode: AppMode,
    private val apps: Set<String>,
    private val essentials: Set<String>,
    val goalName: String,
    val plannedEndAt: Long?,
    /** The session is locked: nothing opens again before [plannedEndAt]. */
    val locked: Boolean = false,
    /** For the block screen: the goal's color, and how long the session was planned to last. */
    val colorIndex: Int? = null,
    val plannedMs: Long? = null,
    /** When the session last started or came back from a break (the phone's clock). */
    val runningSince: Long? = null,
) {
    fun blocks(pkg: String): Boolean {
        if (pkg in essentials) return false
        return when (mode) {
            AppMode.OFF -> false
            AppMode.BLOCK -> pkg in apps
            AppMode.ALLOW_ONLY -> pkg !in apps
        }
    }

    companion object {
        fun current(ctx: Context): FocusRules? {
            val data = Graph.repo.data
            val active = data.active ?: return null
            if (!active.isRunning) return null // a paused session is a break: nothing is blocked
            val goal = data.goal(active.goalId) ?: return null
            // A locked session keeps the settings it started with, whatever is changed meanwhile.
            val focus = active.focus(goal)
            if (!focus.blocksApps) return null
            val apps = if (focus.appMode == AppMode.BLOCK) focus.blockedApps else focus.allowedApps
            return FocusRules(
                focus.appMode,
                apps.toSet(),
                AppCatalog.essentials(ctx),
                goal.name,
                active.plannedEndAt(),
                locked = active.lock != null,
                colorIndex = goal.colorIndex,
                plannedMs = active.plannedMs,
                runningSince = active.runningSince,
            )
        }
    }
}
