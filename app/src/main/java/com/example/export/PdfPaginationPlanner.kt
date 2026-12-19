package com.example.export

/**
 * Paginates rows using their measured rendered heights.
 *
 * A row is never dropped. When the first row cannot fit in the remaining first-page
 * space, an empty first-page chunk is returned so the caller can retain that page
 * and continue the row on a fresh page. A single row taller than a full page is
 * emitted alone, allowing the renderer to decide how to clip or split its content.
 */
internal object PdfPaginationPlanner {

    fun <T> paginate(
        items: List<T>,
        measuredHeights: List<Float>,
        firstPageAvailableHeight: Float,
        followingPageAvailableHeight: Float
    ): List<List<T>> {
        require(items.size == measuredHeights.size) {
            "Every pagination item must have exactly one measured height."
        }
        if (items.isEmpty()) return emptyList()

        val firstHeight = firstPageAvailableHeight.coerceAtLeast(1f)
        val followingHeight = followingPageAvailableHeight.coerceAtLeast(1f)
        val pages = mutableListOf<List<T>>()
        var currentPage = mutableListOf<T>()
        var pageIndex = 0
        var usedHeight = 0f

        items.forEachIndexed { index, item ->
            val rowHeight = measuredHeights[index]
            require(rowHeight.isFinite() && rowHeight > 0f) {
                "Pagination row height must be a finite positive number (item $index)."
            }

            var availableHeight = if (pageIndex == 0) firstHeight else followingHeight
            if (usedHeight + rowHeight > availableHeight && currentPage.isNotEmpty()) {
                pages.add(currentPage.toList())
                currentPage = mutableListOf()
                pageIndex++
                usedHeight = 0f
                availableHeight = followingHeight
            } else if (currentPage.isEmpty() && pageIndex == 0 && rowHeight > availableHeight) {
                // Preserve the cover/first page even when its remaining space is too small.
                pages.add(emptyList())
                pageIndex = 1
                availableHeight = followingHeight
            }

            currentPage.add(item)
            usedHeight += rowHeight

            if (usedHeight > availableHeight && currentPage.size == 1) {
                // Preserve a row that is taller than a full page rather than dropping it.
                pages.add(currentPage.toList())
                currentPage = mutableListOf()
                pageIndex++
                usedHeight = 0f
            }
        }

        if (currentPage.isNotEmpty()) pages.add(currentPage.toList())
        return pages
    }
}
