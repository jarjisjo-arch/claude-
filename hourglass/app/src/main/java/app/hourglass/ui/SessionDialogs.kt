package app.hourglass.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import app.hourglass.R
import app.hourglass.data.AppData
import app.hourglass.data.Goal
import app.hourglass.data.Session
import app.hourglass.focus.PermissionState
import app.hourglass.logic.MINUTE
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.formatDuration
import app.hourglass.logic.lastNoteFor
import app.hourglass.logic.progressFor
import app.hourglass.logic.toDate
import app.hourglass.session.SessionController
import app.hourglass.ui.theme.GoalPalette
import app.hourglass.ui.theme.Hg
import java.time.LocalDate
import java.time.ZoneId

private val quickLengths = listOf(15, 25, 45, 60, 90)

/**
 * "Start <goal>": pick an exact number of minutes (or no limit), then start. For a goal with focus
 * mode the session can also be locked (no pausing or stopping until the time is up), which asks
 * once more before starting.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StartSessionSheet(
    goal: Goal,
    data: AppData,
    now: Long,
    perms: PermissionState,
    onDismiss: () -> Unit,
    onSetup: () -> Unit,
    onStart: (plannedMs: Long?, locked: Boolean) -> Unit,
) {
    val c = Hg.colors
    val last = data.settings.lastPlannedMinutes
    val canLock = goal.focus.isOn
    // A locked session needs a time limit, so the two exclude each other.
    var locked by rememberSaveable { mutableStateOf(canLock && goal.focus.lockSessions) }
    var minutes by rememberSaveable { mutableIntStateOf(last ?: 45) }
    var noLimit by rememberSaveable { mutableStateOf(last == null && !locked) }
    var confirmLock by rememberSaveable { mutableStateOf(false) }
    val plannedMs = minutes.coerceAtLeast(1) * MINUTE
    val color = GoalPalette.color(goal.colorIndex)
    val progress = data.progressFor(goal, now, firstDayOf(data.settings), ZoneId.systemDefault())

    HgSheet(onDismiss = onDismiss) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GoalTile(goal.emoji, goal.name, color, size = 54.dp)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(goal.name, style = Hg.type.titleMedium, color = c.text)
                    Gap(2.dp)
                    Text(
                        if (progress.pace.remainingMs > 0) {
                            stringResource(R.string.x_left_this_week, formatDuration(progress.pace.remainingMs))
                        } else {
                            stringResource(R.string.week_goal_done_extra)
                        },
                        style = Hg.type.bodyMedium,
                        color = c.textSecondary,
                    )
                }
            }
            data.lastNoteFor(goal.id)?.let { note ->
                Gap(18.dp)
                HgCard(
                    color = color.copy(alpha = if (c.isDark) 0.10f else 0.14f),
                    border = color.copy(alpha = 0.28f),
                    shape = RoundedCornerShape(22.dp),
                    padding = PaddingValues(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(HgIcons.Note, null, Modifier.size(14.dp), tint = c.textSecondary)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.last_time_x, formatWeekdayDate(toDate(note.end, ZoneId.systemDefault()))),
                            style = Hg.type.bodySmall,
                            color = c.textSecondary,
                        )
                    }
                    if (note.did.isNotBlank()) {
                        Gap(6.dp)
                        Text(note.did, style = Hg.type.bodyMedium, color = c.text)
                    }
                    if (note.next.isNotBlank()) {
                        Gap(6.dp)
                        Text(stringResource(R.string.next_step, note.next), style = Hg.type.labelLarge, color = c.text)
                    }
                }
            }

            Gap(24.dp)
            Text(stringResource(R.string.how_long_q), style = Hg.type.titleSmall, color = c.text)
            Gap(14.dp)
            if (noLimit) {
                HgCard(color = c.raised, border = null, shape = RoundedCornerShape(24.dp), padding = PaddingValues(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(HgIcons.Timer, null, Modifier.size(22.dp), tint = c.accent)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.no_limit_text), style = Hg.type.bodyLarge, color = c.text)
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                    HgIconButton(HgIcons.Remove, stringResource(R.string.five_minutes_less), { minutes = (minutes - 5).coerceAtLeast(1) }, size = 52.dp)
                    Spacer(Modifier.width(16.dp))
                    NumberField(
                        value = minutes,
                        onValueChange = { minutes = it },
                        label = stringResource(R.string.minutes_label),
                        max = 600,
                        modifier = Modifier.width(140.dp),
                        big = true,
                    )
                    Spacer(Modifier.width(16.dp))
                    HgIconButton(HgIcons.Add, stringResource(R.string.five_minutes_more), { minutes = (minutes + 5).coerceAtMost(600) }, size = 52.dp)
                }
            }
            Gap(16.dp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                quickLengths.forEach { m ->
                    HgChip(
                        formatDuration(m * MINUTE),
                        selected = !noLimit && minutes == m,
                        onClick = {
                            noLimit = false
                            minutes = m
                        },
                    )
                }
                HgChip(
                    stringResource(R.string.no_limit),
                    selected = noLimit,
                    icon = HgIcons.Timer,
                    onClick = {
                        noLimit = !noLimit
                        if (noLimit) locked = false
                    },
                )
            }
            if (canLock) {
                Gap(20.dp)
                FocusStatus(goal.focus, perms, running = true, onSetup = onSetup, centered = false)
                Gap(12.dp)
                HgCard(
                    color = if (locked) c.accent.copy(alpha = if (c.isDark) 0.12f else 0.10f) else c.raised,
                    border = if (locked) c.accent.copy(alpha = 0.35f) else null,
                    shape = RoundedCornerShape(22.dp),
                    padding = PaddingValues(0.dp),
                ) {
                    SwitchRow(
                        title = stringResource(R.string.lock_until_time_up),
                        subtitle = if (locked) {
                            stringResource(R.string.no_pausing_before, timeOfDay(now + plannedMs))
                        } else {
                            stringResource(R.string.no_pausing_early)
                        },
                        checked = locked,
                        icon = HgIcons.Lock,
                        onChange = { on ->
                            locked = on
                            if (on) noLimit = false
                        },
                    )
                }
            }
            Gap(24.dp)
            HgButton(
                when {
                    noLimit -> stringResource(R.string.start)
                    locked -> stringResource(R.string.start_locked_x, formatDuration(plannedMs))
                    else -> stringResource(R.string.start_x, formatDuration(plannedMs))
                },
                onClick = { if (locked) confirmLock = true else onStart(if (noLimit) null else plannedMs, false) },
                style = ButtonStyle.Goal,
                goalColor = color,
                icon = if (locked) HgIcons.Lock else HgIcons.Play,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (confirmLock) {
        // Asked once more because, once started, a locked session can't be undone.
        HgDialog(
            onDismiss = { confirmLock = false },
            icon = HgIcons.Lock,
            title = stringResource(R.string.lock_x_of_y_q, formatDuration(plannedMs), goal.name),
            confirmLabel = stringResource(R.string.start_locked),
            onConfirm = {
                confirmLock = false
                onStart(plannedMs, true)
            },
            text = {
                Text(
                    stringResource(lockedWhat(goal), timeOfDay(System.currentTimeMillis() + plannedMs)),
                    style = Hg.type.bodyMedium,
                )
            },
        )
    }
}

/** "Until 18:40 you can't pause or stop this session, and …" for what the goal's focus mode does. */
private fun lockedWhat(goal: Goal): Int {
    val focus = goal.focus
    return when {
        focus.blocksApps && focus.quiet -> R.string.lock_text_apps_quiet
        focus.blocksApps -> R.string.lock_text_apps
        else -> R.string.lock_text_quiet
    }
}

/**
 * "What did you do? What's next?" after a session (or for a past one). Tapping outside doesn't
 * close it, and going back keeps what was typed.
 */
@Composable
fun NoteDialog(
    session: Session,
    goal: Goal?,
    weekDoneMs: Long?,
    weekTargetMs: Long?,
    justFinished: Boolean,
    onSave: (did: String, next: String) -> Unit,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
) {
    var did by rememberSaveable(session.id) { mutableStateOf(session.did) }
    var next by rememberSaveable(session.id) { mutableStateOf(session.next) }
    var confirmDelete by rememberSaveable(session.id) { mutableStateOf(false) }
    val goalName = goal?.name ?: stringResource(R.string.this_goal)
    val typedSomething = did != session.did || next != session.next

    if (confirmDelete) {
        HgDialog(
            onDismiss = { confirmDelete = false },
            title = stringResource(R.string.delete_this_session_q),
            confirmLabel = stringResource(R.string.delete),
            onConfirm = onDelete,
            dismissLabel = stringResource(R.string.keep_it),
            icon = HgIcons.Delete,
            danger = true,
            text = { Text(stringResource(R.string.taken_off_x, formatDuration(session.totalMs), goalName), style = Hg.type.bodyMedium) },
        )
        return
    }

    HgDialog(
        onDismiss = { if (typedSomething) onSave(did, next) else onDismiss() },
        properties = DialogProperties(dismissOnClickOutside = false),
        icon = if (justFinished) HgIcons.Sparkles else HgIcons.Note,
        title = if (justFinished) stringResource(R.string.nice_work_x, formatDuration(session.totalMs)) else stringResource(R.string.session_notes),
        confirmLabel = stringResource(R.string.save),
        onConfirm = { onSave(did, next) },
        dismissLabel = stringResource(if (justFinished) R.string.skip else R.string.cancel),
        onDismissButton = onDismiss,
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (weekDoneMs != null && weekTargetMs != null) {
                    Text(
                        stringResource(R.string.x_this_week_y_of_z, goalName, formatDuration(weekDoneMs), formatDuration(weekTargetMs)),
                        style = Hg.type.bodyMedium,
                        color = Hg.colors.textSecondary,
                    )
                    Gap(14.dp)
                }
                HgTextField(value = did, onValueChange = { did = it.take(500) }, label = stringResource(R.string.what_did_you_do))
                Gap(10.dp)
                HgTextField(
                    value = next,
                    onValueChange = { next = it.take(300) },
                    label = stringResource(R.string.whats_next),
                    supportingText = stringResource(R.string.shown_next_time_x, goalName),
                )
                Gap(6.dp)
                LinkButton(
                    stringResource(if (justFinished) R.string.started_by_mistake else R.string.delete_this_session),
                    onClick = { confirmDelete = true },
                    // Line the words up with the boxes above; the touch area keeps its padding.
                    modifier = Modifier.offset(x = (-8).dp),
                    color = Hg.colors.danger,
                )
            }
        },
    )
}

/** Time done without the timer, typed exactly in hours and minutes. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ManualLogDialog(data: AppData, initialGoalId: String? = null, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val c = Hg.colors
    val today = LocalDate.now()
    var goalId by rememberSaveable { mutableStateOf(initialGoalId ?: data.goals.firstOrNull()?.id) }
    var minutes by rememberSaveable { mutableIntStateOf(60) }
    var dateEpochDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var did by rememberSaveable { mutableStateOf("") }
    var pickDate by rememberSaveable { mutableStateOf(false) }
    val date = LocalDate.ofEpochDay(dateEpochDay)

    if (pickDate) {
        HgDatePickerDialog(
            initial = date,
            selectable = { it <= today },
            selectableYear = { it <= today.year },
            onPick = {
                dateEpochDay = it.toEpochDay()
                pickDate = false
            },
            onDismiss = { pickDate = false },
        )
        return
    }

    HgDialog(
        onDismiss = onDismiss,
        properties = DialogProperties(dismissOnClickOutside = false),
        icon = HgIcons.Clock,
        title = stringResource(R.string.add_time_by_hand),
        confirmLabel = stringResource(R.string.add_x, formatDuration(minutes * MINUTE)),
        confirmEnabled = goalId != null && minutes > 0,
        onConfirm = {
            goalId?.let { SessionController.logManual(context, it, date, minutes * MINUTE, did) }
            onDismiss()
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (data.goals.size > 1) {
                    Text(stringResource(R.string.goal_label), style = Hg.type.labelLarge, color = c.text)
                    Gap(8.dp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        data.goals.forEach { g ->
                            HgChip(g.displayName(), selected = goalId == g.id, onClick = { goalId = g.id }, dot = GoalPalette.color(g.colorIndex))
                        }
                    }
                    Gap(16.dp)
                } else {
                    data.goal(goalId)?.let {
                        Text(it.displayName(), style = Hg.type.titleSmall, color = c.text)
                        Gap(14.dp)
                    }
                }
                Text(stringResource(R.string.how_long), style = Hg.type.labelLarge, color = c.text)
                Gap(8.dp)
                DurationFields(totalMinutes = minutes, onChange = { minutes = it }, maxHours = 16)
                Gap(16.dp)
                Text(stringResource(R.string.when_label), style = Hg.type.labelLarge, color = c.text)
                Gap(8.dp)
                HgChip(
                    when (date) {
                        today -> stringResource(R.string.today)
                        today.minusDays(1) -> stringResource(R.string.yesterday)
                        else -> formatWeekdayDate(date)
                    },
                    selected = false,
                    icon = HgIcons.Event,
                    onClick = { pickDate = true },
                )
                Gap(16.dp)
                HgTextField(value = did, onValueChange = { did = it.take(500) }, label = stringResource(R.string.what_did_you_do_optional))
            }
        },
    )
}
