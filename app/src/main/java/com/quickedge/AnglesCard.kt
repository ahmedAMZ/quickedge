package com.quickedge

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** Geometry of the preview: one origin per edge (left and right), mirrored. */
private class Geo(val w: Float, val h: Float, val dp: Float) {
    val oy = h / 2f
    val len = minOf(h / 2f - 36f * dp, w / 2f - 34f * dp).coerceAtLeast(50f * dp)
    fun origin(side: Int) = Offset(if (side == 0) 26f * dp else w - 26f * dp, oy)
    fun dir(side: Int) = if (side == 0) 1f else -1f
}

private fun unitDeg(deg: Float): Offset {
    val r = Math.toRadians(deg.toDouble())
    return Offset(cos(r).toFloat(), sin(r).toFloat())
}

/** Draggable handle: sits on the "inward, upward" border ray at [deg] from the vertical axis. */
private fun handlePos(g: Geo, side: Int, deg: Float): Offset =
    g.origin(side) + unitDeg(-90f + g.dir(side) * deg) * g.len

/**
 * Gesture angle editor (global: it applies to the left and the right edge together).
 * - drag the two colored dots to move the angle borders directly on the preview,
 * - or slide a finger over the preview to see which gesture it would trigger,
 * - or pick a preset / use the sliders for fine tuning.
 */
@Composable
fun AnglesCard() {
    val cs = MaterialTheme.colorScheme
    val dens = LocalDensity.current.density
    val tm = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelSmall

    var straight by remember { mutableFloatStateOf(GestureMath.straightDeg().toFloat()) }
    var diag by remember { mutableFloatStateOf(GestureMath.diagDeg().toFloat()) }
    var finger by remember { mutableStateOf<Offset?>(null) }
    var grab by remember { mutableIntStateOf(0) }      // 0 = testing, 1 = straight dot, 2 = diagonal dot
    var grabSide by remember { mutableIntStateOf(0) }
    var box by remember { mutableStateOf(IntSize.Zero) }

    val s = straight.roundToInt()
    val d = maxOf(diag.roundToInt(), s + 5)

    fun commitNow() {
        val sv = straight.roundToInt()
        val dv = maxOf(diag.roundToInt(), sv + 5)
        if (Prefs.raw().getInt(Prefs.ANGLE_STRAIGHT, -1) != sv) Prefs.put(Prefs.ANGLE_STRAIGHT, sv)
        if (Prefs.raw().getInt(Prefs.ANGLE_DIAG, -1) != dv) Prefs.put(Prefs.ANGLE_DIAG, dv)
    }

    val geo = Geo(box.width.toFloat(), box.height.toFloat(), dens)
    val f = finger
    val fSide = if (f != null && f.x < geo.w / 2f) 0 else 1
    val rel = if (f != null) f - geo.origin(fSide) else Offset.Zero
    val testing = f != null && grab == 0 && hypot(rel.x, rel.y) > 16f * dens
    val hit = if (testing) GestureMath.classify(rel.x, rel.y, fSide, s, d) else null
    val deg = GestureMath.fromVertical(rel.x, rel.y).roundToInt()

    Card {
        Column(Modifier.padding(vertical = 8.dp)) {
            SectionTitle(R.string.angles_title)
            Text(
                stringResource(R.string.angles_hint),
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
            )

            Canvas(
                Modifier
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .fillMaxWidth()
                    .height(300.dp)
                    .clip(MaterialTheme.shapes.large)
                    .onSizeChanged { box = it }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { pos ->
                                val g = Geo(size.width.toFloat(), size.height.toFloat(), density)
                                var best = 0
                                var bestSide = 0
                                var bestDist = 32.dp.toPx() // how close a finger must be to grab a dot
                                for (sd in 0..1) {
                                    val d1 = (handlePos(g, sd, straight) - pos).getDistance()
                                    if (d1 < bestDist) { bestDist = d1; best = 1; bestSide = sd }
                                    val d2 = (handlePos(g, sd, maxOf(diag, straight + 5f)) - pos).getDistance()
                                    if (d2 < bestDist) { bestDist = d2; best = 2; bestSide = sd }
                                }
                                grab = best
                                grabSide = bestSide
                                finger = if (best == 0) pos else null
                            },
                            onDragEnd = { if (grab != 0) commitNow(); grab = 0; finger = null },
                            onDragCancel = { if (grab != 0) commitNow(); grab = 0; finger = null }
                        ) { change, _ ->
                            change.consume()
                            if (grab == 0) {
                                finger = change.position
                            } else {
                                val g = Geo(size.width.toFloat(), size.height.toFloat(), density)
                                val r = change.position - g.origin(grabSide)
                                val phi = GestureMath.fromVertical(r.x, r.y).toFloat()
                                if (grab == 1) {
                                    straight = phi.coerceIn(10f, 45f)
                                    if (diag < straight + 5f) diag = straight + 5f
                                } else {
                                    diag = phi.coerceIn(straight + 5f, 80f)
                                }
                            }
                        }
                    }
            ) {
                val g = Geo(size.width, size.height, density)
                val sf = s.toFloat()
                val df = d.toFloat()
                val cStraight = cs.primary
                val cDiag = cs.tertiary

                drawRect(cs.surfaceContainerHighest)
                // phone outline
                drawRoundRect(
                    cs.outline.copy(alpha = 0.5f), topLeft = Offset(2.dp.toPx(), 2.dp.toPx()),
                    size = Size(size.width - 4.dp.toPx(), size.height - 4.dp.toPx()),
                    cornerRadius = CornerRadius(22.dp.toPx()), style = Stroke(2.dp.toPx())
                )

                fun text(t: String, c: Color, x: Float, y: Float) {
                    val r = tm.measure(t, label)
                    drawText(
                        r, color = c,
                        topLeft = Offset(
                            x.coerceIn(4.dp.toPx(), size.width - r.size.width - 4.dp.toPx()),
                            y.coerceIn(4.dp.toPx(), size.height - r.size.height - 4.dp.toPx())
                        )
                    )
                }

                fun wedge(o: Offset, start: Float, sweep: Float, c: Color, on: Boolean) {
                    drawArc(
                        c.copy(alpha = if (on) 0.45f else 0.15f), start, sweep, true,
                        Offset(o.x - g.len, o.y - g.len), Size(g.len * 2, g.len * 2)
                    )
                }

                fun arrow(o: Offset, v: Offset, c: Color, on: Boolean, up: Boolean, t: String) {
                    val tip = o + v * g.len
                    val col = c.copy(alpha = if (on) 1f else 0.85f)
                    val sw = (if (on) 6 else 4).dp.toPx()
                    drawLine(col, o + v * 14.dp.toPx(), tip, strokeWidth = sw, cap = StrokeCap.Round)
                    val back = Math.toDegrees(Math.atan2(-v.y.toDouble(), -v.x.toDouble())).toFloat()
                    for (k in floatArrayOf(28f, -28f)) {
                        drawLine(col, tip, tip + unitDeg(back + k) * 15.dp.toPx(), strokeWidth = sw, cap = StrokeCap.Round)
                    }
                    val tw = tm.measure(t, label).size
                    text(t, col, tip.x - tw.width / 2f, if (up) tip.y - tw.height - 6.dp.toPx() else tip.y + 6.dp.toPx())
                }

                for (side in 0..1) {
                    val o = g.origin(side)
                    val dir = g.dir(side)
                    val active = testing && fSide == side
                    wedge(o, -90f - sf, 2 * sf, cStraight, active && hit == Gesture.SWIPE_UP)
                    wedge(o, 90f - sf, 2 * sf, cStraight, active && hit == Gesture.SWIPE_DOWN)
                    wedge(o, -90f + dir * sf, dir * (df - sf), cDiag, active && hit == Gesture.DIAG_UP)
                    wedge(o, 90f - dir * sf, -dir * (df - sf), cDiag, active && hit == Gesture.DIAG_DOWN)

                    val dashed = PathEffect.dashPathEffect(floatArrayOf(12f, 9f))
                    for (a in floatArrayOf(-90f - sf, -90f + sf, 90f - sf, 90f + sf, -90f + dir * df, 90f - dir * df)) {
                        drawLine(cs.onSurfaceVariant.copy(alpha = 0.5f), o, o + unitDeg(a) * g.len,
                            strokeWidth = 1.5.dp.toPx(), pathEffect = dashed)
                    }
                    // the screen edge
                    drawRoundRect(
                        cs.outline,
                        topLeft = Offset(if (side == 0) 6.dp.toPx() else size.width - 12.dp.toPx(), 22.dp.toPx()),
                        size = Size(6.dp.toPx(), size.height - 44.dp.toPx()), cornerRadius = CornerRadius(3.dp.toPx())
                    )

                    val c = Math.toRadians(((sf + df) / 2f).toDouble())
                    val vx = sin(c).toFloat() * dir
                    val vy = cos(c).toFloat()
                    arrow(o, Offset(0f, -1f), cStraight, active && hit == Gesture.SWIPE_UP, true, "±$s°")
                    arrow(o, Offset(0f, 1f), cStraight, active && hit == Gesture.SWIPE_DOWN, false, "±$s°")
                    arrow(o, Offset(vx, -vy), cDiag, active && hit == Gesture.DIAG_UP, true, "$s°–$d°")
                    arrow(o, Offset(vx, vy), cDiag, active && hit == Gesture.DIAG_DOWN, false, "$s°–$d°")

                    // draggable dots on the upper inward borders
                    for (k in 1..2) {
                        val pos = handlePos(g, side, if (k == 1) sf else df)
                        val col = if (k == 1) cStraight else cDiag
                        val on = grab == k && grabSide == side
                        drawCircle(col, (if (on) 15 else 11).dp.toPx(), pos)
                        drawCircle(cs.surface, 4.dp.toPx(), pos)
                    }
                    drawCircle(cs.onSurface, 4.dp.toPx(), o)
                }

                val fp = finger
                if (fp != null && grab == 0 && testing) {
                    val col = if (hit != null) cStraight else cs.error
                    drawLine(col, g.origin(fSide), fp, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(col, 11.dp.toPx(), fp)
                }
            }

            Text(
                text = when {
                    testing && hit != null -> stringResource(hit.label) + "  ·  $deg°"
                    testing -> "$deg°  ·  " + stringResource(R.string.angles_back_zone)
                    else -> "±$s°   ·   $s°–$d°"
                },
                style = MaterialTheme.typography.titleSmall,
                color = if (hit != null) cs.primary else cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
            )

            // presets
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    Triple(R.string.preset_strict, 15, 35),
                    Triple(R.string.preset_default, GestureMath.DEF_STRAIGHT, GestureMath.DEF_DIAG),
                    Triple(R.string.preset_wide, 35, 65)
                ).forEach { (l, ps, pd) ->
                    FilterChip(
                        selected = s == ps && d == pd,
                        onClick = { straight = ps.toFloat(); diag = pd.toFloat(); commitNow() },
                        label = { Text(stringResource(l)) }
                    )
                }
            }

            Row(Modifier.padding(horizontal = 16.dp)) {
                Text(stringResource(R.string.angle_straight), Modifier.weight(1f))
                Text("±$s°", color = cs.primary)
            }
            Slider(
                value = straight,
                onValueChange = { straight = it; if (diag < it + 5f) diag = it + 5f },
                onValueChangeFinished = { commitNow() },
                valueRange = 10f..45f,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Row(Modifier.padding(horizontal = 16.dp)) {
                Text(stringResource(R.string.angle_diag), Modifier.weight(1f))
                Text("$s°–$d°", color = cs.tertiary)
            }
            Slider(
                value = diag,
                onValueChange = { diag = maxOf(it, straight + 5f) },
                onValueChangeFinished = { commitNow() },
                valueRange = 30f..80f,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }
}
