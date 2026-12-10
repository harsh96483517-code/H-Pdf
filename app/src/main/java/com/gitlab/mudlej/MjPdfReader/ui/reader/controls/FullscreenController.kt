// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.controls

import android.graphics.PointF
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.databinding.ActivityMainBinding
import com.gitlab.mudlej.MjPdfReader.ui.reader.ReaderViewModel
import com.gitlab.mudlej.MjPdfReader.ui.reader.showHowToExitFullscreenDialog
import com.gitlab.mudlej.MjPdfReader.core.ui.WindowChrome

internal class FullscreenController(
    private val activity: AppCompatActivity,
    private val binding: ActivityMainBinding,
    private val vm: ReaderViewModel,
    private val pref: Preferences,
    private val fullScreenOptionsManager: FullScreenOptionsManager,
    private val autoScrollManager: AutoScrollManager,
    private val zoomSwipeLockController: ZoomSwipeLockController,
    private val brightnessController: BrightnessController,
    private val updateBottomBarVisibility: () -> Unit,
    private val applyPageFrame: () -> Unit,
    private val lockOrientation: (Int) -> Unit,
    private val documentFullscreenSettingsStore: FullscreenSettingsStore,
    private val setHideMargins: (Boolean) -> Unit,
    private val setAsideJumpBackPopups: () -> () -> Unit,
) {

    private var searchBarTopBottomInWindow = 0
    private val memory = FullscreenMemory(documentFullscreenSettingsStore, vm.fullscreenMemoryEntry)
    private val memoryBar = FullscreenMemoryBar(binding.root)

    init {
        ViewCompat.setOnApplyWindowInsetsListener(binding.fullScreenButtonsLayout) { view, insets ->
            applyOverlayColumnInsets()
            if (vm.isFullScreenToggled && insets.isVisible(WindowInsetsCompat.Type.statusBars())) {
                view.post(::rehideSystemBars)
            }
            insets
        }
    }

    fun toggleFullscreen() {
        if (!vm.isFullScreenToggled) {
            enterFullscreen(offerRestore = true)
        }
        else {
            memoryBar.dismiss()
            memory.onLeave(currentSettings())
            vm.isFullScreenToggled = false
            showSystemUi()
            fullScreenOptionsManager.showAllTemporarilyOrHide()
        }
    }

    fun rememberWhileLeavingReader() {
        if (vm.isFullScreenToggled && !activity.isChangingConfigurations) {
            memory.remember(currentSettings())
        }
    }

    private fun enterFullscreen(offerRestore: Boolean) {
        vm.isFullScreenToggled = true
        hideSystemUi()
        fullScreenOptionsManager.hideAll()

        val offer = if (offerRestore) memory.offerOnEntry(currentSettings()) else emptyList()
        if (pref.getShowExitFullscreenTip()) {
            showHowToExitFullscreenDialog(activity, pref) { showRestoreOffer(offer) }
        } else {
            showRestoreOffer(offer)
        }
    }

    private fun showRestoreOffer(settings: List<FullscreenSetting>) {
        if (settings.isEmpty() || !vm.isFullScreenToggled || activity.isFinishing || activity.isDestroyed) {
            return
        }
        val bringBackJumpBackPopups = setAsideJumpBackPopups()
        memoryBar.show(
            settings,
            onRestore = { applySettings(memory.restore()) },
            onStartFresh = memory::startFresh,
            onHideForSession = memory::hideForSession,
            onGone = bringBackJumpBackPopups,
        )
    }

    private fun applySettings(settings: FullscreenSettings) {
        settings.rotationLock?.let { lockOrientation(it.orientation) }
        if (settings.hideMargins != vm.cropMarginsEnabled) {
            setHideMargins(settings.hideMargins)
        }
        if (settings.horizontalLock) {
            zoomSwipeLockController.disableHorizontalSwiping()
        }
        if (settings.zoomLock) {
            binding.pdfView.post {
                settings.zoom?.let(::zoomAroundCenter)
                zoomSwipeLockController.disableZooming()
            }
        }
        if (settings.autoScroll) {
            autoScrollManager.resume()
        }
    }

    private fun zoomAroundCenter(zoom: Float) {
        val pdfView = binding.pdfView
        pdfView.zoomCenteredTo(zoom.coerceIn(pdfView.minZoom, pdfView.maxZoom), PointF(pdfView.width / 2f, pdfView.height / 2f))
        pdfView.loadPages()
    }

    private fun currentSettings() = FullscreenSettings(
        zoomLock = vm.zoomLocked,
        zoom = binding.pdfView.zoom.takeIf { vm.zoomLocked },
        horizontalLock = vm.horizontalSwipeLocked,
        rotationLock = RotationLock.of(vm.userOrientationLock),
        hideMargins = vm.cropMarginsEnabled,
        autoScroll = vm.isAutoScrolling || vm.isAutoScrollClicked,
    )

    fun exitFullscreen() {
        toggleFullscreen()
        autoScrollManager.stop()
        zoomSwipeLockController.enableZooming()
        brightnessController.hideControl()
        autoScrollManager.hideControls()
        zoomSwipeLockController.enableHorizontalSwiping()
    }

    fun onSearchBarTopBottomChanged(bottomInWindow: Int) {
        if (bottomInWindow == searchBarTopBottomInWindow) {
            return
        }
        searchBarTopBottomInWindow = bottomInWindow
        applyOverlayColumnInsets()
    }

    fun reapplyStateAfterLoad() {
        if (vm.isFullScreenToggled) {
            hideSystemUi()
        }
    }

    fun checkAutoFullScreen() {
        if (pref.getAutoFullScreen() && !vm.isFullScreenToggled) {
            enterFullscreen(offerRestore = true)
        }
    }

    fun restoreFullScreenIfNeeded() {
        if (vm.isFullScreenToggled) {
            enterFullscreen(offerRestore = false)
        }
    }

    fun refreshOnWindowFocus(hasFocus: Boolean) {
        if (hasFocus && vm.isFullScreenToggled) {
            WindowChrome.enterFullscreen(activity.window, drawUnderCutout = true)
        }
    }

    private fun rehideSystemBars() {
        if (vm.isFullScreenToggled && activity.hasWindowFocus()) {
            WindowInsetsControllerCompat(activity.window, activity.window.decorView)
                .hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun showSystemUi() {
        WindowChrome.show(
            activity, activity.window, activity.supportActionBar, PdfThemeController.pageBackgroundColor(activity, pref),
        )
        activity.supportActionBar?.show()
        binding.appBarBottomShadow.visibility = View.VISIBLE
        updateBottomBarVisibility()
        binding.pdfView.scrollHandle?.setTopReachLimit(0)
        applyPageFrame()
        applyOverlayColumnInsets()
    }

    private fun hideSystemUi() {
        activity.supportActionBar?.hide()
        binding.appBarBottomShadow.visibility = View.GONE
        binding.bottomBar.visibility = View.GONE
        WindowChrome.enterFullscreen(activity.window, drawUnderCutout = true)
        binding.pdfView.scrollHandle?.setTopReachLimit(statusBarInset())
        applyPageFrame()
        applyOverlayColumnInsets()
    }

    private fun statusBarInset(): Int {
        val insets = ViewCompat.getRootWindowInsets(binding.root) ?: return 0
        return insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars()).top
    }

    private fun overlayCutoutInsets(): Insets {
        val insets = ViewCompat.getRootWindowInsets(binding.root) ?: return Insets.NONE
        return insets.getInsets(WindowInsetsCompat.Type.displayCutout())
    }

    private fun applyOverlayColumnInsets() {
        val base = activity.resources.getDimensionPixelSize(R.dimen.reader_overlay_margin)
        val topBase = activity.resources.getDimensionPixelSize(R.dimen.reader_overlay_panel_margin_top)
        val cutout = if (vm.isFullScreenToggled) overlayCutoutInsets() else Insets.NONE
        val isRtl = binding.root.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val startInset = if (isRtl) cutout.right else cutout.left
        val topInset = if (topCutoutOverlapsPanel(cutout.top, base + startInset)) {
            OverlayPanelPlacement.cutoutClearance(cutout.top, panelParentTopInWindow(), base)
        } else {
            0
        }
        val topMargin = OverlayPanelPlacement.topMargin(topBase, topInset, searchBarBottomInPanelParent(), base)
        val params = binding.fullScreenButtonsLayout.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if (params.marginStart == base + startInset && params.topMargin == topMargin) {
            return
        }
        params.marginStart = base + startInset
        params.topMargin = topMargin
        binding.fullScreenButtonsLayout.layoutParams = params
    }

    private fun searchBarBottomInPanelParent(): Int {
        if (!vm.isFullScreenToggled || searchBarTopBottomInWindow <= 0) {
            return 0
        }
        return (searchBarTopBottomInWindow - panelParentTopInWindow()).coerceAtLeast(0)
    }

    private fun panelParentTopInWindow(): Int {
        val parent = binding.fullScreenButtonsLayout.parent as? View ?: return 0
        val location = IntArray(2)
        parent.getLocationInWindow(location)
        return location[1]
    }

    private fun topCutoutOverlapsPanel(cutoutTop: Int, panelStart: Int): Boolean {
        if (cutoutTop <= 0) {
            return false
        }
        val insets = ViewCompat.getRootWindowInsets(binding.root) ?: return true
        val rects = insets.displayCutout?.boundingRects ?: return true
        val panelWidth = panelWidth()
        if (panelWidth <= 0) {
            return true
        }
        val isRtl = binding.root.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val rootWidth = binding.root.width
        if (isRtl && rootWidth <= 0) {
            return true
        }
        val left = if (isRtl) rootWidth - panelStart - panelWidth else panelStart
        val right = left + panelWidth
        return rects.any { it.top < cutoutTop && it.right > left && it.left < right }
    }

    private fun panelWidth(): Int {
        val panel = binding.fullScreenButtonsLayout
        if (panel.width > 0) {
            return panel.width
        }
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        return panel.measuredWidth
    }
}
