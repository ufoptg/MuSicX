package dev.ufoptg.musicx.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import dev.ufoptg.musicx.wear.model.NowPlaying

private enum class PlayingMode { Art, Controls }

/** Two layers, like Spotify's Wear app: gesture-driven art screen, swipe up for controls. */
@Composable
internal fun NowPlayingScreen(
    nowPlaying: NowPlaying,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
) {
    var mode by remember { mutableStateOf(PlayingMode.Art) }

    when (mode) {
        PlayingMode.Art -> ArtScreen(
            nowPlaying = nowPlaying,
            onTogglePlay = onTogglePlay,
            onNext = onNext,
            onPrevious = onPrevious,
            onSwipeUp = { mode = PlayingMode.Controls },
        )
        PlayingMode.Controls -> ControlsScreen(
            nowPlaying = nowPlaying,
            onTogglePlay = onTogglePlay,
            onNext = onNext,
            onPrevious = onPrevious,
            onSwipeDown = { mode = PlayingMode.Art },
        )
    }
}

@Composable
private fun ArtScreen(
    nowPlaying: NowPlaying,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSwipeUp: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(nowPlaying.isPlaying) {
                detectTapGestures(
                    onTap = { onTogglePlay() },
                    onDoubleTap = { offset ->
                        if (offset.x < size.width / 2) onPrevious() else onNext()
                    },
                )
            }
            .pointerInput(Unit) {
                var total = 0f
                var fired = false
                detectVerticalDragGestures(
                    onDragStart = {
                        total = 0f
                        fired = false
                    },
                    onVerticalDrag = { _, dragAmount ->
                        total += dragAmount
                        if (total < -140f && !fired) {
                            fired = true
                            onSwipeUp()
                        }
                    },
                )
            },
    ) {
        ArtworkImage(
            url = nowPlaying.artworkUri,
            modifier = Modifier.fillMaxSize(),
            cornerRadius = 0.dp,
            fallbackText = nowPlaying.title ?: "",
        )

        // Readability gradient behind the title block.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(170.dp)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.88f),
                    )
                ),
        )

        if (nowPlaying.hasTrack && !nowPlaying.isPlaying) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(88.dp)
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                PlayGlyph(Color.White, 38.dp)
            }
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = nowPlaying.title ?: "Nothing playing",
                style = MaterialTheme.typography.title2.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val artist = nowPlaying.artist ?: nowPlaying.subtitle
            if (!artist.isNullOrBlank()) {
                Text(
                    text = artist,
                    style = MaterialTheme.typography.caption1,
                    color = SpotifyTextSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (nowPlaying.hasTrack) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Swipe up for controls",
                    style = MaterialTheme.typography.caption2,
                    color = Color.White.copy(alpha = 0.55f),
                )
            }
        }
    }
}

@Composable
private fun ControlsScreen(
    nowPlaying: NowPlaying,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSwipeDown: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                var total = 0f
                var fired = false
                detectVerticalDragGestures(
                    onDragStart = {
                        total = 0f
                        fired = false
                    },
                    onVerticalDrag = { _, dragAmount ->
                        total += dragAmount
                        if (total > 140f && !fired) {
                            fired = true
                            onSwipeDown()
                        }
                    },
                )
            }
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ArtworkImage(
            url = nowPlaying.artworkUri,
            modifier = Modifier.size(112.dp),
            cornerRadius = 14.dp,
            fallbackText = nowPlaying.title ?: "",
        )

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = nowPlaying.title ?: "Nothing playing",
                style = MaterialTheme.typography.title3.copy(fontWeight = FontWeight.Bold),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val artist = nowPlaying.artist ?: nowPlaying.subtitle
            if (!artist.isNullOrBlank()) {
                Text(
                    text = artist,
                    style = MaterialTheme.typography.caption1,
                    color = SpotifyTextSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Column(Modifier.fillMaxWidth()) {
            ProgressBar(
                positionMs = nowPlaying.positionMs,
                durationMs = nowPlaying.durationMs,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatDuration(nowPlaying.positionMs), style = MaterialTheme.typography.caption2, color = SpotifyTextSecondary)
                Text(formatDuration(nowPlaying.durationMs), style = MaterialTheme.typography.caption2, color = SpotifyTextSecondary)
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onPrevious,
                colors = ButtonDefaults.secondaryButtonColors(),
                modifier = Modifier.size(48.dp),
            ) {
                PreviousGlyph(Color.White, 20.dp)
            }
            Button(
                onClick = onTogglePlay,
                colors = ButtonDefaults.primaryButtonColors(),
                modifier = Modifier.size(60.dp),
            ) {
                if (nowPlaying.isPlaying) PauseGlyph(Color.White, 26.dp) else PlayGlyph(Color.White, 26.dp)
            }
            Button(
                onClick = onNext,
                colors = ButtonDefaults.secondaryButtonColors(),
                modifier = Modifier.size(48.dp),
            ) {
                NextGlyph(Color.White, 20.dp)
            }
        }
    }
}
