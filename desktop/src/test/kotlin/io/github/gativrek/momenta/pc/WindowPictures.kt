package io.github.gativrek.momenta.pc

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import io.github.gativrek.momenta.pc.ui.App
import io.github.gativrek.momenta.pc.ui.Keys
import io.github.gativrek.momenta.pc.ui.Page
import io.github.gativrek.momenta.pc.ui.Place
import io.github.gativrek.momenta.sync.PcSyncFormat
import io.github.gativrek.momenta.sync.PhoneData
import io.github.gativrek.momenta.sync.PhoneMoment
import io.github.gativrek.momenta.sync.PhonePlay
import io.github.gativrek.momenta.sync.PhonePlaylist
import io.github.gativrek.momenta.sync.PhoneSong
import io.github.gativrek.momenta.ui.theme.ThemePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Draws the window's pages to build/pictures, with real music and a made-up history. Only runs when given a folder. */
class WindowPictures {
    @get:Rule val temp = TemporaryFolder()
    private val music = System.getProperty("momenta.music")
    private val out = File("build/pictures").apply { mkdirs() }

    @Test
    fun everyPageDraws() {
        assumeTrue(music != null)
        val ffmpeg = File(System.getProperty("momenta.ffmpeg"), "ffmpeg.exe")
        val sync = temp.newFolder()
        val home = temp.newFolder()
        val covers = Covers(ffmpeg, File(home, "covers"))
        val tracks =
            Library.of(null, Library.scan(File(music))).tracks.mapIndexed { i, track ->
                track.copy(artist = "Artist ${i % 3 + 1}", artistId = i % 3L, durationMs = 200_000)
            }
        val now = System.currentTimeMillis()
        File(sync, PcSyncFormat.PHONE_FILE).writeText(
            PcSyncFormat.encode(
                PhoneData(
                    writtenAt = now,
                    theme = ThemePreset.entries[1].spec.encode(),
                    tracks = tracks,
                    songs =
                        tracks.map {
                            PhoneSong(it.id, it.folderPath, it.displayName, it.sizeBytes, 200_000, it.title, it.artist)
                        },
                    plays =
                        (0 until 260).map {
                            PhonePlay(tracks[it % tracks.size].id, now - it * 6 * 3_600_000L, 190_000, true)
                        },
                    moments = listOf(PhoneMoment(1, tracks[0].id, 60_000, 75_000, "the drop", 8_000, 30, 4, now)),
                    playlists = listOf(PhonePlaylist(1, "Boss fights", tracks.take(4).map { it.id })),
                    applied = emptyList(),
                ),
            ),
        )
        val momenta = MomentaPc(home, FfmpegDecoder(ffmpeg), SoundCard())
        momenta.player.setVolume(0f)
        picture(momenta, covers, "first-run", Page.Songs)
        momenta.useMusicFolder(File(music))
        momenta.useSyncFolder(sync)
        val end = System.nanoTime() + 10e9.toLong()
        while (!momenta.shown.value.library.fromPhone) {
            assertTrue("The library never loaded", System.nanoTime() < end)
            Thread.sleep(20)
        }
        momenta.play(
            momenta.shown.value.library.savedMoments
                .single(),
        )
        momenta.player.addToQueue(tracks[1])
        Page.entries.forEach { picture(momenta, covers, it.name.lowercase(), it) }
        picture(momenta, covers, "narrow", Page.Songs, width = 820, height = 600)
        picture(momenta, covers, "search", Page.Songs, query = "be") { scene ->
            // The first song found: the whole library follows it, not just what was found.
            val at = Offset(600f, 160f)
            scene.sendPointerEvent(PointerEventType.Move, at)
            scene.sendPointerEvent(PointerEventType.Press, at)
            scene.sendPointerEvent(PointerEventType.Release, at)
            val queue = momenta.player.state.value.queue
            val first = queue.first().track.title
            assertTrue(first, first.contains("be", ignoreCase = true))
            assertEquals(tracks.size, queue.size)
        }
        momenta.close()
        // Closing wrote the open listen where the phone will find it.
        val events = sync.listFiles()!!.single { PcSyncFormat.isPcFile(it.name) }.readText()
        // The Moment that was playing, then the song from the search.
        assertTrue(PcSyncFormat.decodeEvents(events).size in 1..2)
    }

    private fun picture(
        momenta: MomentaPc,
        covers: Covers,
        name: String,
        page: Page,
        width: Int = 1280,
        height: Int = 800,
        query: String = "",
        then: (ImageComposeScene) -> Unit = {},
    ) {
        val keys = Keys(momenta.player)
        val place = Place(page)
        val scene = ImageComposeScene(width, height, Density(1f)) { App(momenta, covers, keys, place, query) }
        try {
            // Long enough for the covers to load and the CD to be part of the way round.
            repeat(12) {
                scene.render(it * 100_000_000L)
                Thread.sleep(50)
            }
            File(out, "$name.png").writeBytes(scene.render(1_300_000_000L).encodeToData()!!.bytes)
            then(scene)
        } finally {
            scene.close()
        }
    }
}
