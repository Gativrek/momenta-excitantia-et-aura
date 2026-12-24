package io.github.gativrek.momenta.pc

import io.github.gativrek.momenta.sync.PcEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Collections

/** The real decoder and sound card, muted, on real music. Only runs when given a folder (see build.gradle.kts). */
class RealAudioTest {
    private val music = System.getProperty("momenta.music")

    @Test
    fun realFilesPlaySeekAndCount() {
        assumeTrue(music != null)
        val decoder = FfmpegDecoder(File(System.getProperty("momenta.ffmpeg"), "ffmpeg.exe"))
        val library = Library.of(null, Library.scan(File(music)))
        // One of each kind of file.
        val tracks = library.tracks.distinctBy { it.displayName.substringAfterLast('.') }
        val events = Collections.synchronizedList(mutableListOf<PcEvent>())
        val player = Player(decoder, SoundCard(), library::file, { emptyList() }, onHeard = events::add)
        player.setVolume(0f)
        player.play(tracks)
        tracks.forEachIndexed { index, track ->
            assertEquals(
                track.title,
                player.state.value.current
                    ?.title,
            )
            val begun = System.nanoTime()
            while (player.positionMs < 100) {
                assertTrue("${track.displayName} didn't start", System.nanoTime() - begun < 5e9)
                Thread.sleep(2)
            }
            val startMs = (System.nanoTime() - begun) / 1_000_000 - 100
            player.seek(30_000)
            Thread.sleep(300)
            val from = player.positionMs
            val at = System.nanoTime()
            Thread.sleep(2_000)
            val drift = player.positionMs - from - (System.nanoTime() - at) / 1_000_000
            println("${track.displayName}: start $startMs ms, after seek at $from, drift $drift ms")
            assertTrue("seek landed at $from", from in 30_000..30_400)
            assertTrue("drift $drift", drift in -60..60)
            player.setPlaying(false)
            Thread.sleep(80)
            val held = player.positionMs
            Thread.sleep(200)
            assertEquals(held, player.positionMs)
            player.setPlaying(true)
            Thread.sleep(200)
            if (index < tracks.lastIndex) player.next()
        }
        player.close()
        assertEquals(tracks.map { it.displayName }, events.map { it.file })
        events.filterIsInstance<PcEvent.Play>().forEach {
            println("${it.file}: listened ${it.listenedMs} ms")
            assertTrue(it.listenedMs in 2_200..3_200)
        }
    }
}
