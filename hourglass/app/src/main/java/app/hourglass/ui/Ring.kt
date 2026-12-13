package app.hourglass.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.hourglass.ui.theme.Hg

enum class RingState { RUNNING, PAUSED, LOCKED }

/**
 * A ring of time, the app's signature: a dim track, and a glowing arc in [color] for the share of
 * time [left] (0 to 1), from the top, clockwise in every language, like a clock. A paused ring
 * dims; a locked one turns sand-gold. [content] sits in the middle.
 */
@Composable
fun TimeRing(
    left: Float,
    color: Color,
    modifier: Modifier = Modifier,
    state: RingState = RingState.RUNNING,
    stroke: Dp = 10.dp,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val c = Hg.colors
    val shown by animateFloatAsState(left.coerceIn(0f, 1f), tween(900), label = "ring")
    val arc = when (state) {
        RingState.LOCKED -> c.accent
        RingState.PAUSED -> color.copy(alpha = 0.45f)
        RingState.RUNNING -> color
    }
    val glow = if (state == RingState.PAUSED) 0.05f else 0.16f
    val track = c.track
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = stroke.toPx()
            val r = size.minDimension / 2
            // A soft glow behind the ring.
            drawCircle(Brush.radialGradient(listOf(arc.copy(alpha = glow), Color.Transparent), center, r), r, center)
            // Room for the arc's own glow, which is wider than the line.
            val inset = w * 1.2f
            val topLeft = Offset(inset, inset)
            val box = Size(size.width - 2 * inset, size.height - 2 * inset)
            drawArc(track, -90f, 360f, false, topLeft, box, style = Stroke(w))
            val sweep = 360f * shown
            if (sweep > 0.5f) {
                drawArc(arc.copy(alpha = 0.22f), -90f, sweep, false, topLeft, box, style = Stroke(w * 2.2f, cap = StrokeCap.Round))
                drawArc(arc, -90f, sweep, false, topLeft, box, style = Stroke(w, cap = StrokeCap.Round))
            }
        }
        content()
    }
}
