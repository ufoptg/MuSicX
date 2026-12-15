package com.metrolist.music.extensions

import androidx.lifecycle.SavedStateHandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SavedStateHandleExtTest {
    @Test
    fun stringArg_returnsValueWhenPresent() {
        val handle = SavedStateHandle(mapOf("albumId" to "abc"))
        assertEquals("abc", handle.stringArg("albumId"))
    }

    @Test
    fun stringArg_returnsNullWhenMissing() {
        val handle = SavedStateHandle(emptyMap())
        assertNull(handle.stringArg("albumId"))
    }
}
