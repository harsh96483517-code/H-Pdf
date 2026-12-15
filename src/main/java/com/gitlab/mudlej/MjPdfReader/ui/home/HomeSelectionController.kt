// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.view.ActionMode
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.databinding.ActivityHomeBinding

enum class SelectionContext { RECENT, LIBRARY, FOLDERS, SEARCH }

/** One action of the selection bar that sits above the dock. */
class SelectionAction(val id: Int, val icon: android.graphics.drawable.Drawable?, val label: String)

/** What the dock bar shows while PDFs are selected. */
class SelectionUi(val count: Int, val actions: List<SelectionAction>)

class HomeSelectionController(
    private val activity: AppCompatActivity,
    private val binding: ActivityHomeBinding,
    private val currentItems: () -> List<HomeItem>,
    private val currentContext: () -> SelectionContext,
    private val onSelectionChanged: () -> Unit,
    private val onStatusBatch: (List<HomeItem>) -> Unit,
    private val onRemoveRecentBatch: (List<HomeItem>) -> Unit,
    private val onHideBatch: (List<HomeItem>) -> Unit,
    private val onDeleteBatch: (List<HomeItem>) -> Unit,
) {
    private var actionMode: ActionMode? = null
    private var toolbarActive = false
    private var context = SelectionContext.LIBRARY

    private val keys = mutableSetOf<String>()

    val selectedKeys: Set<String>
        get() = keys.toSet()

    val active: Boolean
        get() = actionMode != null || toolbarActive

    val wantsBackButton: Boolean
        get() = toolbarActive

    init {
        binding.selectionToolbar.inflateMenu(R.menu.home_action_mode)
        binding.selectionToolbar.setNavigationOnClickListener { finish() }
        binding.selectionToolbar.setOnMenuItemClickListener { item -> handleAction(item) }
    }

    fun begin(item: HomeItem): Boolean {
        if (active) {
            toggle(item)
            return true
        }
        keys.add(item.stableKey)
        context = currentContext()
        if (context == SelectionContext.SEARCH) {
            actionMode = activity.startSupportActionMode(actionModeCallback)
        } else {
            showSelectionToolbar()
        }
        updateTitle()
        onSelectionChanged()
        return true
    }

    /** Current selection, for the bar above the dock. */
    fun ui(): SelectionUi {
        val menu = binding.selectionToolbar.menu
        val actions = (0 until menu.size())
            .map { menu.getItem(it) }
            .filter { it.isVisible }
            .map { SelectionAction(it.itemId, it.icon, it.title?.toString().orEmpty()) }
        return SelectionUi(keys.size, actions)
    }

    /** Runs a selection action (delete, set status, ...) by its menu id. */
    fun perform(itemId: Int) {
        binding.selectionToolbar.menu.findItem(itemId)?.let { handleAction(it) }
    }

    fun toggle(item: HomeItem) {
        if (!keys.remove(item.stableKey)) {
            keys.add(item.stableKey)
        }
        if (keys.isEmpty()) {
            finish()
            return
        }
        updateTitle()
        onSelectionChanged()
    }

    fun finish() {
        actionMode?.finish()
        if (toolbarActive) {
            hideSelectionToolbar()
            endSelection()
        }
    }

    private fun showSelectionToolbar() {
        applyContextVisibility(binding.selectionToolbar.menu)
        toolbarActive = true
        binding.homeMenuButton.visibility = View.INVISIBLE
        binding.selectionToolbar.visibility = View.VISIBLE
    }

    private fun hideSelectionToolbar() {
        toolbarActive = false
        binding.selectionToolbar.visibility = View.GONE
        binding.homeMenuButton.visibility = View.VISIBLE
    }

    private fun endSelection() {
        keys.clear()
        onSelectionChanged()
    }

    private fun applyContextVisibility(menu: Menu) {
        menu.findItem(R.id.removeRecentBatchOption).isVisible = context == SelectionContext.RECENT
        menu.findItem(R.id.hideBatchOption).isVisible = context == SelectionContext.LIBRARY
        // Delete is available from every list, so any multi-selection can be deleted.
        menu.findItem(R.id.deleteBatchOption).isVisible = true
    }

    private fun updateTitle() {
        val title = activity.getString(R.string.home_selected_count, keys.size)
        actionMode?.title = title
        if (toolbarActive) {
            binding.selectionToolbar.title = title
        }
    }

    private fun selectedItems(): List<HomeItem> {
        return currentItems().filter { it.stableKey in keys }
    }

    private fun handleAction(item: MenuItem): Boolean {
        val items = selectedItems()
        if (items.isEmpty()) {
            return true
        }
        when (item.itemId) {
            R.id.statusBatchOption -> onStatusBatch(items)
            R.id.removeRecentBatchOption -> onRemoveRecentBatch(items)
            R.id.hideBatchOption -> onHideBatch(items)
            R.id.deleteBatchOption -> onDeleteBatch(items)
            else -> return false
        }
        return true
    }

    private val actionModeCallback = object : ActionMode.Callback {

        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            mode.menuInflater.inflate(R.menu.home_action_mode, menu)
            applyContextVisibility(menu)
            return true
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
            return handleAction(item)
        }

        override fun onDestroyActionMode(mode: ActionMode) {
            actionMode = null
            endSelection()
        }
    }
}
