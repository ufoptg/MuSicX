package dev.ufoptg.musicx.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import dev.ufoptg.musicx.wear.PhoneBridge
import dev.ufoptg.musicx.wear.model.MediaItem
import dev.ufoptg.musicx.wear.model.NowPlaying
import java.util.Calendar

private fun greeting(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }
}

@Composable
internal fun HomeScreen(
    bridge: PhoneBridge,
    nowPlaying: NowPlaying,
    onOpenContainer: (MediaItem) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    onTogglePlay: () -> Unit,
) {
    var items by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        runCatching { bridge.browse(ROOT) }
            .onSuccess { items = it; loading = false }
            .onFailure { error = it.message ?: "Couldn't load your library"; loading = false }
    }

    val listState = rememberScalingLazyListState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    ScalingLazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(focus),
        state = listState,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            Text(
                text = greeting(),
                style = MaterialTheme.typography.title1.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.padding(top = 10.dp),
            )
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color(0xFF282828))
                    .clickable(onClick = onOpenSearch)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SearchGlyph(Color.White, 20.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Search MuSicX",
                    style = MaterialTheme.typography.body1,
                    color = SpotifyTextSecondary,
                )
            }
        }

        if (nowPlaying.hasTrack) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(SpotifyCard)
                        .clickable(onClick = onOpenNowPlaying)
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ArtworkImage(
                        url = nowPlaying.artworkUri,
                        modifier = Modifier.size(54.dp),
                        cornerRadius = 10.dp,
                        fallbackText = nowPlaying.title ?: "",
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = nowPlaying.title ?: "",
                            style = MaterialTheme.typography.body1.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val artist = nowPlaying.artist ?: nowPlaying.subtitle
                        if (!artist.isNullOrBlank()) {
                            Text(
                                text = artist,
                                style = MaterialTheme.typography.caption2,
                                color = SpotifyTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Button(
                        onClick = onTogglePlay,
                        colors = ButtonDefaults.primaryButtonColors(),
                        modifier = Modifier.size(44.dp),
                    ) {
                        if (nowPlaying.isPlaying) {
                            PauseGlyph(Color.White, 18.dp)
                        } else {
                            PlayGlyph(Color.White, 18.dp)
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Your library",
                style = MaterialTheme.typography.title3.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        when {
            loading -> item { Text("Loading…", color = SpotifyTextSecondary) }
            error != null -> item {
                Text(error ?: "Couldn't load your library", color = SpotifyTextSecondary)
            }
            items.isEmpty() -> item { Text("Nothing here yet", color = SpotifyTextSecondary) }
            else -> items(items) { item ->
                MediaRow(item = item, onClick = { onOpenContainer(item) }, showChevron = true)
            }
        }
    }
}

@Composable
internal fun ContainerScreen(
    bridge: PhoneBridge,
    parentId: String,
    title: String,
    onPlayItem: (MediaItem) -> Unit,
) {
    var items by remember(parentId) { mutableStateOf<List<MediaItem>>(emptyList()) }
    var loading by remember(parentId) { mutableStateOf(true) }
    var error by remember(parentId) { mutableStateOf<String?>(null) }

    LaunchedEffect(parentId) {
        loading = true
        error = null
        runCatching { bridge.browse(parentId) }
            .onSuccess { items = it; loading = false }
            .onFailure { error = it.message ?: "Couldn't load"; loading = false }
    }

    val listState = rememberScalingLazyListState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    ScalingLazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(focus),
        state = listState,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.title2.copy(fontWeight = FontWeight.Bold),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!loading && items.isNotEmpty()) {
                    Text(
                        text = if (items.size == 1) "1 song" else "${items.size} songs",
                        style = MaterialTheme.typography.caption1,
                        color = SpotifyTextSecondary,
                    )
                }
            }
        }

        val firstPlayable = items.firstOrNull { it.playable } ?: items.firstOrNull()
        if (firstPlayable != null) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Button(
                        onClick = { onPlayItem(firstPlayable) },
                        colors = ButtonDefaults.primaryButtonColors(),
                        modifier = Modifier.size(58.dp),
                    ) {
                        PlayGlyph(Color.White, 26.dp)
                    }
                }
            }
        }

        when {
            loading -> item { Text("Loading…", color = SpotifyTextSecondary) }
            error != null -> item { Text(error ?: "Couldn't load", color = SpotifyTextSecondary) }
            items.isEmpty() -> item { Text("Nothing here yet", color = SpotifyTextSecondary) }
            else -> items(items) { item ->
                MediaRow(item = item, onClick = { onPlayItem(item) }, showDuration = true)
            }
        }
    }
}
