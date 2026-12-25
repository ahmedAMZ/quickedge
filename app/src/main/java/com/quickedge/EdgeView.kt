package com.quickedge

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.OvershootInterpolator
import androidx.core.graphics.ColorUtils
import kotlin.math.abs
import kotlin.math.hypot

/**
 * A thin touch strip on a screen edge. side: 0 = left, 1 = right.
 *
 * - A gesture that is set to "None" is completely ignored: no arrow, no dot, no haptic, no action.
 * - The system back gesture keeps priority: horizontal drags are ignored (the system takes them and
 *   we get CANCEL); only if we still get UP for an inward horizontal swipe do we perform Back.
 */
class EdgeView(
    ctx: Context,
    private val side: Int,
    private val thresholdPx: Float,
    private val longPx: Float,
    private val showHandle: Boolean,
    private val hud: HudHost?,
    private val fire: (Gesture, Float) -> Unit,
    private val forwardTap: (Float, Float) -> Unit
) : View(ctx) {

    private class Sw(val g: Gesture, val dir: Gesture, val level: Int, val armed: Boolean, val progress: Float)

    private val handler = Handler(Looper.getMainLooper())
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val dp = ctx.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f * dp }
    private val path = Path()
    private val rect = RectF()
    private var colors = HandleStyle.colors(ctx)
    private var grab = 0f
    private var grabAnim: ValueAnimator? = null

    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var moved = false
    private var longFired = false
    private var pressed = false
    private var ignored = false // horizontal drag = system back territory
    private var armedLevel = 0
    private var pendingTap: Runnable? = null

    // angles are read once per strip; the service rebuilds the strips when the settings change
    private val straightDeg = GestureMath.straightDeg()
    private val diagDeg = GestureMath.diagDeg()
    private val ignoreTan = Math.tan(Math.toRadians(maxOf(50, diagDeg + 5).toDouble())).toFloat()

    // which gestures have an action: read once, not on every touch event (the strips are rebuilt when settings change)
    private val assigned = BooleanArray(Gesture.entries.size) { Prefs.action(side, Gesture.entries[it]) != Action.NONE }
    private fun on(g: Gesture) = assigned[g.ordinal]
    private val hasScreenOff = Gesture.entries.any { Prefs.action(side, it) == Action.SCREEN_OFF }

    /** The handle grows and gets a stronger color while it is touched. */
    private fun press(on: Boolean) {
        pressed = on
        if (!showHandle) return
        grabAnim?.cancel()
        grabAnim = ValueAnimator.ofFloat(grab, if (on) 1f else 0f).apply {
            duration = if (on) 200 else 170
            interpolator = if (on) OvershootInterpolator(1.4f) else null
            addUpdateListener { grab = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        colors = HandleStyle.colors(context)
        invalidate()
    }

    private val longRun = Runnable {
        longFired = true
        press(true)
        Haptics.play(context, 1.3f)
        hud?.holdEnd()
        hud?.pulse(downX, downY, GestureHud.LONG)
        fire(Gesture.LONG_PRESS, downY)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        lastY = e.rawY
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX; downY = e.rawY
                moved = false; longFired = false; pressed = false; ignored = false; armedLevel = 0
                hud?.prepare(side) // attach the feedback window now so it is ready by the time the finger moves
                if (hasScreenOff && Privileges.root) Root.warm() // ready by the time the finger lifts
                if (on(Gesture.LONG_PRESS)) {
                    val lp = ViewConfiguration.getLongPressTimeout()
                    hud?.holdStart(e.rawX, e.rawY, lp)
                    handler.postDelayed(longRun, lp.toLong())
                }
            }
            MotionEvent.ACTION_MOVE -> if (!longFired) {
                val dx = e.rawX - downX
                val dy = e.rawY - downY
                val dist = hypot(dx, dy)
                if (!moved && dist > slop) {
                    moved = true
                    press(true)
                    handler.removeCallbacks(longRun)
                    hud?.holdEnd()
                }
                if (moved && !ignored && abs(dx) > slop * 2 && abs(dx) > abs(dy) * ignoreTan) {
                    ignored = true
                    hud?.swipeEnd(false)
                }
                if (moved && !ignored) {
                    val sw = evaluate(dx, dy)
                    if (sw != null) {
                        hud?.swipeUpdate(sw.dir, sw.level, sw.progress, side, e.rawY)
                        val lvl = if (sw.armed) sw.level else 0
                        if (lvl > armedLevel) Haptics.play(context, if (lvl == 2) 1.15f else 0.9f)
                        if (lvl != armedLevel && (lvl > armedLevel || sw.progress < 0.85f)) armedLevel = lvl
                    } else {
                        hud?.swipeEnd(false)
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longRun)
                press(false)
                hud?.holdEnd()
                if (!longFired) {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (ignored) {
                        hud?.swipeEnd(false)
                        maybeBack(dx, dy)
                    } else {
                        val sw = evaluate(dx, dy)
                        if (sw != null && sw.armed) {
                            hud?.swipeEnd(true)
                            fire(sw.g, lastY)
                        } else {
                            hud?.swipeEnd(false)
                            if (hypot(dx, dy) <= slop * 2) onTap(e.rawX, e.rawY)
                        }
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longRun)
                press(false)
                hud?.holdEnd()
                hud?.swipeEnd(false)
            }
        }
        return true
    }

    /** Direction of the drag as one of the four base swipe gestures, or null. */
    private fun candidate(dx: Float, dy: Float): Gesture? {
        if (hypot(dx, dy) < slop * 1.5f) return null
        return GestureMath.classify(dx, dy, side, straightDeg, diagDeg)
    }

    private fun longOf(g: Gesture) = when (g) {
        Gesture.SWIPE_UP -> Gesture.LONG_SWIPE_UP
        Gesture.SWIPE_DOWN -> Gesture.LONG_SWIPE_DOWN
        Gesture.DIAG_UP -> Gesture.LONG_DIAG_UP
        else -> Gesture.LONG_DIAG_DOWN
    }

    /** What the current drag means, honouring which gestures are assigned. Null = ignore completely. */
    private fun evaluate(dx: Float, dy: Float): Sw? {
        val base = candidate(dx, dy) ?: return null
        val lg = longOf(base)
        val nOn = on(base)
        val lOn = on(lg)
        if (!nOn && !lOn) return null
        val dist = hypot(dx, dy)
        return when {
            lOn && dist >= longPx -> Sw(lg, base, 2, true, dist / longPx)
            nOn -> Sw(base, base, 1, dist >= thresholdPx, dist / thresholdPx)
            else -> null // only the long variant is assigned: show nothing until it is reached
        }
    }

    private fun maybeBack(dx: Float, dy: Float) {
        if (!Prefs.raw().getBoolean(Prefs.BACK_FALLBACK, true)) return
        if (!Privileges.root) return
        val inward = if (side == 0) dx else -dx
        if (inward > 40 * dp && abs(dx) > abs(dy) * 1.2f) {
            Haptics.play(context, 1f)
            Actions.run(context, Action.BACK, side)
        }
    }

    /**
     * A single tap is not ours: it is handed to the system (injected at the same spot while the
     * strips are briefly not touchable). With "Double tap" assigned we wait quietly for a second tap
     * and only pass the first one on if none comes.
     */
    private fun onTap(x: Float, y: Float) {
        val double = on(Gesture.DOUBLE_TAP)
        val pending = pendingTap
        if (double && pending != null) {
            handler.removeCallbacks(pending)
            pendingTap = null
            Haptics.play(context, 0.8f)
            hud?.pulse(x, y, GestureHud.DOUBLE)
            fire(Gesture.DOUBLE_TAP, y)
            return
        }
        if (double) {
            val r = Runnable { pendingTap = null; forwardTap(x, y) }
            pendingTap = r
            handler.postDelayed(r, ViewConfiguration.getDoubleTapTimeout().toLong())
            return
        }
        forwardTap(x, y)
    }

    /** Same tab as the old edge-slider handle: flat on the screen edge, rounded on the inner side. */
    override fun onDraw(canvas: Canvas) {
        if (!showHandle) return // handle off = never visible, not even while touching
        val w = width.toFloat()
        val h = height.toFloat()
        val bodyW = ((HandleStyle.BASE_DP + HandleStyle.GROW_DP * grab) * dp).coerceAtMost(w)
        val left = if (side == 0) 0f else w - bodyW
        rect.set(left, 0f, left + bodyW, h)
        val rad = bodyW.coerceAtMost(h / 2f)
        val radii = if (side == 0) floatArrayOf(0f, 0f, rad, rad, rad, rad, 0f, 0f)
        else floatArrayOf(rad, rad, 0f, 0f, 0f, 0f, rad, rad)
        path.reset()
        path.addRoundRect(rect, radii, Path.Direction.CW)
        paint.color = ColorUtils.blendARGB(colors.base, colors.pressed, grab)
        canvas.drawPath(path, paint)
        ring.color = colors.ring
        canvas.drawPath(path, ring)
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacksAndMessages(null)
        grabAnim?.cancel()
        super.onDetachedFromWindow()
    }
}
