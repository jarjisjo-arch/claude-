package app.hourglass.ui

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hourglass.Graph
import app.hourglass.data.ActiveSession
import app.hourglass.data.AppData
import app.hourglass.data.AppMode
import app.hourglass.data.FocusConfig
import app.hourglass.data.Goal
import app.hourglass.focus.PermissionState
import app.hourglass.logic.GoalProgress
import app.hourglass.logic.Pace
import app.hourglass.logic.PaceStatus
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
import app.hourglass.ui.theme.GoalPalette
import app.hourglass.ui.theme.StatusColors
import java.time.ZoneId
import java.time.temporal.ChronoUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(data: AppData, now: Long, nav: Nav) {
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    val firstDay = firstDayOf(data.settings)
    val week = weekOf(now, firstDay, zone)
    val progress = data.goals.map { data.progressFor(it, now, firstDay, zone) }
    val resumeTick = rememberResumeTick()
    val perms = remember(resumeTick, data.active?.id) { PermissionState.read(context) }

    var startFor by remember { mutableStateOf<Goal?>(null) }
    var showLog by remember { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        SessionController.resync(context, reapplyFocus = false)
    }
    val enableNotifications = rememberNotificationEnabler()

    val saveProblem by Graph.repo.saveProblem.collectAsStateWithLifecycle()
    val loadProblem by Graph.repo.loadProblem.collectAsStateWithLifecycle()

    val active = data.active
    val activeGoal = data.goal(active?.goalId)
    val needsFocusSetup = data.goals.any {
        (it.focus.blocksApps && !perms.appBlocking) || (it.focus.quiet && !perms.quietMode)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Hourglass") },
                actions = {
                    IconButton(onClick = { nav.review() }) { Icon(HgIcons.Chart, "Weekly review") }
                    IconButton(onClick = { nav.settings() }) { Icon(HgIcons.Settings, "Settings") }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { nav.editGoal(null) },
                icon = { Icon(HgIcons.Add, null) },
                text = { Text("New goal") },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "week") {
                val daysLeft = 7 - ChronoUnit.DAYS.between(week.startDate, toDate(now, zone)).toInt()
                Column {
                    Text("This week", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "${formatRange(week.startDate, week.lastDate)} · " +
                            if (daysLeft == 1) "last day" else "${plural(daysLeft, "day")} left",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            saveProblem?.let { problem ->
                item(key = "save-problem") {
                    Banner(
                        "Hourglass couldn't save your latest changes. $problem They're kept while the app is open.",
                        "Try again",
                        onAction = {
                            if (!Graph.repo.retrySave()) {
                                Toast.makeText(context, "Still couldn't save. Free up some storage and try again.", Toast.LENGTH_LONG).show()
                            }
                        },
                    )
                }
            }
            loadProblem?.let { problem ->
                item(key = "load-problem") {
                    Banner(problem, "OK", onAction = { Graph.repo.dismissLoadProblem() })
                }
            }
            if (!perms.notifications && data.goals.isNotEmpty()) {
                item(key = "notif") {
                    Banner(
                        "Turn on notifications to see your timer and reminders when you leave the app.",
                        "Turn on",
                        onAction = enableNotifications,
                    )
                }
            }
            if (needsFocusSetup) {
                item(key = "focus") {
                    Banner("Focus mode needs a one-time setup before it can block apps or silence calls.", "Set up", { nav.focusSetup() })
                }
            }
            if (active != null && activeGoal != null) {
                item(key = "active") {
                    ActiveSessionCard(
                        active = active,
                        goal = activeGoal,
                        progress = progress.first { it.goal.id == activeGoal.id },
                        now = now,
                        perms = perms,
                        onPause = { SessionController.pause(context) },
                        onResume = { SessionController.resume(context) },
                        onStop = { SessionController.stop(context, SessionController.StopReason.IN_APP) },
                        onSetup = { nav.focusSetup() },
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
                    onStart = { startFor = p.goal },
                    onOpen = { nav.editGoal(p.goal.id) },
                )
            }
            if (data.goals.isNotEmpty()) {
                item(key = "lastweek") { LastWeekRow(data, week.prev(), now, onOpen = { nav.review(-1) }) }
                item(key = "log") {
                    TextButton(onClick = { showLog = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(HgIcons.Timer, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Log time you did without the timer")
                    }
                }
            }
        }
    }

    startFor?.let { goal ->
        StartSessionSheet(
            goal = goal,
            data = data,
            perms = perms,
            onDismiss = { startFor = null },
            onSetup = {
                startFor = null
                nav.focusSetup()
            },
            onStart = { plannedMs ->
                startFor = null
                SessionController.start(context, goal.id, plannedMs)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !perms.notifications) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
        )
    }
    if (showLog) ManualLogDialog(data = data, onDismiss = { showLog = false })
}

@Composable
private fun ActiveSessionCard(
    active: ActiveSession,
    goal: Goal,
    progress: GoalProgress,
    now: Long,
    perms: PermissionState,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onSetup: () -> Unit,
) {
    val color = GoalPalette.color(goal.colorIndex)
    val remaining = progress.target.targetMs - progress.doneMs
    Card(colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.13f))) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GoalDot(color)
                Spacer(Modifier.width(8.dp))
                Text(
                    goal.name,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (active.isRunning) StatusChip("Focusing", color) else StatusChip("Paused", MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Gap(10.dp)
            val clockStyle = MaterialTheme.typography.displayMedium.merge(TextStyle(fontFeatureSettings = "tnum"))
            if (remaining > 0) {
                Text(formatClock(remaining, roundUp = true), style = clockStyle, fontWeight = FontWeight.Medium)
                Text(
                    "left this week, of your ${formatDuration(progress.target.targetMs)} goal",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text("+" + formatClock(-remaining), style = clockStyle, fontWeight = FontWeight.Medium)
                Text(
                    "Weekly goal reached 🎉 This is extra time.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Gap(16.dp)
            val elapsed = active.elapsedMs(now)
            val planned = active.plannedMs
            if (planned != null) {
                ProgressTrack(elapsed.toFloat() / planned, color, height = 6.dp)
                Gap(6.dp)
                val end = active.plannedEndAt()
                Text(
                    "This session: ${formatClock(elapsed)} of ${formatDuration(planned)}" +
                        (end?.let { " · ends at ${timeOfDay(it)}" } ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Text("This session: ${formatClock(elapsed)} · no time limit", style = MaterialTheme.typography.bodyMedium)
            }
            FocusStatus(goal.focus, perms, running = active.isRunning, onSetup = onSetup)
            Gap(14.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (active.isRunning) {
                    OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f)) {
                        Icon(HgIcons.Pause, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pause")
                    }
                } else {
                    Button(onClick = onResume, modifier = Modifier.weight(1f)) {
                        Icon(HgIcons.Play, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Resume")
                    }
                }
                Button(
                    onClick = onStop,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = androidx.compose.ui.graphics.Color.White),
                ) {
                    Icon(HgIcons.Stop, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Stop")
                }
            }
        }
    }
}

/** One line per focus feature: what it's doing now, or what it needs. */
@Composable
fun FocusStatus(focus: FocusConfig, perms: PermissionState, running: Boolean, onSetup: () -> Unit) {
    if (!focus.isOn) return
    Gap(10.dp)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    if (focus.blocksApps) {
        val what = when (focus.appMode) {
            AppMode.BLOCK -> "Blocking ${plural(focus.blockedApps.size, "app")}"
            else -> "Only ${plural(focus.allowedApps.size, "chosen app")} allowed"
        }
        if (perms.appBlocking) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(HgIcons.Lock, null, Modifier.size(16.dp), tint = muted)
                Spacer(Modifier.width(6.dp))
                Text(if (running) what else "$what (off during the break)", style = MaterialTheme.typography.bodySmall, color = muted)
            }
        } else {
            Banner("App blocking isn't set up yet.", "Set up", onSetup)
        }
    }
    if (focus.quiet) {
        if (focus.blocksApps) Gap(4.dp)
        if (perms.quietMode) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(HgIcons.Quiet, null, Modifier.size(16.dp), tint = muted)
                Spacer(Modifier.width(6.dp))
                Text(
                    if (running) "Quiet mode on: ${quietSummary(focus)}" else "Quiet mode off during the break",
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                )
            }
        } else {
            Banner("Quiet mode needs Do Not Disturb access.", "Set up", onSetup)
        }
    }
}

fun quietSummary(focus: FocusConfig): String {
    fun who(p: app.hourglass.data.People) = when (p) {
        app.hourglass.data.People.EVERYONE -> "everyone"
        app.hourglass.data.People.CONTACTS -> "contacts"
        app.hourglass.data.People.FAVORITES -> "favorites"
        app.hourglass.data.People.NOBODY -> "nobody"
    }
    return if (focus.calls == focus.messages) "calls and messages from ${who(focus.calls)}"
    else "calls from ${who(focus.calls)}, messages from ${who(focus.messages)}"
}

@Composable
private fun GoalCard(p: GoalProgress, canStart: Boolean, onStart: () -> Unit, onOpen: () -> Unit) {
    val goal = p.goal
    val color = GoalPalette.color(goal.colorIndex)
    Card(onClick = onOpen) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GoalDot(color)
                Spacer(Modifier.width(8.dp))
                Text(
                    goal.name,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (p.streak > 0) {
                    Text(
                        "🔥 ${p.streak}",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.semantics { contentDescription = "${plural(p.streak, "week")} in a row" },
                    )
                }
            }
            Gap(8.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(formatDuration(p.doneMs), style = MaterialTheme.typography.titleLarge)
                        Text(
                            " of ${formatDuration(p.target.targetMs)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                    }
                }
                FilledTonalButton(onClick = onStart, enabled = canStart) {
                    Icon(HgIcons.Play, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Start")
                }
            }
            Gap(10.dp)
            val target = p.target.targetMs.toFloat()
            ProgressTrack(
                progress = p.doneMs / target,
                color = color,
                marker = p.target.minimumMs?.let { it / target },
            )
            Gap(10.dp)
            PaceLine(p.pace)
            p.lastNote?.next?.takeIf { it.isNotBlank() }?.let { next ->
                Gap(6.dp)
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
}

@Composable
private fun PaceLine(pace: Pace) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val text = when {
            pace.status == PaceStatus.REACHED ->
                if (pace.extraMs >= 60_000) "Goal reached, plus ${formatDuration(pace.extraMs)} extra" else "Goal reached"
            pace.daysLeft == 1 -> "${formatDuration(pace.remainingMs)} left, and today is the last day"
            else -> "${formatDuration(pace.remainingMs)} left · about ${formatDurationRoundedUp(pace.perDayMs)} a day " +
                "for ${pace.daysLeft} days"
        }
        Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        when (pace.status) {
            PaceStatus.REACHED -> StatusChip("🎉 Done", StatusColors.good)
            PaceStatus.AHEAD -> StatusChip("Ahead ${formatDuration(pace.diffMs)}", StatusColors.good)
            PaceStatus.ON_TRACK -> StatusChip(
                if (pace.minimumReached) "Minimum done" else "On track",
                MaterialTheme.colorScheme.primary,
            )
            PaceStatus.BEHIND -> StatusChip("Behind ${formatDuration(-pace.diffMs)}", StatusColors.warn)
        }
    }
}

@Composable
private fun LastWeekRow(data: AppData, lastWeek: app.hourglass.logic.Week, now: Long, onOpen: () -> Unit) {
    val goals = data.goals.filter { it.createdAt < lastWeek.endMs }
    if (goals.isEmpty()) return
    val results = goals.map { weekResult(data.msInWeek(it.id, lastWeek, now), it.targetFor(lastWeek), finished = true) }
    val reached = results.count { it == WeekResult.REACHED }
    Surface(
        onClick = onOpen,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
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
        Modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(HgIcons.Hourglass, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
        Gap(16.dp)
        Text("Plan your week", style = MaterialTheme.typography.titleLarge)
        Gap(8.dp)
        Text(
            "Add something you want to learn or practice, and how many hours a week you want to give it. " +
                "Press Start when you begin, and Hourglass counts down what's left.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Gap(20.dp)
        Button(onClick = onAdd) {
            Icon(HgIcons.Add, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Add your first goal")
        }
    }
}
