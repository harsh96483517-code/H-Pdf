// Written for H PDF. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.MaterialColors
import kotlin.math.roundToInt

/**
 * Builds the Liquid Glass surfaces from the user's settings.
 *
 * A glass surface is three layers: a translucent fill, a soft sheen that fades from the top, and a
 * thin rim. With Liquid Glass switched off the same call returns a plain solid card instead, so every
 * screen can ask for "the current surface" without caring which mode is active.
 *
 * Real background blur is only possible on separate windows (dialogs, sheets): [blurWindow] does that
 * on Android 12+ when the system allows it. Views inside an activity get the translucent layers only.
 */
object GlassStyle {

    /** A rounded surface with the same radius on every corner. */
    fun surface(context: Context, cornerDp: Float): Drawable {
        val radius = cornerDp * context.resources.displayMetrics.density
        return build(context, FloatArray(8) { radius })
    }

    /** A rounded surface with individual corner radii, in dp (top-left, top-right, bottom-right, bottom-left). */
    fun surface(context: Context, topLeft: Float, topRight: Float, bottomRight: Float, bottomLeft: Float): Drawable {
        val d = context.resources.displayMetrics.density
        return build(
            context,
            floatArrayOf(
                topLeft * d, topLeft * d, topRight * d, topRight * d,
                bottomRight * d, bottomRight * d, bottomLeft * d, bottomLeft * d,
            ),
        )
    }

    /** A fully rounded capsule. */
    fun capsule(context: Context): Drawable = surface(context, 100f)

    /** A circle-ish button background (use with equal width and height). */
    fun circle(context: Context): Drawable = surface(context, 100f)

    /** Applies [surface] to a view. */
    fun apply(view: View, cornerDp: Float) {
        view.background = surface(view.context, cornerDp)
    }

    /** Fill alpha 0..255 for a translucent surface at the user's transparency level. */
    fun fillAlpha(context: Context): Int {
        val g = GlassPrefs.get(context)
        if (!g.enabled) return 255
        // transparency 0 -> almost solid (240), 100 -> very see-through (70)
        return (240 - g.transparency * 1.7f).roundToInt().coerceIn(70, 240)
    }

    /** Fill alpha 0..1 for Compose surfaces and other code that wants a float. */
    fun fillAlphaFraction(context: Context): Float = fillAlpha(context) / 255f

    /** Blur radius in dp for in-window glass effects, scaled by the blur setting. */
    fun blurRadiusDp(context: Context, baseDp: Float): Float {
        val g = GlassPrefs.get(context)
        if (!g.enabled) return 0f
        return baseDp * (g.blur / 60f)
    }

    /** Rim alpha 0..255 following the border setting. */
    fun rimAlpha(context: Context): Int {
        val g = GlassPrefs.get(context)
        if (!g.enabled) return 90
        return (g.border * 2.4f).roundToInt().coerceIn(0, 255)
    }

    /** Colour of the thin glass edge. */
    fun rimColor(context: Context): Int {
        val onSurface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, Color.BLACK)
        return if (isNight(context)) {
            ColorUtils.setAlphaComponent(Color.WHITE, (rimAlpha(context) * 0.55f).roundToInt())
        } else {
            ColorUtils.setAlphaComponent(ColorUtils.blendARGB(Color.WHITE, onSurface, 0.25f), rimAlpha(context))
        }
    }

    /** [base] lifted a little towards white and made translucent, for card-like views that have their own shape. */
    fun tintedFill(context: Context, base: Int): Int {
        val lift = if (isNight(context)) 0.06f else 0.2f
        return ColorUtils.setAlphaComponent(ColorUtils.blendARGB(base, Color.WHITE, lift), fillAlpha(context))
    }

    fun isNight(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    /**
     * Blurs what is behind a dialog or sheet window (Android 12+ and only when the device allows window blur).
     * When blur is unavailable the dim is raised a little so the surface still reads clearly.
     */
    fun blurWindow(window: Window?, context: Context) {
        window ?: return
        val g = GlassPrefs.get(context)
        val density = context.resources.displayMetrics.density
        var blurred = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && g.enabled && g.blur > 0) {
            val wm = context.getSystemService(WindowManager::class.java)
            if (wm != null && wm.isCrossWindowBlurEnabled) {
                window.setBackgroundBlurRadius((g.blur * 1.1f * density).roundToInt())
                blurred = true
            }
        }
        if (!blurred && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.setBackgroundBlurRadius(0)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(if (blurred) 0.18f else if (g.enabled) 0.42f else 0.5f)
    }

    private fun build(context: Context, radii: FloatArray): Drawable {
        val g = GlassPrefs.get(context)
        val density = context.resources.displayMetrics.density
        val night = isNight(context)
        val surface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurface, if (night) Color.BLACK else Color.WHITE)
        val onSurface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, if (night) Color.WHITE else Color.BLACK)
        val outline = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOutlineVariant, Color.GRAY)

        if (!g.enabled) {
            val solid = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceContainerHigh, surface)
            val body = GradientDrawable().apply {
                setColor(solid)
                cornerRadii = radii
                setStroke(density.roundToInt().coerceAtLeast(1), outline)
            }
            return body
        }

        val fill = GradientDrawable().apply {
            // Lift the tint a little towards white (day) so glass looks luminous rather than grey.
            val tint = ColorUtils.blendARGB(surface, Color.WHITE, if (night) 0.06f else 0.35f)
            setColor(ColorUtils.setAlphaComponent(tint, fillAlpha(context)))
            cornerRadii = radii
        }
        val sheenTop = ColorUtils.setAlphaComponent(Color.WHITE, if (night) 46 else 120)
        val sheen = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(sheenTop, ColorUtils.setAlphaComponent(Color.WHITE, 0), ColorUtils.setAlphaComponent(onSurface, if (night) 0 else 6)),
        ).apply {
            cornerRadii = radii
        }
        val rim = GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
            cornerRadii = radii
            setStroke(density.roundToInt().coerceAtLeast(1), rimColor(context))
        }
        // A second, fainter line just inside the rim reads as the inner highlight of a glass edge.
        val innerRim = GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
            cornerRadii = radii.map { (it - density).coerceAtLeast(0f) }.toFloatArray()
            setStroke(density.roundToInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(Color.WHITE, (rimAlpha(context) * (if (night) 0.12f else 0.35f)).roundToInt()))
        }
        val layers = LayerDrawable(arrayOf(fill, sheen, rim, innerRim))
        val inset = density.roundToInt().coerceAtLeast(1)
        layers.setLayerInset(3, inset, inset, inset, inset)
        return layers
    }
}
