package com.metrolist.music.playback

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueAssemblerTest {
    @Test
    fun startIndex_clampsToBounds() {
        assertEquals(0, assembledStartIndex(-5, 10))
        assertEquals(9, assembledStartIndex(99, 10))
        assertEquals(5, assembledStartIndex(5, 10))
        assertEquals(0, assembledStartIndex(3, 0))
        assertEquals(0, assembledStartIndex(0, 0))
    }

    @Test
    fun preloadSplit_rangesAroundPreloadItem() {
        val (before, after) = preloadSplit(listOf("a", "b", "c", "d"), 1)
        assertEquals(listOf("a"), before)
        assertEquals(listOf("c", "d"), after)
    }

    @Test
    fun preloadSplit_firstItemHasEmptyBefore() {
        val (before, after) = preloadSplit(listOf("a", "b", "c"), 0)
        assertTrue(before.isEmpty())
        assertEquals(listOf("b", "c"), after)
    }

    @Test
    fun duplicateIndices_excludesCurrentAndSortsDescending() {
        val duplicates = duplicateQueueIndices(
            currentIndex = 1,
            queueMediaIds = listOf("a", "b", "c", "b"),
            newIds = setOf("b"),
        )
        assertEquals(listOf(3), duplicates)

        val many = duplicateQueueIndices(
            currentIndex = 2,
            queueMediaIds = listOf("b", "x", "b", "b"),
            newIds = setOf("b"),
        )
        assertEquals(listOf(3, 0), many)
    }

    @Test
    fun duplicateIndices_noneFound() {
        assertTrue(
            duplicateQueueIndices(0, listOf("a", "b"), setOf("z")).isEmpty(),
        )
    }

    @Test
    fun shuffleOrder_insertedItemsFollowCurrent() {
        val order = buildInsertNextShuffleOrder(
            size = 5,
            currentIndex = 1,
            insertIndex = 2,
            insertCount = 1,
            prevOrder = listOf(0),
            nextOrder = listOf(2, 4, 3),
        )
        assertArrayEquals(intArrayOf(0, 1, 2, 4, 3), order)
    }

    @Test
    fun shuffleOrder_fillsMissingIndices() {
        val order = buildInsertNextShuffleOrder(
            size = 4,
            currentIndex = 0,
            insertIndex = 1,
            insertCount = 1,
            prevOrder = emptyList(),
            nextOrder = emptyList(),
        )
        assertArrayEquals(intArrayOf(0, 1, 2, 3), order)
    }
}
