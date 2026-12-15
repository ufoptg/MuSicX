/**
 * MuSicX Project (C) 2026
 * Credits to Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.utils

/**
 * Merge local and remote search results.
 * Local results first, remote results deduped by ID.
 * Used for offline-first search: local DB results appear immediately,
 * remote results appended when available (or omitted on failure).
 *
 * @param localIds IDs from local database (in priority order)
 * @param remoteIds IDs from remote search (YouTube)
 * @return Merged list: local first, then remote items not already in local
 */
fun mergeSearchResults(
    localIds: List<String>,
    remoteIds: List<String>,
): List<String> {
    val seen = localIds.toMutableSet()
    val result = localIds.toMutableList()
    for (id in remoteIds) {
        if (seen.add(id)) {
            result.add(id)
        }
    }
    return result
}
