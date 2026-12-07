package app.hourglass.ui

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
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
import app.hourglass.logic.PlanDay
import app.hourglass.logic.Week
import app.hourglass.logic.WeekPlan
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
import app.hourglass.logic.weekPlan
import app.hourglass.logic.weekResult
import app.hourglass.session.SessionController
import app.hourglass.ui.theme.GoalPalette
import app.hourglass.ui.theme.Hg
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * The Week tab. [requestedStart] is a goal whose start screen was asked for from outside (a
 * reminder's Start for a goal whose sessions start locked); [onRequestedStartShown] marks it handled.
 */
@Composable
fun HomeScreen(
    data: AppData,
    now: Long,
    nav: Nav,
    requestedStart: String? = null,
    onRequestedStartShown: () -> Unit = {},
    onOpenReview: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    val firstDay = firstDayOf(data.settings)
    val week = weekOf(now, firstDay, zone)
    val progress = data.goals.map { data.progressFor(it, now, firstDay, zone) }
    val plan = if (data.goals.isEmpty()) null else data.weekPlan(now, firstDay, zone)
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
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + LocalBottomInset.current

    LazyColumn(
        Modifier.fillMaxSize().background(Hg.colors.canvas),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = top + 12.dp, bottom = bottom + 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "header") {
            WeekHeader(week = week, now = now, progress = progress, onSettings = { nav.settings() })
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
        plan?.today?.let { today ->
            item(key = "today-plan") { TodayPlanCard(plan, today, onOpen = { nav.plan() }) }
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
            item(key = "add") {
                HgButton(
                    "Add a goal",
                    onClick = { nav.editGoal(null) },
                    style = ButtonStyle.Outline,
                    icon = HgIcons.Add,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (data.settings.freeTime == null) {
                item(key = "plan-invite") { PlanInviteRow(onOpen = { nav.plan() }) }
            }
            item(key = "last-week") {
                LastWeekRow(data, week.prev(), now, onOpen = { if (onOpenReview != null) onOpenReview() else nav.review(-1) })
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

/** Where you should be by the end of today, as a share of the week's target. */
fun Pace.tickFraction(): Float? {
    if (targetMs <= 0 || status == PaceStatus.REACHED) return null
    val byTonight = expectedMs + (targetMs - expectedMs) / daysLeft.coerceAtLeast(1)
    return (byTonight.toFloat() / targetMs).coerceIn(0f, 1f)
}

@Composable
private fun WeekHeader(week: Week, now: Long, progress: List<GoalProgress>, onSettings: () -> Unit) {
    val c = Hg.colors
    val daysLeft = 7 - ChronoUnit.DAYS.between(week.startDate, toDate(now, week.zone)).toInt()
    val doneMs = progress.sumOf { minOf(it.doneMs, it.target.targetMs) }
    val targetMs = progress.sumOf { it.target.targetMs }
    Column(Modifier.padding(bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    ("${formatRange(week.startDate, week.lastDate)} · " + if (daysLeft <= 1) "last day" else "${plural(daysLeft, "day")} left").uppercase(),
                    style = Hg.type.overline,
                    color = c.textSecondary,
                )
                Gap(6.dp)
                Text("This week", style = Hg.type.titleLarge, color = c.text)
            }
            HgIconButton(HgIcons.Settings, "Settings", onSettings)
        }
        if (targetMs > 0) {
            Gap(18.dp)
            val tick = progress.sumOf { p -> (p.pace.tickFraction() ?: 1f).toDouble() * p.target.targetMs }.toFloat() / targetMs
            WeekStrata(
                parts = progress.map { GoalPalette.color(it.goal.colorIndex) to minOf(it.doneMs, it.target.targetMs).toFloat() / targetMs },
                tick = tick,
            )
            Gap(12.dp)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(formatDuration(progress.sumOf { it.doneMs }), style = Hg.type.titleMedium, color = c.text)
                Spacer(Modifier.width(8.dp))
                Text(
                    "of ${formatDuration(targetMs)} done across your goals",
                    style = Hg.type.bodyMedium,
                    color = c.textSecondary,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            if (doneMs >= targetMs) {
                Gap(4.dp)
                Text("Every goal is done for this week.", style = Hg.type.bodySmall, color = c.good)
            }
        }
    }
}

/** The week as layers of sand: each goal's time in its color, side by side, and a tick for today. */
@Composable
private fun WeekStrata(parts: List<Pair<Color, Float>>, tick: Float?) {
    val c = Hg.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(14.dp)
            .semantics { contentDescription = "This week's progress" },
    ) {
        val h = size.height
        val bar = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, h, CornerRadius(h / 2, h / 2))) }
        clipPath(bar) {
            drawRect(c.track)
            val gap = 2.dp.toPx()
            val shown = parts.filter { size.width * it.second >= 1f }
            var x = 0f
            shown.forEachIndexed { i, (color, share) ->
                val w = size.width * share
                val segment = (w - if (i < shown.lastIndex) gap else 0f).coerceAtLeast(0f)
                drawRect(color, Offset(if (rtl) size.width - x - segment else x, 0f), Size(segment, h))
                x += w
            }
        }
        tick?.takeIf { it in 0f..1f }?.let { t ->
            val tx = (if (rtl) 1 - t else t) * size.width
            val w = 2.dp.toPx()
            drawRoundRect(c.text.copy(alpha = 0.8f), Offset(tx - w / 2, -4.dp.toPx()), Size(w, h + 8.dp.toPx()), CornerRadius(w / 2))
        }
    }
}

@Composable
private fun GoalCard(p: GoalProgress, canStart: Boolean, onStart: () -> Unit, onEdit: () -> Unit, onLog: () -> Unit) {
    val c = Hg.colors
    val goal = p.goal
    val color = GoalPalette.color(goal.colorIndex)
    val targetMs = p.target.targetMs
    val reached = p.pace.status == PaceStatus.REACHED
    var menu by remember { mutableStateOf(false) }
    HgCard(onClick = onEdit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GoalTile(goal.emoji, goal.name, color)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(goal.name, style = Hg.type.titleSmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Gap(4.dp)
                PaceLine(p.pace)
            }
            Spacer(Modifier.width(10.dp))
            HgButton(
                if (reached) "Again" else "Start",
                onClick = onStart,
                style = ButtonStyle.Goal,
                size = ButtonSize.M,
                icon = HgIcons.Play,
                goalColor = color,
                enabled = canStart,
            )
        }
        Gap(18.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
                Text(
                    if (reached) formatDuration(p.doneMs) else formatDuration(p.pace.remainingMs),
                    style = Hg.type.titleMedium,
                    color = c.text,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (reached) "done of ${formatDuration(targetMs)} 🎉" else "left of ${formatDuration(targetMs)}",
                    style = Hg.type.bodyMedium,
                    color = c.textSecondary,
                    modifier = Modifier.padding(bottom = 4.dp),
                    maxLines = 1,
                )
            }
            Box {
                HgIconButton(HgIcons.More, "More for ${goal.name}", { menu = true }, style = IconButtonStyle.Plain, size = 36.dp, tint = c.textSecondary)
                DropdownMenu(
                    expanded = menu,
                    onDismissRequest = { menu = false },
                    containerColor = c.raised,
                    shape = RoundedCornerShape(18.dp),
                ) {
                    DropdownMenuItem(
                        text = { Text("Edit goal", style = Hg.type.bodyLarge) },
                        leadingIcon = { Icon(HgIcons.Pen, null, Modifier.size(18.dp)) },
                        onClick = { menu = false; onEdit() },
                    )
                    DropdownMenuItem(
                        text = { Text("Add time by hand", style = Hg.type.bodyLarge) },
                        leadingIcon = { Icon(HgIcons.Clock, null, Modifier.size(18.dp)) },
                        onClick = { menu = false; onLog() },
                    )
                }
            }
        }
        Gap(10.dp)
        SandBar(p.doneMs.toFloat() / targetMs, color, tick = p.pace.tickFraction())
        p.lastNote?.next?.takeIf { it.isNotBlank() }?.let { next ->
            Gap(14.dp)
            Row(verticalAlignment = Alignment.Top) {
                Icon(HgIcons.Pen, null, Modifier.padding(top = 1.dp).size(14.dp), tint = c.textTertiary)
                Spacer(Modifier.width(8.dp))
                Text("Next: $next", style = Hg.type.bodySmall, color = c.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** One short, friendly line about pace, with a colored dot. */
@Composable
private fun PaceLine(pace: Pace) {
    val c = Hg.colors
    val (text, color) = when {
        pace.status == PaceStatus.REACHED ->
            (if (pace.extraMs >= 60_000) "+${formatDuration(pace.extraMs)} extra" else "Goal reached") to c.good
        pace.daysLeft == 1 -> "Last day of the week" to c.textSecondary
        pace.status == PaceStatus.BEHIND ->
            "Behind · ${formatDurationRoundedUp(pace.perDayMs)} a day to catch up" to c.warn
        pace.status == PaceStatus.AHEAD -> "Ahead of plan · nice" to c.good
        else -> "On track · ${formatDurationRoundedUp(pace.perDayMs)} a day" to c.textSecondary
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(text, style = Hg.type.bodySmall, color = color, maxLines = 2)
    }
}

/** How full the hourglass is: the session's time when it has a length, otherwise the week's. */
fun glassLeft(active: ActiveSession, now: Long, progress: GoalProgress): Float {
    val planned = active.plannedMs
    return if (planned != null && planned > 0) {
        1f - active.elapsedMs(now).toFloat() / planned
    } else {
        1f - progress.doneMs.toFloat() / progress.target.targetMs.coerceAtLeast(1)
    }
}

fun glassState(active: ActiveSession, now: Long): GlassState = when {
    active.isLocked(now) -> GlassState.LOCKED
    active.isRunning -> GlassState.RUNNING
    else -> GlassState.PAUSED
}

/** The running session, at the top of the Week tab. Tap it for the full-screen timer. */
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
    val c = Hg.colors
    val color = GoalPalette.color(goal.colorIndex)
    val remaining = progress.target.targetMs - progress.doneMs
    HgCard(onClick = onOpen, border = color.copy(alpha = 0.35f), color = c.surface) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Glass(glassLeft(active, now, progress), color, glassState(active, now), Modifier.width(66.dp), showLock = false)
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        goal.name,
                        style = Hg.type.titleSmall,
                        color = c.text,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(8.dp))
                    SessionStatusPill(active, now, goal)
                }
                Gap(8.dp)
                FixedDigits(
                    if (remaining > 0) formatClock(remaining, roundUp = true) else "+" + formatClock(-remaining),
                    style = Hg.type.titleLarge,
                    color = c.text,
                )
                Text(
                    if (remaining > 0) "left this week" else "extra this week · goal reached 🎉",
                    style = Hg.type.bodySmall,
                    color = c.textSecondary,
                )
                Gap(12.dp)
                SessionLine(active, now, color)
            }
        }
        Gap(18.dp)
        if (active.isLocked(now)) {
            LockedNote(active)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (active.isRunning) {
                    HgButton("Pause", onPause, Modifier.weight(1f), style = ButtonStyle.Secondary, size = ButtonSize.M, icon = HgIcons.Pause)
                } else {
                    HgButton("Resume", onResume, Modifier.weight(1f), style = ButtonStyle.Secondary, size = ButtonSize.M, icon = HgIcons.Play)
                }
                HgButton("Stop", onStop, Modifier.weight(1f), style = ButtonStyle.Goal, size = ButtonSize.M, icon = HgIcons.Stop, goalColor = color)
            }
        }
    }
}

/** "This session 0:25:13 of 1h", a thin bar when there's a plan, and when it ends. */
@Composable
fun SessionLine(active: ActiveSession, now: Long, color: Color, centered: Boolean = false) {
    val c = Hg.colors
    val elapsed = active.elapsedMs(now)
    val planned = active.plannedMs
    val end = active.plannedEndAt()
    val align = if (centered) TextAlign.Center else TextAlign.Start
    Column(horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
        Text(
            "This session ${formatClock(elapsed)}" + (planned?.let { " of ${formatDuration(it)}" } ?: ""),
            style = Hg.type.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = c.text,
            textAlign = align,
        )
        if (planned != null) {
            Gap(8.dp)
            SandBar(elapsed.toFloat() / planned, color, height = 6.dp, modifier = if (centered) Modifier.width(220.dp) else Modifier)
            if (end != null && !active.isLocked(now)) {
                Gap(6.dp)
                Text("Ends at ${timeOfDay(end)}", style = Hg.type.bodySmall, color = c.textSecondary, textAlign = align)
            }
        } else if (!active.isRunning) {
            Gap(4.dp)
            Text("Paused", style = Hg.type.bodySmall, color = c.textSecondary)
        }
    }
}

/** "Focusing", "Paused" or, while Pause and Stop are switched off, "Locked". */
@Composable
fun SessionStatusPill(active: ActiveSession, now: Long, goal: Goal) {
    when {
        active.isLocked(now) -> Pill("Locked", PillTone.Sand, icon = HgIcons.Lock)
        active.isRunning -> Pill("Focusing", PillTone.Good, dot = true, color = GoalPalette.ink(goal.colorIndex, Hg.colors))
        else -> Pill("Paused", PillTone.Muted, icon = HgIcons.Pause)
    }
}

/** In place of Pause and Stop while a locked session's time isn't up. */
@Composable
fun LockedNote(active: ActiveSession, modifier: Modifier = Modifier) {
    val c = Hg.colors
    HgCard(
        modifier,
        color = c.accent.copy(alpha = if (c.isDark) 0.12f else 0.10f),
        border = c.accent.copy(alpha = 0.35f),
        shape = RoundedCornerShape(22.dp),
        padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(c.accent, CircleShape), contentAlignment = Alignment.Center) {
                Icon(HgIcons.Lock, null, Modifier.size(20.dp), tint = c.onPrimary)
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    active.plannedEndAt()?.let { "Locked until ${timeOfDay(it)}" } ?: "Locked",
                    style = Hg.type.titleSmall,
                    color = c.text,
                )
                Gap(2.dp)
                Text("Pause and Stop come back when the time is up.", style = Hg.type.bodySmall, color = c.textSecondary)
            }
        }
    }
}

/** What focus mode is doing, in one or two quiet lines, with a single "finish setup" link if needed. */
@Composable
fun FocusStatus(focus: FocusConfig, perms: PermissionState, running: Boolean, onSetup: () -> Unit, centered: Boolean = true) {
    if (!focus.isOn) return
    val c = Hg.colors
    val needsSetup = (focus.blocksApps && !perms.appBlocking) || (focus.quiet && !perms.quietMode)
    Column(horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (focus.blocksApps && perms.appBlocking) {
            val what = if (focus.appMode == AppMode.BLOCK) {
                "${plural(focus.blockedApps.size, "app")} blocked"
            } else {
                "Only ${plural(focus.allowedApps.size, "chosen app")} open"
            }
            StatusLine(HgIcons.Ban, if (running) what else "Apps unblocked during the break")
        }
        if (focus.quiet && perms.quietMode) {
            StatusLine(HgIcons.Quiet, if (running) "Quiet mode: ${quietSummary(focus)}" else "Quiet mode off during the break")
        }
        if (needsSetup) {
            LinkButton("Focus mode needs a one-time setup ›", onSetup, color = c.accent)
        }
    }
}

@Composable
private fun StatusLine(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    val c = Hg.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(15.dp), tint = c.textSecondary)
        Spacer(Modifier.width(7.dp))
        Text(text, style = Hg.type.bodySmall, color = c.textSecondary)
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
private fun LastWeekRow(data: AppData, lastWeek: Week, now: Long, onOpen: () -> Unit) {
    val c = Hg.colors
    val goals = data.goals.filter { it.createdAt < lastWeek.endMs }
    if (goals.isEmpty()) return
    val reached = goals.count {
        weekResult(data.msInWeek(it.id, lastWeek, now), it.targetFor(lastWeek), finished = true) == WeekResult.REACHED
    }
    HgCard(onClick = onOpen, modifier = Modifier.semantics { contentDescription = "See last week" }, padding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(HgIcons.Chart, tint = c.accent)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Last week", style = Hg.type.bodySmall, color = c.textSecondary)
                Text(
                    if (reached == goals.size) "Every goal reached 🎉" else "$reached of ${goals.size} goals reached",
                    style = Hg.type.labelLarge,
                    color = c.text,
                )
            }
            Icon(HgIcons.ChevronRight, null, Modifier.size(20.dp), tint = c.textTertiary)
        }
    }
}

/** Today's share of each goal, from the week plan; tapping it opens "Your hours". */
@Composable
private fun TodayPlanCard(plan: WeekPlan, today: PlanDay, onOpen: () -> Unit) {
    val c = Hg.colors
    val items = today.items
    val allDone = items.isNotEmpty() && items.all { it.doneMs >= it.ms }
    val (headline, color) = when {
        items.isEmpty() && plan.neededLeftMs == 0L -> "Every goal is done this week 🎉" to c.text
        items.isEmpty() && today.freeMs == 0L -> "No free time today · enjoy the break" to c.text
        items.isEmpty() -> "Nothing planned for today" to c.text
        allDone -> "All done for today 🎉" to c.good
        today.isOver -> "${formatDuration(today.plannedMs)} planned · only ${formatDuration(today.freeMs)} free" to c.warn
        else -> "${formatDuration(today.plannedMs)} planned of ${formatDuration(today.freeMs)} free" to c.text
    }
    HgCard(onClick = onOpen, padding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(HgIcons.Event, tint = c.accent)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Today's plan", style = Hg.type.bodySmall, color = c.textSecondary)
                Text(headline, style = Hg.type.labelLarge, color = color)
            }
            Icon(HgIcons.ChevronRight, null, Modifier.size(20.dp), tint = c.textTertiary)
        }
        items.forEach { item ->
            Gap(14.dp)
            val goalColor = GoalPalette.color(item.goal.colorIndex)
            val done = item.ms > 0 && item.doneMs >= item.ms
            Row(verticalAlignment = Alignment.CenterVertically) {
                GoalDot(goalColor, size = 8.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    item.goal.name,
                    style = Hg.type.bodyMedium,
                    color = c.text,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (item.ms == 0L) "${formatDuration(item.doneMs)} done" else "${formatDuration(item.doneMs)} of ${formatDuration(item.ms)}",
                    style = Hg.type.bodyMedium,
                    color = if (done) c.good else c.textSecondary,
                )
                if (done) {
                    Spacer(Modifier.width(4.dp))
                    Icon(HgIcons.Check, "done", Modifier.size(14.dp), tint = c.good)
                }
            }
            Gap(8.dp)
            SandBar(if (item.ms == 0L) 1f else item.doneMs.toFloat() / item.ms, goalColor, height = 6.dp)
        }
    }
}

/** Until the free time is set: a small way into "Your hours". */
@Composable
private fun PlanInviteRow(onOpen: () -> Unit) {
    val c = Hg.colors
    HgCard(onClick = onOpen, padding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(HgIcons.Hourglass, tint = c.accent)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Plan your hours", style = Hg.type.labelLarge, color = c.text)
                Text(
                    "Enter your free time and see how to share it between your goals.",
                    style = Hg.type.bodySmall,
                    color = c.textSecondary,
                )
            }
            Icon(HgIcons.ChevronRight, null, Modifier.size(20.dp), tint = c.textTertiary)
        }
    }
}

@Composable
private fun EmptyState(onAdd: () -> Unit) {
    val c = Hg.colors
    Column(
        Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 8.dp, start = 12.dp, end = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Glass(left = 0.64f, color = c.accent, state = GlassState.RUNNING, modifier = Modifier.width(132.dp))
        Gap(30.dp)
        Text("Plan your week", style = Hg.type.titleMedium, color = c.text, textAlign = TextAlign.Center)
        Gap(10.dp)
        Text(
            "Pick something you want to learn or practice and how much time a week to give it. " +
                "Press Start when you begin, and Hourglass counts down what's left.",
            style = Hg.type.bodyLarge,
            color = c.textSecondary,
            textAlign = TextAlign.Center,
        )
        Gap(28.dp)
        HgButton("Add your first goal", onAdd, icon = HgIcons.Add)
    }
}
