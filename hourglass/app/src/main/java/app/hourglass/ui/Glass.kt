package app.hourglass.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import app.hourglass.ui.theme.Hg
import kotlin.math.min
import kotlin.random.Random

enum class GlassState { RUNNING, PAUSED, LOCKED }

/**
 * The hourglass: the app's signature. [left] is how much sand is still in the top bulb (0 to 1);
 * the rest lies in the bottom one. While it runs, a thin stream falls through the waist. Locked
 * sessions get sand-colored caps and a lock at the waist.
 */
@Composable
fun Glass(
    left: Float,
    color: Color,
    state: GlassState,
    modifier: Modifier = Modifier,
    showLock: Boolean = state == GlassState.LOCKED,
) {
    val colors = Hg.colors
    // The moving values are only read while drawing, so a running glass is redrawn each frame
    // without being rebuilt.
    val sand = animateFloatAsState(left.coerceIn(0f, 1f), tween(900), label = "sand")
    val flowing = state != GlassState.PAUSED && left > 0.002f && left < 0.998f
    val fall = if (flowing) {
        val transition = rememberInfiniteTransition(label = "stream")
        transition.animateFloat(0f, 20f, infiniteRepeatable(tween(700, easing = LinearEasing)), label = "fall")
    } else {
        null
    }
    val outline = remember { GlassShape.outline() }
    val grains = remember { GlassShape.grains() }
    BoxWithConstraints(modifier.aspectRatio(GlassShape.W / GlassShape.H), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val shown = sand.value
            val phase = fall?.value ?: 0f
            val s = size.width / GlassShape.W
            // Lines keep a readable width when the glass is drawn small.
            val line = maxOf(2f * s, 1.2.dp.toPx()) / s
            val locked = state == GlassState.LOCKED
            drawCircle(
                Brush.radialGradient(
                    listOf(color.copy(alpha = if (state == GlassState.PAUSED) 0.10f else if (colors.isDark) 0.28f else 0.22f), Color.Transparent),
                    center = Offset(GlassShape.CX * s, GlassShape.WAIST * s),
                    radius = 140f * s,
                ),
                radius = 140f * s,
                center = Offset(GlassShape.CX * s, GlassShape.WAIST * s),
            )
            withTransform({ scale(s, s, pivot = Offset.Zero) }) {
                drawPath(outline, colors.text.copy(alpha = if (colors.isDark) 0.035f else 0.045f))
                GlassShape.topSand(shown)?.let { drawPath(it, color) }
                val bottom = GlassShape.bottomSand(1f - shown)
                var peak = GlassShape.BOT - 3f
                if (bottom != null) {
                    drawPath(bottom.first, color)
                    peak = bottom.second
                    val grain = if (colors.isDark) Color.White.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.12f)
                    grains.forEach { (fx, fy, r) ->
                        val gy = peak + 10f + fy * (GlassShape.BOT - peak - 18f)
                        if (gy > peak + 6f) {
                            val half = (GlassShape.at(GlassShape.bottomWall, gy).x - GlassShape.CX) * 0.8f
                            drawCircle(grain, r, Offset(GlassShape.CX + fx * half, gy))
                        }
                    }
                }
                if (flowing) {
                    drawLine(
                        color.copy(alpha = 0.9f),
                        Offset(GlassShape.CX, GlassShape.WAIST - 4f),
                        Offset(GlassShape.CX, peak),
                        strokeWidth = maxOf(2f, line),
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 3f), -phase),
                    )
                }
                drawHighlights(colors.isDark)
                drawPath(
                    outline,
                    if (locked) colors.accent.copy(alpha = 0.75f) else colors.glass,
                    style = Stroke(width = line),
                )
                val cap = if (locked) colors.accent else colors.text.copy(alpha = 0.88f)
                val capSize = Size(2 * GlassShape.BW + 16f, 12f)
                drawRoundRect(cap, Offset(GlassShape.CX - GlassShape.BW - 8f, GlassShape.TOP - 12f), capSize, CornerRadius(6f))
                drawRoundRect(cap, Offset(GlassShape.CX - GlassShape.BW - 8f, GlassShape.BOT), capSize, CornerRadius(6f))
            }
        }
        if (showLock) {
            val badge = (maxWidth * 0.18f).coerceIn(20.dp, 40.dp)
            Box(Modifier.size(badge).background(colors.accent, CircleShape), contentAlignment = Alignment.Center) {
                Icon(HgIcons.Lock, null, Modifier.size(badge * 0.5f), tint = colors.onPrimary)
            }
        }
    }
}

private fun DrawScope.drawHighlights(dark: Boolean) {
    val a = Path().apply {
        moveTo(42f, 40f)
        cubicTo(40f, 82f, 60f, 98f, 78f, 120f)
    }
    val b = Path().apply {
        moveTo(76f, 184f)
        cubicTo(56f, 206f, 38f, 216f, 42f, 260f)
    }
    drawPath(a, Color.White.copy(alpha = if (dark) 0.22f else 0.75f), style = Stroke(3f, cap = StrokeCap.Round))
    drawPath(b, Color.White.copy(alpha = if (dark) 0.14f else 0.55f), style = Stroke(3f, cap = StrokeCap.Round))
}

/** The glass's shape in a 200 × 300 box, as in the Figma component. */
private object GlassShape {
    const val W = 200f
    const val H = 300f
    const val CX = 100f
    const val TOP = 18f
    const val BOT = 282f
    const val WAIST = 150f
    private const val NECK = 6f
    const val BW = 74f

    private val topCurve = listOf(
        Offset(CX + BW - 6, TOP), Offset(CX + BW + 4, TOP + 70), Offset(CX + NECK + 4, WAIST - 36), Offset(CX + NECK, WAIST),
    )
    private val bottomCurve = listOf(
        Offset(CX + NECK, WAIST), Offset(CX + NECK + 4, WAIST + 36), Offset(CX + BW + 4, BOT - 70), Offset(CX + BW - 6, BOT),
    )

    private fun m(p: Offset) = Offset(2 * CX - p.x, p.y)

    private fun bez(c: List<Offset>, t: Float): Offset {
        val u = 1 - t
        val a = u * u * u
        val b = 3 * u * u * t
        val d = 3 * u * t * t
        val e = t * t * t
        return Offset(a * c[0].x + b * c[1].x + d * c[2].x + e * c[3].x, a * c[0].y + b * c[1].y + d * c[2].y + e * c[3].y)
    }

    /** The inside of a wall, a little in from the glass, where the sand touches it. */
    private fun sample(c: List<Offset>, k: Float) = (0..48).map { i ->
        val p = bez(c, i / 48f)
        Offset(CX + (p.x - CX) * k, p.y)
    }

    private val topWall = sample(topCurve, 0.92f)
    val bottomWall = sample(bottomCurve, 0.92f)

    fun at(points: List<Offset>, y: Float): Offset {
        for (i in 1 until points.size) {
            val p0 = points[i - 1]
            val p1 = points[i]
            if ((p0.y - y) * (p1.y - y) <= 0f && p1.y != p0.y) return Offset(p0.x + (p1.x - p0.x) * (y - p0.y) / (p1.y - p0.y), y)
        }
        return points.last()
    }

    fun outline() = Path().apply {
        val t = topCurve
        val b = bottomCurve
        moveTo(m(t[0]).x, m(t[0]).y)
        lineTo(t[0].x, t[0].y)
        cubicTo(t[1].x, t[1].y, t[2].x, t[2].y, t[3].x, t[3].y)
        cubicTo(b[1].x, b[1].y, b[2].x, b[2].y, b[3].x, b[3].y)
        lineTo(m(b[3]).x, m(b[3]).y)
        cubicTo(m(b[2]).x, m(b[2]).y, m(b[1]).x, m(b[1]).y, m(b[0]).x, m(b[0]).y)
        cubicTo(m(t[2]).x, m(t[2]).y, m(t[1]).x, m(t[1]).y, m(t[0]).x, m(t[0]).y)
        close()
    }

    /** The sand still to fall: a surface that dips in the middle as it drains. */
    fun topSand(left: Float): Path? {
        if (left <= 0.01f) return null
        val y = WAIST - left * (WAIST - (TOP + 16))
        val dip = min(9f, (WAIST - y) * 0.22f)
        val r = at(topWall, y)
        val l = m(r)
        val below = topWall.filter { it.y > y }
        return Path().apply {
            moveTo(l.x, l.y)
            quadraticTo(CX, y + 2 * dip, r.x, r.y)
            below.forEach { lineTo(it.x, it.y) }
            below.asReversed().forEach { lineTo(m(it).x, m(it).y) }
            close()
        }
    }

    /** The sand that has fallen: a mound, and where its peak is. */
    fun bottomSand(done: Float): Pair<Path, Float>? {
        if (done <= 0.01f) return null
        val floor = BOT - 3
        val y = floor - done.coerceAtMost(1f) * (floor - (WAIST + 30))
        val peak = y - min(18f, (BOT - y) * 0.38f)
        val r = at(bottomWall, y)
        val l = m(r)
        val side = bottomWall.filter { it.y > y && it.y < floor }
        val rb = at(bottomWall, floor)
        val path = Path().apply {
            moveTo(l.x, l.y)
            quadraticTo(CX, 2 * peak - y, r.x, r.y)
            side.forEach { lineTo(it.x, it.y) }
            lineTo(rb.x, rb.y)
            lineTo(m(rb).x, m(rb).y)
            side.asReversed().forEach { lineTo(m(it).x, m(it).y) }
            close()
        }
        return path to peak
    }

    /** Fixed specks in the fallen sand, as (x from -1 to 1, depth from 0 to 1, radius). */
    fun grains(): List<Triple<Float, Float, Float>> {
        val random = Random(7)
        return List(16) { Triple(random.nextFloat() * 2 - 1, random.nextFloat(), 0.8f + random.nextFloat() * 1.2f) }
    }
}
