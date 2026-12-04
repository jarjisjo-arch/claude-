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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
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
import app.hourglass.logic.hourOfDayTotals
import app.hourglass.logic.msInWeek
import app.hourglass.logic.plural
import app.hourglass.logic.segmentsFor
import app.hourglass.logic.targetFor
import app.hourglass.logic.toDate
import app.hourglass.logic.weekOf
import app.hourglass.logic.weekResult
import app.hourglass.session.SessionController
import app.hourglass.ui.theme.GoalPalette
import app.hourglass.ui.theme.StatusColors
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(data: AppData, now: Long, initialOffset: Int, nav: Nav) {
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    val current = weekOf(now, firstDayOf(data.settings), zone)
    var offset by remember { mutableIntStateOf(initialOffset.coerceAtMost(0)) }
    val week = current.plusWeeks(offset.toLong())
    val earliestMs = listOfNotNull(data.goals.minOfOrNull { it.createdAt }, data.sessions.minOfOrNull { it.start }).minOrNull()
    val canGoBack = earliestMs != null && week.startMs > earliestMs
    val review = remember(data, week, now / MINUTE) { buildReview(data, week, now, zone) }
    var editing by remember { mutableStateOf<Session?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Weekly review") },
                navigationIcon = { IconButton(onClick = nav.back) { Icon(HgIcons.Back, "Back") } },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "selector") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { offset-- }, enabled = canGoBack) { Icon(HgIcons.ChevronLeft, "Previous week") }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            when (offset) {
                                0 -> "This week"
                                -1 -> "Last week"
                                else -> "${-offset} weeks ago"
                            },
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            formatRange(week.startDate, week.lastDate),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { offset++ }, enabled = offset < 0) { Icon(HgIcons.ChevronRight, "Next week") }
                }
            }
            item(key = "summary") { SummaryCard(review) }
            items(review.goals, key = { "g" + it.goal.id }) { GoalWeekCard(it) }
            if (review.goals.isNotEmpty()) {
                item(key = "chart") {
                    Card {
                        Column(Modifier.padding(16.dp)) {
                            Text("Hours per day", style = MaterialTheme.typography.titleSmall)
                            Gap(12.dp)
                            DailyChart(review.days)
                        }
                    }
                }
                item(key = "insights") { InsightsCard(review.insights) }
                item(key = "heatmap") {
                    Card {
                        Column(Modifier.padding(16.dp)) {
                            Text("Last 16 weeks", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Each square is a day, each column a week. Darker means more time.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Gap(12.dp)
                            Heatmap(review.heatmap, current, toDate(now, zone))
                        }
                    }
                }
            }
            if (review.lifetime.isNotEmpty()) {
                item(key = "lifetime") {
                    Card {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("All time", style = MaterialTheme.typography.titleSmall)
                            review.lifetime.sortedByDescending { it.second }.forEach { (goal, ms) ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    GoalDot(GoalPalette.color(goal.colorIndex))
                                    Spacer(Modifier.width(8.dp))
                                    Text(goal.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                    Text(formatDuration(ms), style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    }
                }
            }
            item(key = "sessions-title") {
                Text("Sessions", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                if (review.sessions.isEmpty()) {
                    Text(
                        "No sessions this week.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        "Tap a session to add notes or delete it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
private fun SummaryCard(review: Review) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            val reached = review.goals.count { it.result == WeekResult.REACHED }
            val title = when {
                review.goals.isEmpty() -> "No goals this week"
                !review.finished -> "In progress: $reached of ${review.goals.size} reached so far"
                reached == review.goals.size -> "Every goal reached 🎉"
                else -> "$reached of ${review.goals.size} goals reached"
            }
            Text(title, style = MaterialTheme.typography.titleLarge)
            Gap(4.dp)
            Text(
                "Total focus time: ${formatDuration(review.totalMs)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GoalWeekCard(g: GoalWeek) {
    val color = GoalPalette.color(g.goal.colorIndex)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GoalDot(color)
                Spacer(Modifier.width(8.dp))
                Text(g.goal.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                when (g.result) {
                    WeekResult.REACHED -> StatusChip("Reached", StatusColors.good)
                    WeekResult.MINIMUM -> StatusChip("Minimum reached", MaterialTheme.colorScheme.primary)
                    WeekResult.MISSED -> StatusChip("Not reached", StatusColors.warn)
                    WeekResult.IN_PROGRESS -> StatusChip("In progress", MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Gap(8.dp)
            Text(
                "${formatDuration(g.doneMs)} of ${formatDuration(g.target.targetMs)}" +
                    (g.target.minimumMs?.let { " (minimum ${formatDuration(it)})" } ?: ""),
                style = MaterialTheme.typography.bodyMedium,
            )
            Gap(8.dp)
            val target = g.target.targetMs.toFloat()
            ProgressTrack(g.doneMs / target, color, marker = g.target.minimumMs?.let { it / target })
        }
    }
}

@Composable
private fun DailyChart(days: List<DayBar>) {
    val maxHours = ceil(maxOf(days.maxOf { it.totalMs }, HOUR).toDouble() / HOUR).toInt()
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(verticalAlignment = Alignment.Top) {
        Canvas(Modifier.weight(1f).height(140.dp)) {
            val step = when {
                maxHours <= 4 -> 1
                maxHours <= 8 -> 2
                else -> 4
            }
            for (h in 0..maxHours step step) {
                val y = size.height - size.height * h / maxHours
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            }
            val slot = size.width / 7
            val barWidth = slot * 0.55f
            days.forEachIndexed { i, day ->
                val column = if (rtl) 6 - i else i
                val x = column * slot + (slot - barWidth) / 2
                var top = size.height
                day.parts.forEach { (color, ms) ->
                    val h = size.height * ms / (maxHours * HOUR).toFloat()
                    drawRect(color, topLeft = Offset(x, top - h), size = Size(barWidth, h))
                    top -= h
                }
            }
        }
        Text(
            "${maxHours}h",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
    Gap(6.dp)
    Row(Modifier.padding(end = 24.dp)) {
        days.forEach { day ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    day.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                )
                Text(
                    shortHours(day.totalMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Your patterns (last 4 weeks)", style = MaterialTheme.typography.titleSmall)
            if (insights.bestStartHour == null && insights.averageSessionMs == null) {
                Text(
                    "After a couple of hours of sessions, you'll see when you focus best here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            insights.bestStartHour?.let { h ->
                Text(
                    "You do the most between ${hourText(context, h)} and ${hourText(context, (h + 2) % 24)}.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            insights.bestDay?.let { d ->
                Text(
                    "Your strongest day is ${d.getDisplayName(TextStyle.FULL, Locale.getDefault())}.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            insights.averageSessionMs?.let { ms ->
                Text("Your sessions last ${formatDuration(ms)} on average.", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun Heatmap(totals: Map<LocalDate, Long>, current: Week, today: LocalDate, weeks: Int = 16) {
    val base = MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.surfaceVariant
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(Modifier.fillMaxWidth().aspectRatio(weeks / 7f)) {
        val cell = size.width / weeks
        val gap = cell * 0.18f
        for (w in 0 until weeks) {
            val weekStart = current.startDate.minusWeeks((weeks - 1 - w).toLong())
            for (d in 0..6) {
                val date = weekStart.plusDays(d.toLong())
                if (date.isAfter(today)) continue
                val column = if (rtl) weeks - 1 - w else w
                drawRoundRect(
                    heatColor(totals[date] ?: 0L, base, empty),
                    topLeft = Offset(column * cell + gap / 2, d * cell + gap / 2),
                    size = Size(cell - gap, cell - gap),
                    cornerRadius = CornerRadius(cell * 0.2f, cell * 0.2f),
                )
            }
        }
    }
    Gap(8.dp)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Less", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        listOf(0L, 30 * MINUTE, 90 * MINUTE, 150 * MINUTE, 4 * HOUR).forEach { ms ->
            Spacer(Modifier.width(4.dp))
            Box(Modifier.size(12.dp).background(heatColor(ms, base, empty), RoundedCornerShape(3.dp)))
        }
        Spacer(Modifier.width(4.dp))
        Text("More (3h+ a day)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
private fun SessionRow(session: Session, goal: Goal?, zone: ZoneId, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(12.dp)) {
            Box(Modifier.padding(top = 5.dp)) {
                GoalDot(goal?.let { GoalPalette.color(it.colorIndex) } ?: MaterialTheme.colorScheme.outline)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "${goal?.name ?: "Deleted goal"} · ${formatDuration(session.totalMs)}",
                    style = MaterialTheme.typography.bodyLarge,
                )
                val day = formatWeekdayDate(toDate(session.start, zone))
                Text(
                    if (session.manual) "$day · logged by hand"
                    else "$day · ${timeOfDay(session.start)} – ${timeOfDay(session.end)}" +
                        if (session.segments.size > 1) " · ${plural(session.segments.size - 1, "break")}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (session.did.isNotBlank()) {
                    Gap(4.dp)
                    Text(session.did, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
                }
                if (session.next.isNotBlank()) {
                    Text(
                        "Next: ${session.next}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                    )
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
    ms < HOUR -> "${ms / MINUTE}m"
    else -> String.format(Locale.getDefault(), "%.1fh", ms.toDouble() / HOUR)
}
