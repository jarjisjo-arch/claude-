package app.hourglass.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hourglass.R
import app.hourglass.data.AppData
import app.hourglass.focus.PermissionState
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.formatClock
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
            .background(Brush.verticalGradient(0f to color.copy(alpha = if (c.isDark) 0.10f else 0.12f), 0.55f to Color.Transparent)),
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
            Gap(10.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                GoalTile(goal.emoji, goal.name, color, size = 34.dp)
                Spacer(Modifier.width(10.dp))
                Text(goal.name, style = Hg.type.titleSmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
                Glass(
                    left = glassLeft(active, now, progress),
                    color = color,
                    state = glassState(active, now),
                    modifier = Modifier.heightIn(max = 320.dp).fillMaxHeight(),
                )
            }
            FixedDigits(
                if (remaining > 0) formatClock(remaining, roundUp = true) else "+" + formatClock(-remaining),
                style = Hg.type.hero.copy(fontSize = Hg.type.hero.fontSize * 0.84f),
                color = c.text,
            )
            Text(
                stringResource(if (remaining > 0) R.string.left_this_week else R.string.extra_this_week),
                style = Hg.type.bodyLarge,
                color = c.textSecondary,
            )
            Gap(16.dp)
            SessionLine(active, now, color, centered = true)
            Gap(18.dp)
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
                .size(74.dp)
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
