/**
 * MuSicX Project (C) 2026
 * Credits to Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.playback

import com.metrolist.music.db.MusicDatabase
import com.metrolist.music.extensions.SilentHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Persists podcast episode playback positions to the database.
 * Extracted from MusicService for testability and separation of concerns.
 */
class EpisodePositionStore(
    private val database: MusicDatabase,
    private val scope: CoroutineScope,
) {
    /**
     * Save episode playback position. Only saves if position > 3 seconds.
     */
    fun save(
        episodeId: String,
        positionMs: Long,
    ) {
        if (positionMs < 3000) return // Don't save if less than 3 seconds played
        scope.launch(Dispatchers.IO + SilentHandler) {
            database.updatePlaybackPosition(episodeId, positionMs)
            Timber.tag(TAG).d("Saved episode position: $episodeId at ${positionMs}ms")
        }
    }

    /**
     * Restore episode playback position from database.
     * Seeks to saved position if available and player is on the correct item.
     */
    fun restore(
        episodeId: String,
        playerProvider: () -> androidx.media3.common.Player?,
        onRestored: (Long) -> Unit,
    ) {
        scope.launch(Dispatchers.IO + SilentHandler) {
            val savedPosition = database.getPlaybackPosition(episodeId)
            if (savedPosition != null && savedPosition > 0) {
                withContext(Dispatchers.Main) {
                    val player = playerProvider() ?: return@withContext
                    if (player.currentMediaItem?.mediaId == episodeId) {
                        player.seekTo(savedPosition)
                        onRestored(savedPosition)
                        Timber.tag(TAG).d("Restored episode position: $episodeId to ${savedPosition}ms")
                    }
                }
            }
        }
    }

    /**
     * Get saved position synchronously (for tests or immediate checks).
     */
    fun getSavedPosition(episodeId: String): Long? = database.getPlaybackPosition(episodeId)

    private companion object {
        const val TAG = "MusicService"
    }
}
