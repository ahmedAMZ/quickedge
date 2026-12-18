package com.quickedge

import kotlin.math.abs
import kotlin.math.atan2

/**
 * Single source of truth for swipe angles; used by the real edge strip and the angle preview.
 * Angles are measured from the vertical axis: 0 = straight up/down, 90 = straight across the screen.
 */
object GestureMath {
    const val DEF_STRAIGHT = 25
    const val DEF_DIAG = 50

    /** Straight swipes cover 0..straight degrees on both sides of the vertical axis. */
    fun straightDeg(): Int = Prefs.raw().getInt(Prefs.ANGLE_STRAIGHT, DEF_STRAIGHT).coerceIn(5, 60)

    /** Diagonal swipes (towards the screen centre) cover straight..diag degrees. */
    fun diagDeg(): Int = maxOf(Prefs.raw().getInt(Prefs.ANGLE_DIAG, DEF_DIAG), straightDeg() + 5).coerceAtMost(85)

    fun fromVertical(dx: Float, dy: Float): Double =
        Math.toDegrees(atan2(abs(dx).toDouble(), abs(dy).toDouble()))

    /** Which of the four base swipes a drag of (dx, dy) means, or null (e.g. horizontal = system Back). */
    fun classify(dx: Float, dy: Float, side: Int, straight: Int, diag: Int): Gesture? {
        val angle = fromVertical(dx, dy)
        val inward = if (side == 0) dx else -dx
        val up = dy < 0
        return when {
            angle < straight -> if (up) Gesture.SWIPE_UP else Gesture.SWIPE_DOWN
            angle <= diag && inward > 0 -> if (up) Gesture.DIAG_UP else Gesture.DIAG_DOWN
            else -> null
        }
    }
}
