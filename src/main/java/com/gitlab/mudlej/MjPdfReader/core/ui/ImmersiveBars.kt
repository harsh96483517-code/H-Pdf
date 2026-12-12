// Written for H PDF. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.Window
import android.view.WindowManager
import java.lang.ref.WeakReference
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Keeps the Android status bar (clock, battery, notification icons) hidden inside H PDF.
 *
 * The status bar is hidden with the normal immersive API, so a swipe down from the top edge still
 * shows it for a moment, and the navigation bar / gesture area is never touched. Activities, dialogs,
 * the file picker and the keyboard can each make Android bring the bar back, so it is hidden again
 * whenever an activity resumes or its window regains focus.
 *
 * Turn it off in Settings > Liquid Glass > "Hide status bar".
 */
object ImmersiveBars {

    private var current: WeakReference<Activity>? = null

    fun install(app: Application) {
        // Flipping "Hide status bar" in Settings takes effect on the screen that is open right now.
        GlassPrefs.addListener {
            current?.get()?.let { activity ->
                if (GlassPrefs.get(activity).hideStatusBar) {
                    apply(activity, activity.window)
                } else {
                    WindowInsetsControllerCompat(activity.window, activity.window.decorView)
                        .show(WindowInsetsCompat.Type.statusBars())
                }
            }
        }
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                activity.window.decorView.viewTreeObserver.addOnWindowFocusChangeListener { hasFocus ->
                    if (hasFocus) apply(activity, activity.window)
                }
            }

            override fun onActivityStarted(activity: Activity) = Unit

            override fun onActivityResumed(activity: Activity) {
                current = WeakReference(activity)
                apply(activity, activity.window)
            }

            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    /** Hides the status bar of [window] when the user wants that; otherwise leaves the window alone. */
    fun apply(context: Context, window: Window?) {
        window ?: return
        if (!GlassPrefs.get(context).hideStatusBar) return
        // Without this, a hidden status bar next to a camera cut-out leaves a black strip at the top.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val attributes = window.attributes
            if (attributes.layoutInDisplayCutoutMode != WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES) {
                attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                window.attributes = attributes
            }
        }
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.statusBars())
    }
}
