// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.text.TextUtils
import androidx.annotation.StringRes
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.entity.ReadingStatus

enum class HomeTab { RECENT, LIBRARY, FOLDERS }

enum class HomeViewMode { GRID, LIST }

enum class HomeTitleEllipsize(@StringRes val labelRes: Int, val truncateAt: TextUtils.TruncateAt) {
    START(R.string.home_title_ellipsize_start, TextUtils.TruncateAt.START),
    MIDDLE(R.string.home_title_ellipsize_middle, TextUtils.TruncateAt.MIDDLE),
    END(R.string.home_title_ellipsize_end, TextUtils.TruncateAt.END),
}

enum class HomeProgressStyle { RING, BAR }

enum class HomeGridSize(val targetCellDp: Int) { SMALL(96), MEDIUM(120), LARGE(150) }

enum class HomeSortOrder(
    @StringRes val labelRes: Int,
    @StringRes val directionRes: Int,
    @StringRes val reversedDirectionRes: Int,
) {
    NAME(R.string.home_sort_name, R.string.home_sort_a_to_z, R.string.home_sort_z_to_a),
    LAST_OPENED(R.string.home_sort_last_opened, R.string.home_sort_newest_first, R.string.home_sort_oldest_first),
    DATE_MODIFIED(R.string.home_sort_date_modified, R.string.home_sort_newest_first, R.string.home_sort_oldest_first),
    SIZE(R.string.home_sort_size, R.string.home_sort_largest_first, R.string.home_sort_smallest_first),
    PAGE_COUNT(R.string.home_sort_page_count, R.string.home_sort_most_pages, R.string.home_sort_fewest_pages),
    PROGRESS(R.string.home_sort_progress, R.string.home_sort_most_read, R.string.home_sort_least_read),
}

enum class ListFilter { RECENT, ALL, FAVORITE, TO_READ, READING, ON_HOLD, COMPLETED, ABANDONED }

enum class LibraryFilter(@StringRes val labelRes: Int) {
    NONE(R.string.home_filter_none),
    NOT_STARTED(R.string.home_filter_not_started),
    BOOKMARKED(R.string.home_filter_bookmarked),
    HAS_NOTES(R.string.home_filter_has_notes),
}

enum class ScanMode { WHOLE_DEVICE, SELECTED_LOCATIONS }

@get:StringRes
val ReadingStatus.labelRes: Int
    get() = when (this) {
        ReadingStatus.UNSET -> R.string.none
        ReadingStatus.TO_READ -> R.string.home_chip_to_read
        ReadingStatus.READING -> R.string.home_chip_reading
        ReadingStatus.ON_HOLD -> R.string.home_chip_on_hold
        ReadingStatus.COMPLETED -> R.string.home_chip_completed
        ReadingStatus.ABANDONED -> R.string.home_chip_abandoned
    }
