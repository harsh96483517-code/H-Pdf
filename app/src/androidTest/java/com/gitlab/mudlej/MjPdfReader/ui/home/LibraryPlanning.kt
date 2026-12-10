// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import com.gitlab.mudlej.MjPdfReader.ui.home.scan.LibraryIndex

internal fun LibraryPresentation.planned(
    allItems: List<HomeItem>,
    index: LibraryIndex,
    presentedItems: List<HomeItem>,
    bookmarked: Set<String> = emptySet(),
): LibraryPresentation.Planned = plan(inputs(), committed(), allItems, index, presentedItems, bookmarked)

internal fun LibraryPresentation.plan(
    allItems: List<HomeItem>,
    index: LibraryIndex,
    presentedItems: List<HomeItem>,
    bookmarked: Set<String> = emptySet(),
): LibraryPresentation.Plan = planned(allItems, index, presentedItems, bookmarked).plan
