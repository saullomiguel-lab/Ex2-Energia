package com.energiaex2.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"

/** Ícones vetoriais de traço (viewBox 24×24). */
enum class Icon(val paths: List<String>, val filled: Boolean = false) {
    Trips(listOf(circle(12f, 12f, 9f), "M12 3v9h9")),
    Energy(listOf("M3 8h8M15 8h6M3 16h4M11 16h10M11 5l-3 6h5l-3 6")),
    Cal(listOf(
        "M5.5 4.5h13a2.5 2.5 0 0 1 2.5 2.5v11a2.5 2.5 0 0 1 -2.5 2.5h-13a2.5 2.5 0 0 1 -2.5 -2.5v-11a2.5 2.5 0 0 1 2.5 -2.5z",
        "M3 9h18M8 2.5v4M16 2.5v4M7.5 13h2M11 13h2M14.5 13h2M7.5 16.5h2M11 16.5h2"
    )),
    Gauge(listOf("M4 16a8 8 0 1 1 16 0", "M12 16l4 -5", circle(12f, 16f, 1.5f), "M4 20h16")),
    Bolt(listOf(circle(12f, 12f, 9f), "M13 6l-4 7h4l-2 5")),
    History(listOf("M3 12a9 9 0 1 0 3 -6.7", "M3 4v4h4M12 7v5l3 2")),
    Plug(listOf("M7 3v5M13 3v5M5 8h10v4a5 5 0 0 1 -10 0zM10 17v4h4", "M18 13l-2 4h3l-2 4")),
    Car(listOf("M5 17l2 -6h10l2 6v3H5z", "M8 20v1M16 20v1M5 17h14", circle(12f, 5f, 2f))),
    BoltFill(listOf("M13 2L5 14h6l-2 8 8 -12h-6z"), filled = true),
    Power(listOf("M13 2L5 14h6l-2 8 8 -12h-6z")),
    Wave(listOf("M2 12c2.5 -4 5 -4 7.5 0s5 4 7.5 0 3.5 -3.5 5 -1.5")),
    Clock(listOf(circle(12f, 12f, 9f), "M12 7v5l3 2")),
    Station(listOf("M4 21V5a2 2 0 0 1 2 -2h6a2 2 0 0 1 2 2v16M3 21h12M14 9h2a2 2 0 0 1 2 2v5a1.5 1.5 0 0 0 3 0V8l-3 -3", "M10 7l-2 4h3l-2 4")),
    Info(listOf(circle(12f, 12f, 9f), "M12 11v5", "M12 8h0.01")),
    Route(listOf("M12 21s-6 -5.4 -6 -10.5a6 6 0 1 1 12 0c0 5.1 -6 10.5 -6 10.5z", circle(12f, 10.5f, 2f))),
    Wrench(listOf("M14.7 6.3a1 1 0 0 0 0 1.4l1.6 1.6a1 1 0 0 0 1.4 0l3.1 -3.1a5.5 5.5 0 0 1 -7.4 7.4l-6.6 6.6a2.1 2.1 0 1 1 -3 -3l6.6 -6.6a5.5 5.5 0 0 1 7.4 -7.4l-3.1 3.1z")),
    Settings(listOf(circle(12f, 12f, 3f), "M12 2v3M12 19v3M4.9 4.9l2.1 2.1M17 17l2.1 2.1M2 12h3M19 12h3M4.9 19.1l2.1 -2.1M17 7l2.1 -2.1")),
    Dash(listOf("M4 4h7v7H4z", "M13 4h7v5h-7z", "M13 11h7v9h-7z", "M4 13h7v7H4z")),
}

private val cache = HashMap<Icon, ImageVector>()

private fun vector(icon: Icon): ImageVector = cache.getOrPut(icon) {
    val b = ImageVector.Builder(icon.name, 24.dp, 24.dp, 24f, 24f)
    icon.paths.forEach { d ->
        val nodes = PathParser().parsePathString(d).toNodes()
        if (icon.filled) b.addPath(nodes, fill = SolidColor(Color.White))
        else b.addPath(
            nodes, stroke = SolidColor(Color.White), strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
        )
    }
    b.build()
}

@Composable
fun IconView(icon: Icon, color: Color, size: Dp = 20.dp) {
    val v = remember(icon) { vector(icon) }
    Image(v, null, Modifier.size(size), colorFilter = ColorFilter.tint(color))
}
