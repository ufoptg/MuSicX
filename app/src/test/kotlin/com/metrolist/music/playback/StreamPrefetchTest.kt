package com.metrolist.music.playback

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamPrefetchTest {
    @Test
    fun prefetch_cachedIds_areSkipped() = runTest {
        val cache = StreamUrlCache()
        // Pre-populate cache with "a"
        cache.put(
            mediaId = "a",
            url = "https://example.com/a",
            requestHeaders = emptyMap(),
            clientName = "test",
            expiresInSeconds = 3600,
        )

        val resolveCalls = mutableListOf<String>()
        cache.prefetch(
            mediaIds = listOf("a", "b"),
            resolver = { mediaId ->
                resolveCalls.add(mediaId)
                CachedStreamUrl(
                    url = "https://example.com/$mediaId",
                    requestHeaders = emptyMap(),
                    clientName = "test",
                )
            },
        )

        // Only "b" should be resolved, "a" was already cached
        assertEquals(listOf("b"), resolveCalls)
    }

    @Test
    fun prefetch_empty_isNoOp() = runTest {
        val cache = StreamUrlCache()
        val resolveCalls = mutableListOf<String>()

        cache.prefetch(
            mediaIds = emptyList(),
            resolver = { mediaId ->
                resolveCalls.add(mediaId)
                CachedStreamUrl(
                    url = "https://example.com/$mediaId",
                    requestHeaders = emptyMap(),
                    clientName = "test",
                )
            },
        )

        assertTrue(resolveCalls.isEmpty())
    }

    @Test
    fun prefetch_resolverFailure_isSwallowed() = runTest {
        val cache = StreamUrlCache()
        val resolveCalls = mutableListOf<String>()

        cache.prefetch(
            mediaIds = listOf("a", "b", "c"),
            resolver = { mediaId ->
                resolveCalls.add(mediaId)
                if (mediaId == "b") {
                    throw RuntimeException("Network error")
                }
                CachedStreamUrl(
                    url = "https://example.com/$mediaId",
                    requestHeaders = emptyMap(),
                    clientName = "test",
                )
            },
        )

        // All three should be attempted, "b" failure swallowed, "a" and "c" cached
        assertEquals(listOf("a", "b", "c"), resolveCalls)
        assertTrue(cache["a"] != null)
        assertTrue(cache["b"] == null)
        assertTrue(cache["c"] != null)
    }
}
