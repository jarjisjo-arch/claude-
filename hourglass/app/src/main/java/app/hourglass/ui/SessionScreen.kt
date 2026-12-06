package app.hourglass.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hourglass.data.AppData
import app.hourglass.focus.PermissionState
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.formatClock
import app.hourglass.logic.progressFor
import app.hourglass.session.SessionController
import app.hourglass.ui.theme.ClockStyle
import app.hourglass.ui.theme.GoalPalette
import app.hourglass.ui.theme.OnGoalColor
import java.time.ZoneId

/**
 * The full-screen timer. The big number is the idea Hourglass started from: the time you still
 * have to give this goal this week, counting down while you work.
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
    val resumeTick = rememberResumeTick()
    val perms = remember(resumeTick) { PermissionState.read(context) }
    val progress = data.progressFor(goal, now, firstDayOf(data.settings), ZoneId.systemDefault())
    val color = GoalPalette.color(goal.colorIndex)
    val targetMs = progress.target.targetMs
    val remaining = targetMs - progress.doneMs

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = nav.back) { Icon(HgIcons.ExpandMore, "Back to your goals") }
                Spacer(Modifier.weight(1f))
                SessionStatusChip(active, now, color)
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                GoalAvatar(goal.emoji, goal.name, color, 40.dp)
                Spacer(Modifier.width(12.dp))
                Text(goal.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.size(28.dp))
            ProgressRing(
                progress = progress.doneMs.toFloat() / targetMs,
                color = color,
                modifier = Modifier.size(280.dp),
                stroke = 18.dp,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (remaining > 0) formatClock(remaining, roundUp = true) else "+" + formatClock(-remaining),
                        style = MaterialTheme.typography.displayMedium.merge(ClockStyle),
                    )
                    Text(
                        if (remaining > 0) "left this week" else "goal reached 🎉",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.size(28.dp))
            SessionLine(active, now, color, centered = true)
            Spacer(Modifier.weight(1f))
            FocusStatus(active.focus(goal), perms, running = active.isRunning, onSetup = { nav.focusSetup() })
            Spacer(Modifier.size(20.dp))
            if (active.isLocked(now)) {
                LockedNote(active, color)
            } else {
                PauseAndStop(active.isRunning, color)
            }
            Spacer(Modifier.size(24.dp))
        }
    }
}

@Composable
private fun PauseAndStop(running: Boolean, color: androidx.compose.ui.graphics.Color) {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(40.dp), verticalAlignment = Alignment.Top) {
        BigButton(
            label = if (running) "Pause" else "Resume",
            filled = false,
            color = color,
            onClick = {
                if (running) SessionController.pause(context) else SessionController.resume(context)
            },
        ) { Icon(if (running) HgIcons.Pause else HgIcons.Play, null, Modifier.size(32.dp)) }
        BigButton(
            label = "Stop",
            filled = true,
            color = color,
            onClick = { SessionController.stop(context, SessionController.StopReason.IN_APP) },
        ) { Icon(HgIcons.Stop, null, Modifier.size(32.dp)) }
    }
}

@Composable
private fun BigButton(
    label: String,
    filled: Boolean,
    color: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (filled) {
            FilledIconButton(
                onClick = onClick,
                modifier = Modifier.size(76.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = color, contentColor = OnGoalColor),
            ) { icon() }
        } else {
            FilledTonalIconButton(
                onClick = onClick,
                modifier = Modifier.size(76.dp),
                colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = color.copy(alpha = 0.18f)),
            ) { icon() }
        }
        Spacer(Modifier.size(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}
