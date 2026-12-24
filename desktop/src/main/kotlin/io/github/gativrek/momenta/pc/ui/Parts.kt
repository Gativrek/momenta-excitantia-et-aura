package io.github.gativrek.momenta.pc.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.gativrek.momenta.data.library.Track
import io.github.gativrek.momenta.pc.Covers
import io.github.gativrek.momenta.ui.format.formatDuration
import io.github.gativrek.momenta.ui.theme.Edge
import io.github.gativrek.momenta.ui.theme.LocalThemeSpec
import java.io.File

val LocalCovers = staticCompositionLocalOf<Covers?> { null }

/** One of the phone's icons, by its name there without "ic_". */
@Suppress("DEPRECATION") // The one way to read Android's vector files as they are.
@Composable
fun icon(name: String): Painter = painterResource("icons/ic_$name.xml")

/** The cover inside [file], or null while it loads and if there is none. */
@Composable
fun cover(
    file: File?,
    large: Boolean,
): ImageBitmap? {
    val covers = LocalCovers.current
    if (file == null || covers == null) return null
    val picture by produceState(covers.ready(file, large), file, large) { value = covers.load(file, large) }
    return picture
}

/** Cover art in the theme's corners, over a note that stays where there is no art. */
@Composable
fun Artwork(
    file: File?,
    size: Dp,
    modifier: Modifier = Modifier,
    large: Boolean = false,
) {
    val sharp = LocalThemeSpec.current.edge == Edge.Sharp
    Box(
        modifier =
            modifier
                .size(size)
                .clip(if (sharp) CutCornerShape(size / 10) else RoundedCornerShape(size / 8))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val picture = cover(file, large)
        if (picture == null) {
            Icon(
                icon("nav_songs"),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(size / 2),
            )
        } else {
            Image(
                picture,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** What can be done with a song besides playing it. */
class TrackActions(
    val playNext: (Track) -> Unit,
    val addToQueue: (Track) -> Unit,
)

@Composable
fun TrackRow(
    track: Track,
    file: File?,
    current: Boolean,
    actions: TrackActions,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.small)
                .clickable(onClick = onClick)
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(file, 44.dp)
        TwoLines(
            title = track.title,
            subtitle = "${track.artist ?: UNKNOWN_ARTIST} · ${track.album ?: "Unknown album"}",
            titleColor = if (current) MaterialTheme.colorScheme.primary else Color.Unspecified,
            modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
        )
        if (track.durationMs > 0) Quiet(formatDuration(track.durationMs))
        Box {
            var open by remember { mutableStateOf(false) }
            IconButton(onClick = { open = true }) {
                Icon(
                    icon("more_vert"),
                    contentDescription = "More options",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                listOf("Play next" to actions.playNext, "Add to queue" to actions.addToQueue).forEach { (label, act) ->
                    DropdownMenuItem(
                        text = { Text(label) },
                        onClick = {
                            open = false
                            act(track)
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun TwoLines(
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    titleColor: Color = Color.Unspecified,
) {
    Column(modifier) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            color = titleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun Quiet(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) = Text(text, modifier, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)

@Composable
fun Section(title: String) =
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 24.dp, bottom = 8.dp),
    )

@Composable
fun Empty(
    icon: String,
    title: String,
    body: String,
    more: @Composable () -> Unit = {},
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            icon(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp),
        )
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 16.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
        )
        more()
    }
}

fun songs(count: Int) = if (count == 1) "1 song" else "$count songs"

const val UNKNOWN_ARTIST = "Unknown artist"
