package dev.ufoptg.musicx.wear.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.Vignette
import androidx.wear.compose.material.VignettePosition
import androidx.wear.compose.material.wearMaterialColorPalette
import dev.ufoptg.musicx.wear.PhoneBridge
import dev.ufoptg.musicx.wear.model.MediaItem
import dev.ufoptg.musicx.wear.model.NowPlaying
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val ROOT = "root"

private sealed interface Screen {
    data object Home : Screen
    data class Container(val parentId: String, val title: String) : Screen
    data object Search : Screen
    data object NowPlaying : Screen
}

/** Spotify-style identity: black canvas, green primary, surface grays. */
private val MusicXColors = wearMaterialColorPalette(
    primary = SpotifyGreen,
    onPrimary = Color.White,
    background = Color.Black,
    onBackground = Color.White,
    surface = SpotifySurface,
    onSurface = Color.White,
)

@Composable
fun WearApp(appContext: Context) {
    val bridge = remember { PhoneBridge(appContext) }
    val scope = rememberCoroutineScope()
    val stack = remember { mutableStateListOf<Screen>(Screen.Home) }
    val nowPlaying = remember { mutableStateOf(NowPlaying()) }

    // Release the Data Layer listener when the app leaves the composition.
    DisposableEffect(bridge) { onDispose { bridge.close() } }

    // Pop the navigation stack on hardware back instead of exiting the app.
    BackHandler(enabled = stack.size > 1) {
        stack.removeAt(stack.lastIndex)
    }

    // Poll now-playing more often while the Now Playing screen is visible.
    LaunchedEffect(stack.last()) {
        while (true) {
            runCatching { nowPlaying.value = bridge.nowPlaying() }
            delay(if (stack.last() == Screen.NowPlaying) 1_000 else 3_000)
        }
    }

    fun openNowPlaying() {
        if (stack.last() != Screen.NowPlaying) stack.add(Screen.NowPlaying)
    }

    fun playItem(item: MediaItem) {
        scope.launch {
            runCatching { bridge.play(item.mediaId) }
            runCatching { nowPlaying.value = bridge.nowPlaying() }
        }
        openNowPlaying()
    }

    fun togglePlay() {
        scope.launch {
            runCatching {
                if (nowPlaying.value.isPlaying) bridge.pause() else bridge.resume()
            }
            runCatching { nowPlaying.value = bridge.nowPlaying() }
        }
    }

    MaterialTheme(colors = MusicXColors) {
        Scaffold(
            timeText = { TimeText() },
            vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
            positionIndicator = {},
        ) {
            when (val top = stack.last()) {
                Screen.Home -> HomeScreen(
                    bridge = bridge,
                    nowPlaying = nowPlaying.value,
                    onOpenContainer = { stack.add(Screen.Container(it.mediaId, it.title)) },
                    onOpenSearch = { stack.add(Screen.Search) },
                    onOpenNowPlaying = { openNowPlaying() },
                    onTogglePlay = { togglePlay() },
                )
                is Screen.Container -> ContainerScreen(
                    bridge = bridge,
                    parentId = top.parentId,
                    title = top.title,
                    onPlayItem = { playItem(it) },
                )
                Screen.Search -> SearchScreen(
                    bridge = bridge,
                    onPlayItem = { playItem(it) },
                )
                Screen.NowPlaying -> NowPlayingScreen(
                    nowPlaying = nowPlaying.value,
                    onTogglePlay = { togglePlay() },
                    onNext = { scope.launch { runCatching { bridge.next() } } },
                    onPrevious = { scope.launch { runCatching { bridge.previous() } } },
                )
            }
        }
    }
}
