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
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.appendInlineContent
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hourglass.data.AppData
import app.hourglass.data.Goal
import app.hourglass.data.TaskDraft
import app.hourglass.data.TaskItem
import app.hourglass.focus.PermissionState
import app.hourglass.logic.RepeatChoice
import app.hourglass.logic.deadline
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.groupTasks
import app.hourglass.logic.noDate
import app.hourglass.logic.onDay
import app.hourglass.logic.plural
import app.hourglass.logic.repeatChoice
import app.hourglass.logic.repeatSentence
import app.hourglass.logic.repeating
import app.hourglass.logic.shortText
import app.hourglass.logic.thisWeek
import app.hourglass.logic.toDate
import app.hourglass.logic.weekStartOf
import app.hourglass.logic.weeksFromNow
import app.hourglass.logic.withRepeatDays
import app.hourglass.session.SessionController
import app.hourglass.session.TaskActions
import app.hourglass.ui.theme.GoalPalette
import app.hourglass.ui.theme.OnGoalColor
import app.hourglass.ui.theme.StatusColors
import kotlinx.serialization.json.Json
import java.time.DayOfWeek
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
    val firstDay = firstDayOf(data.settings)
    val groups = remember(data.tasks, today, firstDay) { groupTasks(data.tasks, today, firstDay) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) } // a task id, or NEW_TASK
    var showDone by rememberSaveable { mutableStateOf(false) }
    var startGoalId by rememberSaveable { mutableStateOf<String?>(null) }
    val resumeTick = rememberResumeTick()
    val perms = remember(resumeTick) { PermissionState.read(context) }
    val anyOpen = listOf(groups.overdue, groups.today, groups.thisWeek, groups.later, groups.someday).any { it.isNotEmpty() }

    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "header") {
            Column(Modifier.padding(top = 4.dp, bottom = 8.dp)) {
                Text("Tasks", style = MaterialTheme.typography.headlineMedium)
                Text(
                    headerText(groups.dueNowCount, groups.thisWeek.size, anyOpen),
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
            Triple("This week", groups.thisWeek, false),
            Triple("Later", groups.later, false),
            Triple("Someday", groups.someday, false),
        )
        sections.forEach { (title, tasks, late) ->
            if (tasks.isNotEmpty()) {
                item(key = "section-$title") { SectionLabel(title, if (late) StatusColors.warn else MaterialTheme.colorScheme.primary) }
                items(tasks, key = { it.id }) { task ->
                    TaskRow(
                        task = task,
                        goal = data.goal(task.goalId),
                        meta = taskMeta(task, data.goal(task.goalId), today, firstDay, showDate = title != "Today"),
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
            onStart = { plannedMs, locked ->
                startGoalId = null
                SessionController.start(context, goal.id, plannedMs, locked)
                nav.session()
            },
        )
    }
}

@Composable
private fun SectionLabel(text: String, color: Color) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = color, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp, start = 4.dp))
}

private fun headerText(dueNow: Int, thisWeek: Int, anyOpen: Boolean): String = buildString {
    append(
        when (dueNow) {
            0 -> if (anyOpen) "Nothing due today" else "All clear"
            else -> "${plural(dueNow, "task")} to do today"
        },
    )
    if (thisWeek > 0) append(if (dueNow > 0) " · $thisWeek more this week" else " · ${plural(thisWeek, "task")} this week")
}

/** "Any day this week", "Next week", "Week of 4 Jan": the week a whole-week task is for. */
private fun weekLabel(weeksFromNow: Long, deadline: LocalDate, today: LocalDate, firstDay: DayOfWeek): String = when (weeksFromNow) {
    0L -> if (deadline == today) "Last day of the week" else "Any day this week"
    1L -> "Next week"
    -1L -> "Last week"
    else -> "Week of ${formatDayMonth(weekStartOf(deadline, firstDay))}"
}

private const val REPEAT_ICON = "repeat"

/** "Tomorrow · 6:00 PM · ↻ Every day · 📖 Read a book", with a repeat icon in place of the arrow. */
@Composable
private fun taskMeta(task: TaskItem, goal: Goal?, today: LocalDate, firstDay: DayOfWeek, showDate: Boolean): AnnotatedString? {
    val context = LocalContext.current
    val parts = buildList {
        val deadline = task.deadline(firstDay)
        val weeks = task.weeksFromNow(today, firstDay)
        if (deadline != null && weeks != null) {
            add(weekLabel(weeks, deadline, today, firstDay))
        } else if (deadline != null) {
            if (showDate) {
                add(
                    when (deadline) {
                        today -> "Today"
                        today.plusDays(1) -> "Tomorrow"
                        today.minusDays(1) -> "Yesterday"
                        else -> formatWeekdayDate(deadline)
                    },
                )
            }
            task.dueMinute?.let { add(minuteOfDayText(context, it)) }
        }
    }
    val repeat = task.repeat?.shortText(firstDay)
    val goalName = goal?.displayName()
    if (parts.isEmpty() && repeat == null && goalName == null) return null
    return buildAnnotatedString {
        var first = true
        fun separator() {
            if (!first) append(" · ")
            first = false
        }
        parts.forEach {
            separator()
            append(it)
        }
        repeat?.let {
            separator()
            appendInlineContent(REPEAT_ICON, "Repeats")
            append(" $it")
        }
        goalName?.let {
            separator()
            append(it)
        }
    }
}

private fun repeatIcon(color: Color) = mapOf(
    REPEAT_ICON to InlineTextContent(Placeholder(14.sp, 14.sp, PlaceholderVerticalAlign.TextCenter)) {
        Icon(HgIcons.Repeat, null, Modifier.fillMaxSize(), tint = color)
    },
)

@Composable
private fun TaskRow(
    task: TaskItem,
    goal: Goal?,
    meta: AnnotatedString?,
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
                    val metaColor = if (late) StatusColors.warn else muted
                    Text(meta, style = MaterialTheme.typography.bodySmall, color = metaColor, inlineContent = repeatIcon(metaColor))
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

private fun repeatChoiceLabel(choice: RepeatChoice): String = when (choice) {
    RepeatChoice.NEVER -> "Never"
    RepeatChoice.DAY -> "Every day"
    RepeatChoice.DAYS -> "Pick days"
    RepeatChoice.WEEK -> "Every week"
    RepeatChoice.MONTH -> "Every month"
}

private fun TaskItem.toDraft() =
    TaskDraft(title = title, dueEpochDay = dueEpochDay, dueMinute = dueMinute, goalId = goalId, wholeWeek = wholeWeek, repeat = repeat)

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
    val firstDay = firstDayOf(data.settings)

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
                val weeks = draft.weeksFromNow(today, firstDay) // only for "any day of a week"
                val onADay = due != null && !draft.wholeWeek
                FilterChip(selected = onADay && due == todayDay, onClick = { draft = draft.onDay(today) }, label = { Text("Today") })
                FilterChip(
                    selected = onADay && due == todayDay + 1,
                    onClick = { draft = draft.onDay(today.plusDays(1)) },
                    label = { Text("Tomorrow") },
                )
                FilterChip(selected = weeks == 0L, onClick = { draft = draft.thisWeek(today, firstDay) }, label = { Text("This week") })
                val otherWeek = weeks != null && weeks != 0L
                val otherDay = onADay && due != todayDay && due != todayDay + 1
                FilterChip(
                    selected = otherDay || otherWeek,
                    onClick = { pickDate = true },
                    label = {
                        Text(
                            when {
                                otherWeek -> weekLabel(weeks!!, draft.deadline(firstDay)!!, today, firstDay)
                                otherDay -> formatWeekdayDate(LocalDate.ofEpochDay(due!!))
                                else -> "Pick a date"
                            },
                        )
                    },
                    leadingIcon = { Icon(HgIcons.Event, null, Modifier.size(18.dp)) },
                )
                FilterChip(selected = due == null, onClick = { draft = draft.noDate() }, label = { Text("No date") })
            }
            if (draft.dueEpochDay != null && !draft.wholeWeek) {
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

            Gap(20.dp)
            Text("Repeat", style = MaterialTheme.typography.titleSmall)
            Gap(6.dp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RepeatChoice.entries.forEach { choice ->
                    FilterChip(
                        selected = draft.repeatChoice == choice,
                        onClick = { draft = draft.repeating(choice, today, firstDay) },
                        label = { Text(repeatChoiceLabel(choice)) },
                    )
                }
            }
            val rule = draft.repeat
            if (draft.repeatChoice == RepeatChoice.DAYS && rule != null) {
                Gap(8.dp)
                DaysPicker(rule.days, firstDay) { days -> draft = draft.withRepeatDays(days, today) }
            }
            draft.repeatSentence(firstDay)?.let { sentence ->
                Gap(8.dp)
                Text(
                    "$sentence. Ticking it off moves it to " + if (draft.wholeWeek) "next week." else "the next date.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                        draft = draft.onDay(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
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
