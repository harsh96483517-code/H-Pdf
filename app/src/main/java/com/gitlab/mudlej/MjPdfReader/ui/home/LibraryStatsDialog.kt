// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.app.Activity
import android.text.format.Formatter
import android.widget.LinearLayout
import androidx.annotation.StringRes
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.entity.ReadingStatus
import com.gitlab.mudlej.MjPdfReader.data.entity.ScannedPdfEntry
import com.gitlab.mudlej.MjPdfReader.databinding.DialogLibraryStatsBinding
import com.gitlab.mudlej.MjPdfReader.databinding.ItemHomeStatRowBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Locale

class LibraryStats(
    val onDevice: Int,
    val storageBytes: Long,
    val inLibrary: Int,
    val pagesRead: Int,
    val byStatus: Map<ReadingStatus, Int>,
) {
    companion object {
        fun of(items: List<HomeItem>, scanEntries: List<ScannedPdfEntry>) = LibraryStats(
            onDevice = scanEntries.size,
            storageBytes = scanEntries.sumOf { it.size },
            inLibrary = items.size,
            pagesRead = items.sumOf { if (it.pageNumber > 0) it.pageNumber + 1 else 0 },
            byStatus = items.groupingBy { it.readingStatus }.eachCount(),
        )
    }
}

fun showLibraryStatsDialog(activity: Activity, stats: LibraryStats) {
    val binding = DialogLibraryStatsBinding.inflate(activity.layoutInflater)
    val inflater = activity.layoutInflater

    fun LinearLayout.addStat(@StringRes labelRes: Int, value: String) {
        val row = ItemHomeStatRowBinding.inflate(inflater, this, true)
        row.statLabel.setText(labelRes)
        row.statValue.text = value
    }

    fun count(value: Int) = String.format(Locale.US, "%,d", value)
    fun statusCount(status: ReadingStatus) = count(stats.byStatus[status] ?: 0)

    binding.statsDeviceGroup.apply {
        addStat(R.string.home_stats_on_device, count(stats.onDevice))
        addStat(R.string.home_stats_storage, Formatter.formatShortFileSize(activity, stats.storageBytes))
    }
    binding.statsLibraryGroup.apply {
        addStat(R.string.home_stats_in_library, count(stats.inLibrary))
        addStat(R.string.home_stats_pages_read, count(stats.pagesRead))
    }
    binding.statsStatusGroup.apply {
        addStat(R.string.home_chip_to_read, statusCount(ReadingStatus.TO_READ))
        addStat(R.string.home_chip_reading, statusCount(ReadingStatus.READING))
        addStat(R.string.home_chip_on_hold, statusCount(ReadingStatus.ON_HOLD))
        addStat(R.string.home_chip_completed, statusCount(ReadingStatus.COMPLETED))
        addStat(R.string.home_chip_abandoned, statusCount(ReadingStatus.ABANDONED))
        addStat(R.string.home_stats_no_status, statusCount(ReadingStatus.UNSET))
    }

    MaterialAlertDialogBuilder(activity)
        .setTitle(R.string.home_menu_stats)
        .setView(binding.root)
        .setPositiveButton(R.string.ok, null)
        .show()
}
