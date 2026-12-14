/**
 * MuSicX Project (C) 2026
 * Credits to Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.playback

/**
 * Pure queue-assembly helpers extracted from `MusicService` (index math, duplicate
 * detection, shuffle-order rebuild). Player mutation stays in the service.
 */

/** Start index for `setMediaItems`: clamped into bounds so a stale/OOB index degrades instead of crashing. */
fun assembledStartIndex(
    requestedIndex: Int,
    assembledSize: Int,
): Int = if (assembledSize <= 0) 0 else requestedIndex.coerceIn(0, assembledSize - 1)

/** Items before and after the item at [index] (used around a preload item). */
fun <T> preloadSplit(
    items: List<T>,
    index: Int,
): Pair<List<T>, List<T>> = items.subList(0, index) to items.subList(index + 1, items.size)

/**
 * Indices (descending, so removal keeps earlier indices stable) of queue entries whose
 * mediaId is in [newIds], excluding [currentIndex]. Shared by playNext/addToQueue dedupe.
 */
fun duplicateQueueIndices(
    currentIndex: Int,
    queueMediaIds: List<String>,
    newIds: Set<String>,
): List<Int> =
    queueMediaIds.indices
        .filter { i -> i != currentIndex && queueMediaIds[i] in newIds }
        .sortedDescending()

/**
 * Shuffle order after inserting [insertCount] items at [insertIndex]:
 * previous traversal order, current item, newly inserted block (in insertion order),
 * remaining forward order, then any missing indices. [prevOrder]/[nextOrder] are the
 * existing traversal orders excluding the current index (they may contain the new indices).
 */
fun buildInsertNextShuffleOrder(
    size: Int,
    currentIndex: Int,
    insertIndex: Int,
    insertCount: Int,
    prevOrder: List<Int>,
    nextOrder: List<Int>,
): IntArray {
    val newIndices = (insertIndex until (insertIndex + insertCount)).toSet()
    val finalOrder = IntArray(size)
    var pos = 0
    prevOrder
        .filter { it !in newIndices }
        .forEach { if (it in 0 until size) finalOrder[pos++] = it }
    finalOrder[pos++] = currentIndex
    (insertIndex until (insertIndex + insertCount)).forEach { if (it in 0 until size) finalOrder[pos++] = it }
    nextOrder
        .filter { it !in newIndices }
        .forEach { if (pos < size) finalOrder[pos++] = it }

    // Fill any missing indices (safety) to ensure a full permutation
    if (pos < size) {
        for (i in 0 until size) {
            if (!finalOrder.contains(i)) {
                finalOrder[pos++] = i
                if (pos == size) break
            }
        }
    }
    return finalOrder
}
