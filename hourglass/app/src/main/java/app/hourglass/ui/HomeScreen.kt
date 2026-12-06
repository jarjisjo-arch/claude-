package app.hourglass.ui

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hourglass.Graph
import app.hourglass.data.ActiveSession
import app.hourglass.data.AppData
import app.hourglass.data.AppMode
import app.hourglass.data.FocusConfig
import app.hourglass.data.Goal
import app.hourglass.data.People
import app.hourglass.focus.PermissionState
import app.hourglass.logic.GoalProgress
import app.hourglass.logic.Pace
import app.hourglass.logic.PaceStatus
import app.hourglass.logic.Week
import app.hourglass.logic.WeekResult
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.formatClock
import app.hourglass.logic.formatDuration
import app.hourglass.logic.formatDurationRoundedUp
import app.hourglass.logic.msInWeek
import app.hourglass.logic.plural
import app.hourglass.logic.progressFor
import app.hourglass.logic.targetFor
import app.hourglass.logic.toDate
import app.hourglass.logic.weekOf
import app.hourglass.logic.weekResult
import app.hourglass.session.SessionController
import app.hourglass.ui.theme.ClockStyle
import app.hourglass.ui.theme.GoalPalette
import app.hourglass.ui.theme.OnGoalColor
import app.hourglass.ui.theme.StatusColors
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * The Goals tab. [requestedStart] is a goal whose start screen was asked for from outside (a
 * reminder's Start for a goal whose sessions start locked); [onRequestedStartShown] marks it handled.
 */
@Composable
fun HomeScreen(data: AppData, now: Long, nav: Nav, requestedStart: String? = null, onRequestedStartShown: () -> Unit = {}) {
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    val firstDay = firstDayOf(data.settings)
    val week = weekOf(now, firstDay, zone)
    val progress = data.goals.map { data.progressFor(it, now, firstDay, zone) }
    val saveProblem by Graph.repo.saveProblem.collectAsStateWithLifecycle()
    val loadProblem by Graph.repo.loadProblem.collectAsStateWithLifecycle()
    val resumeTick = rememberResumeTick()
    val perms = remember(resumeTick, data.active?.id) { PermissionState.read(context) }

    var startGoalId by rememberSaveable { mutableStateOf<String?>(null) }
    var logGoalId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(requestedStart) {
        if (requestedStart != null) {
            if (data.active == null) startGoalId = requestedStart
            onRequestedStartShown()
        }
    }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        SessionController.resync(context, reapplyFocus = false)
    }

    val active = data.active
    val activeGoal = data.goal(active?.goalId)

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "header") {
                Header(
                    week = week,
                    now = now,
                    doneMs = progress.sumOf { it.doneMs },
                    targetMs = progress.sumOf { it.target.targetMs },
                    onStats = { nav.review() },
                    onSettings = { nav.settings() },
                )
            }
            saveProblem?.let { problem ->
                item(key = "save-problem") {
                    Banner(
                        "Hourglass couldn't save your latest changes. $problem They're kept while the app is open.",
                        "Try again",
                        onAction = {
                            if (!Graph.repo.retrySave()) {
                                Toast.makeText(context, "Still couldn't save. $problem", Toast.LENGTH_LONG).show()
                            }
                        },
                    )
                }
            }
            loadProblem?.let { problem ->
                item(key = "load-problem") { Banner(problem, "OK", onAction = { Graph.repo.dismissLoadProblem() }) }
            }
            if (active != null && activeGoal != null) {
                item(key = "now") {
                    NowCard(
                        active = active,
                        goal = activeGoal,
                        progress = progress.first { it.goal.id == activeGoal.id },
                        now = now,
                        onOpen = { nav.session() },
                        onPause = { SessionController.pause(context) },
                        onResume = { SessionController.resume(context) },
                        onStop = { SessionController.stop(context, SessionController.StopReason.IN_APP) },
                    )
                }
            }
            if (data.goals.isEmpty()) {
                item(key = "empty") { EmptyState(onAdd = { nav.editGoal(null) }) }
            }
            items(progress.filter { it.goal.id != active?.goalId }, key = { it.goal.id }) { p ->
                GoalCard(
                    p = p,
                    canStart = active == null,
                    onStart = { startGoalId = p.goal.id },
                    onEdit = { nav.editGoal(p.goal.id) },
                    onLog = { logGoalId = p.goal.id },
                )
            }
            if (data.goals.isNotEmpty()) {
                item(key = "add") { AddGoalButton(onClick = { nav.editGoal(null) }) }
                item(key = "last-week") { LastWeekRow(data, week.prev(), now, onOpen = { nav.review(-1) }) }
            }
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
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !perms.notifications) {
                    askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                nav.session()
            },
        )
    }
    logGoalId?.let { id -> ManualLogDialog(data = data, initialGoalId = id, onDismiss = { logGoalId = null }) }
}

@Composable
private fun Header(week: Week, now: Long, doneMs: Long, targetMs: Long, onStats: () -> Unit, onSettings: () -> Unit) {
    val zone = week.zone
    val daysLeft = 7 - ChronoUnit.DAYS.between(week.startDate, toDate(now, zone)).toInt()
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("This week", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = onStats) { Icon(HgIcons.Chart, "Weekly review") }
            IconButton(onClick = onSettings) { Icon(HgIcons.Settings, "Settings") }
        }
        Text(
            "${formatRange(week.startDate, week.lastDate)} · " + if (daysLeft <= 1) "last day" else "${plural(daysLeft, "day")} left",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (targetMs > 0) {
            Gap(14.dp)
            ProgressTrack(doneMs.toFloat() / targetMs, MaterialTheme.colorScheme.primary, height = 8.dp)
            Gap(6.dp)
            Text(
                "${formatDuration(doneMs)} of ${formatDuration(targetMs)} done across your goals",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GoalCard(p: GoalProgress, canStart: Boolean, onStart: () -> Unit, onEdit: () -> Unit, onLog: () -> Unit) {
    val goal = p.goal
    val color = GoalPalette.color(goal.colorIndex)
    val targetMs = p.target.targetMs
    var menu by remember { mutableStateOf(false) }
    SoftCard(onClick = onEdit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(
                progress = p.doneMs.toFloat() / targetMs,
                color = color,
                modifier = Modifier.size(84.dp),
                stroke = 9.dp,
            ) {
                if (goal.emoji.isNotBlank()) {
                    Text(goal.emoji, fontSize = 30.sp)
                } else {
                    Text("${(p.doneMs * 100 / targetMs).coerceAtMost(999)}%", style = MaterialTheme.typography.titleMedium, color = color)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(goal.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (p.pace.status == PaceStatus.REACHED) {
                    Text("Done 🎉", style = MaterialTheme.typography.headlineSmall, color = StatusColors.good)
                    Text(
                        "${formatDuration(p.doneMs)} of ${formatDuration(targetMs)} this week",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(formatDuration(p.pace.remainingMs), style = MaterialTheme.typography.headlineSmall.merge(ClockStyle))
                    Text(
                        "left of ${formatDuration(targetMs)} this week",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(HgIcons.More, "More for ${goal.name}") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Edit goal") }, onClick = { menu = false; onEdit() })
                    DropdownMenuItem(text = { Text("Add time by hand") }, onClick = { menu = false; onLog() })
                }
            }
        }
        Gap(16.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            PaceText(p.pace, Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Button(
                onClick = onStart,
                enabled = canStart,
                colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = OnGoalColor),
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
            ) {
                Icon(HgIcons.Play, null, Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (p.pace.status == PaceStatus.REACHED) "Again" else "Start")
            }
        }
        p.lastNote?.next?.takeIf { it.isNotBlank() }?.let { next ->
            Gap(12.dp)
            Text(
                "Next: $next",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** One short, friendly line about pace. */
@Composable
private fun PaceText(pace: Pace, modifier: Modifier = Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val (text, color) = when {
        pace.status == PaceStatus.REACHED ->
            (if (pace.extraMs >= 60_000) "+${formatDuration(pace.extraMs)} extra" else "Goal reached") to StatusColors.good
        pace.daysLeft == 1 -> "Last day of the week" to muted
        pace.status == PaceStatus.BEHIND ->
            "Behind · ${formatDurationRoundedUp(pace.perDayMs)} a day to catch up" to StatusColors.warn
        pace.status == PaceStatus.AHEAD -> "Ahead of plan · nice" to StatusColors.good
        else -> "On track · ${formatDurationRoundedUp(pace.perDayMs)} a day" to muted
    }
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, modifier = modifier, maxLines = 2)
}

/** The running session, at the top of the home screen. Tap it for the full-screen timer. */
@Composable
private fun NowCard(
    active: ActiveSession,
    goal: Goal,
    progress: GoalProgress,
    now: Long,
    onOpen: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
) {
    val color = GoalPalette.color(goal.colorIndex)
    val remaining = progress.target.targetMs - progress.doneMs
    SoftCard(onClick = onOpen, color = color.copy(alpha = 0.16f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GoalAvatar(goal.emoji, goal.name, color, 40.dp)
            Spacer(Modifier.width(12.dp))
            Text(goal.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            SessionStatusChip(active, now, color)
        }
        Gap(14.dp)
        Text(
            if (remaining > 0) formatClock(remaining, roundUp = true) else "+" + formatClock(-remaining),
            style = MaterialTheme.typography.displayMedium.merge(ClockStyle),
        )
        Text(
            if (remaining > 0) "left this week" else "extra this week · goal reached 🎉",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Gap(12.dp)
        SessionLine(active, now, color)
        Gap(16.dp)
        if (active.isLocked(now)) {
            LockedNote(active, color)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (active.isRunning) {
                    OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f), border = BorderStroke(1.dp, color)) {
                        Icon(HgIcons.Pause, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pause")
                    }
                } else {
                    OutlinedButton(onClick = onResume, modifier = Modifier.weight(1f), border = BorderStroke(1.dp, color)) {
                        Icon(HgIcons.Play, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Resume")
                    }
                }
                Button(
                    onClick = onStop,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = OnGoalColor),
                ) {
                    Icon(HgIcons.Stop, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Stop")
                }
            }
        }
    }
}

/** "This session 0:25:13 of 1h · ends at 7:05 PM", with a thin bar when there's a plan. */
@Composable
fun SessionLine(active: ActiveSession, now: Long, color: Color, centered: Boolean = false) {
    val elapsed = active.elapsedMs(now)
    val planned = active.plannedMs
    val end = active.plannedEndAt()
    val align = if (centered) TextAlign.Center else TextAlign.Start
    Column(horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
        Text(
            "This session ${formatClock(elapsed)}" + (planned?.let { " of ${formatDuration(it)}" } ?: ""),
            style = MaterialTheme.typography.bodyLarge.merge(ClockStyle),
            textAlign = align,
        )
        if (planned != null) {
            Gap(8.dp)
            ProgressTrack(elapsed.toFloat() / planned, color, height = 6.dp, modifier = if (centered) Modifier.width(220.dp) else Modifier)
            if (end != null && !active.isLocked(now)) {
                Gap(6.dp)
                Text(
                    "Ends at ${timeOfDay(end)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = align,
                )
            }
        } else if (!active.isRunning) {
            Text("Paused", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "Focusing", "Paused" or, while Pause and Stop are switched off, "Locked". */
@Composable
fun SessionStatusChip(active: ActiveSession, now: Long, color: Color) {
    when {
        active.isLocked(now) -> StatusChip("Locked", color)
        active.isRunning -> StatusChip("Focusing", color)
        else -> StatusChip("Paused", MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** In place of Pause and Stop while a locked session's time isn't up. */
@Composable
fun LockedNote(active: ActiveSession, color: Color, modifier: Modifier = Modifier) {
    Surface(shape = MaterialTheme.shapes.large, color = color.copy(alpha = 0.14f), modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(HgIcons.Lock, null, Modifier.size(24.dp))
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    active.plannedEndAt()?.let { "Locked until ${timeOfDay(it)}" } ?: "Locked",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    "Pause and Stop come back when the time is up.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** What focus mode is doing, in one or two quiet lines, with a single "finish setup" link if needed. */
@Composable
fun FocusStatus(focus: FocusConfig, perms: PermissionState, running: Boolean, onSetup: () -> Unit) {
    if (!focus.isOn) return
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val needsSetup = (focus.blocksApps && !perms.appBlocking) || (focus.quiet && !perms.quietMode)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (focus.blocksApps && perms.appBlocking) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(HgIcons.Lock, null, Modifier.size(16.dp), tint = muted)
                Spacer(Modifier.width(6.dp))
                val what = if (focus.appMode == AppMode.BLOCK) {
                    "${plural(focus.blockedApps.size, "app")} blocked"
                } else {
                    "Only ${plural(focus.allowedApps.size, "chosen app")} open"
                }
                Text(if (running) what else "Apps unblocked during the break", style = MaterialTheme.typography.bodySmall, color = muted)
            }
        }
        if (focus.quiet && perms.quietMode) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(HgIcons.Quiet, null, Modifier.size(16.dp), tint = muted)
                Spacer(Modifier.width(6.dp))
                Text(
                    if (running) "Quiet mode: ${quietSummary(focus)}" else "Quiet mode off during the break",
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                )
            }
        }
        if (needsSetup) {
            TextButton(onClick = onSetup) { Text("Focus mode needs a one-time setup ›") }
        }
    }
}

fun quietSummary(focus: FocusConfig): String {
    fun who(p: People) = when (p) {
        People.EVERYONE -> "everyone"
        People.CONTACTS -> "contacts"
        People.FAVORITES -> "favorites"
        People.NOBODY -> "nobody"
    }
    return if (focus.calls == focus.messages) {
        "calls and texts from ${who(focus.calls)}"
    } else {
        "calls from ${who(focus.calls)}, texts from ${who(focus.messages)}"
    }
}

@Composable
private fun AddGoalButton(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = Color.Transparent,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(18.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(HgIcons.Add, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text("Add a goal", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun LastWeekRow(data: AppData, lastWeek: Week, now: Long, onOpen: () -> Unit) {
    val goals = data.goals.filter { it.createdAt < lastWeek.endMs }
    if (goals.isEmpty()) return
    val reached = goals.count {
        weekResult(data.msInWeek(it.id, lastWeek, now), it.targetFor(lastWeek), finished = true) == WeekResult.REACHED
    }
    SoftCard(onClick = onOpen, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Last week", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    if (reached == goals.size) "Every goal reached 🎉" else "$reached of ${goals.size} goals reached",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            Icon(HgIcons.ChevronRight, "See last week")
        }
    }
}

@Composable
private fun EmptyState(onAdd: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ProgressRing(progress = 0.35f, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(140.dp), stroke = 12.dp) {
            Icon(HgIcons.Hourglass, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Gap(24.dp)
        Text("Plan your week", style = MaterialTheme.typography.headlineSmall)
        Gap(8.dp)
        Text(
            "Pick something you want to learn or practice and how much time a week to give it. " +
                "Press Start when you begin, and Hourglass counts down what's left.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Gap(24.dp)
        Button(onClick = onAdd, contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp)) {
            Icon(HgIcons.Add, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Add your first goal")
        }
    }
}
