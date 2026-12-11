// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.content.Intent
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.ui.keepBelowStatusBar
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.databinding.DialogHomeMenuBinding
import com.gitlab.mudlej.MjPdfReader.ui.about.AboutActivity
import com.gitlab.mudlej.MjPdfReader.ui.reader.MainActivity
import com.gitlab.mudlej.MjPdfReader.ui.settings.SettingsActivity
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

class HomeMenuDialog(
    private val activity: AppCompatActivity,
    private val pref: Preferences,
    private val currentTab: () -> HomeTab,
    private val onViewModeChanged: () -> Unit,
    private val onGridSizeChanged: () -> Unit,
    private val onSortChanged: () -> Unit,
    private val onLibraryFilterChanged: () -> Unit,
    private val onFolderModeChanged: () -> Unit,
    private val onShowStats: () -> Unit,
    private val hasFullAccess: () -> Boolean,
    private val onScanLocations: () -> Unit,
    private val onImagesToPdf: () -> Unit,
    private val onPdfTools: () -> Unit,
    private val onBackup: () -> Unit,
    private val onReadingTime: () -> Unit,
) {

    fun show() {
        val binding = DialogHomeMenuBinding.inflate(activity.layoutInflater)
        val dialog = BottomSheetDialog(activity)
        dialog.setContentView(binding.root)
        com.gitlab.mudlej.MjPdfReader.core.ui.GlassSheet.apply(dialog)
        dialog.keepBelowStatusBar(activity)
        dialog.behavior.skipCollapsed = true
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED

        val tab = currentTab()
        binding.librarySection.isVisible = tab == HomeTab.LIBRARY
        binding.foldersSection.isVisible = tab == HomeTab.FOLDERS
        binding.sortSection.isVisible = tab != HomeTab.RECENT
        binding.libraryFilterSection.isVisible = tab == HomeTab.LIBRARY
        binding.menuDivider.isVisible = tab != HomeTab.RECENT

        bindViewMode(binding)
        bindGridSize(binding)
        bindSort(binding, tab)
        bindLibraryFilter(binding)
        bindFoldersMode(binding)
        updateGridSizeVisibility(binding)
        bindActions(binding, dialog)

        dialog.show()
    }

    private fun bindActions(binding: DialogHomeMenuBinding, dialog: BottomSheetDialog) {
        fun action(row: View, run: () -> Unit) = row.setOnClickListener {
            dialog.dismiss()
            run()
        }
        binding.scanLocationsRow.isVisible = hasFullAccess()
        binding.openOnlineTileRow.isVisible = binding.openOnlineRow.isVisible
        action(binding.statsRow) { onShowStats() }
        action(binding.scanLocationsRow) { onScanLocations() }
        action(binding.imagesToPdfRow) { onImagesToPdf() }
        action(binding.pdfToolsRow) { onPdfTools() }
        action(binding.backupRow) { onBackup() }
        action(binding.readingTimeRow) { onReadingTime() }
        action(binding.openOnlineRow) {
            activity.startActivity(
                Intent(activity, MainActivity::class.java).putExtra(HomeActivity.EXTRA_OPEN_ONLINE_DIALOG, true)
            )
        }
        action(binding.settingsRow) { activity.startActivity(Intent(activity, SettingsActivity::class.java)) }
        action(binding.aboutRow) { activity.startActivity(Intent(activity, AboutActivity::class.java)) }
    }

    private fun bindViewMode(binding: DialogHomeMenuBinding) {
        binding.viewModeGroup.check(
            when (pref.getHomeViewMode()) {
                HomeViewMode.GRID -> R.id.viewGridButton
                HomeViewMode.LIST -> R.id.viewListButton
            }
        )
        binding.viewModeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) {
                return@addOnButtonCheckedListener
            }
            val newMode = if (checkedId == R.id.viewListButton) HomeViewMode.LIST else HomeViewMode.GRID
            if (newMode != pref.getHomeViewMode()) {
                pref.setHomeViewMode(newMode)
                updateGridSizeVisibility(binding)
                onViewModeChanged()
            }
        }
    }

    private fun updateGridSizeVisibility(binding: DialogHomeMenuBinding) {
        binding.gridSizeSection.isVisible = pref.getHomeViewMode() == HomeViewMode.GRID
    }

    private fun bindGridSize(binding: DialogHomeMenuBinding) {
        binding.gridSizeGroup.check(
            when (pref.getHomeGridSize()) {
                HomeGridSize.SMALL -> R.id.gridSizeSmallButton
                HomeGridSize.MEDIUM -> R.id.gridSizeMediumButton
                HomeGridSize.LARGE -> R.id.gridSizeLargeButton
            }
        )
        binding.gridSizeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) {
                return@addOnButtonCheckedListener
            }
            val newSize = when (checkedId) {
                R.id.gridSizeSmallButton -> HomeGridSize.SMALL
                R.id.gridSizeLargeButton -> HomeGridSize.LARGE
                else -> HomeGridSize.MEDIUM
            }
            if (newSize != pref.getHomeGridSize()) {
                pref.setHomeGridSize(newSize)
                onGridSizeChanged()
            }
        }
    }

    private fun bindSort(binding: DialogHomeMenuBinding, tab: HomeTab) {
        if (tab == HomeTab.RECENT) return
        val orders = HomeSortOrder.entries
        val labels = orders.map { activity.getString(it.labelRes) }
        fun show(sort: HomeSort) {
            binding.sortDropdown.setText(labels[orders.indexOf(sort.order)], false)
            binding.sortDirectionButton.setText(
                if (sort.reversed) sort.order.reversedDirectionRes else sort.order.directionRes
            )
        }
        fun pick(sort: HomeSort) {
            pref.setTabSort(tab, sort)
            show(sort)
            onSortChanged()
        }

        binding.sortDropdown.setSimpleItems(labels.toTypedArray())
        show(pref.getTabSort(tab))
        binding.sortDropdown.setOnItemClickListener { _, _, position, _ ->
            val order = orders[position]
            if (order != pref.getTabSort(tab).order) pick(HomeSort(order))
        }
        binding.sortDirectionButton.setOnClickListener {
            val sort = pref.getTabSort(tab)
            pick(sort.copy(reversed = !sort.reversed))
        }
    }

    private fun bindLibraryFilter(binding: DialogHomeMenuBinding) {
        val filters = LibraryFilter.entries
        val labels = filters.map { activity.getString(it.labelRes) }
        binding.libraryFilterDropdown.setSimpleItems(labels.toTypedArray())
        binding.libraryFilterDropdown.setText(labels[filters.indexOf(pref.getLibraryFilter())], false)
        binding.libraryFilterDropdown.setOnItemClickListener { _, _, position, _ ->
            val filter = filters[position]
            if (filter == pref.getLibraryFilter()) return@setOnItemClickListener
            pref.setLibraryFilter(filter)
            onLibraryFilterChanged()
        }
    }

    private fun bindFoldersMode(binding: DialogHomeMenuBinding) {
        binding.foldersModeGroup.check(
            if (pref.getHomeFolderFlat()) R.id.foldersFlatButton else R.id.foldersHierarchyButton
        )
        binding.foldersModeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) {
                return@addOnButtonCheckedListener
            }
            val flat = checkedId == R.id.foldersFlatButton
            if (flat != pref.getHomeFolderFlat()) {
                pref.setHomeFolderFlat(flat)
                onFolderModeChanged()
            }
        }
    }
}
