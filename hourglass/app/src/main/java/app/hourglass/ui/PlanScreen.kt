package app.hourglass.ui

import android.content.res.Resources
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.hourglass.R
import app.hourglass.data.AppData
import app.hourglass.data.FreeTime
import app.hourglass.data.FreeTimeMode
import app.hourglass.logic.FitMode
import app.hourglass.logic.GoalShare
import app.hourglass.logic.MINUTE
import app.hourglass.logic.PlanDay
import app.hourglass.logic.WeekPlan
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.fitTargets
import app.hourglass.logic.formatDuration
import app.hourglass.logic.formatHours
import app.hourglass.logic.formatNumber
import app.hourglass.logic.weekPlan
import app.hourglass.session.SessionController
import app.hourglass.ui.theme.GoalPalette
import app.hourglass.ui.theme.Hg
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

/** Targets and free time change in half-hour steps with − and +; tap the number to type it exactly. */
private const val STEP_MINUTES = 30

/**
 * "Your hours": how much free time there is this week, how the goals share it, and a plan for
 * each day.
 */
@Composable
fun PlanScreen(data: AppData, now: Long, nav: Nav) {
    val context = LocalContext.current
    val c = Hg.colors
    val zone = ZoneId.systemDefault()
    val firstDay = firstDayOf(data.settings)
    val plan = data.weekPlan(now, firstDay, zone)
    // Asks for the free time straight away the first time.
    var editFree by rememberSaveable { mutableStateOf(data.settings.freeTime == null) }
    var typeTargetFor by rememberSaveable { mutableStateOf<String?>(null) }
    var fitting by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(onBack = nav.back)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 40.dp),
        ) {
            ScreenTitle(stringResource(R.string.your_hours), subtitle = stringResource(R.string.your_hours_sub))
            if (plan == null) {
                Gap(8.dp)
                FreeTimeInvite(onSet = { editFree = true })
            } else {
                Gap(8.dp)
                FreeTimeCard(plan, firstDay, onEdit = { editFree = true })
                if (plan.shares.isEmpty()) {
                    Gap(14.dp)
                    HgCard {
                        Text(stringResource(R.string.no_goals_yet), style = Hg.type.titleSmall, color = c.text)
                        Gap(6.dp)
                        Text(
                            stringResource(R.string.plan_no_goals_text),
                            style = Hg.type.bodyMedium,
                            color = c.textSecondary,
                        )
                        Gap(14.dp)
                        HgButton(stringResource(R.string.add_a_goal), onClick = { nav.editGoal(null) }, icon = HgIcons.Add, size = ButtonSize.M)
                    }
                } else {
                    SectionHeader(stringResource(R.string.how_week_shared))
                    ShareCard(
                        plan = plan,
                        onFit = { fitting = true },
                        onSet = { id, minutes -> SessionController.setTargets(context, mapOf(id to minutes)) },
                        onType = { typeTargetFor = it },
                    )
                    SectionHeader(stringResource(R.string.day_by_day))
                    DaysCard(plan)
                    DaysNote(plan)
                }
            }
        }
    }

    if (editFree) {
        FreeTimeSheet(
            initial = data.settings.freeTime ?: FreeTime(),
            firstDay = firstDay,
            onDismiss = { editFree = false },
            onSave = { free ->
                SessionController.updateSettings(context) { it.copy(freeTime = free) }
                editFree = false
            },
        )
    }
    val typing = plan?.shares?.firstOrNull { it.goal.id == typeTargetFor }
    if (typing != null) {
        MinutesDialog(
            title = stringResource(R.string.name_each_week, typing.goal.name),
            initialMinutes = (typing.targetMs / MINUTE).toInt(),
            minMinutes = 5,
            maxHours = 168,
            onDismiss = { typeTargetFor = null },
            onSave = { minutes ->
                SessionController.setTargets(context, mapOf(typing.goal.id to minutes))
                typeTargetFor = null
            },
        )
    }
    if (fitting && plan != null && plan.shares.isNotEmpty()) {
        FitDialog(
            plan = plan,
            onDismiss = { fitting = false },
            onApply = { targets ->
                SessionController.setTargets(context, targets)
                fitting = false
            },
        )
    }
}

@Composable
private fun FreeTimeInvite(onSet: () -> Unit) {
    val c = Hg.colors
    HgCard {
        IconTile(HgIcons.Hourglass, tint = c.accent)
        Gap(14.dp)
        Text(stringResource(R.string.free_time_question), style = Hg.type.titleSmall, color = c.text)
        Gap(6.dp)
        Text(
            stringResource(R.string.free_time_invite_text),
            style = Hg.type.bodyMedium,
            color = c.textSecondary,
        )
        Gap(16.dp)
        HgButton(stringResource(R.string.set_my_free_time), onClick = onSet, icon = HgIcons.Clock, size = ButtonSize.M)
    }
}

@Composable
private fun FreeTimeCard(plan: WeekPlan, firstDay: DayOfWeek, onEdit: () -> Unit) {
    val c = Hg.colors
    HgCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.free_this_week), style = Hg.type.bodySmall, color = c.textSecondary)
                Gap(2.dp)
                Text(formatDuration(plan.freeMs), style = Hg.type.titleLarge, color = c.text)
            }
            HgButton(stringResource(R.string.change), onClick = onEdit, style = ButtonStyle.Secondary, size = ButtonSize.S, icon = HgIcons.Pen)
        }
        Gap(8.dp)
        Text(freeTimeSummary(resources(), plan.freeTime, firstDay), style = Hg.type.bodyMedium, color = c.textSecondary)
        if (plan.today != null && !plan.days.first().isToday) {
            Gap(4.dp)
            Text(stringResource(R.string.free_left_ahead, formatDuration(plan.freeLeftMs)), style = Hg.type.bodySmall, color = c.textTertiary)
        }
    }
}

/** "Mon–Fri 2h · Sat–Sun 4h", or "About 2h 35m a day". */
internal fun freeTimeSummary(res: Resources, free: FreeTime, firstDay: DayOfWeek): String {
    if (free.mode == FreeTimeMode.WEEK_TOTAL) {
        return res.getString(R.string.about_a_day, formatDuration((free.weekMinutes / 7.0 * MINUTE).toLong() / (5 * MINUTE) * 5 * MINUTE))
    }
    val days = (0L..6L).map { firstDay.plus(it) }
    val runs = ArrayList<Pair<List<DayOfWeek>, Int>>()
    for (d in days) {
        val minutes = free.dayMinutes.getOrElse(d.value - 1) { 0 }
        if (runs.isNotEmpty() && runs.last().second == minutes) {
            runs[runs.lastIndex] = (runs.last().first + d) to minutes
        } else {
            runs += listOf(d) to minutes
        }
    }
    return runs.joinToString(" · ") { (run, minutes) ->
        val name = if (run.size == 1) shortDay(run.first()) else "${shortDay(run.first())}–${shortDay(run.last())}"
        if (minutes == 0) res.getString(R.string.day_none, name) else "$name ${formatDuration(minutes * MINUTE)}"
    }
}

private fun shortDay(d: DayOfWeek): String = d.getDisplayName(TextStyle.SHORT, Locale.getDefault())

@Composable
private fun ShareCard(plan: WeekPlan, onFit: () -> Unit, onSet: (String, Int) -> Unit, onType: (String) -> Unit) {
    val c = Hg.colors
    val over = plan.unplannedMs < 0
    HgCard {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(formatDuration(plan.plannedMs), style = Hg.type.titleMedium, color = c.text)
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.for_goals_of_free, formatDuration(plan.freeMs)),
                style = Hg.type.bodyMedium,
                color = c.textSecondary,
                modifier = Modifier.padding(bottom = 3.dp),
            )
        }
        Gap(12.dp)
        ShareBar(plan)
        Gap(12.dp)
        val leftover = abs(plan.unplannedMs)
        when {
            leftover < 5 * MINUTE -> Pill(stringResource(R.string.goals_fit_exactly), PillTone.Good, icon = HgIcons.CheckCircle)
            over -> Pill(stringResource(R.string.more_than_free, formatDuration(leftover)), PillTone.Warn, icon = HgIcons.Warning)
            else -> Pill(stringResource(R.string.still_free, formatDuration(leftover)), PillTone.Good, dot = true)
        }
        if (leftover >= 15 * MINUTE) {
            Gap(14.dp)
            HgButton(
                stringResource(R.string.fit_goals_to, formatDuration(plan.freeMs)),
                onClick = onFit,
                style = ButtonStyle.Secondary,
                size = ButtonSize.M,
                icon = HgIcons.Sparkles,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Gap(8.dp)
        plan.shares.forEach { share ->
            RowDivider(inset = 0.dp)
            ShareRow(share, plan.freeMs, onSet = { onSet(share.goal.id, it) }, onType = { onType(share.goal.id) })
        }
    }
}

/** The free time as a track, with each goal's share in its color. Past the end means more than there is. */
@Composable
private fun ShareBar(plan: WeekPlan) {
    val c = Hg.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val whole = maxOf(plan.freeMs, plan.plannedMs).coerceAtLeast(1)
    val parts = plan.shares.map { it.targetMs.toFloat() / whole to GoalPalette.color(it.goal.colorIndex) }
    val freeEnd = plan.freeMs.toFloat() / whole
    val marker = c.text
    val track = c.track
    val gapColor = c.surface
    val description = stringResource(R.string.share_bar_cd, formatDuration(plan.plannedMs), formatDuration(plan.freeMs))
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(14.dp)
            .semantics { contentDescription = description },
    ) {
        val r = CornerRadius(size.height / 2, size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        var x = 0f
        val gap = 2.dp.toPx()
        for ((fraction, color) in parts) {
            val w = fraction * size.width
            if (w <= 0f) continue
            val left = if (rtl) size.width - x - w else x
            drawRoundRect(color, Offset(left, 0f), Size(w, size.height), r)
            // A thin gap between goals.
            if (x > 0f) drawRect(gapColor, Offset(if (rtl) left + w - gap / 2 else left - gap / 2, 0f), Size(gap, size.height))
            x += w
        }
        if (freeEnd < 0.999f) {
            val mx = (if (rtl) 1f - freeEnd else freeEnd) * size.width
            drawRect(marker, Offset(mx - 1.dp.toPx(), -3.dp.toPx()), Size(2.dp.toPx(), size.height + 6.dp.toPx()))
        }
    }
}

@Composable
private fun ShareRow(share: GoalShare, freeMs: Long, onSet: (Int) -> Unit, onType: () -> Unit) {
    val c = Hg.colors
    val goal = share.goal
    val minutes = (share.targetMs / MINUTE).toInt()
    val percent = if (freeMs > 0) (share.targetMs * 100 / freeMs).toInt() else 0
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        GoalTile(goal.emoji, goal.name, GoalPalette.color(goal.colorIndex), size = 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(goal.name, style = Hg.type.labelLarge, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (freeMs > 0) stringResource(R.string.percent_of_free, percent) else stringResource(R.string.x_done, formatDuration(share.doneMs)),
                style = Hg.type.bodySmall,
                color = c.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Stepper(
            minutes = minutes,
            label = goal.name,
            onChange = onSet,
            onType = onType,
            min = STEP_MINUTES,
            max = 168 * 60,
        )
    }
}

/** − [value] +, in half-hour steps. Tapping the value lets you type it. */
@Composable
private fun Stepper(minutes: Int, label: String, onChange: (Int) -> Unit, onType: () -> Unit, min: Int, max: Int) {
    val c = Hg.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        HgIconButton(
            HgIcons.Remove,
            stringResource(R.string.less_time_for, label),
            onClick = { onChange(((minutes - 1) / STEP_MINUTES * STEP_MINUTES).coerceAtLeast(min)) },
            size = 34.dp,
            enabled = minutes > min,
        )
        Text(
            if (minutes == 0) formatHours(0) else formatDuration(minutes * MINUTE),
            style = Hg.type.labelLarge,
            color = c.text,
            maxLines = 1,
            modifier = Modifier
                .widthIn(min = 64.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.type_time_for, label), onClick = onType)
                .padding(horizontal = 6.dp, vertical = 8.dp),
            textAlign = TextAlign.Center,
        )
        HgIconButton(
            HgIcons.Add,
            stringResource(R.string.more_time_for, label),
            onClick = { onChange(((minutes / STEP_MINUTES + 1) * STEP_MINUTES).coerceAtMost(max)) },
            size = 34.dp,
            enabled = minutes < max,
        )
    }
}

@Composable
private fun DaysCard(plan: WeekPlan) {
    CardGroup {
        plan.days.forEachIndexed { i, day ->
            if (i > 0) RowDivider()
            DayRow(day)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayRow(day: PlanDay) {
    val c = Hg.colors
    val shown = if (day.isPast) day.doneMs else day.plannedMs
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (day.isToday) c.accent.copy(alpha = 0.08f) else Color.Transparent)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // Wide enough for the longest day name ("الخميس" in Arabic), which never wraps.
        Column(Modifier.width(60.dp)) {
            Text(
                shortDay(day.date.dayOfWeek),
                style = Hg.type.labelLarge,
                color = if (day.isPast) c.textTertiary else c.text,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                if (day.isToday) stringResource(R.string.today) else formatNumber(day.date.dayOfMonth.toLong()),
                style = Hg.type.bodySmall,
                color = if (day.isToday) c.accent else c.textTertiary,
            )
        }
        Column(Modifier.weight(1f)) {
            when {
                day.items.isEmpty() -> Text(
                    when {
                        day.isPast -> stringResource(R.string.nothing_logged)
                        day.freeMs == 0L -> stringResource(R.string.no_free_time_day_off)
                        else -> stringResource(R.string.nothing_planned)
                    },
                    style = Hg.type.bodyMedium,
                    color = c.textTertiary,
                )
                day.isToday -> day.items.forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 4.dp)) {
                        GoalDot(GoalPalette.color(item.goal.colorIndex), size = 8.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            item.goal.name,
                            style = Hg.type.bodyMedium,
                            color = c.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(Modifier.width(6.dp))
                        val done = item.ms > 0 && item.doneMs >= item.ms
                        Text(
                            if (item.ms == 0L) stringResource(R.string.x_done, formatDuration(item.doneMs)) else stringResource(R.string.x_of_y, formatDuration(item.doneMs), formatDuration(item.ms)),
                            style = Hg.type.bodyMedium,
                            color = if (done) c.good else c.textSecondary,
                            maxLines = 1,
                        )
                        if (done) {
                            Spacer(Modifier.width(4.dp))
                            Icon(HgIcons.Check, stringResource(R.string.done_cd), Modifier.size(14.dp), tint = c.good)
                        }
                    }
                }
                // Each goal's time after a dot of its color, so a long day never gets cut off.
                else -> FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    day.items.forEach { item ->
                        val said = "${item.goal.name} ${formatDuration(item.ms)}"
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clearAndSetSemantics { contentDescription = said }) {
                            GoalDot(GoalPalette.color(item.goal.colorIndex), size = 8.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                formatDuration(item.ms),
                                style = Hg.type.bodyMedium,
                                color = if (day.isPast) c.textSecondary else c.text,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            if (day.items.isNotEmpty() || day.freeMs > 0) {
                Gap(8.dp)
                DayBar(day)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                formatDuration(shown),
                style = Hg.type.labelLarge,
                color = when {
                    day.isOver -> c.warn
                    day.isPast -> c.textSecondary
                    else -> c.text
                },
            )
            Text(
                if (day.freeMs == 0L) stringResource(R.string.no_free_time) else stringResource(R.string.of_x, formatDuration(day.freeMs)),
                style = Hg.type.bodySmall,
                color = if (day.isOver) c.warn else c.textTertiary,
            )
        }
    }
}

/** A thin bar per day: the day's free time as the track, each goal's planned (or done) time in its color. */
@Composable
private fun DayBar(day: PlanDay) {
    val c = Hg.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val parts = day.items.map { (if (day.isPast) it.ms else maxOf(it.ms, it.doneMs)) to GoalPalette.color(it.goal.colorIndex) }
    val whole = maxOf(day.freeMs, parts.sumOf { it.first }).coerceAtLeast(1)
    val track = c.track
    val alpha = if (day.isPast) 0.55f else 1f
    Canvas(Modifier.fillMaxWidth().height(6.dp)) {
        val r = CornerRadius(size.height / 2, size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        var x = 0f
        for ((ms, color) in parts) {
            val w = ms.toFloat() / whole * size.width
            if (w <= 0f) continue
            drawRoundRect(color.copy(alpha = alpha), Offset(if (rtl) size.width - x - w else x, 0f), Size(w, size.height), r)
            x += w
        }
    }
}

@Composable
private fun DaysNote(plan: WeekPlan) {
    val c = Hg.colors
    val text = when {
        plan.neededLeftMs > 0 && plan.freeLeftMs == 0L ->
            stringResource(R.string.no_free_left_note, formatDuration(plan.neededLeftMs))
        plan.days.any { it.isOver } ->
            stringResource(R.string.days_over_note)
        plan.neededLeftMs == 0L -> stringResource(R.string.every_goal_done_week_party)
        else -> stringResource(R.string.days_spread_note)
    }
    Text(text, style = Hg.type.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 12.dp, start = 4.dp, end = 4.dp))
}

@Composable
internal fun FitDialog(plan: WeekPlan, onDismiss: () -> Unit, onApply: (Map<String, Int>) -> Unit) {
    val c = Hg.colors
    var mode by rememberSaveable { mutableStateOf(FitMode.KEEP_BALANCE) }
    val freeMinutes = (plan.freeMs / MINUTE).toInt()
    val targets = fitTargets(plan.shares, freeMinutes, mode)
    HgDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.fit_goals_to, formatDuration(plan.freeMs)),
        confirmLabel = stringResource(R.string.apply),
        onConfirm = { onApply(targets) },
        icon = HgIcons.Sparkles,
        text = {
            Column {
                Text(
                    stringResource(R.string.fit_dialog_text),
                    style = Hg.type.bodyMedium,
                    color = c.textSecondary,
                )
                Gap(14.dp)
                Segmented(
                    options = listOf(FitMode.KEEP_BALANCE to stringResource(R.string.keep_balance), FitMode.SHARE_EVENLY to stringResource(R.string.share_evenly)),
                    selected = mode,
                    onSelect = { mode = it },
                )
                Gap(10.dp)
                plan.shares.forEach { share ->
                    val new = targets[share.goal.id] ?: return@forEach
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        GoalDot(GoalPalette.color(share.goal.colorIndex))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            share.goal.name,
                            style = Hg.type.bodyMedium,
                            color = c.text,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(formatDuration(share.targetMs), style = Hg.type.bodyMedium, color = c.textTertiary)
                        Icon(HgIcons.ChevronRight, null, Modifier.padding(horizontal = 4.dp).size(14.dp), tint = c.textTertiary)
                        Text(formatDuration(new * MINUTE), style = Hg.type.labelLarge, color = c.text)
                    }
                }
            }
        },
    )
}

/** A small dialog to type a time exactly: hours and minutes. */
@Composable
internal fun MinutesDialog(
    title: String,
    initialMinutes: Int,
    minMinutes: Int,
    maxHours: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit,
) {
    var minutes by rememberSaveable { mutableIntStateOf(initialMinutes) }
    HgDialog(
        onDismiss = onDismiss,
        title = title,
        confirmLabel = stringResource(R.string.save),
        onConfirm = { onSave(minutes.coerceIn(minMinutes, maxHours * 60)) },
        confirmEnabled = minutes >= minMinutes && minutes <= maxHours * 60,
        text = { DurationFields(totalMinutes = minutes, onChange = { minutes = it }, maxHours = maxHours) },
    )
}

@Composable
private fun FreeTimeSheet(initial: FreeTime, firstDay: DayOfWeek, onDismiss: () -> Unit, onSave: (FreeTime) -> Unit) {
    val c = Hg.colors
    var mode by rememberSaveable { mutableStateOf(initial.mode) }
    var dayMinutes by rememberSaveable { mutableStateOf(initial.dayMinutes.take(7).let { it + List(7 - it.size) { 0 } }) }
    var weekMinutes by rememberSaveable { mutableIntStateOf(initial.weekMinutes) }
    var typingDay by rememberSaveable { mutableStateOf<Int?>(null) }
    val draft = FreeTime(mode, dayMinutes, weekMinutes)

    HgSheet(onDismiss = onDismiss) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 20.dp),
        ) {
            Text(stringResource(R.string.your_free_time), style = Hg.type.titleMedium, color = c.text)
            Gap(6.dp)
            Text(
                stringResource(R.string.free_time_sheet_text),
                style = Hg.type.bodyMedium,
                color = c.textSecondary,
            )
            Gap(18.dp)
            Segmented(
                options = listOf(FreeTimeMode.EACH_DAY to stringResource(R.string.day_by_day), FreeTimeMode.WEEK_TOTAL to stringResource(R.string.weekly_total)),
                selected = mode,
                onSelect = { mode = it },
            )
            Gap(10.dp)
            if (mode == FreeTimeMode.EACH_DAY) {
                (0L..6L).map { firstDay.plus(it) }.forEach { day ->
                    val index = day.value - 1
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            day.getDisplayName(TextStyle.FULL, Locale.getDefault()),
                            style = Hg.type.bodyLarge,
                            color = c.text,
                            modifier = Modifier.weight(1f),
                        )
                        Stepper(
                            minutes = dayMinutes[index],
                            label = day.getDisplayName(TextStyle.FULL, Locale.getDefault()),
                            onChange = { m -> dayMinutes = dayMinutes.toMutableList().also { it[index] = m } },
                            onType = { typingDay = index },
                            min = 0,
                            max = 24 * 60,
                        )
                    }
                }
            } else {
                Gap(8.dp)
                Text(stringResource(R.string.free_hours_whole_week), style = Hg.type.labelLarge, color = c.text)
                Gap(10.dp)
                DurationFields(totalMinutes = weekMinutes, onChange = { weekMinutes = it }, maxHours = 168)
            }
            Gap(16.dp)
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.raised).padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(
                    if (mode == FreeTimeMode.EACH_DAY) {
                        stringResource(R.string.free_in_a_week, formatDuration(draft.weekTotalMinutes * MINUTE))
                    } else {
                        stringResource(R.string.summary_a_week, freeTimeSummary(resources(), draft, firstDay), formatDuration(draft.weekTotalMinutes * MINUTE))
                    },
                    style = Hg.type.labelLarge,
                    color = c.text,
                )
            }
            Gap(18.dp)
            HgButton(
                stringResource(R.string.save),
                onClick = { onSave(draft) },
                modifier = Modifier.fillMaxWidth(),
                enabled = draft.weekTotalMinutes > 0,
            )
        }
    }

    typingDay?.let { index ->
        MinutesDialog(
            title = stringResource(R.string.free_on_day, DayOfWeek.of(index + 1).getDisplayName(TextStyle.FULL, Locale.getDefault())),
            initialMinutes = dayMinutes[index],
            minMinutes = 0,
            maxHours = 24,
            onDismiss = { typingDay = null },
            onSave = { m ->
                dayMinutes = dayMinutes.toMutableList().also { it[index] = m.coerceAtMost(24 * 60) }
                typingDay = null
            },
        )
    }
}
