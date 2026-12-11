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
        bindGrid(binding.quickActionsGrid, quickActions, emphasizedCount = columns)
        binding.moreActionsButton.setOnClickListener { showAllSections() }
        binding.moreActionsButton.setOnLongClickListener { button ->
            showAlwaysOpenFullPopup(button)
            true
        }
        binding.quickActions.visibility = View.VISIBLE
        binding.actionSections.visibility = View.GONE
    }

    private fun showAllSections() {
        showingAllSections = true
        binding.quickActions.visibility = View.GONE
        binding.quickActionsGrid.adapter = null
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
