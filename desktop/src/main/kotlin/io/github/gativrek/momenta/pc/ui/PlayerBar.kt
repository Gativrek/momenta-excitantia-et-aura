package io.github.gativrek.momenta.pc.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.gativrek.momenta.data.moments.MomentEntity
import io.github.gativrek.momenta.pc.Player
import io.github.gativrek.momenta.pc.PlayerState
import io.github.gativrek.momenta.pc.Repeat
import io.github.gativrek.momenta.ui.format.formatDuration
import io.github.gativrek.momenta.ui.theme.MOMENT_MARK_ALPHA
import io.github.gativrek.momenta.ui.theme.moment
import kotlinx.coroutines.delay

/** Along the bottom, under the songs: the progress bar and the controls. */
@Composable
fun PlayerBar(
    player: Player,
    state: PlayerState,
    moments: List<MomentEntity>,
    queueShown: Boolean,
    onToggleQueue: () -> Unit,
) {
    var position by remember { mutableLongStateOf(player.positionMs) }
    LaunchedEffect(state.playing, state.position, state.queue) {
        while (true) {
            // Every change draws the window again, so only every half second, or at once after a jump.
            val now = player.positionMs
            if (now / STEP_MS != position / STEP_MS || !state.playing) position = now
            // Paused, it can still be moved.
            delay(if (state.playing) 100 else 250)
        }
    }
    val current = state.current
    val length = current?.durationMs ?: 0
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Quiet(formatDuration(position), Modifier.width(56.dp))
                Bar(
                    label = "Position in the song",
                    value = { if (length > 0) position.toFloat() / length else 0f },
                    enabled = length > 0,
                    onSet = {
                        position = (it * length).toLong()
                        player.seek(position)
                    },
                    marks =
                        if (length > 0) {
                            moments.map { it.startMs.toFloat() / length to it.endMs.toFloat() / length }
                        } else {
                            emptyList()
                        },
                    modifier = Modifier.weight(1f),
                )
                Box(Modifier.width(56.dp), contentAlignment = Alignment.CenterEnd) {
                    Quiet(if (length > 0) formatDuration(length) else "")
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TwoLines(
                    title = current?.title ?: "",
                    subtitle = current?.let { it.artist ?: UNKNOWN_ARTIST },
                    modifier = Modifier.weight(1f),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Toggle("shuffle", if (state.shuffle) "Shuffle on" else "Shuffle off", state.shuffle) {
                        player.setShuffle(!state.shuffle)
                    }
                    Toggle("skip_previous", "Previous track", null, current != null, player::previous)
                    FilledIconButton(
                        onClick = player::togglePlaying,
                        enabled = current != null,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            icon(if (state.playing) "pause" else "play"),
                            contentDescription = if (state.playing) "Pause" else "Play",
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    val hasNext = state.position < state.queue.lastIndex || state.repeat != Repeat.Off
                    Toggle("skip_next", "Next track", null, current != null && hasNext, player::next)
                    val repeat =
                        when (state.repeat) {
                            Repeat.Off -> "Repeat off"
                            Repeat.All -> "Repeat all"
                            Repeat.One -> "Repeat one"
                        }
                    val repeatIcon = if (state.repeat == Repeat.One) "repeat_one" else "repeat"
                    Toggle(repeatIcon, repeat, state.repeat != Repeat.Off) {
                        player.setRepeat(Repeat.entries[(state.repeat.ordinal + 1) % Repeat.entries.size])
                    }
                }
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                ) {
                    Toggle("queue", "Queue", queueShown, onClick = onToggleQueue)
                    Quiet("Volume", Modifier.padding(start = 8.dp, end = 10.dp))
                    Bar("Volume", { state.volume }, true, player::setVolume, Modifier.width(110.dp), live = true)
                }
            }
        }
    }
}

private const val STEP_MS = 500

/** An icon button; [on] tints it as a switch, null for a plain one. */
@Composable
private fun Toggle(
    name: String,
    label: String,
    on: Boolean?,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled) {
        val colors = MaterialTheme.colorScheme
        Icon(
            icon(name),
            contentDescription = label,
            tint =
                when {
                    !enabled -> colors.onSurface.copy(alpha = 0.38f)
                    on == true -> colors.primary
                    on == false -> colors.onSurfaceVariant
                    else -> colors.onSurface
                },
            modifier = Modifier.size(24.dp),
        )
    }
}

/**
 * A thin bar to click or drag, 0 to 1. [live] sets the value all along a drag, otherwise
 * once at its end. [marks] are the song's Moments.
 */
@Composable
private fun Bar(
    label: String,
    value: () -> Float,
    enabled: Boolean,
    onSet: (Float) -> Unit,
    modifier: Modifier = Modifier,
    marks: List<Pair<Float, Float>> = emptyList(),
    live: Boolean = false,
) {
    val set by rememberUpdatedState(onSet)
    var dragging by remember { mutableStateOf(false) }
    var dragged by remember { mutableFloatStateOf(0f) }
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .height(28.dp)
            .semantics { contentDescription = label }
            .pointerInput(enabled) {
                if (enabled) detectTapGestures { set((it.x / size.width).coerceIn(0f, 1f)) }
            }.pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragging = true
                        dragged = (it.x / size.width).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        dragging = false
                        set(dragged)
                    },
                    onDragCancel = { dragging = false },
                ) { change, _ ->
                    dragged = (change.position.x / size.width).coerceIn(0f, 1f)
                    if (live) set(dragged)
                }
            }.drawBehind {
                val at = (if (dragging) dragged else value()).coerceIn(0f, 1f) * size.width
                val thick = 4.dp.toPx()
                val top = (size.height - thick) / 2
                val round = CornerRadius(thick / 2)
                drawRoundRect(colors.surfaceVariant, Offset(0f, top), Size(size.width, thick), round)
                drawRoundRect(colors.primary, Offset(0f, top), Size(at, thick), round)
                marks.forEach { (from, to) ->
                    val width = ((to - from) * size.width).coerceAtLeast(2.dp.toPx())
                    val tall = 10.dp.toPx()
                    drawRoundRect(
                        colors.moment.copy(alpha = MOMENT_MARK_ALPHA),
                        Offset(from * size.width, (size.height - tall) / 2),
                        Size(width, tall),
                        CornerRadius(2.dp.toPx()),
                    )
                }
                if (enabled) drawCircle(colors.primary, 7.dp.toPx(), Offset(at, size.height / 2))
            },
    )
}
