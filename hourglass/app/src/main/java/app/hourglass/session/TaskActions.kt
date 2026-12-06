package app.hourglass.session

import android.content.Context
import app.hourglass.Graph
import app.hourglass.data.Repository
import app.hourglass.data.TaskDraft
import app.hourglass.data.TaskItem
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.nextDue
import app.hourglass.logic.normalized
import app.hourglass.logic.toDate
import java.time.ZoneId

/** Adding, changing, ticking off and removing tasks, keeping their reminders in step. */
object TaskActions {
    private val repo get() = Graph.repo

    /** Done copies kept per repeating task; older ones are removed as new ones are added. */
    const val DONE_COPIES_KEPT = 30

    fun add(ctx: Context, draft: TaskDraft): TaskItem? {
        if (!draft.isValid) return null
        val d = draft.normalized()
        val task = TaskItem(
            id = Repository.newId(),
            title = d.title.trim(),
            dueEpochDay = d.dueEpochDay,
            dueMinute = d.dueMinute,
            goalId = d.goalId,
            createdAt = System.currentTimeMillis(),
            wholeWeek = d.wholeWeek,
            repeat = d.repeat,
        )
        repo.update { it.copy(tasks = it.tasks + task) }
        Alarms.scheduleTaskReminders(ctx, repo.data)
        return task
    }

    fun update(ctx: Context, id: String, draft: TaskDraft) {
        val d = draft.normalized()
        repo.update { data ->
            data.copy(
                tasks = data.tasks.map { t ->
                    if (t.id != id) {
                        t
                    } else {
                        t.copy(
                            title = d.title.trim().ifEmpty { t.title },
                            dueEpochDay = d.dueEpochDay,
                            dueMinute = d.dueMinute,
                            goalId = d.goalId,
                            wholeWeek = d.wholeWeek,
                            repeat = d.repeat,
                        )
                    }
                },
            )
        }
        Alarms.cancelTaskReminder(ctx, id) // the old time no longer applies
        Alarms.scheduleTaskReminders(ctx, repo.data)
    }

    /**
     * Ticks a task off, or back on. A repeating task isn't finished by ticking it off: a done copy
     * goes to the Done list and the task itself moves to its next date.
     */
    fun setDone(ctx: Context, id: String, done: Boolean) {
        val now = System.currentTimeMillis()
        var movedOn = false
        repo.update { data ->
            val task = data.task(id) ?: return@update data
            val next = if (done && !task.isDone) task.nextDue(toDate(now, ZoneId.systemDefault()), firstDayOf(data.settings)) else null
            if (next == null) {
                data.copy(tasks = data.tasks.map { if (it.id == id) it.copy(doneAt = if (done) now else null) else it })
            } else {
                movedOn = true
                val doneCopy = task.copy(id = Repository.newId(), createdAt = now, doneAt = now, repeat = null, repeatOf = task.id)
                val tasks = data.tasks.map { if (it.id == id) it.copy(dueEpochDay = next.toEpochDay()) else it } + doneCopy
                data.copy(tasks = keepRecentDoneCopies(tasks, task.id))
            }
        }
        Notifier.cancelTaskReminder(ctx, id)
        if (done) Alarms.cancelTaskReminder(ctx, id) // including a "Later" one
        if (!done || movedOn) Alarms.scheduleTaskReminders(ctx, repo.data)
    }

    private fun keepRecentDoneCopies(tasks: List<TaskItem>, seriesId: String): List<TaskItem> {
        val copies = tasks.withIndex().filter { it.value.repeatOf == seriesId && it.value.isDone }
        if (copies.size <= DONE_COPIES_KEPT) return tasks
        // Newest first; copies are added at the end, so of two ticked off in the same moment the later one is newer.
        val old = copies.sortedWith(compareByDescending<IndexedValue<TaskItem>> { it.value.doneAt }.thenByDescending { it.index })
            .drop(DONE_COPIES_KEPT)
            .map { it.value.id }
            .toSet()
        return tasks.filterNot { it.id in old }
    }

    fun delete(ctx: Context, id: String) {
        repo.update { d -> d.copy(tasks = d.tasks.filterNot { it.id == id }) }
        Alarms.cancelTaskReminder(ctx, id)
        Notifier.cancelTaskReminder(ctx, id)
    }

    fun clearDone(ctx: Context) {
        val done = repo.data.tasks.filter { it.isDone }.map { it.id }
        repo.update { d -> d.copy(tasks = d.tasks.filterNot { it.isDone }) }
        done.forEach { Alarms.cancelTaskReminder(ctx, it) }
    }

    /** A task's reminder went off. */
    fun onReminder(ctx: Context, id: String) {
        val data = repo.data
        val task = data.task(id) ?: return
        if (task.isDone) return
        Notifier.showTaskReminder(ctx, task, data.goal(task.goalId))
    }
}
