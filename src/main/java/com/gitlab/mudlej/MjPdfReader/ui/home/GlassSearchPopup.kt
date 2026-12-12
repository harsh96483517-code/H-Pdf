// Written for H PDF. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.widget.doOnTextChanged
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.ui.GlassMotion
import com.gitlab.mudlej.MjPdfReader.core.ui.GlassStyle
import com.gitlab.mudlej.MjPdfReader.core.ui.ImmersiveBars
import com.gitlab.mudlej.MjPdfReader.databinding.DialogGlassSearchBinding
import kotlin.math.max

/**
 * The floating Liquid Glass search popup that opens from the round search button.
 *
 * It replaces the old full-screen search view. The Library underneath is never touched, so the
 * selected tab and scroll position survive. Results use the same adapter and the same search code as
 * before; this class only owns the window: opening/closing animations, outside tap, Back, keyboard,
 * and the clear button.
 */
class GlassSearchPopup(
    private val activity: AppCompatActivity,
    private val onHidden: () -> Unit,
) {
    private val dialog = ComponentDialog(activity, R.style.Theme_App_GlassPopup)
    // The activity's inflater (with AppCompat's view factory) but themed for the popup window.
    private val binding = DialogGlassSearchBinding.inflate(activity.layoutInflater.cloneInContext(dialog.context))
    private var closing = false

    var isShowing: Boolean = false
        private set

    val editText: EditText get() = binding.glassSearchInput
    val results: RecyclerView get() = binding.searchResultsRecyclerView
    val emptyState: View get() = binding.searchEmptyState

    init {
        dialog.setContentView(binding.root)
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
            )
        }

        // Tap anywhere outside the card to close; taps on the card itself are swallowed by the card.
        binding.glassSearchRoot.setOnClickListener { hide() }
        dialog.onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                hide()
            }
        })
        // Whatever ends the dialog (system, rotation, hide()), the host is told exactly once.
        dialog.setOnDismissListener { finishHiding() }

        ViewCompat.setOnApplyWindowInsetsListener(binding.glassSearchRoot) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = max(bars.bottom, ime.bottom))
            insets
        }

        binding.glassSearchClear.setOnClickListener {
            binding.glassSearchInput.setText("")
            binding.glassSearchInput.requestFocus()
        }
        binding.glassSearchInput.doOnTextChanged { text, _, _, _ ->
            binding.glassSearchClear.visibility = if (text.isNullOrEmpty()) View.INVISIBLE else View.VISIBLE
        }
        binding.glassSearchInput.setOnEditorActionListener { view, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                val imm = activity.getSystemService(InputMethodManager::class.java)
                imm?.hideSoftInputFromWindow(view.windowToken, 0)
                true
            } else {
                false
            }
        }
        GlassMotion.attachPress(binding.glassSearchClear, 0.86f)
    }

    fun show() {
        if (isShowing || closing) return
        isShowing = true
        closing = false
        binding.glassSearchCard.background = GlassStyle.surface(activity, 28f)
        binding.glassSearchCard.alpha = 0f
        GlassStyle.blurWindow(dialog.window, activity)
        ImmersiveBars.apply(activity, dialog.window)
        dialog.show()
        binding.glassSearchCard.post {
            // Grows out of the bottom-right corner, where the search button is.
            GlassMotion.popIn(binding.glassSearchCard, pivotX = 1f, pivotY = 1f)
        }
        binding.glassSearchInput.requestFocus()
    }

    fun hide() {
        if (!isShowing || closing) return
        closing = true
        isShowing = false
        val imm = activity.getSystemService(InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(binding.glassSearchInput.windowToken, 0)
        GlassMotion.popOut(binding.glassSearchCard) {
            if (dialog.isShowing) dialog.dismiss() else finishHiding()
        }
    }

    private fun finishHiding() {
        isShowing = false
        closing = false
        binding.glassSearchInput.setText("")
        binding.searchEmptyState.visibility = View.GONE
        onHidden()
    }
}
