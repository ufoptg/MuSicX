package dev.ufoptg.musicx.wear.ui

import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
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
import kotlinx.coroutines.launch

@Composable
internal fun SearchScreen(
    bridge: PhoneBridge,
    onPlayItem: (MediaItem) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var searchedQuery by remember { mutableStateOf<String?>(null) }

    fun doSearch(q: String) {
        val trimmed = q.trim()
        if (trimmed.isEmpty()) return
        loading = true
        searchedQuery = trimmed
        results = emptyList()
        scope.launch {
            runCatching { bridge.search(trimmed) }
                .onSuccess { results = it }
                .onFailure { results = emptyList() }
            loading = false
        }
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val text = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
        if (!text.isNullOrBlank()) {
            query = text
            doSearch(text)
        }
    }

    fun launchVoice() {
        runCatching {
            voiceLauncher.launch(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                    )
                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Search MuSicX")
                },
            )
        }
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = { launchVoice() },
                    colors = ButtonDefaults.secondaryButtonColors(),
                    modifier = Modifier.size(44.dp),
                ) {
                    MicGlyph(SpotifyGreen, 20.dp)
                }
                Spacer(Modifier.width(8.dp))
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focus),
                    textStyle = MaterialTheme.typography.body1
                        .copy(color = Color.White),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Search,
                    ),
                    keyboardActions = KeyboardActions(onSearch = { doSearch(query) }),
                    decorationBox = { inner ->
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color(0xFF282828))
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                        ) {
                            if (query.isEmpty()) {
                                Text(
                                    text = "Songs, artists…",
                                    style = MaterialTheme.typography.body1,
                                    color = SpotifyTextSecondary,
                                )
                            }
                            inner()
                        }
                    },
                )
            }
        }

        when {
            loading -> item {
                Text("Searching…", color = SpotifyTextSecondary, modifier = Modifier.padding(top = 12.dp))
            }
            searchedQuery != null && results.isEmpty() -> item {
                Text(
                    text = "No results for \"$searchedQuery\"",
                    color = SpotifyTextSecondary,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            searchedQuery == null -> item {
                Text(
                    text = "Tap the mic or type to search",
                    style = MaterialTheme.typography.caption1,
                    color = SpotifyTextSecondary,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            else -> items(results) { item ->
                MediaRow(item = item, onClick = { onPlayItem(item) }, showDuration = true)
            }
        }
    }
}
