package com.quickedge

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator

object Haptics {
    /** scale: relative strength of this particular event (tap 0.8, long press 1.3 ...). */
    fun play(ctx: Context, scale: Float = 1f) {
        val sp = Prefs.raw()
        if (!sp.getBoolean(Prefs.HAPTIC, true)) return
        val s = sp.getInt(Prefs.HAPTIC_STRENGTH, 60)
        if (s <= 0) return
        val v = ctx.getSystemService(Vibrator::class.java) ?: return
        val amp = (s * 2.55f * scale).toInt().coerceIn(1, 255)
        val effect = if (v.hasAmplitudeControl()) {
            VibrationEffect.createOneShot((8 + s * 0.2f * scale).toLong().coerceAtLeast(5), amp)
        } else {
            // no amplitude control: strength maps to duration instead
            VibrationEffect.createOneShot((6 + s * 0.45f * scale).toLong().coerceAtLeast(5), VibrationEffect.DEFAULT_AMPLITUDE)
        }
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
            } else {
                v.vibrate(effect)
            }
        } catch (_: Exception) {}
    }
}
