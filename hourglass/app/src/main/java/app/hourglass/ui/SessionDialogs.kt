package app.hourglass.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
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
import app.hourglass.ui.theme.OnGoalColor
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

private val quickLengths = listOf(15, 25, 45, 60, 90)

/**
 * "Start <goal>": pick an exact number of minutes (or no limit), then start. For a goal with focus
 * mode the session can also be locked (no pausing or stopping until the time is up), which asks
 * once more before starting.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GoalAvatar(goal.emoji, goal.name, color, 48.dp)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(goal.name, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        if (progress.pace.remainingMs > 0) "${formatDuration(progress.pace.remainingMs)} left this week"
                        else "This week's goal is done. Extra time counts too.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            data.lastNoteFor(goal.id)?.let { note ->
                Gap(16.dp)
                Surface(shape = MaterialTheme.shapes.medium, color = color.copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            "Last time · ${formatWeekdayDate(toDate(note.end, ZoneId.systemDefault()))}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (note.did.isNotBlank()) {
                            Gap(4.dp)
                            Text(note.did, style = MaterialTheme.typography.bodyMedium)
                        }
                        if (note.next.isNotBlank()) {
                            Gap(6.dp)
                            Text("Next: ${note.next}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            Gap(24.dp)
            Text("How long?", style = MaterialTheme.typography.titleMedium)
            Gap(12.dp)
            if (noLimit) {
                Text(
                    "No limit: the timer runs until you stop it.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                    FilledTonalIconButton(onClick = { minutes = (minutes - 5).coerceAtLeast(1) }, modifier = Modifier.size(52.dp)) {
                        Icon(HgIcons.Remove, "5 minutes less")
                    }
                    Spacer(Modifier.width(16.dp))
                    NumberField(
                        value = minutes,
                        onValueChange = { minutes = it },
                        label = "minutes",
                        max = 600,
                        modifier = Modifier.width(132.dp),
                    )
                    Spacer(Modifier.width(16.dp))
                    FilledTonalIconButton(onClick = { minutes = (minutes + 5).coerceAtMost(600) }, modifier = Modifier.size(52.dp)) {
                        Icon(HgIcons.Add, "5 minutes more")
                    }
                }
            }
            Gap(12.dp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                quickLengths.forEach { m ->
                    FilterChip(
                        selected = !noLimit && minutes == m,
                        onClick = {
                            noLimit = false
                            minutes = m
                        },
                        label = { Text(formatDuration(m * MINUTE)) },
                    )
                }
                FilterChip(
                    selected = noLimit,
                    onClick = {
                        noLimit = !noLimit
                        if (noLimit) locked = false
                    },
                    label = { Text("No limit") },
                )
            }
            if (canLock) {
                Gap(12.dp)
                FocusStatus(goal.focus, perms, running = true, onSetup = onSetup)
                Gap(8.dp)
                SwitchRow(
                    title = "Lock until the time is up",
                    subtitle = if (locked) {
                        "No pausing or stopping before ${timeOfDay(now + plannedMs)}"
                    } else {
                        "No pausing or stopping early, so blocked apps stay blocked"
                    },
                    checked = locked,
                    onChange = { on ->
                        locked = on
                        if (on) noLimit = false
                    },
                )
            }
            Gap(20.dp)
            Button(
                onClick = { if (locked) confirmLock = true else onStart(if (noLimit) null else plannedMs, false) },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = OnGoalColor),
            ) {
                Icon(if (locked) HgIcons.Lock else HgIcons.Play, null, Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    when {
                        noLimit -> "Start"
                        locked -> "Start locked · ${formatDuration(plannedMs)}"
                        else -> "Start ${formatDuration(plannedMs)}"
                    },
                )
            }
        }
    }

    if (confirmLock) {
        // Asked once more because, once started, a locked session can't be undone.
        AlertDialog(
            onDismissRequest = { confirmLock = false },
            icon = { Icon(HgIcons.Lock, null) },
            title = { Text("Lock ${formatDuration(plannedMs)} of ${goal.name}?") },
            text = {
                Text(
                    "Until ${timeOfDay(System.currentTimeMillis() + plannedMs)} you can't pause or stop this session, " +
                        "and ${lockedWhat(goal)} Phone calls still work.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmLock = false
                    onStart(plannedMs, true)
                }) { Text("Start locked") }
            },
            dismissButton = { TextButton(onClick = { confirmLock = false }) { Text("Cancel") } },
        )
    }
}

/** The end of "… you can't pause or stop this session, and …" for what the goal's focus mode does. */
private fun lockedWhat(goal: Goal): String {
    val focus = goal.focus
    return when {
        focus.blocksApps && focus.quiet -> "blocked apps stay blocked and quiet mode stays on."
        focus.blocksApps -> "blocked apps stay blocked."
        else -> "quiet mode stays on."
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
    val goalName = goal?.name ?: "this goal"
    val typedSomething = did != session.did || next != session.next

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this session?") },
            text = { Text("${formatDuration(session.totalMs)} will be taken off $goalName.") },
            confirmButton = {
                TextButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Keep it") } },
        )
        return
    }

    AlertDialog(
        onDismissRequest = { if (typedSomething) onSave(did, next) else onDismiss() },
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(if (justFinished) "Nice work: ${formatDuration(session.totalMs)}" else "Session notes") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (weekDoneMs != null && weekTargetMs != null) {
                    Text(
                        "$goalName this week: ${formatDuration(weekDoneMs)} of ${formatDuration(weekTargetMs)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Gap(12.dp)
                }
                OutlinedTextField(
                    value = did,
                    onValueChange = { did = it.take(500) },
                    label = { Text("What did you do?") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                Gap(8.dp)
                OutlinedTextField(
                    value = next,
                    onValueChange = { next = it.take(300) },
                    label = { Text("What's next?") },
                    supportingText = { Text("Shown next time you start $goalName") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                TextButton(
                    onClick = { confirmDelete = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(if (justFinished) "Started by mistake? Delete it" else "Delete this session") }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(did, next) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (justFinished) "Skip" else "Cancel") } },
    )
}

/** Time done without the timer, typed exactly in hours and minutes. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ManualLogDialog(data: AppData, initialGoalId: String? = null, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val today = LocalDate.now()
    var goalId by rememberSaveable { mutableStateOf(initialGoalId ?: data.goals.firstOrNull()?.id) }
    var minutes by rememberSaveable { mutableIntStateOf(60) }
    var dateEpochDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var did by rememberSaveable { mutableStateOf("") }
    var pickDate by rememberSaveable { mutableStateOf(false) }
    val date = LocalDate.ofEpochDay(dateEpochDay)

    if (pickDate) {
        val utcToday = today.toEpochDay() * 86_400_000L
        val state = rememberDatePickerState(
            initialSelectedDateMillis = dateEpochDay * 86_400_000L,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= utcToday
                override fun isSelectableYear(year: Int) = year <= today.year
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        dateEpochDay = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
                    }
                    pickDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } },
        ) { DatePicker(state = state) }
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text("Add time by hand") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (data.goals.size > 1) {
                    Text("Goal", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        data.goals.forEach { g ->
                            FilterChip(
                                selected = goalId == g.id,
                                onClick = { goalId = g.id },
                                label = { Text(g.displayName()) },
                            )
                        }
                    }
                    Gap(12.dp)
                } else {
                    data.goal(goalId)?.let {
                        Text(it.displayName(), style = MaterialTheme.typography.titleMedium)
                        Gap(12.dp)
                    }
                }
                Text("How long", style = MaterialTheme.typography.titleSmall)
                Gap(6.dp)
                DurationFields(totalMinutes = minutes, onChange = { minutes = it }, maxHours = 16)
                Gap(12.dp)
                Text("When", style = MaterialTheme.typography.titleSmall)
                Gap(6.dp)
                OutlinedButton(onClick = { pickDate = true }) {
                    Text(
                        when (date) {
                            today -> "Today"
                            today.minusDays(1) -> "Yesterday"
                            else -> formatWeekdayDate(date)
                        },
                    )
                }
                Gap(12.dp)
                OutlinedTextField(
                    value = did,
                    onValueChange = { did = it.take(500) },
                    label = { Text("What did you do? (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = goalId != null && minutes > 0,
                onClick = {
                    goalId?.let { SessionController.logManual(context, it, date, minutes * MINUTE, did) }
                    onDismiss()
                },
            ) { Text("Add ${formatDuration(minutes * MINUTE)}") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
