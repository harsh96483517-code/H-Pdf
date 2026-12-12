// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.ui

import android.content.Context
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.annotation.ColorInt
import androidx.annotation.DimenRes
import androidx.annotation.DrawableRes
import androidx.appcompat.app.ActionBar
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.gitlab.mudlej.MjPdfReader.R
import com.google.android.material.color.MaterialColors

object WindowChrome {

    private const val STATUS_BAR_BACKGROUND_TAG = "mj_pdf_status_bar_background"
    private const val NAVIGATION_BAR_BACKGROUND_TAG = "mj_pdf_navigation_bar_background"

    private enum class TopBar(@DrawableRes val background: Int, @DimenRes val contentShift: Int) {
        SCREEN(R.drawable.bg_top_bar, R.dimen.top_bar_pill_content_shift),
        READER(R.drawable.bg_top_bar_reader, R.dimen.top_bar_reader_pill_content_shift),
    }

    fun show(context: Context, window: Window, actionBar: ActionBar?, @ColorInt readerDeskColor: Int? = null) {
        val stripColor = readerDeskColor ?: surfaceColor(context)

        val hideStatusBar = GlassPrefs.get(context).hideStatusBar

        WindowCompat.setDecorFitsSystemWindows(window, true)
        window.clearFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        // With the status bar hidden the window must be allowed into the camera cut-out area, otherwise
        // Android letterboxes the top edge with a black strip.
        setCutoutMode(
            window,
            if (hideStatusBar) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT,
        )
        window.statusBarColor = stripColor
        window.navigationBarColor = stripColor
        showSystemBars(window, keepStatusBarHidden = hideStatusBar)
        drawSystemBarBackgrounds(window, stripColor)
        setSystemBarIconColors(window, stripColor)
        fitContentBelowSystemBars(window)

        if (actionBar != null) {
            applyTopBar(context, window, actionBar, if (readerDeskColor == null) TopBar.SCREEN else TopBar.READER, stripColor)
        }
        (window.decorView.getTag(R.id.navigation_bar_color_override) as? Int)?.let { paintNavigationBar(window, it) }
    }

    fun overrideNavigationBarColor(window: Window, @ColorInt color: Int?, @ColorInt fallbackColor: Int) {
        window.decorView.setTag(R.id.navigation_bar_color_override, color)
        paintNavigationBar(window, color ?: fallbackColor)
    }

    fun enterFullscreen(window: Window, drawUnderCutout: Boolean = false) {
        if (drawUnderCutout) {
            window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        }
        setCutoutMode(window, WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES)
        setSystemBarBackgroundsVisible(window, false)
        setContentFitsSystemBars(window, false)

        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    fun matchSystemBarIcons(context: Context, window: Window) {
        setSystemBarIconColors(window, surfaceColor(context))
    }

    private fun surfaceColor(context: Context): Int =
        MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurface, 0)

    private fun applyTopBar(context: Context, window: Window, actionBar: ActionBar, topBar: TopBar, @ColorInt stripColor: Int) {
        val background = ContextCompat.getDrawable(context, topBar.background)?.mutate() as? LayerDrawable
        background?.findDrawableByLayerId(R.id.top_bar_strip)?.setTint(stripColor)
        // The floating capsule follows the Liquid Glass settings (transparency, border, on/off).
        background?.setDrawableByLayerId(R.id.top_bar_pill, GlassStyle.capsule(context))
        actionBar.setBackgroundDrawable(background)
        actionBar.elevation = 0f
        window.decorView.findViewById<View>(androidx.appcompat.R.id.action_bar)?.let { bar ->
            val contentShift = context.resources.getDimensionPixelSize(topBar.contentShift)
            bar.setPadding(bar.paddingLeft, 0, bar.paddingRight, contentShift)
            if (topBar == TopBar.SCREEN && bar is Toolbar) TopBarTitleFit.attach(bar)
        }
    }

    private fun paintNavigationBar(window: Window, @ColorInt color: Int) {
        window.navigationBarColor = color
        (window.decorView as? ViewGroup)?.findViewWithTag<View>(NAVIGATION_BAR_BACKGROUND_TAG)?.setBackgroundColor(color)
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightNavigationBars =
            MaterialColors.isColorLight(color)
    }

    private fun setSystemBarIconColors(window: Window, color: Int) {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        val isLight = MaterialColors.isColorLight(color)
        controller.isAppearanceLightStatusBars = isLight
        controller.isAppearanceLightNavigationBars = isLight
    }

    private fun drawSystemBarBackgrounds(window: Window, color: Int) {
        ensureSystemBarBackground(
            window = window,
            tag = STATUS_BAR_BACKGROUND_TAG,
            color = color,
            gravity = Gravity.TOP,
            fallbackResourceName = "status_bar_height"
        ) { insets -> insets.getInsets(WindowInsetsCompat.Type.statusBars()).top }

        ensureSystemBarBackground(
            window = window,
            tag = NAVIGATION_BAR_BACKGROUND_TAG,
            color = color,
            gravity = Gravity.BOTTOM,
            fallbackResourceName = "navigation_bar_height"
        ) { insets -> insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom }
    }

    private fun ensureSystemBarBackground(
        window: Window,
        tag: String,
        color: Int,
        gravity: Int,
        fallbackResourceName: String,
        getHeight: (WindowInsetsCompat) -> Int
    ) {
        val decor = window.decorView as? ViewGroup ?: return
        val background = decor.findViewWithTag<View>(tag) ?: View(decor.context).also { view ->
            view.tag = tag
            view.visibility = View.GONE
            decor.addView(
                view,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    getSystemBarHeight(decor, fallbackResourceName),
                    gravity
                )
            )
        }

        if (decor.indexOfChild(background) != decor.childCount - 1) {
            val layoutParams = background.layoutParams
            decor.removeView(background)
            decor.addView(background, layoutParams)
        }

        background.setBackgroundColor(color)
        ViewCompat.setOnApplyWindowInsetsListener(background) { view, insets ->
            val height = getHeight(insets)
            val decorPadding = if (gravity == Gravity.TOP) decor.paddingTop else decor.paddingBottom
            setSystemBarBackgroundHeight(view, if (decorPadding > 0) 0 else height)
            insets
        }
        ViewCompat.requestApplyInsets(background)
    }

    private fun setSystemBarBackgroundHeight(view: View, height: Int) {
        view.visibility = if (height > 0) View.VISIBLE else View.GONE
        val layoutParams = view.layoutParams
        if (layoutParams.height != height) {
            layoutParams.height = height
            view.layoutParams = layoutParams
        }
    }

    private fun getSystemBarHeight(decor: ViewGroup, resourceName: String): Int {
        val resourceId = decor.resources.getIdentifier(resourceName, "dimen", "android")
        if (resourceId == 0) {
            return 0
        }
        return decor.resources.getDimensionPixelSize(resourceId)
    }

    private fun fitContentBelowSystemBars(window: Window) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            return
        }

        setContentFitsSystemBars(window, true)
    }

    private fun setContentFitsSystemBars(window: Window, fitsSystemWindows: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            return
        }

        val content = window.decorView.findViewById<ViewGroup>(android.R.id.content) ?: return
        val root = content.getChildAt(0) ?: return
        root.fitsSystemWindows = fitsSystemWindows
        if (!fitsSystemWindows) {
            root.setPadding(0, 0, 0, 0)
        }
        ViewCompat.requestApplyInsets(root)
    }

    private fun setCutoutMode(window: Window, mode: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return
        }
        val attributes = window.attributes
        if (attributes.layoutInDisplayCutoutMode == mode) {
            return
        }
        attributes.layoutInDisplayCutoutMode = mode
        window.attributes = attributes
    }

    private fun showSystemBars(window: Window, keepStatusBarHidden: Boolean = false) {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        if (keepStatusBarHidden) {
            controller.show(WindowInsetsCompat.Type.navigationBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.statusBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun setSystemBarBackgroundsVisible(window: Window, visible: Boolean) {
        val decor = window.decorView as? ViewGroup ?: return
        val visibility = if (visible) View.VISIBLE else View.GONE
        decor.findViewWithTag<View>(STATUS_BAR_BACKGROUND_TAG)?.visibility = visibility
        decor.findViewWithTag<View>(NAVIGATION_BAR_BACKGROUND_TAG)?.visibility = visibility
    }
}
