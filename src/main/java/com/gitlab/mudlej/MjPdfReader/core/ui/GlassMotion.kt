// Written for H PDF. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.ui

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.animation.Interpolator
import android.view.animation.PathInterpolator

/**
 * One place for the timing of every Liquid Glass animation.
 *
 * Animations are skipped when the user turned them off in Settings > Liquid Glass or when Android's
 * own "remove animations" / animator scale of 0 is active. The speed setting scales all durations.
 */
object GlassMotion {
    const val POPUP_IN = 260L
    const val POPUP_OUT = 170L
    const val ITEM_IN = 220L
    const val ITEM_STAGGER = 32L
    const val PRESS_DOWN = 90L
    const val PRESS_UP = 170L
    const val SELECT = 200L

    /** Fast start, soft landing: used for everything that moves in. */
    val enter: Interpolator = PathInterpolator(0.2f, 0.8f, 0.2f, 1f)
    val exit: Interpolator = PathInterpolator(0.4f, 0f, 1f, 1f)

    fun enabled(context: Context): Boolean {
        if (!GlassPrefs.get(context).animations) return false
        val scale = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        return scale > 0f
    }

    /** [baseMs] adjusted by the speed setting, or 0 when animations are off. */
    fun duration(context: Context, baseMs: Long): Long {
        if (!enabled(context)) return 0L
        val speed = GlassPrefs.get(context).speedPercent.coerceAtLeast(GlassPrefs.MIN_SPEED)
        return (baseMs * 100f / speed).toLong().coerceAtLeast(40L)
    }

    /** Pop in: fades up and grows from [pivotX]/[pivotY] (as fractions of the view) with a small lift. */
    fun popIn(view: View, pivotX: Float = 0.5f, pivotY: Float = 1f, onEnd: (() -> Unit)? = null) {
        val context = view.context
        val duration = duration(context, POPUP_IN)
        view.animate().cancel()
        if (duration == 0L) {
            view.alpha = 1f
            view.scaleX = 1f
            view.scaleY = 1f
            view.translationY = 0f
            view.visibility = View.VISIBLE
            onEnd?.invoke()
            return
        }
        val lift = 18f * context.resources.displayMetrics.density
        view.pivotX = view.width * pivotX
        view.pivotY = view.height * pivotY
        view.alpha = 0f
        view.scaleX = 0.88f
        view.scaleY = 0.88f
        view.translationY = lift
        view.visibility = View.VISIBLE
        view.animate()
            .alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
            .setDuration(duration)
            .setInterpolator(enter)
            .withEndAction { onEnd?.invoke() }
            .start()
    }

    /** Pop out and call [onEnd] once it has finished (immediately when animations are off). */
    fun popOut(view: View, onEnd: () -> Unit) {
        val context = view.context
        val duration = duration(context, POPUP_OUT)
        view.animate().cancel()
        if (duration == 0L) {
            onEnd()
            return
        }
        val lift = 10f * context.resources.displayMetrics.density
        view.animate()
            .alpha(0f).scaleX(0.94f).scaleY(0.94f).translationY(lift)
            .setDuration(duration)
            .setInterpolator(exit)
            .withEndAction { onEnd() }
            .start()
    }

    /** Fades [views] in one after another, each rising a few dp. */
    fun staggerIn(views: List<View>) {
        val context = views.firstOrNull()?.context ?: return
        val duration = duration(context, ITEM_IN)
        val stagger = duration(context, ITEM_STAGGER)
        val rise = 10f * context.resources.displayMetrics.density
        views.forEachIndexed { index, view ->
            view.animate().cancel()
            if (duration == 0L) {
                view.alpha = 1f
                view.translationY = 0f
                return@forEachIndexed
            }
            view.alpha = 0f
            view.translationY = rise
            view.animate()
                .alpha(1f).translationY(0f)
                .setStartDelay(stagger * index + duration(context, POPUP_IN) / 3)
                .setDuration(duration)
                .setInterpolator(enter)
                .start()
        }
    }

    /** Gentle shrink while a finger is down, spring back on release. Clicks are not affected. */
    @SuppressLint("ClickableViewAccessibility")
    fun attachPress(view: View, pressedScale: Float = 0.94f) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> animateScale(v, pressedScale, PRESS_DOWN)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> animateScale(v, 1f, PRESS_UP)
            }
            false
        }
    }

    fun animateScale(view: View, scale: Float, baseMs: Long) {
        val duration = duration(view.context, baseMs)
        view.animate().cancel()
        if (duration == 0L) {
            view.scaleX = scale
            view.scaleY = scale
            return
        }
        view.animate().scaleX(scale).scaleY(scale).setDuration(duration).setInterpolator(enter).start()
    }
}
