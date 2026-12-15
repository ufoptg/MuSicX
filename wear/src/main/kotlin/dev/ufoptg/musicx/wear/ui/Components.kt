package dev.ufoptg.musicx.wear.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import coil3.compose.AsyncImage
import dev.ufoptg.musicx.wear.model.MediaItem

internal val SpotifyGreen = Color(0xFF1DB954)
internal val SpotifySurface = Color(0xFF121212)
internal val SpotifyCard = Color(0xFF1A1A1A)
internal val SpotifyTextSecondary = Color(0xFFB3B3B3)

/** Album artwork with a dark gradient + initial fallback (URLs may be blank/offline). */
@Composable
internal fun ArtworkImage(
    url: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    fallbackText: String = "",
) {
    Box(
        modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.verticalGradient(listOf(Color(0xFF2A2A2A), Color(0xFF101010)))
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (fallbackText.isNotBlank()) {
            Text(
                text = fallbackText.first().uppercase(),
                style = MaterialTheme.typography.title1.copy(
                    fontWeight = FontWeight.Bold,
                    color = SpotifyGreen,
                ),
            )
        }
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Spotify-style list row: artwork thumb + title/artist (+ optional duration / chevron). */
@Composable
internal fun MediaRow(
    item: MediaItem,
    onClick: () -> Unit,
    showDuration: Boolean = false,
    showChevron: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkImage(
            url = item.artworkUri,
            modifier = Modifier.size(48.dp),
            cornerRadius = 8.dp,
            fallbackText = item.title,
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.body1.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = item.artist ?: item.subtitle
            if (!sub.isNullOrBlank()) {
                Text(
                    text = sub,
                    style = MaterialTheme.typography.caption2,
                    color = SpotifyTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (showDuration && item.durationMs > 0) {
            Text(
                text = formatDuration(item.durationMs),
                style = MaterialTheme.typography.caption2,
                color = SpotifyTextSecondary,
            )
        }
        if (showChevron) {
            Text("›", style = MaterialTheme.typography.title3, color = SpotifyTextSecondary)
        }
    }
}

@Composable
internal fun ProgressBar(positionMs: Long, durationMs: Long, modifier: Modifier = Modifier) {
    val fraction = if (durationMs > 0) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(Color.White.copy(alpha = 0.25f)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(SpotifyGreen),
        )
    }
}

internal fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000).toInt()
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

// --- Canvas glyphs (no material-icons on Wear; draw the few we need) ---

@Composable
internal fun PlayGlyph(color: Color, glyphSize: Dp = 24.dp) {
    Canvas(Modifier.size(glyphSize)) {
        val w = size.width
        val h = size.height
        drawPath(
            Path().apply {
                moveTo(w * 0.34f, h * 0.22f)
                lineTo(w * 0.34f, h * 0.78f)
                lineTo(w * 0.84f, h * 0.5f)
                close()
            },
            color,
        )
    }
}

@Composable
internal fun PauseGlyph(color: Color, glyphSize: Dp = 24.dp) {
    Canvas(Modifier.size(glyphSize)) {
        val w = size.width
        val h = size.height
        val bw = w * 0.16f
        val radius = CornerRadius(bw / 2, bw / 2)
        drawRoundRect(color, topLeft = Offset(w * 0.26f, h * 0.22f), size = Size(bw, h * 0.56f), cornerRadius = radius)
        drawRoundRect(color, topLeft = Offset(w * 0.58f, h * 0.22f), size = Size(bw, h * 0.56f), cornerRadius = radius)
    }
}

@Composable
internal fun NextGlyph(color: Color, glyphSize: Dp = 24.dp) {
    Canvas(Modifier.size(glyphSize)) {
        val w = size.width
        val h = size.height
        drawPath(
            Path().apply {
                moveTo(w * 0.16f, h * 0.22f)
                lineTo(w * 0.16f, h * 0.78f)
                lineTo(w * 0.62f, h * 0.5f)
                close()
            },
            color,
        )
        drawRoundRect(
            color,
            topLeft = Offset(w * 0.68f, h * 0.22f),
            size = Size(w * 0.14f, h * 0.56f),
            cornerRadius = CornerRadius(w * 0.05f, w * 0.05f),
        )
    }
}

@Composable
internal fun PreviousGlyph(color: Color, glyphSize: Dp = 24.dp) {
    Canvas(Modifier.size(glyphSize)) {
        val w = size.width
        val h = size.height
        drawPath(
            Path().apply {
                moveTo(w * 0.84f, h * 0.22f)
                lineTo(w * 0.84f, h * 0.78f)
                lineTo(w * 0.38f, h * 0.5f)
                close()
            },
            color,
        )
        drawRoundRect(
            color,
            topLeft = Offset(w * 0.18f, h * 0.22f),
            size = Size(w * 0.14f, h * 0.56f),
            cornerRadius = CornerRadius(w * 0.05f, w * 0.05f),
        )
    }
}

@Composable
internal fun SearchGlyph(color: Color, glyphSize: Dp = 20.dp) {
    Canvas(Modifier.size(glyphSize)) {
        val stroke = size.minDimension * 0.1f
        drawCircle(
            color,
            radius = size.minDimension * 0.28f,
            center = Offset(size.width * 0.42f, size.height * 0.42f),
            style = Stroke(width = stroke),
        )
        drawLine(
            color,
            start = Offset(size.width * 0.63f, size.height * 0.63f),
            end = Offset(size.width * 0.85f, size.height * 0.85f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
internal fun MicGlyph(color: Color, glyphSize: Dp = 22.dp) {
    Canvas(Modifier.size(glyphSize)) {
        val w = size.width
        val h = size.height
        val sw = size.minDimension * 0.09f
        // Capsule
        drawRoundRect(
            color,
            topLeft = Offset(w * 0.38f, h * 0.1f),
            size = Size(w * 0.24f, h * 0.48f),
            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
        )
        // Cradle arc
        drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.2f, h * 0.22f),
            size = Size(w * 0.6f, h * 0.52f),
            style = Stroke(width = sw, cap = StrokeCap.Round),
        )
        // Stem + base
        drawLine(color, Offset(w * 0.5f, h * 0.74f), Offset(w * 0.5f, h * 0.88f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.3f, h * 0.88f), Offset(w * 0.7f, h * 0.88f), sw, StrokeCap.Round)
    }
}
