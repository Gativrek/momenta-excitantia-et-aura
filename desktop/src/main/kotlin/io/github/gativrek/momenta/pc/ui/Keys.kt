package io.github.gativrek.momenta.pc.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import io.github.gativrek.momenta.pc.Player
import io.github.gativrek.momenta.pc.Repeat

/**
 * The keyboard for the whole window, whatever has the focus in it. The window hands every key
 * here first; while the search field is being typed in, only the search keys are taken.
 */
class Keys(
    private val player: Player,
) {
    /** The search field has the cursor. */
    var typing = false
    var onSearch: () -> Unit = {}

    /** Escape: true if there was something to close or go back from. */
    var onBack: () -> Boolean = { false }
    var onToggleQueue: () -> Unit = {}

    /** Still down: holding the space bar is one press, not many. */
    private val held = mutableSetOf<Key>()

    fun handle(event: KeyEvent): Boolean {
        if (event.type == KeyEventType.KeyUp) {
            // Taken on the way down, so taken on the way up too.
            return held.remove(event.key)
        }
        if (event.type != KeyEventType.KeyDown || event.isAltPressed) return false
        val once = held.add(event.key)
        val taken = if (event.isCtrlPressed) withCtrl(event.key, once) else plain(event.key, once)
        if (!taken) held -= event.key
        return taken
    }

    private fun withCtrl(
        key: Key,
        once: Boolean,
    ): Boolean {
        when {
            key == Key.F -> if (once) onSearch()
            typing -> return false
            key == Key.DirectionRight -> if (once) player.next()
            key == Key.DirectionLeft -> if (once) player.previous()
            else -> return false
        }
        return true
    }

    private fun plain(
        key: Key,
        once: Boolean,
    ): Boolean {
        if (key == Key.Escape) return onBack()
        if (typing) return false
        val state = player.state.value
        when (key) {
            Key.Spacebar -> if (once) player.togglePlaying()
            Key.DirectionRight -> player.seek(player.positionMs + SEEK_MS)
            Key.DirectionLeft -> player.seek(player.positionMs - SEEK_MS)
            Key.DirectionUp -> player.setVolume(state.volume + VOLUME_STEP)
            Key.DirectionDown -> player.setVolume(state.volume - VOLUME_STEP)
            Key.S -> if (once) player.setShuffle(!state.shuffle)
            Key.R -> if (once) player.setRepeat(Repeat.entries[(state.repeat.ordinal + 1) % Repeat.entries.size])
            Key.Q -> if (once) onToggleQueue()
            else -> return false
        }
        return true
    }

    private companion object {
        const val SEEK_MS = 5_000L
        const val VOLUME_STEP = 0.05f
    }
}
