package io.github.gativrek.momenta.pc

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.awt.ComposeWindow
import io.github.gativrek.momenta.pc.ui.App
import io.github.gativrek.momenta.pc.ui.Keys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.Component
import java.awt.Container
import java.awt.event.KeyEvent
import java.io.File
import javax.swing.SwingUtilities

/** Presses keys in the real window, muted, without clicking anything first. Only runs when given a folder. */
@OptIn(ExperimentalComposeUiApi::class)
class KeyboardTest {
    @get:Rule val temp = TemporaryFolder()
    private val music = System.getProperty("momenta.music")
    private lateinit var window: ComposeWindow

    private fun all(from: Component): List<Component> =
        listOf(from) + ((from as? Container)?.components?.flatMap(::all) ?: emptyList())

    private fun key(
        code: Int,
        char: Char = KeyEvent.CHAR_UNDEFINED,
        modifiers: Int = 0,
        times: Int = 1,
    ) = SwingUtilities.invokeAndWait {
        val target = all(window).last { it.keyListeners.isNotEmpty() }

        fun send(
            type: Int,
            with: Int = code,
        ) = target.dispatchEvent(KeyEvent(target, type, System.currentTimeMillis(), modifiers, with, char))
        repeat(times) {
            send(KeyEvent.KEY_PRESSED)
            if (char != KeyEvent.CHAR_UNDEFINED) send(KeyEvent.KEY_TYPED, KeyEvent.VK_UNDEFINED)
        }
        send(KeyEvent.KEY_RELEASED)
    }

    private fun until(
        what: String,
        condition: () -> Boolean,
    ) {
        val end = System.nanoTime() + 5e9.toLong()
        while (!condition()) {
            assertTrue(what, System.nanoTime() < end)
            Thread.sleep(10)
        }
    }

    @Test
    fun keysWorkWithoutClickingFirst() {
        assumeTrue(music != null)
        val decoder = FfmpegDecoder(File(System.getProperty("momenta.ffmpeg"), "ffmpeg.exe"))
        val momenta = MomentaPc(temp.newFolder(), decoder, SoundCard())
        val player = momenta.player
        player.setVolume(0f)
        momenta.useMusicFolder(File(music))
        until("no library") { momenta.shown.value.library.tracks.size > 1 }
        val keys = Keys(player)
        SwingUtilities.invokeAndWait {
            window = ComposeWindow()
            window.setSize(1000, 700)
            window.setContent(onPreviewKeyEvent = keys::handle) { App(momenta, null, keys) }
            window.isVisible = true
        }
        try {
            Thread.sleep(700)
            player.play(momenta.shown.value.library.tracks)
            until("didn't start") { player.positionMs > 200 }

            key(KeyEvent.VK_SPACE, ' ')
            assertEquals(false, player.state.value.playing)
            // Held down, it is still one press.
            key(KeyEvent.VK_SPACE, ' ', times = 5)
            assertEquals(true, player.state.value.playing)

            val before = player.positionMs
            key(KeyEvent.VK_RIGHT, times = 6)
            until("seek landed at ${player.positionMs}") { player.positionMs in before + 30_000..before + 33_000 }
            key(KeyEvent.VK_UP)
            assertEquals(0.05f, player.state.value.volume, 0.001f)
            key(KeyEvent.VK_DOWN)
            key(KeyEvent.VK_RIGHT, modifiers = KeyEvent.CTRL_DOWN_MASK)
            assertEquals(1, player.state.value.position)

            // In the search field a space is a space, until Escape.
            key(KeyEvent.VK_F, modifiers = KeyEvent.CTRL_DOWN_MASK)
            until("search didn't get the cursor") { keys.typing }
            key(KeyEvent.VK_SPACE, ' ')
            assertEquals(true, player.state.value.playing)
            key(KeyEvent.VK_ESCAPE)
            until("Escape didn't leave the search") { !keys.typing }
            key(KeyEvent.VK_SPACE, ' ')
            assertEquals(false, player.state.value.playing)
        } finally {
            SwingUtilities.invokeAndWait { window.dispose() }
            momenta.close()
        }
    }
}
