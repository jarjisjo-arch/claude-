package app.hourglass.ui

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hourglass.R
import app.hourglass.data.AppData
import app.hourglass.data.Goal
import app.hourglass.data.TaskDraft
import app.hourglass.data.TaskItem
import app.hourglass.focus.PermissionState
import app.hourglass.logic.RepeatChoice
import app.hourglass.logic.TaskGroups
import app.hourglass.logic.deadline
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.formatNumber
import app.hourglass.logic.groupTasks
import app.hourglass.logic.noDate
import app.hourglass.logic.onDay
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
import app.hourglass.ui.theme.Hg
import app.hourglass.ui.theme.OnGoalColor
import kotlinx.serialization.json.Json
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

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
    val c = Hg.colors
    val zone = ZoneId.systemDefault()
    val today = toDate(now, zone)
    val firstDay = firstDayOf(data.settings)
    val groups = remember(data.tasks, today, firstDay) { groupTasks(data.tasks, today, firstDay) }
    val doneToday = remember(data.tasks, today) { data.tasks.count { t -> t.doneAt?.let { toDate(it, zone) } == today } }
    var editing by rememberSaveable { mutableStateOf<String?>(null) } // a task id, or NEW_TASK
    var showDone by rememberSaveable { mutableStateOf(false) }
    var startGoalId by rememberSaveable { mutableStateOf<String?>(null) }
    val resumeTick = rememberResumeTick()
    val perms = remember(resumeTick) { PermissionState.read(context) }
    val anyOpen = listOf(groups.overdue, groups.today, groups.thisWeek, groups.later, groups.someday).any { it.isNotEmpty() }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + LocalBottomInset.current

    LazyColumn(
        Modifier.fillMaxSize().background(c.canvas),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = top + 12.dp, bottom = bottom + 28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "header") { TasksHeader(today, groups, anyOpen, doneToday) }
        item(key = "add") { AddTaskRow(onClick = { editing = NEW_TASK }) }

        val sections = listOf(
            Triple(R.string.overdue, groups.overdue, true),
            Triple(R.string.today, groups.today, false),
            Triple(R.string.this_week, groups.thisWeek, false),
            Triple(R.string.later_section, groups.later, false),
            Triple(R.string.someday, groups.someday, false),
        )
        sections.forEach { (title, tasks, late) ->
            if (tasks.isNotEmpty()) {
                item(key = "section-$title") { SectionTitle(stringResource(title), tasks.size, late, Modifier.animateItem()) }
                items(tasks, key = { it.id }) { task ->
                    val goal = data.goal(task.goalId)
                    TaskRow(
                        task = task,
                        goal = goal,
                        meta = taskMeta(task, goal, today, firstDay, showDate = title != R.string.today),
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
            item(key = "empty") { EmptyTasks(allDone = groups.done.isNotEmpty()) }
        }

        if (groups.done.isNotEmpty()) {
            item(key = "done-header") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).animateItem()) {
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { showDone = !showDone }
                            .padding(start = 8.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(HgIcons.CheckCircle, null, Modifier.size(18.dp), tint = c.good)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.done_count, groups.done.size), style = Hg.type.labelLarge, color = c.textSecondary)
                        Spacer(Modifier.width(4.dp))
                        Icon(if (showDone) HgIcons.ExpandLess else HgIcons.ExpandMore, null, Modifier.size(18.dp), tint = c.textTertiary)
                    }
                    Spacer(Modifier.weight(1f))
                    if (showDone) LinkButton(stringResource(R.string.clear_done), onClick = { TaskActions.clearDone(context) }, color = c.textSecondary)
                }
            }
            if (showDone) {
                items(groups.done.take(50), key = { it.id }) { task ->
                    TaskRow(
                        task = task,
                        goal = data.goal(task.goalId),
                        meta = emptyList(),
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
private fun TasksHeader(today: LocalDate, groups: TaskGroups, anyOpen: Boolean, doneToday: Int) {
    val c = Hg.colors
    Column(Modifier.padding(bottom = 10.dp)) {
        Text(formatWeekdayDate(today).uppercase(), style = Hg.type.overline, color = c.textSecondary)
        Gap(6.dp)
        Text(stringResource(R.string.tasks), style = Hg.type.titleLarge, color = c.text, modifier = Modifier.semantics { heading() })
        Gap(4.dp)
        Text(headerText(resources(), groups.dueNowCount, groups.thisWeek.size, anyOpen), style = Hg.type.bodyMedium, color = c.textSecondary)
        // Today's tasks as sand: how many of them are ticked off.
        val total = doneToday + groups.dueNowCount
        if (total > 0) {
            Gap(16.dp)
            val description = stringResource(R.string.x_of_y_done_today, doneToday, total)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = description },
            ) {
                SandBar(
                    progress = doneToday.toFloat() / total,
                    color = if (groups.dueNowCount == 0) c.good else c.accent,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Text("${formatNumber(doneToday.toLong())}/${formatNumber(total.toLong())}", style = Hg.type.labelMedium, color = c.textSecondary)
            }
        }
    }
}

/** Looks like a field to type in; opens the task sheet. */
@Composable
private fun AddTaskRow(onClick: () -> Unit) {
    val c = Hg.colors
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.hairline, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).background(c.primary, CircleShape), contentAlignment = Alignment.Center) {
            Icon(HgIcons.Add, null, Modifier.size(20.dp), tint = c.onPrimary)
        }
        Spacer(Modifier.width(14.dp))
        Text(stringResource(R.string.add_a_task), style = Hg.type.bodyLarge, color = c.textSecondary)
    }
}

@Composable
private fun SectionTitle(text: String, count: Int, late: Boolean, modifier: Modifier = Modifier) {
    val c = Hg.colors
    Row(modifier.fillMaxWidth().padding(start = 4.dp, top = 18.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (late) {
            Icon(HgIcons.Warning, null, Modifier.size(16.dp), tint = c.warn)
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = Hg.type.titleSmall, color = if (late) c.warn else c.text, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.width(8.dp))
        Text(formatNumber(count.toLong()), style = Hg.type.labelMedium, color = c.textTertiary)
    }
}

private fun headerText(res: Resources, dueNow: Int, thisWeek: Int, anyOpen: Boolean): String = buildString {
    append(
        when (dueNow) {
            0 -> res.getString(if (anyOpen) R.string.nothing_due_today else R.string.all_clear)
            else -> res.getQuantityString(R.plurals.tasks_to_do_today, dueNow, dueNow)
        },
    )
    if (thisWeek > 0) {
        append(" · ")
        append(res.getQuantityString(if (dueNow > 0) R.plurals.more_this_week else R.plurals.tasks_this_week, thisWeek, thisWeek))
    }
}

/** "Any day this week", "Next week", "Week of 4 Jan": the week a whole-week task is for. */
@Composable
private fun weekLabel(weeksFromNow: Long, deadline: LocalDate, today: LocalDate, firstDay: DayOfWeek): String = when (weeksFromNow) {
    0L -> stringResource(if (deadline == today) R.string.last_day_of_week else R.string.any_day_this_week)
    1L -> stringResource(R.string.next_week_label)
    -1L -> stringResource(R.string.last_week)
    else -> stringResource(R.string.week_of_x, formatDayMonth(weekStartOf(deadline, firstDay)))
}

/** One small fact under a task's title: when it's due, how it repeats, or its goal. */
private data class Meta(val text: String, val icon: ImageVector? = null, val dot: Color? = null, val warn: Boolean = false)

@Composable
private fun taskMeta(task: TaskItem, goal: Goal?, today: LocalDate, firstDay: DayOfWeek, showDate: Boolean): List<Meta> {
    val context = LocalContext.current
    return buildList {
        val deadline = task.deadline(firstDay)
        val weeks = task.weeksFromNow(today, firstDay)
        val late = deadline != null && deadline < today
        if (deadline != null && weeks != null) {
            add(Meta(weekLabel(weeks, deadline, today, firstDay), HgIcons.Event, warn = late))
        } else if (deadline != null) {
            if (showDate) {
                val day = when (deadline) {
                    today -> stringResource(R.string.today)
                    today.plusDays(1) -> stringResource(R.string.tomorrow)
                    today.minusDays(1) -> stringResource(R.string.yesterday)
                    else -> formatWeekdayDate(deadline)
                }
                add(Meta(day, HgIcons.Event, warn = late))
            }
            task.dueMinute?.let { add(Meta(minuteOfDayText(context, it), HgIcons.Bell, warn = late)) }
        }
        task.repeat?.shortText(resources(), firstDay)?.let { add(Meta(it, HgIcons.Repeat)) }
        goal?.let { add(Meta(it.displayName(), dot = GoalPalette.color(it.colorIndex))) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskRow(
    task: TaskItem,
    goal: Goal?,
    meta: List<Meta>,
    late: Boolean,
    canStart: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Hg.colors
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(1.dp, if (late) c.warn.copy(alpha = 0.3f) else c.hairline, shape)
            .clickable(onClick = onOpen)
            .padding(start = 4.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(48.dp)
                .toggleable(value = task.isDone, role = Role.Checkbox, onValueChange = { onToggle() })
                .semantics { contentDescription = task.title },
            contentAlignment = Alignment.Center,
        ) {
            val fill = goal?.let { GoalPalette.color(it.colorIndex) } ?: c.primary
            Box(
                Modifier
                    .size(26.dp)
                    .then(
                        if (task.isDone) {
                            Modifier.background(fill, CircleShape)
                        } else {
                            Modifier.border(2.dp, goal?.let { GoalPalette.ink(it.colorIndex, c) } ?: c.textTertiary, CircleShape)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (task.isDone) Icon(HgIcons.Check, null, Modifier.size(16.dp), tint = if (goal != null) OnGoalColor else c.onPrimary)
            }
        }
        Column(Modifier.weight(1f).padding(start = 2.dp, top = 8.dp, bottom = 8.dp)) {
            Text(
                task.title,
                style = Hg.type.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = if (task.isDone) c.textTertiary else c.text,
                textDecoration = if (task.isDone) TextDecoration.LineThrough else TextDecoration.None,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (meta.isNotEmpty()) {
                Gap(4.dp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    meta.forEach { MetaItem(it) }
                }
            }
        }
        if (goal != null && !task.isDone) {
            Spacer(Modifier.width(8.dp))
            HgIconButton(
                HgIcons.Play,
                stringResource(R.string.start_x, goal.name),
                onClick = onStart,
                size = 40.dp,
                iconSize = 16.dp,
                tint = GoalPalette.ink(goal.colorIndex, c),
                enabled = canStart,
            )
        }
    }
}

@Composable
private fun MetaItem(meta: Meta) {
    val c = Hg.colors
    val color = if (meta.warn) c.warn else c.textSecondary
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (meta.dot != null) {
            GoalDot(meta.dot, 8.dp)
            Spacer(Modifier.width(6.dp))
        }
        if (meta.icon != null) {
            Icon(meta.icon, null, Modifier.size(14.dp), tint = color)
            Spacer(Modifier.width(4.dp))
        }
        Text(meta.text, style = Hg.type.bodySmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun EmptyTasks(allDone: Boolean) {
    val c = Hg.colors
    Column(Modifier.fillMaxWidth().padding(top = 40.dp, bottom = 24.dp, start = 16.dp, end = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(88.dp).background(c.accent.copy(alpha = if (c.isDark) 0.12f else 0.14f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (allDone) HgIcons.Sparkles else HgIcons.Checklist, null, Modifier.size(38.dp), tint = c.accent)
        }
        Gap(18.dp)
        Text(stringResource(if (allDone) R.string.all_done else R.string.nothing_to_do_yet), style = Hg.type.titleMedium, color = c.text, textAlign = TextAlign.Center)
        Gap(8.dp)
        Text(
            if (allDone) {
                stringResource(R.string.all_done_text)
            } else {
                stringResource(R.string.no_tasks_text)
            },
            style = Hg.type.bodyMedium,
            color = c.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun repeatChoiceLabel(choice: RepeatChoice): String = stringResource(
    when (choice) {
        RepeatChoice.NEVER -> R.string.repeat_never
        RepeatChoice.DAY -> R.string.every_day
        RepeatChoice.DAYS -> R.string.pick_days
        RepeatChoice.WEEK -> R.string.every_week
        RepeatChoice.MONTH -> R.string.every_month
    },
)

private fun TaskItem.toDraft() =
    TaskDraft(title = title, dueEpochDay = dueEpochDay, dueMinute = dueMinute, goalId = goalId, wholeWeek = wholeWeek, repeat = repeat)

@Composable
private fun SheetLabel(text: String) {
    Text(
        text,
        style = Hg.type.labelLarge,
        color = Hg.colors.text,
        modifier = Modifier.padding(top = 22.dp, bottom = 10.dp).semantics { heading() },
    )
}

/**
 * Add or edit a task. Closing the sheet any way you like keeps what you typed: a task with a
 * title is saved.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskSheet(existing: TaskItem?, data: AppData, today: LocalDate, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val c = Hg.colors
    var draft by rememberSaveable(existing?.id, saver = TaskDraftSaver) { mutableStateOf(existing?.toDraft() ?: TaskDraft()) }
    var pickDate by rememberSaveable { mutableStateOf(false) }
    var pickTime by rememberSaveable { mutableStateOf(false) }
    val enableNotifications = rememberNotificationEnabler()
    val titleFocus = remember { FocusRequester() }
    val todayDay = today.toEpochDay()
    val firstDay = firstDayOf(data.settings)

    fun save() {
        if (existing == null) TaskActions.add(context, draft) else TaskActions.update(context, existing.id, draft)
    }
    fun close() {
        if (draft.isValid) save()
        onDismiss()
    }

    HgSheet(onDismiss = ::close) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Text(stringResource(if (existing == null) R.string.new_task else R.string.edit_task), style = Hg.type.titleMedium, color = c.text)
            Gap(18.dp)
            HgTextField(
                value = draft.title,
                onValueChange = { draft = draft.copy(title = it.take(200)) },
                label = stringResource(R.string.what_to_do),
                modifier = Modifier.focusRequester(titleFocus),
            )
            if (existing == null) LaunchedEffect(Unit) { runCatching { titleFocus.requestFocus() } }

            SheetLabel(stringResource(R.string.when_label))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val due = draft.dueEpochDay
                val weeks = draft.weeksFromNow(today, firstDay) // only for "any day of a week"
                val onADay = due != null && !draft.wholeWeek
                HgChip(stringResource(R.string.today), selected = onADay && due == todayDay, onClick = { draft = draft.onDay(today) })
                HgChip(stringResource(R.string.tomorrow), selected = onADay && due == todayDay + 1, onClick = { draft = draft.onDay(today.plusDays(1)) })
                HgChip(stringResource(R.string.this_week), selected = weeks == 0L, onClick = { draft = draft.thisWeek(today, firstDay) })
                val otherWeek = weeks != null && weeks != 0L
                val otherDay = onADay && due != todayDay && due != todayDay + 1
                HgChip(
                    when {
                        otherWeek -> weekLabel(weeks!!, draft.deadline(firstDay)!!, today, firstDay)
                        otherDay -> formatWeekdayDate(LocalDate.ofEpochDay(due!!))
                        else -> stringResource(R.string.pick_a_date)
                    },
                    selected = otherDay || otherWeek,
                    icon = HgIcons.Event,
                    onClick = { pickDate = true },
                )
                HgChip(stringResource(R.string.no_date), selected = due == null, onClick = { draft = draft.noDate() })
            }
            if (draft.dueEpochDay != null && !draft.wholeWeek) {
                Gap(12.dp)
                val minute = draft.dueMinute
                if (minute == null) {
                    LinkButton(stringResource(R.string.add_reminder_time), onClick = { pickTime = true })
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HgChip(
                            stringResource(R.string.reminder_at_x, minuteOfDayText(context, minute)),
                            selected = true,
                            icon = HgIcons.Bell,
                            onClick = { pickTime = true },
                        )
                        Spacer(Modifier.width(4.dp))
                        HgIconButton(
                            HgIcons.Close,
                            stringResource(R.string.remove_reminder),
                            onClick = { draft = draft.copy(dueMinute = null) },
                            style = IconButtonStyle.Plain,
                            size = 40.dp,
                            tint = c.textSecondary,
                        )
                    }
                }
            }

            SheetLabel(stringResource(R.string.repeat_label))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RepeatChoice.entries.forEach { choice ->
                    HgChip(
                        repeatChoiceLabel(choice),
                        selected = draft.repeatChoice == choice,
                        onClick = { draft = draft.repeating(choice, today, firstDay) },
                    )
                }
            }
            val rule = draft.repeat
            if (draft.repeatChoice == RepeatChoice.DAYS && rule != null) {
                Gap(12.dp)
                DaysPicker(rule.days, firstDay) { days -> draft = draft.withRepeatDays(days, today) }
            }
            draft.repeatSentence(resources(), firstDay)?.let { sentence ->
                Gap(12.dp)
                Row(verticalAlignment = Alignment.Top) {
                    Icon(HgIcons.Repeat, null, Modifier.padding(top = 2.dp).size(16.dp), tint = c.accent)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(if (draft.wholeWeek) R.string.repeat_moves_next_week else R.string.repeat_moves_next_date, sentence),
                        style = Hg.type.bodySmall,
                        color = c.textSecondary,
                    )
                }
            }

            if (data.goals.isNotEmpty()) {
                SheetLabel(stringResource(R.string.for_a_goal_optional))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HgChip(stringResource(R.string.no_goal), selected = draft.goalId == null, onClick = { draft = draft.copy(goalId = null) })
                    data.goals.forEach { g ->
                        HgChip(
                            g.displayName(),
                            selected = draft.goalId == g.id,
                            dot = GoalPalette.color(g.colorIndex),
                            onClick = { draft = draft.copy(goalId = g.id) },
                        )
                    }
                }
            }

            Gap(28.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (existing != null) {
                    HgButton(
                        stringResource(R.string.delete),
                        onClick = {
                            TaskActions.delete(context, existing.id)
                            onDismiss()
                        },
                        style = ButtonStyle.Danger,
                        icon = HgIcons.Delete,
                    )
                    Spacer(Modifier.width(10.dp))
                }
                HgButton(
                    stringResource(if (existing == null) R.string.add_task else R.string.save),
                    onClick = {
                        save()
                        onDismiss()
                    },
                    enabled = draft.isValid,
                    icon = if (existing == null) HgIcons.Add else HgIcons.Check,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    if (pickDate) {
        HgDatePickerDialog(
            initial = draft.dueEpochDay?.let(LocalDate::ofEpochDay) ?: today,
            selectable = { it >= today },
            onPick = { date ->
                draft = draft.onDay(date)
                pickDate = false
            },
            onDismiss = { pickDate = false },
        )
    }
    if (pickTime) {
        TimePickerDialog(
            minuteOfDay = draft.dueMinute ?: (18 * 60),
            title = stringResource(R.string.remind_me_at),
            onPick = { minute ->
                draft = draft.copy(dueMinute = minute)
                pickTime = false
                if (!PermissionState.read(context).notifications) enableNotifications()
            },
            onDismiss = { pickTime = false },
        )
    }
}
