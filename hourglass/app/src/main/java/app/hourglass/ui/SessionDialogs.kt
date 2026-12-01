package app.hourglass.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.hourglass.data.AppData
import app.hourglass.data.Goal
import app.hourglass.data.Session
import app.hourglass.focus.PermissionState
import app.hourglass.logic.HOUR
import app.hourglass.logic.MINUTE
import app.hourglass.logic.formatDuration
import app.hourglass.logic.lastNoteFor
import app.hourglass.logic.toDate
import app.hourglass.session.SessionController
import app.hourglass.ui.theme.GoalPalette
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

private val sessionLengths: List<Int?> = listOf(25, 45, 60, 90, 120, null)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StartSessionSheet(
    goal: Goal,
    data: AppData,
    perms: PermissionState,
    onDismiss: () -> Unit,
    onSetup: () -> Unit,
    onStart: (plannedMs: Long?) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var minutes by remember { mutableStateOf(data.settings.lastPlannedMinutes) }
    val color = GoalPalette.color(goal.colorIndex)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GoalDot(color, 14.dp)
                Spacer(Modifier.width(10.dp))
                Text("Start ${goal.name}", style = MaterialTheme.typography.headlineSmall)
            }
            data.lastNoteFor(goal.id)?.let { last ->
                Gap(16.dp)
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = color.copy(alpha = 0.10f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            "Last time · ${formatWeekdayDate(toDate(last.end, ZoneId.systemDefault()))}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (last.did.isNotBlank()) {
                            Gap(4.dp)
                            Text(last.did, style = MaterialTheme.typography.bodyMedium)
                        }
                        if (last.next.isNotBlank()) {
                            Gap(6.dp)
                            Text("Next: ${last.next}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
            Gap(20.dp)
            Text("How long is this session?", style = MaterialTheme.typography.titleSmall)
            Gap(8.dp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                sessionLengths.forEach { m ->
                    FilterChip(
                        selected = minutes == m,
                        onClick = { minutes = m },
                        label = { Text(m?.let { formatDuration(it * MINUTE) } ?: "No limit") },
                    )
                }
            }
            Text(
                if (minutes == null) "The timer runs until you stop it."
                else "Hourglass lets you know when the time is up. You can stop earlier.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Gap(12.dp)
            Text("Focus mode", style = MaterialTheme.typography.titleSmall)
            if (goal.focus.isOn) {
                FocusStatus(goal.focus, perms, running = true, onSetup = onSetup)
            } else {
                Gap(4.dp)
                Text(
                    "Off for this goal. To block apps or silence calls during sessions, edit the goal.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Gap(24.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Spacer(Modifier.weight(1f))
                Button(onClick = { onStart(minutes?.let { it * MINUTE }) }) {
                    Icon(HgIcons.Play, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Start")
                }
            }
        }
    }
}

/** "What did you do? What's next?" — shown when a session ends, or when tapping a past session. */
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
    var did by remember(session.id) { mutableStateOf(session.did) }
    var next by remember(session.id) { mutableStateOf(session.next) }
    var confirmDelete by remember(session.id) { mutableStateOf(false) }
    val goalName = goal?.name ?: "this goal"

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this session?") },
            text = { Text("${formatDuration(session.totalMs)} will be removed from $goalName.") },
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
        onDismissRequest = onDismiss,
        title = {
            Text(if (justFinished) "Nice work: ${formatDuration(session.totalMs)}" else "Session notes")
        },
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

/** For time done without the timer ("I practiced for an hour this morning"). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ManualLogDialog(data: AppData, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val today = LocalDate.now()
    var goalId by remember { mutableStateOf(data.goals.firstOrNull()?.id) }
    var durationMs by remember { mutableLongStateOf(HOUR) }
    var date by remember { mutableStateOf(today) }
    var did by remember { mutableStateOf("") }
    var pickDate by remember { mutableStateOf(false) }

    if (pickDate) {
        val utcToday = today.toEpochDay() * 86_400_000L
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date.toEpochDay() * 86_400_000L,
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
                        date = java.time.Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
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
        title = { Text("Log time") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Goal", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    data.goals.forEach { g ->
                        FilterChip(
                            selected = goalId == g.id,
                            onClick = { goalId = g.id },
                            label = { Text(g.name) },
                            leadingIcon = { GoalDot(GoalPalette.color(g.colorIndex), 10.dp) },
                        )
                    }
                }
                Gap(12.dp)
                Text("How long", style = MaterialTheme.typography.titleSmall)
                Gap(4.dp)
                Stepper(
                    value = formatDuration(durationMs),
                    onMinus = { durationMs = (durationMs - 15 * MINUTE).coerceAtLeast(15 * MINUTE) },
                    onPlus = { durationMs = (durationMs + 15 * MINUTE).coerceAtMost(16 * HOUR) },
                    minusEnabled = durationMs > 15 * MINUTE,
                    plusEnabled = durationMs < 16 * HOUR,
                )
                Gap(12.dp)
                Text("When", style = MaterialTheme.typography.titleSmall)
                Gap(4.dp)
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
                enabled = goalId != null,
                onClick = {
                    goalId?.let { SessionController.logManual(context, it, date, durationMs, did) }
                    onDismiss()
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
