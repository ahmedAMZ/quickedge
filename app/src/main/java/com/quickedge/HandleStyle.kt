package com.quickedge

import android.content.Context
import android.content.res.Configuration
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils

/**
 * Look of the edge handle: a slim tab attached to the screen edge (flat on the edge, rounded on the
 * inner side), in a soft Material You color that follows the system light / dark theme.
 */
object HandleStyle {
    /** Tab thickness at rest / how much it grows while it is pressed (dp). */
    const val BASE_DP = 7f
    const val GROW_DP = 5f

    class Colors(val base: Int, val pressed: Int, val ring: Int)

    fun colors(ctx: Context): Colors {
        val night = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val cs = if (night) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        return if (night) {
            // dark theme: the pastel primary (light tone) stands out on dark apps
            Colors(
                base = ColorUtils.setAlphaComponent(cs.primary.toArgb(), 205),
                pressed = cs.primary.toArgb(),
                ring = ColorUtils.setAlphaComponent(0xFFFFFFFF.toInt(), 45)
            )
        } else {
            // light theme: the pale container tone, with a faint outline so it is visible on white
            val soft = cs.primaryContainer.toArgb()
            Colors(
                base = ColorUtils.setAlphaComponent(soft, 235),
                pressed = ColorUtils.blendARGB(soft, cs.primary.toArgb(), 0.3f),
                ring = ColorUtils.setAlphaComponent(cs.primary.toArgb(), 90)
            )
        }
    }
}
