// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import android.app.Dialog
import android.content.DialogInterface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.DialogFragment
import androidx.preference.PreferenceManager
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.PageBackgroundMode
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.ui.reader.controls.PdfThemeController
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

class PageBackgroundPreferenceDialog : DialogFragment() {

    private lateinit var modeGroup: RadioGroup
    private lateinit var hexInput: TextInputEditText
    private lateinit var advancedSection: View
    private lateinit var sliders: List<Slider>

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val context = requireContext()
        val preferences = Preferences(PreferenceManager.getDefaultSharedPreferences(context))
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_page_background, null)
        view.isSaveFromParentEnabled = false
        modeGroup = view.findViewById(R.id.page_background_mode)
        val swatchRow = view.findViewById<LinearLayout>(R.id.page_background_swatches)
        val preview = view.findViewById<MaterialCardView>(R.id.page_background_preview)
        val hexLayout = view.findViewById<TextInputLayout>(R.id.page_background_hex_layout)
        hexInput = view.findViewById(R.id.page_background_hex)
        val moreColors = view.findViewById<TextView>(R.id.page_background_more_colors)
        advancedSection = view.findViewById(R.id.page_background_advanced)
        val followPdfButton = view.findViewById<View>(R.id.page_background_follow_pdf)
        val hueSlider = view.findViewById<Slider>(R.id.page_background_hue)
        val saturationSlider = view.findViewById<Slider>(R.id.page_background_saturation)
        val lightnessSlider = view.findViewById<Slider>(R.id.page_background_lightness)
        sliders = listOf(hueSlider, saturationSlider, lightnessSlider)

        var updatingText = false
        lateinit var swatchCells: List<View>

        fun showColor(color: Int?) {
            preview.showColorPreview(color)
            swatchCells.forEachIndexed { index, cell -> cell.isSelected = pageBackgroundSwatches[index] == color }
        }

        var updatingSliders = false
        fun setSliders(color: Int) {
            val hsl = colorToHsl(color)
            updatingSliders = true
            hueSlider.value = hsl.hue.toFloat()
            saturationSlider.value = hsl.saturation.toFloat()
            lightnessSlider.value = hsl.lightness.toFloat()
            updatingSliders = false
        }

        fun setHexText(color: Int, syncSliders: Boolean = true) {
            updatingText = true
            hexInput.setText(formatHexColor(color))
            hexInput.setSelection(hexInput.text?.length ?: 0)
            updatingText = false
            hexLayout.error = null
            showColor(color)
            if (syncSliders) setSliders(color)
        }

        fun setMode(mode: PageBackgroundMode) {
            modeGroup.check(PAGE_BACKGROUND_MODE_BUTTONS.getValue(mode))
        }

        fun checkedMode(): PageBackgroundMode {
            return PAGE_BACKGROUND_MODE_BUTTONS.entries.first { it.value == modeGroup.checkedRadioButtonId }.key
        }

        fun setAdvancedExpanded(expand: Boolean) {
            advancedSection.visibility = if (expand) View.VISIBLE else View.GONE
            moreColors.setCompoundDrawablesRelativeWithIntrinsicBounds(
                0, 0, if (expand) R.drawable.ic_small_arrow_up else R.drawable.ic_small_arrow_down, 0,
            )
        }

        swatchCells = pageBackgroundSwatches.map { color ->
            swatchRow.addColorSwatch(color) {
                setHexText(color)
                setMode(PageBackgroundMode.CUSTOM)
            }
        }
        hexInput.doAfterTextChanged { text ->
            if (updatingText) return@doAfterTextChanged
            hexLayout.error = null
            val color = parseHexColor(text?.toString().orEmpty())
            showColor(color)
            if (color != null) setSliders(color)
            setMode(PageBackgroundMode.CUSTOM)
        }

        val onSliderChange = Slider.OnChangeListener { _, _, fromUser ->
            if (!fromUser || updatingSliders) return@OnChangeListener
            val color = hslToColor(
                Hsl(hueSlider.value.toInt(), saturationSlider.value.toInt(), lightnessSlider.value.toInt())
            )
            setHexText(color, syncSliders = false)
            setMode(PageBackgroundMode.CUSTOM)
        }
        sliders.forEach { it.addOnChangeListener(onSliderChange) }

        moreColors.setOnClickListener {
            setAdvancedExpanded(advancedSection.visibility != View.VISIBLE)
        }

        val savedMode = preferences.getPageBackgroundMode()
        val savedColor = preferences.getPageBackgroundColor()
        followPdfButton.visibility = if (
            savedMode == PageBackgroundMode.PDF_THEME || PdfThemeController.pageThemesDiffer(context, preferences)
        ) View.VISIBLE else View.GONE
        if (savedInstanceState == null) {
            setMode(savedMode)
            setHexText(savedColor)
            setAdvancedExpanded(savedMode == PageBackgroundMode.CUSTOM && savedColor !in pageBackgroundSwatches)
        }
        else {
            val draftText = savedInstanceState.getString(STATE_HEX).orEmpty()
            updatingText = true
            hexInput.setText(draftText)
            hexInput.setSelection(draftText.length)
            updatingText = false
            showColor(parseHexColor(draftText))
            updatingSliders = true
            savedInstanceState.getFloatArray(STATE_SLIDERS)?.forEachIndexed { index, value -> sliders[index].value = value }
            updatingSliders = false
            setMode(PageBackgroundMode.valueOf(savedInstanceState.getString(STATE_MODE) ?: savedMode.name))
            setAdvancedExpanded(savedInstanceState.getBoolean(STATE_EXPANDED))
        }

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.page_background_title)
            .setView(view)
            .setPositiveButton(R.string.apply, null)
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.reset, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val color = parseHexColor(hexInput.text?.toString().orEmpty())
                val mode = checkedMode()
                if (mode == PageBackgroundMode.CUSTOM && color == null) {
                    setAdvancedExpanded(true)
                    hexLayout.error = context.getString(R.string.page_background_invalid)
                    return@setOnClickListener
                }
                preferences.setPageBackground(mode, color ?: savedColor)
                (parentFragment as? SettingsFragment)?.refreshPreferences()
                dialog.dismiss()
            }
            dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener {
                setHexText(Preferences.pageBackgroundColorDefault)
                setMode(PageBackgroundMode.valueOf(Preferences.pageBackgroundModeDefault))
            }
        }
        return dialog
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (!::modeGroup.isInitialized) return
        val mode = PAGE_BACKGROUND_MODE_BUTTONS.entries.firstOrNull { it.value == modeGroup.checkedRadioButtonId }?.key
        outState.putString(STATE_MODE, mode?.name)
        outState.putString(STATE_HEX, hexInput.text?.toString().orEmpty())
        outState.putFloatArray(STATE_SLIDERS, sliders.map { it.value }.toFloatArray())
        outState.putBoolean(STATE_EXPANDED, advancedSection.visibility == View.VISIBLE)
    }

    companion object {
        const val TAG = "page_background_dialog"
        private const val STATE_MODE = "mode"
        private const val STATE_HEX = "hex"
        private const val STATE_SLIDERS = "sliders"
        private const val STATE_EXPANDED = "expanded"
    }
}

private val PAGE_BACKGROUND_MODE_BUTTONS = mapOf(
    PageBackgroundMode.APP_THEME to R.id.page_background_follow_app,
    PageBackgroundMode.PDF_THEME to R.id.page_background_follow_pdf,
    PageBackgroundMode.CUSTOM to R.id.page_background_custom,
)
