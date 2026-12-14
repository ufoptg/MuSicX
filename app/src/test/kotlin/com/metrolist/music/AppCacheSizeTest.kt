package com.metrolist.music

import org.junit.Assert.assertEquals
import org.junit.Test

class AppCacheSizeTest {
    @Test
    fun resolve_usesPrefetchedValue() {
        assertEquals(256, resolveCoilCacheSizeMb(256))
    }

    @Test
    fun resolve_fallsBackToDefaultWithoutBlocking() {
        assertEquals(512, resolveCoilCacheSizeMb(null))
    }

    @Test
    fun resolve_zeroStaysDisabled() {
        assertEquals(0, resolveCoilCacheSizeMb(0))
    }
}
