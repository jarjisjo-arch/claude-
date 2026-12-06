package app.hourglass.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.hourglass.data.AppData
import app.hourglass.data.Goal
import app.hourglass.data.TaskDraft
import app.hourglass.data.TaskItem
import app.hourglass.focus.PermissionState
import app.hourglass.logic.groupTasks
import app.hourglass.logic.plural
import app.hourglass.logic.toDate
import app.hourglass.session.SessionController
import app.hourglass.session.TaskActions
import app.hourglass.ui.theme.GoalPalette
import app.hourglass.ui.theme.OnGoalColor
import app.hourglass.ui.theme.StatusColors
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

private const val NEW_TASK = "new"

private val taskJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/** Keeps the task sheet's text through anything Android does to the screen. */
private val TaskDraftSaver: Saver<MutableState<TaskDraft>, String> = Saver(
    save = { taskJson.encodeToString(TaskDraft.serializer(), it.value) },
    restore = { mutableStateOf(taskJson.decodeFromString(TaskDraft.serializer(), it)) },
)

@Composable
fun TasksScreen(data: AppData, now: Long, nav: Nav) {
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    val today = toDate(now, zone)
    val groups = remember(data.tasks, today) { groupTasks(data.tasks, today) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) } // a task id, or NEW_TASK
    var showDone by rememberSaveable { mutableStateOf(false) }
    var startGoalId by rememberSaveable { mutableStateOf<String?>(null) }
    val resumeTick = rememberResumeTick()
    val perms = remember(resumeTick) { PermissionState.read(context) }
    val anyOpen = groups.overdue.size + groups.today.size + groups.upcoming.size + groups.someday.size > 0

    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "header") {
            Column(Modifier.padding(top = 4.dp, bottom = 8.dp)) {
                Text("Tasks", style = MaterialTheme.typography.headlineMedium)
                Text(
                    when (groups.dueNowCount) {
                        0 -> if (anyOpen) "Nothing due today" else "All clear"
                        else -> "${plural(groups.dueNowCount, "task")} to do today"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item(key = "add") {
            Surface(
                onClick = { editing = NEW_TASK },
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            ) {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(HgIcons.Add, null)
                    Spacer(Modifier.width(12.dp))
                    Text("Add a task", style = MaterialTheme.typography.titleMedium)
                }
            }
        }

        val sections = listOf(
            Triple("Overdue", groups.overdue, true),
            Triple("Today", groups.today, false),
            Triple("Upcoming", groups.upcoming, false),
            Triple("Someday", groups.someday, false),
        )
        sections.forEach { (title, tasks, late) ->
            if (tasks.isNotEmpty()) {
                item(key = "section-$title") { SectionLabel(title, if (late) StatusColors.warn else MaterialTheme.colorScheme.primary) }
                items(tasks, key = { it.id }) { task ->
                    TaskRow(
                        task = task,
                        goal = data.goal(task.goalId),
                        meta = taskMeta(task, data.goal(task.goalId), today, showDate = title != "Today"),
                        late = late,
                        canStart = data.active == null,
                        onToggle = { TaskActions.setDone(context, task.id, done = true) },
                        onOpen = { editing = task.id },
                        onStart = { startGoalId = task.goalId },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }

        if (!anyOpen) {
            item(key = "empty") { EmptyTasks() }
        }

        if (groups.done.isNotEmpty()) {
            item(key = "done-header") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    TextButton(onClick = { showDone = !showDone }) {
                        Text("Done (${groups.done.size})")
                        Spacer(Modifier.width(4.dp))
                        Icon(if (showDone) HgIcons.ExpandLess else HgIcons.ExpandMore, null, Modifier.size(18.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    if (showDone) TextButton(onClick = { TaskActions.clearDone(context) }) { Text("Clear done") }
                }
            }
            if (showDone) {
                items(groups.done.take(50), key = { it.id }) { task ->
                    TaskRow(
                        task = task,
                        goal = data.goal(task.goalId),
                        meta = null,
                        late = false,
                        canStart = false,
                        onToggle = { TaskActions.setDone(context, task.id, done = false) },
                        onOpen = { editing = task.id },
                        onStart = {},
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }

    editing?.let { id ->
        val existing = data.task(id)
        if (id != NEW_TASK && existing == null) {
            LaunchedEffect(id) { editing = null } // it was deleted elsewhere
        } else {
            TaskSheet(existing = existing, data = data, today = today, onDismiss = { editing = null })
        }
    }
    data.goal(startGoalId)?.let { goal ->
        StartSessionSheet(
            goal = goal,
            data = data,
            now = now,
            perms = perms,
            onDismiss = { startGoalId = null },
            onSetup = {
                startGoalId = null
                nav.focusSetup()
            },
            onStart = { plannedMs ->
                startGoalId = null
                SessionController.start(context, goal.id, plannedMs)
                nav.session()
            },
        )
    }
}

@Composable
private fun SectionLabel(text: String, color: Color) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = color, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp, start = 4.dp))
}

/** "Tomorrow · 6:00 PM · 📖 Read a book" */
@Composable
private fun taskMeta(task: TaskItem, goal: Goal?, today: LocalDate, showDate: Boolean): String? {
    val context = LocalContext.current
    val parts = buildList {
        task.dueEpochDay?.let { day ->
            val date = LocalDate.ofEpochDay(day)
            if (showDate) {
                add(
                    when (date) {
                        today -> "Today"
                        today.plusDays(1) -> "Tomorrow"
                        today.minusDays(1) -> "Yesterday"
                        else -> formatWeekdayDate(date)
                    },
                )
            }
            task.dueMinute?.let { add(minuteOfDayText(context, it)) }
        }
        goal?.let { add(it.displayName()) }
    }
    return parts.joinToString(" · ").ifEmpty { null }
}

@Composable
private fun TaskRow(
    task: TaskItem,
    goal: Goal?,
    meta: String?,
    late: Boolean,
    canStart: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val color = goal?.let { GoalPalette.color(it.colorIndex) } ?: MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        onClick = onOpen,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(48.dp)
                    .toggleable(value = task.isDone, role = Role.Checkbox, onValueChange = { onToggle() }),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(24.dp)
                        .then(
                            if (task.isDone) Modifier.background(color, CircleShape)
                            else Modifier.border(2.dp, color, CircleShape),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (task.isDone) Icon(HgIcons.Check, null, Modifier.size(16.dp), tint = OnGoalColor)
                }
            }
            Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                Text(
                    task.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (task.isDone) muted else MaterialTheme.colorScheme.onSurface,
                    textDecoration = if (task.isDone) TextDecoration.LineThrough else TextDecoration.None,
                    maxLines = 3,
                )
                if (meta != null) {
                    Text(meta, style = MaterialTheme.typography.bodySmall, color = if (late) StatusColors.warn else muted)
                }
            }
            if (goal != null && !task.isDone) {
                IconButton(onClick = onStart, enabled = canStart) {
                    Icon(HgIcons.Play, "Start ${goal.name}", tint = if (canStart) color else muted.copy(alpha = 0.4f))
                }
            }
        }
    }
}

@Composable
private fun EmptyTasks() {
    Column(Modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(HgIcons.Checklist, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        Gap(12.dp)
        Text("Nothing to do yet", style = MaterialTheme.typography.titleMedium)
        Gap(4.dp)
        Text(
            "Add the small things that move your goals forward, like \"Read chapter 4\".",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

private fun TaskItem.toDraft() = TaskDraft(title = title, dueEpochDay = dueEpochDay, dueMinute = dueMinute, goalId = goalId)

/**
 * Add or edit a task. Closing the sheet any way you like keeps what you typed: a task with a
 * title is saved.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskSheet(existing: TaskItem?, data: AppData, today: LocalDate, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var draft by rememberSaveable(existing?.id, saver = TaskDraftSaver) { mutableStateOf(existing?.toDraft() ?: TaskDraft()) }
    var pickDate by rememberSaveable { mutableStateOf(false) }
    var pickTime by rememberSaveable { mutableStateOf(false) }
    val enableNotifications = rememberNotificationEnabler()
    val titleFocus = remember { FocusRequester() }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val todayDay = today.toEpochDay()

    fun save() {
        if (existing == null) TaskActions.add(context, draft) else TaskActions.update(context, existing.id, draft)
    }
    fun close() {
        if (draft.isValid) save()
        onDismiss()
    }

    ModalBottomSheet(onDismissRequest = ::close, sheetState = sheetState, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Text(if (existing == null) "New task" else "Edit task", style = MaterialTheme.typography.headlineSmall)
            Gap(16.dp)
            OutlinedTextField(
                value = draft.title,
                onValueChange = { draft = draft.copy(title = it.take(200)) },
                label = { Text("What do you need to do?") },
                modifier = Modifier.fillMaxWidth().focusRequester(titleFocus),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            if (existing == null) LaunchedEffect(Unit) { runCatching { titleFocus.requestFocus() } }

            Gap(20.dp)
            Text("When", style = MaterialTheme.typography.titleSmall)
            Gap(6.dp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val due = draft.dueEpochDay
                FilterChip(selected = due == todayDay, onClick = { draft = draft.copy(dueEpochDay = todayDay) }, label = { Text("Today") })
                FilterChip(
                    selected = due == todayDay + 1,
                    onClick = { draft = draft.copy(dueEpochDay = todayDay + 1) },
                    label = { Text("Tomorrow") },
                )
                val otherDay = due != null && due != todayDay && due != todayDay + 1
                FilterChip(
                    selected = otherDay,
                    onClick = { pickDate = true },
                    label = { Text(if (otherDay) formatWeekdayDate(LocalDate.ofEpochDay(due!!)) else "Pick a date") },
                    leadingIcon = { Icon(HgIcons.Event, null, Modifier.size(18.dp)) },
                )
                FilterChip(
                    selected = due == null,
                    onClick = { draft = draft.copy(dueEpochDay = null, dueMinute = null) },
                    label = { Text("No date") },
                )
            }
            if (draft.dueEpochDay != null) {
                Gap(4.dp)
                val minute = draft.dueMinute
                if (minute == null) {
                    TextButton(onClick = { pickTime = true }) {
                        Icon(HgIcons.Bell, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Add a reminder time")
                    }
                } else {
                    InputChip(
                        selected = true,
                        onClick = { pickTime = true },
                        label = { Text("Reminder at ${minuteOfDayText(context, minute)}") },
                        leadingIcon = { Icon(HgIcons.Bell, null, Modifier.size(18.dp)) },
                        trailingIcon = {
                            IconButton(onClick = { draft = draft.copy(dueMinute = null) }, modifier = Modifier.size(24.dp)) {
                                Icon(HgIcons.Close, "Remove the reminder", Modifier.size(16.dp))
                            }
                        },
                    )
                }
            }

            if (data.goals.isNotEmpty()) {
                Gap(20.dp)
                Text("For a goal (optional)", style = MaterialTheme.typography.titleSmall)
                Gap(6.dp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = draft.goalId == null, onClick = { draft = draft.copy(goalId = null) }, label = { Text("None") })
                    data.goals.forEach { g ->
                        FilterChip(
                            selected = draft.goalId == g.id,
                            onClick = { draft = draft.copy(goalId = g.id) },
                            label = { Text(g.displayName()) },
                        )
                    }
                }
            }

            Gap(24.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (existing != null) {
                    TextButton(
                        onClick = {
                            TaskActions.delete(context, existing.id)
                            onDismiss()
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Icon(HgIcons.Delete, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Delete")
                    }
                }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = {
                        save()
                        onDismiss()
                    },
                    enabled = draft.isValid,
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
                ) { Text(if (existing == null) "Add task" else "Save") }
            }
        }
    }

    if (pickDate) {
        val todayUtc = todayDay * 86_400_000L
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (draft.dueEpochDay ?: todayDay) * 86_400_000L,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= todayUtc
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        draft = draft.copy(dueEpochDay = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay())
                    }
                    pickDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } },
        ) { DatePicker(state = state) }
    }
    if (pickTime) {
        TimePickerDialog(
            minuteOfDay = draft.dueMinute ?: (18 * 60),
            title = "Remind me at",
            onPick = { minute ->
                draft = draft.copy(dueMinute = minute)
                pickTime = false
                if (!PermissionState.read(context).notifications) enableNotifications()
            },
            onDismiss = { pickTime = false },
        )
    }
}
