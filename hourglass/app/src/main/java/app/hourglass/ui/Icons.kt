package app.hourglass.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The app's icons, drawn for the redesign: 24dp, 2dp rounded strokes (a few are filled), in the
 * style of Lucide (ISC license). Kept as path data so the app doesn't need an icon library.
 */
object HgIcons {
    private class Part(val path: String, val filled: Boolean)

    private fun line(path: String) = Part(path, filled = false)
    private fun solid(path: String) = Part(path, filled = true)

    private fun circle(cx: Float, cy: Float, r: Float) =
        "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

    private fun rect(x: Float, y: Float, w: Float, h: Float, r: Float) =
        "M${x + r} ${y}h${w - 2 * r}a$r $r 0 0 1 $r ${r}v${h - 2 * r}a$r $r 0 0 1 ${-r} ${r}h${-(w - 2 * r)}" +
            "a$r $r 0 0 1 ${-r} ${-r}v${-(h - 2 * r)}a$r $r 0 0 1 $r ${-r}z"

    private fun icon(name: String, vararg parts: Part, mirror: Boolean = false): ImageVector {
        val builder = ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
            autoMirror = mirror,
        )
        parts.forEach { part ->
            if (part.filled) {
                builder.addPath(pathData = addPathNodes(part.path), fill = SolidColor(Color.Black))
            } else {
                builder.addPath(
                    pathData = addPathNodes(part.path),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 2f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }
        return builder.build()
    }

    val Add by lazy { icon("Add", line("M12 5v14M5 12h14")) }
    val Remove by lazy { icon("Remove", line("M5 12h14")) }
    val Play by lazy { icon("Play", solid("M7 4.8v14.4c0 .8.9 1.3 1.6.9l11.5-7.2c.6-.4.6-1.4 0-1.8L8.6 3.9C7.9 3.5 7 4 7 4.8z")) }
    val Pause by lazy { icon("Pause", solid(rect(6f, 4f, 4f, 16f, 1.5f)), solid(rect(14f, 4f, 4f, 16f, 1.5f))) }
    val Stop by lazy { icon("Stop", solid(rect(5f, 5f, 14f, 14f, 3f))) }
    val More by lazy { icon("More", solid(circle(5f, 12f, 1.8f)), solid(circle(12f, 12f, 1.8f)), solid(circle(19f, 12f, 1.8f))) }
    val Close by lazy { icon("Close", line("M18 6 6 18M6 6l12 12")) }
    val Check by lazy { icon("Check", line("M20 6 9 17l-5-5")) }
    val ChevronRight by lazy { icon("ChevronRight", line("m9 18 6-6-6-6"), mirror = true) }
    val ChevronLeft by lazy { icon("ChevronLeft", line("m15 18-6-6 6-6"), mirror = true) }
    val ExpandMore by lazy { icon("ExpandMore", line("m6 9 6 6 6-6")) }
    val ExpandLess by lazy { icon("ExpandLess", line("m6 15 6-6 6 6")) }
    val Back by lazy { icon("Back", line("M19 12H5M12 19l-7-7 7-7"), mirror = true) }
    val ArrowUpRight by lazy { icon("ArrowUpRight", line("M7 17 17 7M7 7h10v10")) }
    val Lock by lazy { icon("Lock", line(rect(4f, 11f, 16f, 10f, 2.5f)), line("M8 11V7a4 4 0 0 1 8 0v4")) }
    val Unlock by lazy { icon("Unlock", line(rect(4f, 11f, 16f, 10f, 2.5f)), line("M8 11V7a4 4 0 0 1 7.75-1.4")) }
    val Bell by lazy { icon("Bell", line("M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9"), line("M10.3 21a1.94 1.94 0 0 0 3.4 0")) }
    val Repeat by lazy {
        icon(
            "Repeat",
            line("m17 2 4 4-4 4"),
            line("M3 11v-1a4 4 0 0 1 4-4h14"),
            line("m7 22-4-4 4-4"),
            line("M21 13v1a4 4 0 0 1-4 4H3"),
        )
    }
    val Event by lazy { icon("Event", line(rect(3f, 4f, 18f, 18f, 2.5f)), line("M16 2v4M8 2v4M3 10h18")) }
    val Clock by lazy { icon("Clock", line(circle(12f, 12f, 9f)), line("M12 7v5l3 2")) }
    val Timer by lazy { icon("Timer", line("M10 2h4M12 14l3-3"), line(circle(12f, 14f, 8f))) }
    val Hourglass by lazy {
        icon(
            "Hourglass",
            line("M6 2h12M6 22h12"),
            line("M7.5 2c0 5 4.5 6.5 4.5 10S7.5 17 7.5 22M16.5 2c0 5-4.5 6.5-4.5 10s4.5 5 4.5 10"),
        )
    }
    val Checklist by lazy { icon("Checklist", line("m3 17 2 2 4-4"), line("m3 7 2 2 4-4"), line("M13 6h8M13 12h8M13 18h8")) }
    val Chart by lazy { icon("Chart", line("M5 21V13M12 21V4M19 21v-6")) }
    val Settings by lazy { icon("Settings", line("M20 7h-9M14 17H4"), line(circle(17f, 17f, 3f)), line(circle(7f, 7f, 3f))) }
    val Delete by lazy {
        icon(
            "Delete",
            line("M3 6h18"),
            line("M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6"),
            line("M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2"),
        )
    }
    val Search by lazy { icon("Search", line(circle(11f, 11f, 7f)), line("m21 21-4.3-4.3")) }
    val Quiet by lazy { icon("Quiet", line("M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9z")) }
    val Ban by lazy { icon("Ban", line(circle(12f, 12f, 9f)), line("m5.7 5.7 12.6 12.6")) }
    val Phone by lazy { icon("Phone", line(rect(6f, 2f, 12f, 20f, 2.5f)), line("M11 18h2")) }
    val Flame by lazy {
        icon(
            "Flame",
            line(
                "M8.5 14.5A2.5 2.5 0 0 0 11 12c0-1.38-.5-2-1-3-1.072-2.143-.224-4.054 2-6 .5 2.5 2 4.9 4 6.5 2 1.6 3 3.5 3 " +
                    "5.5a7 7 0 1 1-14 0c0-1.153.433-2.294 1-3a2.5 2.5 0 0 0 2.5 2.5z",
            ),
        )
    }
    val Pen by lazy { icon("Pen", line("M12 20h9"), line("M16.4 3.6a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4z")) }
    val Note by lazy {
        icon("Note", line("M15.5 3H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V8.5z"), line("M15 3v6h6"))
    }
    val Info by lazy { icon("Info", line(circle(12f, 12f, 9f)), line("M12 16v-4M12 8h.01")) }
    val Apps by lazy {
        icon(
            "Apps",
            line(rect(3f, 3f, 7f, 7f, 1.5f)),
            line(rect(14f, 3f, 7f, 7f, 1.5f)),
            line(rect(14f, 14f, 7f, 7f, 1.5f)),
            line(rect(3f, 14f, 7f, 7f, 1.5f)),
        )
    }
    val Shield by lazy {
        icon(
            "Shield",
            line(
                "M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 " +
                    "6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z",
            ),
        )
    }
    val Target by lazy { icon("Target", line(circle(12f, 12f, 9f)), line(circle(12f, 12f, 5f)), line(circle(12f, 12f, 1f))) }
    val CheckCircle by lazy { icon("CheckCircle", line(circle(12f, 12f, 9f)), line("m8.5 12 2.5 2.5 5-5")) }
    val Warning by lazy {
        icon(
            "Warning",
            line("M10.29 3.86 1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"),
            line("M12 9v4M12 17h.01"),
        )
    }
    val Sparkles by lazy {
        icon(
            "Sparkles",
            line("M12 3l1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9z"),
            line("M19 15l.8 2.2L22 18l-2.2.8L19 21l-.8-2.2L16 18l2.2-.8z"),
        )
    }
}
