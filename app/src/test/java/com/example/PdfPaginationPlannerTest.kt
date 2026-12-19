package com.example

import com.example.export.PdfPaginationPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfPaginationPlannerTest {

    @Test
    fun measuredRowsMoveToNextPageWithoutBeingDroppedOrReordered() {
        val rows = listOf("row-1", "row-2", "row-3", "row-4", "row-5")
        val pages = PdfPaginationPlanner.paginate(
            items = rows,
            measuredHeights = listOf(40f, 40f, 90f, 60f, 30f),
            firstPageAvailableHeight = 100f,
            followingPageAvailableHeight = 100f
        )

        assertEquals(listOf(listOf("row-1", "row-2"), listOf("row-3"), listOf("row-4", "row-5")), pages)
        assertEquals(rows, pages.flatten())
    }

    @Test
    fun rowThatDoesNotFitOnFirstPageIsMovedToFollowingPage() {
        val rows = listOf("long-alert", "next-alert")
        val pages = PdfPaginationPlanner.paginate(
            items = rows,
            measuredHeights = listOf(75f, 20f),
            firstPageAvailableHeight = 50f,
            followingPageAvailableHeight = 100f
        )

        assertEquals(listOf(emptyList<String>(), listOf("long-alert", "next-alert")), pages)
        assertEquals(rows, pages.flatten())
    }

    @Test
    fun oversizedSingleRowIsKeptInItsOwnPage() {
        val rows = listOf("oversized", "following")
        val pages = PdfPaginationPlanner.paginate(
            items = rows,
            measuredHeights = listOf(250f, 50f),
            firstPageAvailableHeight = 100f,
            followingPageAvailableHeight = 100f
        )

        assertEquals(listOf(emptyList<String>(), listOf("oversized"), listOf("following")), pages)
        assertEquals(rows, pages.flatten())
    }

    @Test
    fun rejectsInvalidMeasuredHeights() {
        val failure = runCatching {
            PdfPaginationPlanner.paginate(
                items = listOf("invalid"),
                measuredHeights = listOf(Float.NaN),
                firstPageAvailableHeight = 100f,
                followingPageAvailableHeight = 100f
            )
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
    }
}
