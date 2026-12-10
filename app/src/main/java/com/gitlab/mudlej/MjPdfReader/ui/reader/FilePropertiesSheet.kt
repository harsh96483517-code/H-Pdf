// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.ViewCompat
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.ui.keepBelowStatusBar
import com.gitlab.mudlej.MjPdfReader.core.ui.toast
import com.gitlab.mudlej.MjPdfReader.databinding.DialogFilePropertiesBinding
import com.gitlab.mudlej.MjPdfReader.databinding.ItemFilePropertyBinding
import com.gitlab.mudlej.MjPdfReader.databinding.ItemFilePropertyLineBinding
import com.gitlab.mudlej.MjPdfReader.databinding.ItemFilePropertySectionBinding
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.shape.ShapeAppearanceModel

internal data class FileProperty(val label: String, val value: String?)

internal class FilePropertySection(
    @StringRes val titleRes: Int,
    @DrawableRes val iconRes: Int,
    val rows: List<FileProperty>,
)

private const val SHORT_TEXT_LENGTH = 16
private const val PAIRING_MAX_FONT_SCALE = 1.3f

private fun FileProperty.isShort(): Boolean =
    label.length <= SHORT_TEXT_LENGTH && value.orEmpty().length <= SHORT_TEXT_LENGTH

internal fun filePropertyLines(rows: List<FileProperty>, pairs: Boolean): List<List<FileProperty>> = buildList {
    var index = 0
    while (index < rows.size) {
        val pair = pairs && index + 1 < rows.size && rows[index].isShort() && rows[index + 1].isShort()
        add(if (pair) listOf(rows[index], rows[index + 1]) else listOf(rows[index]))
        index += if (pair) 2 else 1
    }
}

internal fun showFilePropertiesSheet(context: Context, sections: List<FilePropertySection>) {
    val inflater = LayoutInflater.from(context)
    val binding = DialogFilePropertiesBinding.inflate(inflater)
    val pairs = context.resources.configuration.fontScale <= PAIRING_MAX_FONT_SCALE
    ViewCompat.setAccessibilityHeading(binding.filePropertiesTitle, true)
    sections.forEach { section ->
        val shown = section.rows.filterNot { it.value.isNullOrBlank() }
        if (shown.isEmpty()) return@forEach
        val header = ItemFilePropertySectionBinding.inflate(inflater, binding.filePropertiesList, true)
        header.propertySectionIcon.setImageResource(section.iconRes)
        header.propertySectionTitle.setText(section.titleRes)
        ViewCompat.setAccessibilityHeading(header.propertySectionTitle, true)
        val lines = filePropertyLines(shown, pairs)
        lines.forEachIndexed { lineIndex, cells ->
            val line = ItemFilePropertyLineBinding.inflate(inflater, binding.filePropertiesList, true).root
            cells.forEachIndexed { cellIndex, property ->
                addCell(
                    inflater, line, property,
                    top = lineIndex == 0,
                    bottom = lineIndex == lines.lastIndex,
                    start = cellIndex == 0,
                    end = cellIndex == cells.lastIndex,
                )
            }
        }
    }

    val dialog = BottomSheetDialog(context)
    dialog.setContentView(binding.root)
    (context as? Activity)?.let { dialog.keepBelowStatusBar(it) }
    dialog.behavior.skipCollapsed = true
    dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
    dialog.show()
}

private fun addCell(
    inflater: LayoutInflater,
    line: ViewGroup,
    property: FileProperty,
    top: Boolean,
    bottom: Boolean,
    start: Boolean,
    end: Boolean,
) {
    val cell = ItemFilePropertyBinding.inflate(inflater, line, true)
    val context = line.context
    val resources = context.resources
    val outer = resources.getDimension(R.dimen.file_property_corner_outer)
    val inner = resources.getDimension(R.dimen.file_property_corner_inner)
    val rtl = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
    val left = if (rtl) end else start
    val right = if (rtl) start else end
    cell.root.shapeAppearanceModel = ShapeAppearanceModel.builder()
        .setTopLeftCornerSize(if (top && left) outer else inner)
        .setTopRightCornerSize(if (top && right) outer else inner)
        .setBottomRightCornerSize(if (bottom && right) outer else inner)
        .setBottomLeftCornerSize(if (bottom && left) outer else inner)
        .build()
    val value = property.value.orEmpty()
    cell.propertyLabel.text = property.label
    cell.propertyValue.text = value
    cell.root.setOnLongClickListener {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(property.label, value))
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            toast(context, context.getString(R.string.copied), Toast.LENGTH_SHORT)
        }
        true
    }
}
