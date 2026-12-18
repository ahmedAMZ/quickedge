package com.quickedge

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Draws the motion itself (not the assigned function). The thick bar is the screen edge. */
@Composable
fun GestureIcon(g: Gesture, side: Int, modifier: Modifier = Modifier.size(36.dp)) {
    val line = MaterialTheme.colorScheme.onSurfaceVariant
    val finger = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val u = size.width / 24f
        val sw = 2f * u
        val dir = if (side == 0) 1f else -1f
        fun pt(x: Float, y: Float) = Offset(x * u, y * u)

        val barX = if (side == 0) 2.5f else 21.5f
        drawLine(line.copy(alpha = 0.45f), pt(barX, 3f), pt(barX, 21f), strokeWidth = 2.5f * u, cap = StrokeCap.Round)

        // double = long swipe: longer shaft and two arrow heads
        fun arrow(ax: Float, ay: Float, bx: Float, by: Float, double: Boolean = false) {
            val a = pt(ax, ay)
            val b = pt(bx, by)
            drawLine(line, a, b, strokeWidth = sw, cap = StrokeCap.Round)
            drawCircle(finger, 2.2f * u, a)
            val ang = atan2(by - ay, bx - ax) + Math.PI.toFloat()
            val heads = if (double) floatArrayOf(0f, 4.2f) else floatArrayOf(0f)
            val ux = (bx - ax) / kotlin.math.hypot(bx - ax, by - ay)
            val uy = (by - ay) / kotlin.math.hypot(bx - ax, by - ay)
            for (back in heads) {
                val hx = b.x - ux * back * u
                val hy = b.y - uy * back * u
                for (d in floatArrayOf(0.6f, -0.6f)) {
                    val t = ang + d
                    drawLine(
                        line, Offset(hx, hy), Offset(hx + cos(t) * 4.5f * u, hy + sin(t) * 4.5f * u),
                        strokeWidth = sw, cap = StrokeCap.Round
                    )
                }
            }
        }

        val c = pt(12f, 12f)
        when (g) {
            Gesture.DOUBLE_TAP -> {
                drawCircle(finger, 2.2f * u, c)
                drawCircle(line, 5f * u, c, style = Stroke(1.6f * u))
                drawCircle(line, 8.2f * u, c, style = Stroke(1.6f * u))
            }
            Gesture.LONG_PRESS -> {
                drawCircle(finger, 3.2f * u, c)
                drawArc(
                    line, startAngle = -90f, sweepAngle = 270f, useCenter = false,
                    topLeft = pt(5f, 5f), size = Size(14f * u, 14f * u),
                    style = Stroke(2f * u, cap = StrokeCap.Round)
                )
            }
            Gesture.SWIPE_UP -> arrow(12f, 18f, 12f, 6f)
            Gesture.SWIPE_DOWN -> arrow(12f, 6f, 12f, 18f)
            Gesture.DIAG_UP -> arrow(12f - 5f * dir, 17f, 12f + 4f * dir, 8f)
            Gesture.DIAG_DOWN -> arrow(12f - 5f * dir, 7f, 12f + 4f * dir, 16f)
            Gesture.LONG_SWIPE_UP -> arrow(12f, 21f, 12f, 3f, true)
            Gesture.LONG_SWIPE_DOWN -> arrow(12f, 3f, 12f, 21f, true)
            Gesture.LONG_DIAG_UP -> arrow(12f - 7f * dir, 20f, 12f + 6f * dir, 5f, true)
            Gesture.LONG_DIAG_DOWN -> arrow(12f - 7f * dir, 4f, 12f + 6f * dir, 19f, true)
        }
    }
}
