package app.hourglass.ui

import android.content.Context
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hourglass.R
import app.hourglass.data.AppData
import app.hourglass.data.Goal
import app.hourglass.data.Segment
import app.hourglass.data.Session
import app.hourglass.data.TargetChange
import app.hourglass.logic.HOUR
import app.hourglass.logic.MINUTE
import app.hourglass.logic.Week
import app.hourglass.logic.WeekResult
import app.hourglass.logic.allSegments
import app.hourglass.logic.dailyTotals
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.formatDuration
import app.hourglass.logic.formatHours
import app.hourglass.logic.formatHoursDecimal
import app.hourglass.logic.formatNumber
import app.hourglass.logic.hourOfDayTotals
import app.hourglass.logic.msInWeek
import app.hourglass.logic.segmentsFor
import app.hourglass.logic.targetFor
import app.hourglass.logic.toDate
import app.hourglass.logic.weekOf
import app.hourglass.logic.weekResult
import app.hourglass.session.SessionController
import app.hourglass.ui.theme.GoalPalette
import app.hourglass.ui.theme.Hg
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Calendar
import java.util.Locale
import kotlin.math.ceil

private class GoalWeek(val goal: Goal, val doneMs: Long, val target: TargetChange, val result: WeekResult)

private class DayBar(val date: LocalDate, val parts: List<Pair<Color, Long>>) {
    val totalMs: Long get() = parts.sumOf { it.second }
}

private class Insights(val bestStartHour: Int?, val bestDay: DayOfWeek?, val averageSessionMs: Long?)

private class Review(
    val goals: List<GoalWeek>,
    val days: List<DayBar>,
    val sessions: List<Session>,
    val totalMs: Long,
    val finished: Boolean,
    val insights: Insights,
    val heatmap: Map<LocalDate, Long>,
    val lifetime: List<Pair<Goal, Long>>,
)

private fun buildReview(data: AppData, week: Week, now: Long, zone: ZoneId): Review {
    val finished = now >= week.endMs
    val goals = data.goals
        .filter { it.createdAt < week.endMs || data.msInWeek(it.id, week, now) > 0 }
        .map { g ->
            val done = data.msInWeek(g.id, week, now)
            val target = g.targetFor(week)
            GoalWeek(g, done, target, weekResult(done, target, finished))
        }

    val dailyByGoal = data.goals.associate { g ->
        g.id to dailyTotals(data.segmentsFor(g.id, now).filter { it.end > week.startMs && it.start < week.endMs }, zone)
    }
    val days = week.days.map { date ->
        DayBar(
            date,
            data.goals.mapNotNull { g ->
                dailyByGoal[g.id]?.get(date)?.takeIf { it > 0 }?.let { GoalPalette.color(g.colorIndex) to it }
            },
        )
    }
    val sessions = data.sessions.filter { it.end > week.startMs && it.start < week.endMs }.sortedByDescending { it.start }

    // Patterns over the 4 weeks up to the end of the chosen week.
    val windowEnd = minOf(now, week.endMs)
    val windowStart = windowEnd - 28 * 24 * HOUR
    val recent = data.allSegments(now).mapNotNull { s ->
        val start = maxOf(s.start, windowStart)
        val end = minOf(s.end, windowEnd)
        if (end > start) Segment(start, end) else null
    }
    val basis = recent.sumOf { it.ms }
    val enoughData = basis >= 2 * HOUR
    val hours = hourOfDayTotals(recent, zone)
    val bestStartHour = if (enoughData) (0..23).maxBy { hours[it] + hours[(it + 1) % 24] } else null
    val bestDay = if (enoughData) {
        dailyTotals(recent, zone).entries.groupBy { it.key.dayOfWeek }
            .mapValues { (_, entries) -> entries.sumOf { it.value } }
            .maxByOrNull { it.value }?.key
    } else {
        null
    }
    val recentSessions = data.sessions.filter { !it.manual && it.end > windowStart && it.start < windowEnd }
    val average = if (recentSessions.size >= 3) recentSessions.sumOf { it.totalMs } / recentSessions.size else null

    return Review(
        goals = goals,
        days = days,
        sessions = sessions,
        totalMs = goals.sumOf { it.doneMs },
        finished = finished,
        insights = Insights(bestStartHour, bestDay, average),
        heatmap = dailyTotals(data.allSegments(now), zone),
        lifetime = data.goals.map { it to data.segmentsFor(it.id, now).sumOf { s -> s.ms } }.filter { it.second > 0 },
    )
}

/**
 * How a week went: the time given, each goal's result, the days, patterns, and every session.
 * It's a tab of its own ([asTab]) and also opens on its own, with a back button, from a notification.
 */
@Composable
fun ReviewScreen(data: AppData, now: Long, initialOffset: Int, nav: Nav, asTab: Boolean = false) {
    val context = LocalContext.current
    val c = Hg.colors
    val zone = ZoneId.systemDefault()
    val today = toDate(now, zone)
    val current = weekOf(now, firstDayOf(data.settings), zone)
    var offset by rememberSaveable { mutableIntStateOf(initialOffset.coerceAtMost(0)) }
    val week = current.plusWeeks(offset.toLong())
    val earliestMs = listOfNotNull(data.goals.minOfOrNull { it.createdAt }, data.sessions.minOfOrNull { it.start }).minOrNull()
    val canGoBack = earliestMs != null && week.startMs > earliestMs
    val review = remember(data, week, now / MINUTE) { buildReview(data, week, now, zone) }
    var editing by remember { mutableStateOf<Session?>(null) }
    val top = if (asTab) WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 12.dp else 4.dp
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + LocalBottomInset.current + 28.dp

    Column(Modifier.fillMaxSize().background(c.canvas)) {
        if (!asTab) TopBar(onBack = nav.back)
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = top, bottom = bottom),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "header") {
                ReviewHeader(
                    offset = offset,
                    week = week,
                    finished = review.finished,
                    canGoBack = canGoBack,
                    onPrevious = { offset-- },
                    onNext = { offset++ },
                )
            }
            item(key = "summary") { SummaryCard(review, week, today) }
            if (review.goals.isNotEmpty()) {
                item(key = "goals-title") { SectionHeader(stringResource(R.string.goals)) }
                items(review.goals, key = { "g" + it.goal.id }) { GoalWeekCard(it) }
                item(key = "chart") {
                    HgCard {
                        CardTitle(stringResource(R.string.hours_per_day))
                        Gap(18.dp)
                        DailyChart(review.days, today)
                    }
                }
                item(key = "insights") { InsightsCard(review.insights) }
                item(key = "heatmap") {
                    HgCard {
                        CardTitle(stringResource(R.string.last_n_weeks, 16), stringResource(R.string.heatmap_explain))
                        Gap(16.dp)
                        Heatmap(review.heatmap, current, today)
                    }
                }
            }
            if (review.lifetime.isNotEmpty()) {
                item(key = "lifetime") { LifetimeCard(review.lifetime) }
            }
            item(key = "sessions-title") {
                Column {
                    SectionHeader(stringResource(R.string.sessions))
                    Text(
                        if (review.sessions.isEmpty()) stringResource(R.string.no_sessions_week) else stringResource(R.string.tap_session_hint),
                        style = Hg.type.bodySmall,
                        color = c.textSecondary,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
            items(review.sessions, key = { "s" + it.id }) { s ->
                SessionRow(s, data.goal(s.goalId), zone, onClick = { editing = s })
            }
        }
    }

    editing?.let { s ->
        NoteDialog(
            session = s,
            goal = data.goal(s.goalId),
            weekDoneMs = null,
            weekTargetMs = null,
            justFinished = false,
            onSave = { did, next ->
                SessionController.saveNote(context, s.id, did, next)
                editing = null
            },
            onDismiss = { editing = null },
            onDelete = {
                SessionController.deleteSession(context, s.id)
                editing = null
            },
        )
    }
}

@Composable
private fun ReviewHeader(offset: Int, week: Week, finished: Boolean, canGoBack: Boolean, onPrevious: () -> Unit, onNext: () -> Unit) {
    val c = Hg.colors
    Column(Modifier.padding(bottom = 4.dp)) {
        Text(stringResource(R.string.weekly_review_caps), style = Hg.type.overline, color = c.textSecondary)
        Gap(6.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (offset) {
                    0 -> stringResource(R.string.this_week)
                    -1 -> stringResource(R.string.last_week)
                    else -> pluralStringResource(R.plurals.weeks_ago, -offset, -offset)
                },
                style = Hg.type.titleLarge,
                color = c.text,
                modifier = Modifier.weight(1f).semantics { heading() },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            HgIconButton(HgIcons.ChevronLeft, stringResource(R.string.previous_week), onPrevious, enabled = canGoBack)
            Spacer(Modifier.width(8.dp))
            HgIconButton(HgIcons.ChevronRight, stringResource(R.string.next_week), onNext, enabled = offset < 0)
        }
        Gap(4.dp)
        Text(
            if (finished) formatRange(week.startDate, week.lastDate) else stringResource(R.string.range_so_far, formatRange(week.startDate, week.lastDate)),
            style = Hg.type.bodyMedium,
            color = c.textSecondary,
        )
    }
}

@Composable
private fun CardTitle(title: String, subtitle: String? = null) {
    Text(title, style = Hg.type.titleSmall, color = Hg.colors.text, modifier = Modifier.semantics { heading() })
    if (subtitle != null) {
        Gap(4.dp)
        Text(subtitle, style = Hg.type.bodySmall, color = Hg.colors.textSecondary)
    }
}

@Composable
private fun SummaryCard(review: Review, week: Week, today: LocalDate) {
    val c = Hg.colors
    val reached = review.goals.count { it.result == WeekResult.REACHED }
    val title = when {
        review.goals.isEmpty() -> stringResource(R.string.no_goals_this_week)
        !review.finished -> stringResource(R.string.in_progress_reached_so_far, reached, review.goals.size)
        reached == review.goals.size -> stringResource(R.string.every_goal_reached)
        else -> pluralStringResource(R.plurals.goals_reached_of, review.goals.size, reached, review.goals.size)
    }
    val daysSoFar = week.days.count { !it.isAfter(today) }.coerceAtLeast(1)
    val activeDays = review.days.count { it.totalMs > 0 }
    HgCard(grain = true, padding = PaddingValues(20.dp)) {
        Text(stringResource(R.string.focus_time_caps), style = Hg.type.overline, color = c.accent)
        Gap(8.dp)
        Text(formatDuration(review.totalMs), style = Hg.type.displayLarge, color = c.text)
        Gap(6.dp)
        Text(title, style = Hg.type.bodyMedium, color = c.textSecondary)
        Gap(18.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("${formatNumber(reached.toLong())}/${formatNumber(review.goals.size.toLong())}", stringResource(R.string.stat_reached), Modifier.weight(1f))
            StatTile(
                formatNumber(review.sessions.size.toLong()),
                pluralStringResource(R.plurals.stat_sessions, review.sessions.size),
                Modifier.weight(1f),
            )
            StatTile("${formatNumber(activeDays.toLong())}/${formatNumber(daysSoFar.toLong())}", stringResource(R.string.stat_days_active), Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatTile(value: String, label: String, modifier: Modifier = Modifier) {
    val c = Hg.colors
    Column(
        modifier
            .background(c.raised, RoundedCornerShape(18.dp))
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        Text(value, style = Hg.type.titleMedium.copy(fontSize = 22.sp, lineHeight = 28.sp), color = c.text, maxLines = 1)
        Gap(2.dp)
        Text(label, style = Hg.type.bodySmall, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun GoalWeekCard(g: GoalWeek) {
    val c = Hg.colors
    val color = GoalPalette.color(g.goal.colorIndex)
    HgCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GoalTile(g.goal.emoji, g.goal.name, color, size = 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(g.goal.name, style = Hg.type.titleSmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Gap(2.dp)
                Text(
                    stringResource(R.string.x_of_y, formatDuration(g.doneMs), formatDuration(g.target.targetMs)) +
                        (g.target.minimumMs?.let { " · " + stringResource(R.string.minimum_x, formatDuration(it)) } ?: ""),
                    style = Hg.type.bodySmall,
                    color = c.textSecondary,
                )
            }
            Spacer(Modifier.width(8.dp))
            when (g.result) {
                WeekResult.REACHED -> Pill(stringResource(R.string.result_reached), PillTone.Good, icon = HgIcons.Check)
                WeekResult.MINIMUM -> Pill(stringResource(R.string.result_minimum), PillTone.Sand)
                WeekResult.MISSED -> Pill(stringResource(R.string.result_missed), PillTone.Warn)
                WeekResult.IN_PROGRESS -> Pill(stringResource(R.string.result_in_progress), PillTone.Muted)
            }
        }
        Gap(16.dp)
        val target = g.target.targetMs.toFloat()
        SandBar(g.doneMs / target, color, tick = g.target.minimumMs?.let { it / target })
    }
}

/** Each day's time as a column of sand, in its goals' colors. */
@Composable
private fun DailyChart(days: List<DayBar>, today: LocalDate) {
    val c = Hg.colors
    val maxHours = ceil(maxOf(days.maxOf { it.totalMs }, HOUR).toDouble() / HOUR).toInt()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val description = days.joinToString(", ") {
        it.date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()) + " " + formatDuration(it.totalMs)
    }
    Row(verticalAlignment = Alignment.Top) {
        Canvas(Modifier.weight(1f).height(150.dp).semantics { contentDescription = description }) {
            val step = when {
                maxHours <= 4 -> 1
                maxHours <= 8 -> 2
                else -> 4
            }
            for (h in 0..maxHours step step) {
                val y = size.height - size.height * h / maxHours
                drawLine(c.hairline, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            }
            val slot = size.width / 7
            val barWidth = minOf(slot * 0.62f, 34.dp.toPx())
            // Round tops, like small dunes of sand.
            val radius = CornerRadius(barWidth / 2, barWidth / 2)
            days.forEachIndexed { i, day ->
                val column = if (rtl) 6 - i else i
                val x = column * slot + (slot - barWidth) / 2
                val total = size.height * day.totalMs / (maxHours * HOUR).toFloat()
                if (total < 1f) {
                    val dot = 4.dp.toPx()
                    drawRoundRect(c.track, Offset(x, size.height - dot), Size(barWidth, dot), CornerRadius(dot / 2, dot / 2))
                    return@forEachIndexed
                }
                val bar = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = x,
                            top = size.height - total,
                            right = x + barWidth,
                            bottom = size.height,
                            topLeftCornerRadius = radius,
                            topRightCornerRadius = radius,
                            bottomLeftCornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                            bottomRightCornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                        ),
                    )
                }
                clipPath(bar) {
                    var top = size.height
                    day.parts.forEach { (color, ms) ->
                        val h = size.height * ms / (maxHours * HOUR).toFloat()
                        drawRect(color, topLeft = Offset(x, top - h), size = Size(barWidth, h))
                        top -= h
                    }
                }
            }
        }
        Text(
            formatHours(maxHours.toLong()),
            style = Hg.type.bodySmall,
            color = c.textTertiary,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
    Gap(8.dp)
    Row(Modifier.padding(end = 28.dp)) {
        days.forEach { day ->
            val isToday = day.date == today
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    day.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                    style = Hg.type.labelMedium,
                    color = if (isToday) c.accent else c.textSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
                Text(
                    shortHours(day.totalMs),
                    style = Hg.type.bodySmall,
                    color = c.textTertiary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun InsightsCard(insights: Insights) {
    val context = LocalContext.current
    val c = Hg.colors
    HgCard {
        CardTitle(stringResource(R.string.your_patterns), stringResource(R.string.from_last_n_weeks, 4))
        Gap(8.dp)
        if (insights.bestStartHour == null && insights.averageSessionMs == null) {
            Gap(4.dp)
            Text(
                stringResource(R.string.patterns_empty),
                style = Hg.type.bodyMedium,
                color = c.textSecondary,
            )
        }
        insights.bestStartHour?.let { h ->
            InsightRow(HgIcons.Clock, stringResource(R.string.insight_hours, hourText(context, h), hourText(context, (h + 2) % 24)))
        }
        insights.bestDay?.let { d ->
            InsightRow(HgIcons.Event, stringResource(R.string.insight_day, d.getDisplayName(TextStyle.FULL, Locale.getDefault())))
        }
        insights.averageSessionMs?.let { ms ->
            InsightRow(HgIcons.Timer, stringResource(R.string.insight_length, formatDuration(ms)))
        }
    }
}

@Composable
private fun InsightRow(icon: ImageVector, text: String) {
    val c = Hg.colors
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTile(icon, tint = c.accent, background = c.accent.copy(alpha = if (c.isDark) 0.12f else 0.14f))
        Spacer(Modifier.width(12.dp))
        Text(text, style = Hg.type.bodyMedium, color = c.text)
    }
}

@Composable
private fun Heatmap(totals: Map<LocalDate, Long>, current: Week, today: LocalDate, weeks: Int = 16) {
    val c = Hg.colors
    val base = c.accent
    val empty = c.raised
    val todayRing = c.text.copy(alpha = 0.7f)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(Modifier.fillMaxWidth().aspectRatio(weeks / 7f)) {
        val cell = size.width / weeks
        val gap = cell * 0.2f
        for (w in 0 until weeks) {
            val weekStart = current.startDate.minusWeeks((weeks - 1 - w).toLong())
            for (d in 0..6) {
                val date = weekStart.plusDays(d.toLong())
                if (date.isAfter(today)) continue
                val column = if (rtl) weeks - 1 - w else w
                val topLeft = Offset(column * cell + gap / 2, d * cell + gap / 2)
                val square = Size(cell - gap, cell - gap)
                val corner = CornerRadius(cell * 0.24f, cell * 0.24f)
                drawRoundRect(heatColor(totals[date] ?: 0L, base, empty), topLeft = topLeft, size = square, cornerRadius = corner)
                if (date == today) {
                    drawRoundRect(todayRing, topLeft = topLeft, size = square, cornerRadius = corner, style = Stroke(1.5.dp.toPx()))
                }
            }
        }
    }
    Gap(12.dp)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.less), style = Hg.type.bodySmall, color = c.textTertiary)
        listOf(0L, 30 * MINUTE, 90 * MINUTE, 150 * MINUTE, 4 * HOUR).forEach { ms ->
            Spacer(Modifier.width(4.dp))
            Box(Modifier.size(12.dp).background(heatColor(ms, base, empty), RoundedCornerShape(3.dp)))
        }
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.more_hours_a_day, formatHours(3)), style = Hg.type.bodySmall, color = c.textTertiary)
    }
}

private fun heatColor(ms: Long, base: Color, empty: Color): Color = when {
    ms <= 0L -> empty
    ms < HOUR -> base.copy(alpha = 0.30f)
    ms < 2 * HOUR -> base.copy(alpha = 0.55f)
    ms < 3 * HOUR -> base.copy(alpha = 0.80f)
    else -> base
}

@Composable
private fun LifetimeCard(lifetime: List<Pair<Goal, Long>>) {
    val c = Hg.colors
    val sorted = lifetime.sortedByDescending { it.second }
    val most = sorted.first().second.toFloat()
    HgCard {
        CardTitle(stringResource(R.string.all_time))
        sorted.forEach { (goal, ms) ->
            Gap(14.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                GoalDot(GoalPalette.color(goal.colorIndex))
                Spacer(Modifier.width(10.dp))
                Text(goal.name, style = Hg.type.bodyLarge, color = c.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(formatDuration(ms), style = Hg.type.labelLarge, color = c.text)
            }
            Gap(8.dp)
            SandBar(ms / most, GoalPalette.color(goal.colorIndex), height = 6.dp)
        }
    }
}

@Composable
private fun SessionRow(session: Session, goal: Goal?, zone: ZoneId, onClick: () -> Unit) {
    val c = Hg.colors
    HgCard(onClick = onClick, shape = RoundedCornerShape(22.dp), padding = PaddingValues(14.dp)) {
        Row {
            if (goal != null) {
                GoalTile(goal.emoji, goal.name, GoalPalette.color(goal.colorIndex), size = 38.dp)
            } else {
                Box(Modifier.size(38.dp).background(c.raised, RoundedCornerShape(13.dp)))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        goal?.name ?: stringResource(R.string.deleted_goal),
                        style = Hg.type.labelLarge,
                        color = c.text,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(formatDuration(session.totalMs), style = Hg.type.labelLarge, color = c.text)
                }
                Gap(2.dp)
                val day = formatWeekdayDate(toDate(session.start, zone))
                Text(
                    if (session.manual) {
                        stringResource(R.string.day_added_by_hand, day)
                    } else {
                        "$day · ${timeOfDay(session.start)} – ${timeOfDay(session.end)}" +
                            if (session.segments.size > 1) {
                                " · " + pluralStringResource(R.plurals.n_breaks, session.segments.size - 1, session.segments.size - 1)
                            } else {
                                ""
                            }
                    },
                    style = Hg.type.bodySmall,
                    color = c.textSecondary,
                )
                if (session.did.isNotBlank()) {
                    Gap(8.dp)
                    Text(session.did, style = Hg.type.bodyMedium, color = c.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                if (session.next.isNotBlank()) {
                    Gap(4.dp)
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(HgIcons.ArrowUpRight, null, Modifier.padding(top = 1.dp).size(14.dp), tint = c.accent)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.next_step, session.next), style = Hg.type.bodySmall, color = c.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

private fun hourText(context: Context, hour: Int): String {
    val cal = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, 0)
    }
    return android.text.format.DateFormat.getTimeFormat(context).format(cal.time)
}

/** "3.4h", "25m" or "–": short enough for seven columns. */
private fun shortHours(ms: Long): String = when {
    ms < MINUTE -> "–"
    ms < HOUR -> formatDuration(ms)
    else -> formatHoursDecimal(ms)
}
