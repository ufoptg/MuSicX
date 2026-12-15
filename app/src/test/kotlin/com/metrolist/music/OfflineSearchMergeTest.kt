package com.metrolist.music

import com.metrolist.music.utils.mergeSearchResults
import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineSearchMergeTest {
    @Test
    fun merge_localFirstAndDedupedById() {
        val merged = mergeSearchResults(
            localIds = listOf("a", "b"),
            remoteIds = listOf("b", "c"),
        )
        assertEquals(listOf("a", "b", "c"), merged)
    }

    @Test
    fun merge_emptyLocal_returnsRemote() {
        val merged = mergeSearchResults(
            localIds = emptyList(),
            remoteIds = listOf("x", "y"),
        )
        assertEquals(listOf("x", "y"), merged)
    }

    @Test
    fun merge_emptyRemote_returnsLocal() {
        val merged = mergeSearchResults(
            localIds = listOf("a", "b"),
            remoteIds = emptyList(),
        )
        assertEquals(listOf("a", "b"), merged)
    }

    @Test
    fun merge_bothEmpty_returnsEmpty() {
        val merged = mergeSearchResults(
            localIds = emptyList(),
            remoteIds = emptyList(),
        )
        assertEquals(emptyList<String>(), merged)
    }

    @Test
    fun merge_preservesOrder() {
        val merged = mergeSearchResults(
            localIds = listOf("c", "a"),
            remoteIds = listOf("b", "a", "d"),
        )
        // Local first (c, a), then remote deduped (b, d) - "a" already in local
        assertEquals(listOf("c", "a", "b", "d"), merged)
    }
}
