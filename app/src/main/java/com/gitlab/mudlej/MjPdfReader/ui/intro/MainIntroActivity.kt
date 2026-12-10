// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.intro

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.viewpager2.widget.ViewPager2
import com.gitlab.mudlej.MjPdfReader.BuildConfig
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.PermissionManager
import com.gitlab.mudlej.MjPdfReader.core.ui.setupScreenChrome
import com.gitlab.mudlej.MjPdfReader.databinding.ActivityIntroBinding
import com.gitlab.mudlej.MjPdfReader.databinding.IntroDotItemBinding
import com.gitlab.mudlej.MjPdfReader.ui.settings.ColorThemeDialogFragment
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class MainIntroActivity : AppCompatActivity() {

    private val pages = introPages()
    private lateinit var permissionManager: PermissionManager

    private lateinit var binding: ActivityIntroBinding
    private val dots = mutableListOf<ImageView>()
    private var nextButtonTint: ColorStateList? = null
    private var nextButtonTextColors: ColorStateList? = null
    private var accessDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityIntroBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupScreenChrome()
        supportActionBar?.hide()
        nextButtonTint = binding.nextButton.backgroundTintList
        nextButtonTextColors = binding.nextButton.textColors

        permissionManager = PermissionManager(this) {
            binding.introPager.adapter?.notifyItemChanged(IntroAccessPage.INDEX)
            updateControls(binding.introPager.currentItem)
        }
        binding.introPager.adapter = IntroPagerAdapter(
            pages,
            hasAccess = permissionManager::hasFullAccess,
            onAction = ::performPageAction,
        )
        createDots()
        binding.introPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                if (binding.root.isInLayout) {
                    binding.root.post { updateControls(binding.introPager.currentItem) }
                } else {
                    updateControls(position)
                }
            }
        })

        binding.skipButton.setOnClickListener { finish() }
        binding.nextButton.setOnClickListener { leavePage(::showNextPage) }
    }

    override fun onDestroy() {
        accessDialog?.dismiss()
        accessDialog = null
        super.onDestroy()
    }

    private fun performPageAction(kind: IntroActionKind) {
        when (kind) {
            IntroActionKind.FILE_ACCESS -> permissionManager.requestFullAccessWithoutRationale()
            IntroActionKind.COLOR_THEME -> showColorThemes()
        }
    }

    private fun showColorThemes() {
        if (supportFragmentManager.findFragmentByTag(ColorThemeDialogFragment.TAG) == null) {
            ColorThemeDialogFragment().show(supportFragmentManager, ColorThemeDialogFragment.TAG)
        }
    }

    private fun showNextPage() {
        if (binding.introPager.currentItem == pages.lastIndex) finish()
        else binding.introPager.currentItem += 1
    }

    private fun leavePage(proceed: () -> Unit) {
        val position = binding.introPager.currentItem
        if (!IntroAccessPage.leavingNeedsConfirmation(position, permissionManager.hasFullAccess())) {
            proceed()
            return
        }
        accessDialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.intro_access_title)
            .setMessage(R.string.intro_access_recommended)
            .setPositiveButton(R.string.intro_access_allow) { _, _ ->
                permissionManager.requestFullAccessWithoutRationale()
            }
            .setNegativeButton(R.string.storage_permission_not_now) { _, _ -> proceed() }
            .show()
    }

    override fun onResume() {
        super.onResume()
        permissionManager.recheck()
    }

    private fun createDots() {
        repeat(pages.size) {
            dots.add(IntroDotItemBinding.inflate(layoutInflater, binding.dotsLayout, true).root)
        }
        updateControls(0)
    }

    private fun updateControls(position: Int) {
        dots.forEachIndexed { index, dot ->
            dot.isSelected = index == position
            dot.requestLayout()
        }
        val isLastPage = position == pages.lastIndex
        val skipVisible = IntroAccessPage.skipVisible(position, pages.lastIndex, permissionManager.hasFullAccess())
        binding.skipButton.visibility = if (skipVisible) View.VISIBLE else View.INVISIBLE
        binding.nextButton.setText(if (isLastPage) R.string.intro_get_started else R.string.intro_next)
        dimNextButton(IntroAccessPage.leavingNeedsConfirmation(position, permissionManager.hasFullAccess()))
        updateDebugDescriptions(position)
    }

    private fun dimNextButton(dimmed: Boolean) {
        val button = binding.nextButton
        if (!dimmed) {
            button.backgroundTintList = nextButtonTint
            nextButtonTextColors?.let(button::setTextColor)
            return
        }
        val onSurface = MaterialColors.getColor(button, com.google.android.material.R.attr.colorOnSurface)
        button.backgroundTintList =
            ColorStateList.valueOf(ColorUtils.setAlphaComponent(onSurface, DIMMED_CONTAINER_ALPHA))
        button.setTextColor(ColorUtils.setAlphaComponent(onSurface, DIMMED_LABEL_ALPHA))
    }

    private fun updateDebugDescriptions(position: Int) {
        if (!BuildConfig.DEBUG) {
            return
        }
        binding.introPager.contentDescription = "intro-page:$position:${pages.size}"
        dots.forEachIndexed { index, dot ->
            dot.contentDescription = if (index == position) "intro-dot-active" else "intro-dot-inactive"
        }
    }

    private companion object {
        const val DIMMED_CONTAINER_ALPHA = 31
        const val DIMMED_LABEL_ALPHA = 97
    }
}
