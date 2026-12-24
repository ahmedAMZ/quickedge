package com.quickedge

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Visual feedback: an Android-16-style round arrow bubble that follows the finger and points in the
 * swipe direction, plus soft dots/rings for tap, double tap and long press.
 */
class GestureHud(ctx: Context) : View(ctx) {
    companion object {
        const val TAP = 0
        const val DOUBLE = 1
        const val LONG = 2
    }

    private val dp = ctx.resources.displayMetrics.density
    private val night = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    private val cBubble = ctx.getColor(if (night) android.R.color.system_accent2_800 else android.R.color.system_accent2_100)
    private val cArmed = ctx.getColor(if (night) android.R.color.system_accent2_700 else android.R.color.system_accent2_200)
    private val cArrow = ctx.getColor(if (night) android.R.color.system_accent2_200 else android.R.color.system_accent2_900)
    private val cDot = ctx.getColor(if (night) android.R.color.system_accent1_100 else android.R.color.system_accent1_500)

    private val bubble = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
        strokeJoin = Paint.Join.MITER
    }
    private val chevron = Path()
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val loc = IntArray(2)
    private val ring = RectF()

    private class Pulse(val x: Float, val y: Float, val kind: Int, val t0: Long)
    private val pulses = ArrayList<Pulse>()

    private var holdOn = false
    private var hx = 0f
    private var hy = 0f
    private var hT0 = 0L
    private var hDur = 400L

    private var sG: Gesture? = null
    private var sP = 0f
    private var sSide = 0
    private var sY = 0f
    private var endMode = 0 // 0 none, 1 committed, 2 cancelled
    private var endT0 = 0L
    private var armedAnim = 0f
    private var sLevel = 1
    private var levelAnim = 0f

    fun holdStart(x: Float, y: Float, durMs: Int) {
        holdOn = true; hx = x; hy = y; hDur = durMs.toLong(); hT0 = SystemClock.uptimeMillis()
        invalidate()
    }

    fun holdEnd() { holdOn = false; invalidate() }

    fun swipeUpdate(g: Gesture, level: Int, progress: Float, side: Int, y: Float) {
        sG = g; sLevel = level; sP = progress; sSide = side; sY = y; endMode = 0
        invalidate()
    }

    fun swipeEnd(commit: Boolean) {
        if (sG == null || endMode != 0) return
        endMode = if (commit) 1 else 2
        endT0 = SystemClock.uptimeMillis()
        invalidate()
    }

    fun pulse(x: Float, y: Float, kind: Int) {
        pulses.add(Pulse(x, y, kind, SystemClock.uptimeMillis()))
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        getLocationOnScreen(loc)
        val ox = loc[0].toFloat()
        val oy = loc[1].toFloat()
        val now = SystemClock.uptimeMillis()
        var again = false

        val it = pulses.iterator()
        while (it.hasNext()) {
            val p = it.next()
            val dur = if (p.kind == LONG) 420f else 300f
            val t = (now - p.t0) / dur
            if (t >= 1f) { it.remove(); continue }
            drawPulse(c, p.x - ox, p.y - oy, p.kind, t)
            again = true
        }

        if (holdOn) {
            // only after a real hold (>150ms), so quick swipes and taps never flash a dot
            if (now - hT0 >= 150) {
                val t = ((now - hT0) / hDur.toFloat()).coerceIn(0f, 1f)
                val x = hx - ox
                val y = hy - oy
                dot.color = cDot; dot.alpha = 90
                c.drawCircle(x, y, 7 * dp, dot)
                stroke.color = cDot; stroke.alpha = 170; stroke.strokeWidth = 2 * dp
                ring.set(x - 15 * dp, y - 15 * dp, x + 15 * dp, y + 15 * dp)
                c.drawArc(ring, -90f, 360f * t, false, stroke)
            }
            // the ring only grows during the hold time; afterwards the picture is static
            if (now - hT0 < hDur) again = true
        }

        val g = sG
        if (g != null) {
            val armedTarget = if (sP >= 1f && endMode == 0) 1f else 0f
            val levelTarget = if (sLevel == 2) 1f else 0f
            armedAnim += (armedTarget - armedAnim) * 0.25f
            levelAnim += (levelTarget - levelAnim) * 0.3f
            // a finger that stands still needs no more frames: swipeUpdate() invalidates on every move
            val settling = kotlin.math.abs(armedTarget - armedAnim) > 0.004f || kotlin.math.abs(levelTarget - levelAnim) > 0.004f
            var scale = (0.55f + 0.45f * min(sP, 1f)) * (1f + 0.14f * armedAnim) * (1f + 0.08f * levelAnim)
            var alpha = min(1f, sP * 2.2f)
            var alive = true
            if (endMode != 0) {
                val t = (now - endT0) / (if (endMode == 1) 200f else 160f)
                if (t >= 1f) {
                    sG = null; endMode = 0; armedAnim = 0f; levelAnim = 0f; alive = false
                } else if (endMode == 1) {
                    scale *= 1f + 0.35f * t; alpha *= 1f - t
                } else {
                    scale *= 1f - 0.5f * t; alpha *= 1f - t
                }
            }
            if (alive) {
                val cx = if (sSide == 0) 58 * dp else width - 58 * dp
                val cy = (sY - oy).coerceIn(30 * dp, height - 30 * dp)
                bubble.color = if (armedAnim > 0.5f) cArmed else cBubble
                bubble.alpha = (255 * alpha).toInt().coerceIn(0, 255)
                val r = 24 * dp * scale
                c.drawCircle(cx, cy, r, bubble)
                drawArrow(c, cx, cy, g, r * 2, alpha)
            }
            if (endMode != 0 || settling) again = true
        }

        if (again) postInvalidateOnAnimation()
    }

    /** One chevron for a normal swipe; two stacked chevrons for a long swipe. */
    private fun drawArrow(c: Canvas, cx: Float, cy: Float, g: Gesture, d: Float, alpha: Float) {
        val dir = if (sSide == 0) 1f else -1f
        val (vx, vy) = when (g) {
            Gesture.SWIPE_UP -> 0f to -1f
            Gesture.SWIPE_DOWN -> 0f to 1f
            Gesture.DIAG_UP -> dir * 0.7071f to -0.7071f
            Gesture.DIAG_DOWN -> dir * 0.7071f to 0.7071f
            else -> return
        }
        val t = levelAnim
        val arm = (0.30f - 0.04f * t) * d
        val off = 0.115f * d * t
        drawChevron(c, cx - vx * off, cy - vy * off, vx, vy, arm, d, alpha)
        if (t > 0.02f) drawChevron(c, cx + vx * off, cy + vy * off, vx, vy, arm, d, alpha * t)
    }

    private fun drawChevron(c: Canvas, mx: Float, my: Float, vx: Float, vy: Float, arm: Float, d: Float, alpha: Float) {
        val half = 0.82f
        val depth = arm * cos(half)
        val tx = mx + vx * depth / 2f
        val ty = my + vy * depth / 2f
        val back = atan2(vy, vx) + Math.PI.toFloat()
        chevron.reset()
        chevron.moveTo(tx + cos(back + half) * arm, ty + sin(back + half) * arm)
        chevron.lineTo(tx, ty)
        chevron.lineTo(tx + cos(back - half) * arm, ty + sin(back - half) * arm)
        arrowPaint.color = cArrow
        arrowPaint.alpha = (255 * alpha).toInt().coerceIn(0, 255)
        arrowPaint.strokeWidth = 0.062f * d
        c.drawPath(chevron, arrowPaint)
    }

    private fun drawPulse(c: Canvas, x: Float, y: Float, kind: Int, t: Float) {
        val e = 1f - (1f - t) * (1f - t)
        val a = 1f - t
        val k = if (kind == LONG) 1.5f else 1f
        dot.color = cDot
        dot.alpha = (110 * a).toInt()
        c.drawCircle(x, y, (6 + 16 * e) * dp * k, dot)
        dot.alpha = (230 * a).toInt()
        c.drawCircle(x, y, 4 * dp * (1f - 0.3f * e), dot)
        if (kind != TAP) {
            stroke.color = cDot
            stroke.strokeWidth = 2 * dp
            stroke.alpha = (150 * a).toInt()
            c.drawCircle(x, y, (10 + 20 * e) * dp * k, stroke)
        }
    }
}

/**
 * The HUD is a translucent overlay window. Keeping it attached all the time costs the compositor a layer
 * on every frame (felt as keyboard typing lag), so it is attached only when a touch on a strip starts and
 * detached shortly after the last feedback animation. It is a narrow strip along the touched edge only
 * (see Geometry.hud), one per edge, created on demand.
 */
class HudHost(private val ctx: android.content.Context, private val wm: android.view.WindowManager) {
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val views = arrayOfNulls<GestureHud>(2)
    private val screenW = wm.currentWindowMetrics.bounds.width()
    private val detach = Runnable { remove() }

    private fun sideOf(x: Float) = if (x < screenW / 2f) 0 else 1

    private fun ensure(side: Int): GestureHud? {
        handler.removeCallbacks(detach)
        views[side]?.let { return it }
        val v = GestureHud(ctx)
        return try { wm.addView(v, Geometry.hud(ctx, side)); views[side] = v; v } catch (_: Exception) { null }
    }

    private fun any(): Boolean = views[0] != null || views[1] != null

    private fun later(ms: Long = 900L) {
        handler.removeCallbacks(detach)
        handler.postDelayed(detach, ms)
    }

    private fun remove() {
        for (i in 0..1) {
            views[i]?.let { try { wm.removeView(it) } catch (_: Exception) {} }
            views[i] = null
        }
    }

    fun prepare(side: Int) { ensure(side); later(1500L) }
    fun holdStart(x: Float, y: Float, durMs: Int) { ensure(sideOf(x))?.holdStart(x, y, durMs) }
    fun holdEnd() { views.forEach { it?.holdEnd() }; if (any()) later() }
    fun swipeUpdate(g: Gesture, level: Int, progress: Float, side: Int, y: Float) {
        ensure(side)?.swipeUpdate(g, level, progress, side, y); later(1200L)
    }
    fun swipeEnd(commit: Boolean) { views.forEach { it?.swipeEnd(commit) }; if (any()) later() }
    fun pulse(x: Float, y: Float, kind: Int) { ensure(sideOf(x))?.pulse(x, y, kind); later() }
    fun destroy() { handler.removeCallbacksAndMessages(null); remove() }
}
