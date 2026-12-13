package app.hourglass.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hourglass.R
import app.hourglass.data.ActiveSession
import app.hourglass.data.AppData
import app.hourglass.focus.PermissionState
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.formatClock
import app.hourglass.logic.formatDuration
import app.hourglass.logic.progressFor
import app.hourglass.session.SessionController
import app.hourglass.ui.theme.GoalPalette
import app.hourglass.ui.theme.Hg
import app.hourglass.ui.theme.OnGoalColor
import java.time.ZoneId

/**
 * The full-screen timer. The hourglass shows this session's sand running out (or the week's,
 * for a session with no limit); the big number is the idea Hourglass started from: the time you
 * still have to give this goal this week, counting down while you work.
 */
@Composable
fun SessionScreen(data: AppData, now: Long, nav: Nav) {
    val context = LocalContext.current
    val active = data.active
    val goal = data.goal(active?.goalId)
    if (active == null || goal == null) {
        // The session ended (here, from the notification, or when its time was up).
        LaunchedEffect(Unit) { nav.back() }
        return
    }
    val c = Hg.colors
    val resumeTick = rememberResumeTick()
    val perms = remember(resumeTick) { PermissionState.read(context) }
    val progress = data.progressFor(goal, now, firstDayOf(data.settings), ZoneId.systemDefault())
    val color = GoalPalette.color(goal.colorIndex)
    val remaining = progress.target.targetMs - progress.doneMs
    val locked = active.isLocked(now)

    Box(
        Modifier
            .fillMaxSize()
            .background(c.canvas)
            .background(Brush.verticalGradient(0f to color.copy(alpha = 0.07f), 0.55f to Color.Transparent)),
    ) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                HgIconButton(HgIcons.ExpandMore, stringResource(R.string.back_to_goals), nav.back)
                Spacer(Modifier.weight(1f))
                SessionStatusPill(active, now, goal)
            }
            Gap(6.dp)
            GoalChip(goal.emoji, goal.name, color)
            // The ring of time: the arc is what's left of the goal's week, the big number in it the same.
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                val ring = minOf(maxWidth, maxHeight, 330.dp)
                val reached = remaining <= 0
                TimeRing(
                    left = if (reached) 1f else ringLeft(progress),
                    color = if (reached) c.good else color,
                    modifier = Modifier.size(ring),
                    state = ringState(active, now),
                    stroke = 12.dp,
                ) {
                    Column(Modifier.widthIn(max = ring * 0.74f), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (locked) {
                            Icon(HgIcons.Lock, null, Modifier.size(22.dp), tint = c.accent)
                            Gap(8.dp)
                        }
                        FixedDigits(
                            if (remaining > 0) formatClock(remaining, roundUp = true) else "+" + formatClock(-remaining),
                            style = Hg.type.hero.copy(fontSize = (ring.value * 0.15f).sp, lineHeight = (ring.value * 0.18f).sp),
                            color = c.text,
                        )
                        Gap(4.dp)
                        Text(
                            if (remaining > 0) {
                                stringResource(R.string.left_of_your_week, formatDuration(progress.target.targetMs))
                            } else {
                                stringResource(R.string.extra_this_week)
                            },
                            style = Hg.type.bodyMedium,
                            color = c.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            SessionCard(active, now, color)
            Gap(16.dp)
            FocusStatus(active.focus(goal), perms, running = active.isRunning, onSetup = { nav.focusSetup() })
            Gap(18.dp)
            if (locked) {
                LockedNote(active)
            } else {
                PauseAndStop(active.isRunning, color)
            }
            Gap(12.dp)
        }
    }
    BlockingDialogs(active, goal, perms)
}

/** The goal's name and emoji on a soft pill of its color. */
@Composable
private fun GoalChip(emoji: String, name: String, color: Color) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.32f), CircleShape)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (emoji.isNotBlank()) {
            Text(emoji, style = Hg.type.bodyLarge)
            Spacer(Modifier.width(8.dp))
        }
        Text(name, style = Hg.type.labelLarge, color = Hg.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** "This session 0:25:00 of 1h", its bar, and when it ends. */
@Composable
private fun SessionCard(active: ActiveSession, now: Long, color: Color) {
    val c = Hg.colors
    val elapsed = active.elapsedMs(now)
    val planned = active.plannedMs
    val end = active.plannedEndAt()
    HgCard(padding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.this_session), style = Hg.type.labelLarge, color = c.text, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Text(
                if (planned != null) stringResource(R.string.x_of_y, formatClock(elapsed), formatDuration(planned)) else formatClock(elapsed),
                style = Hg.type.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = c.textSecondary,
            )
        }
        val note = when {
            planned != null -> end?.takeIf { !active.isLocked(now) }?.let { stringResource(R.string.ends_at, timeOfDay(it)) }
            !active.isRunning -> stringResource(R.string.paused)
            else -> null
        }
        if (planned != null) {
            Gap(12.dp)
            SandBar(elapsed.toFloat() / planned, color, height = 6.dp)
        }
        if (note != null) {
            Gap(10.dp)
            Text(note, style = Hg.type.bodySmall, color = c.textSecondary)
        }
    }
}

@Composable
private fun PauseAndStop(running: Boolean, color: Color) {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(44.dp), verticalAlignment = Alignment.Top) {
        BigRoundButton(
            label = stringResource(if (running) R.string.pause else R.string.resume),
            icon = if (running) HgIcons.Pause else HgIcons.Play,
            fill = Hg.colors.raised,
            content = Hg.colors.text,
            onClick = { if (running) SessionController.pause(context) else SessionController.resume(context) },
        )
        BigRoundButton(
            label = stringResource(R.string.stop),
            icon = HgIcons.Stop,
            fill = color,
            content = OnGoalColor,
            onClick = { SessionController.stop(context, SessionController.StopReason.IN_APP) },
        )
    }
}

/** A big round button with its name underneath; both are one button. */
@Composable
private fun BigRoundButton(label: String, icon: ImageVector, fill: Color, content: Color, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    // No clip here: a longer label (Arabic "إيقاف مؤقت") is wider than the circle.
    Column(
        Modifier
            .clickable(interaction, null, role = Role.Button, onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(70.dp)
                .clip(CircleShape)
                .background(fill)
                .indication(interaction, ripple(color = content)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(30.dp), tint = content)
        }
        Gap(8.dp)
        Text(label, style = Hg.type.labelLarge, color = Hg.colors.text)
    }
}
