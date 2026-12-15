package com.metrolist.music.extensions

import androidx.lifecycle.SavedStateHandle

/** Null-safe route-arg read: returns null instead of crashing when the key is absent (e.g. process-death restore). */
fun SavedStateHandle.stringArg(key: String): String? = get<String>(key)
