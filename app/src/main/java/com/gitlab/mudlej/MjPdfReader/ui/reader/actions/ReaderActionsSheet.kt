// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.actions

import android.app.Dialog
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.ui.keepBelowStatusBar
import com.gitlab.mudlej.MjPdfReader.databinding.ItemReaderActionSectionBinding
import com.gitlab.mudlej.MjPdfReader.databinding.SheetReaderActionsBinding
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

class ReaderActionsSheet(
    private val activity: AppCompatActivity,
    private val content: ReaderMenuContent,
) {

    private val dialog = BottomSheetDialog(activity)
    private val binding = SheetReaderActionsBinding.inflate(activity.layoutInflater)
    private var columns = menuColumns()
    private var showingAllSections = false
    private val tilePool = RecyclerView.RecycledViewPool()

    fun show(): Dialog {
        val quickActions = content.quickActions.filter { it.visible }
        dialog.setContentView(binding.root)
        com.gitlab.mudlej.MjPdfReader.core.ui.GlassSheet.apply(dialog)
        dialog.behavior.skipCollapsed = true
        dialog.keepBelowStatusBar(activity) { rebindForNewWindowSize() }
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        if (quickActions.isEmpty()) {
            showAllSections()
        } else {
            showQuickActions(quickActions)
        }
        dialog.show()
        return dialog
    }

    private fun rebindForNewWindowSize() {
        val newColumns = menuColumns()
        if (newColumns == columns) {
            return
        }
        columns = newColumns
        if (showingAllSections) {
            showAllSections()
        } else {
            showQuickActions(content.quickActions.filter { it.visible })
        }
    }

    private fun menuColumns(): Int = activity.resources.getInteger(R.integer.reader_menu_columns)

    private fun showQuickActions(quickActions: List<ReaderAction>) {
        showingAllSections = false
        // Everything is reachable by swiping sideways: quick actions first, then all the others.
        val everything = LinkedHashMap<Int, ReaderAction>()
        quickActions.forEach { everything[it.titleRes] = it }
        content.sections.forEach { section ->
            section.actions.filter { it.visible }.forEach { action ->
                if (!everything.containsKey(action.titleRes)) everything[action.titleRes] = action
            }
        }
        bindPagedGrid(binding.quickActionsGrid, everything.values.toList())
        binding.moreActionsButton.visibility = View.GONE
        binding.quickActions.visibility = View.VISIBLE
        binding.actionSections.visibility = View.GONE
    }

    private fun showAllSections() {
        showingAllSections = true
        binding.quickActions.visibility = View.GONE
        binding.quickActionsGrid.adapter = null
        binding.quickActionsGrid.layoutParams = binding.quickActionsGrid.layoutParams.also {
            it.height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        }
        binding.actionSections.removeAllViews()
        content.sections.forEach { section ->
            val actions = section.actions.filter { it.visible }
            if (actions.isNotEmpty()) {
                val card = ItemReaderActionSectionBinding.inflate(activity.layoutInflater, binding.actionSections, true)
                card.sectionTitle.setText(section.titleRes)
                bindGrid(card.sectionActions, actions, emphasizedCount = 0)
            }
        }
        binding.actionSections.visibility = View.VISIBLE
        binding.actionsScroll.scrollTo(0, 0)
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
    }

    private fun bindGrid(grid: RecyclerView, actions: List<ReaderAction>, emphasizedCount: Int) {
        grid.layoutManager = GridLayoutManager(activity, columns)
        grid.setRecycledViewPool(tilePool)
        grid.adapter = ReaderActionTileAdapter(actions, emphasizedCount) { action ->
            dialog.dismiss()
            action.onClick()
        }
    }

    /** Rows of tiles that scroll sideways. Items are ordered so each page reads left to right, row by row. */
    private fun bindPagedGrid(grid: RecyclerView, actions: List<ReaderAction>) {
        val rows = 3
        val pageSize = rows * columns
        val pages = (actions.size + pageSize - 1) / pageSize
        val ordered = ArrayList<ReaderAction?>()
        val emphasized = HashSet<Int>()
        for (page in 0 until pages) {
            for (col in 0 until columns) {
                for (row in 0 until rows) {
                    if (page == 0 && row == 0) emphasized.add(ordered.size)
                    ordered.add(actions.getOrNull(page * pageSize + row * columns + col))
                }
            }
        }
        val density = activity.resources.displayMetrics.density
        val padding = activity.resources.getDimensionPixelSize(R.dimen.reader_action_grid_padding)
        val usable = activity.resources.displayMetrics.widthPixels - 2 * padding
        // A little more than `columns` fit on screen, so the next page peeks in.
        val tileWidth = (usable / (columns + 0.35f)).toInt()
        val params = grid.layoutParams
        params.height = (rows * 116 * density).toInt()
        grid.layoutParams = params
        grid.layoutManager = GridLayoutManager(activity, rows, RecyclerView.HORIZONTAL, false)
        grid.setRecycledViewPool(tilePool)
        grid.adapter = ReaderActionTileAdapter(ordered, 0, emphasized, tileWidth) { action ->
            dialog.dismiss()
            action.onClick()
        }
    }

    private fun showAlwaysOpenFullPopup(anchor: View) {
        PopupMenu(anchor.context, anchor).apply {
            menu.add(R.string.open_full_menu).apply {
                isCheckable = true
                isChecked = content.alwaysOpenFull
            }
            setOnMenuItemClickListener {
                val turnedOn = !content.alwaysOpenFull
                content.setAlwaysOpenFull(turnedOn)
                if (turnedOn) {
                    showAllSections()
                }
                true
            }
            show()
        }
    }
}
