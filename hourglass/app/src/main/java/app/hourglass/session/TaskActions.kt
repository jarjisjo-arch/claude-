package app.hourglass.session

import android.content.Context
import app.hourglass.Graph
import app.hourglass.data.Repository
import app.hourglass.data.TaskDraft
import app.hourglass.data.TaskItem

/** Adding, changing, ticking off and removing tasks, keeping their reminders in step. */
object TaskActions {
    private val repo get() = Graph.repo

    fun add(ctx: Context, draft: TaskDraft): TaskItem? {
        if (!draft.isValid) return null
        val task = TaskItem(
            id = Repository.newId(),
            title = draft.title.trim(),
            dueEpochDay = draft.dueEpochDay,
            dueMinute = draft.dueMinute.takeIf { draft.dueEpochDay != null },
            goalId = draft.goalId,
            createdAt = System.currentTimeMillis(),
        )
        repo.update { it.copy(tasks = it.tasks + task) }
        Alarms.scheduleTaskReminders(ctx, repo.data)
        return task
    }

    fun update(ctx: Context, id: String, draft: TaskDraft) {
        repo.update { d ->
            d.copy(
                tasks = d.tasks.map { t ->
                    if (t.id != id) {
                        t
                    } else {
                        t.copy(
                            title = draft.title.trim().ifEmpty { t.title },
                            dueEpochDay = draft.dueEpochDay,
                            dueMinute = draft.dueMinute.takeIf { draft.dueEpochDay != null },
                            goalId = draft.goalId,
                        )
                    }
                },
            )
        }
        Alarms.cancelTaskReminder(ctx, id) // the old time no longer applies
        Alarms.scheduleTaskReminders(ctx, repo.data)
    }

    fun setDone(ctx: Context, id: String, done: Boolean) {
        val now = System.currentTimeMillis()
        repo.update { d ->
            d.copy(tasks = d.tasks.map { if (it.id == id) it.copy(doneAt = if (done) now else null) else it })
        }
        Notifier.cancelTaskReminder(ctx, id)
        if (done) Alarms.cancelTaskReminder(ctx, id) else Alarms.scheduleTaskReminders(ctx, repo.data)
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
