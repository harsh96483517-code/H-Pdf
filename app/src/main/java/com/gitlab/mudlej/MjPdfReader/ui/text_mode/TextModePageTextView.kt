// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.Selection
import android.util.AttributeSet
import android.util.TypedValue
import android.os.Build
import android.text.TextUtils
import android.view.ActionMode
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.widget.AppCompatTextView

class TextModePageTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.textViewStyle,
) : AppCompatTextView(context, attrs, defStyleAttr) {

    var selectionMode: ActionMode? = null

    private var lastDownX = 0f
    private var lastDownY = 0f

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            lastDownX = event.x
            lastDownY = event.y
        }
        return super.onTouchEvent(event)
    }

    override fun performLongClick(): Boolean {
        if (dragSelectionWithoutFigures()) return true
        return try {
            super.performLongClick()
        } catch (e: IllegalStateException) {
            true
        }
    }

    override fun onTextContextMenuItem(id: Int): Boolean {
        if (id == android.R.id.copy && copyWithoutFigures()) return true
        return super.onTextContextMenuItem(id)
    }

    private fun dragSelectionWithoutFigures(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val current = text ?: return false
        val start = minOf(Selection.getSelectionStart(current), Selection.getSelectionEnd(current))
        val end = maxOf(Selection.getSelectionStart(current), Selection.getSelectionEnd(current))
        if (start < 0 || start == end) return false
        val offset = getOffsetForPosition(lastDownX, lastDownY)
        if (offset < start || offset >= end) return false
        val raw = current.substring(start, end)
        if (!raw.contains(StructuredBlock.Figure.OBJECT_REPLACEMENT)) return false
        val stripped = TextModeFigureGeometry.stripFigures(raw)
        if (stripped.isBlank()) return true
        startDragAndDrop(
            ClipData.newPlainText(null, stripped),
            DragShadowBuilder(dragThumbnail(stripped)),
            null,
            View.DRAG_FLAG_GLOBAL or View.DRAG_FLAG_OPAQUE,
        )
        return true
    }

    private fun dragThumbnail(text: String): View {
        val thumbnail = TextView(context)
        thumbnail.text = TextUtils.ellipsize(text.replace('\n', ' '), paint, DRAG_THUMBNAIL_WIDTH_EMS * textSize, TextUtils.TruncateAt.END)
        thumbnail.setTextColor(textColors)
        thumbnail.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize)
        thumbnail.gravity = Gravity.CENTER
        thumbnail.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        val unspecified = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        thumbnail.measure(unspecified, unspecified)
        thumbnail.layout(0, 0, thumbnail.measuredWidth, thumbnail.measuredHeight)
        return thumbnail
    }

    fun selectionHasFigures(): Boolean = selectedRawText().contains(StructuredBlock.Figure.OBJECT_REPLACEMENT)

    private fun copyWithoutFigures(): Boolean {
        val raw = selectedRawText()
        if (!raw.contains(StructuredBlock.Figure.OBJECT_REPLACEMENT)) return false
        val stripped = TextModeFigureGeometry.stripFigures(raw)
        if (stripped.isNotBlank()) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
            clipboard.setPrimaryClip(ClipData.newPlainText(null, stripped))
        }
        selectionMode?.finish()
        return true
    }

    fun selectedRawText(): String {
        val current = text ?: return ""
        val start = Selection.getSelectionStart(current)
        val end = Selection.getSelectionEnd(current)
        if (start == -1 || end == -1 || start == end) return ""
        return current.substring(minOf(start, end), maxOf(start, end))
    }

    private companion object {
        const val DRAG_THUMBNAIL_WIDTH_EMS = 10f
    }
}
