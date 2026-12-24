package io.github.gativrek.momenta.pc

import io.github.gativrek.momenta.data.library.Track
import io.github.gativrek.momenta.sync.PcEvent
import io.github.gativrek.momenta.sync.PcSyncFormat
import io.github.gativrek.momenta.sync.PhoneData
import io.github.gativrek.momenta.sync.PhoneMoment
import io.github.gativrek.momenta.sync.PhonePlaylist
import io.github.gativrek.momenta.sync.PhoneSong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.YearMonth

class LibraryTest {
    @get:Rule val temp = TemporaryFolder()

    private fun track(
        id: Long,
        folder: String,
        name: String,
    ) = Track(id, name, null, null, 1, 1, 1, null, null, null, folder, "$name.mp3", 1, null, 0)

    private val phone =
        PhoneData(
            writtenAt = 1,
            tracks =
                listOf(
                    track(1, "Music/One/", "Song"),
                    track(2, "Music/Two/", "Song"),
                    track(3, "Music/", "Loose"),
                    track(4, "Music/", "Elsewhere"),
                    track(5, "../", "secret"),
                ),
            songs = listOf(PhoneSong(70, "Music/Two/", "Song.mp3", 1, 1, "Song")),
            plays = emptyList(),
            moments = listOf(PhoneMoment(1, 70, 10, 20, null, 0, 0, 0, 0)),
            playlists = listOf(PhonePlaylist(1, "Mix", listOf(3, 4, 1, 3))),
            applied = emptyList(),
        )

    private fun files(vararg paths: String): Map<String, File> {
        val root = temp.newFolder()
        paths.forEach { path ->
            File(root, path).apply {
                parentFile.mkdirs()
                writeText("x")
            }
        }
        return Library.scan(root)
    }

    @Test
    fun songsAreFoundWhicheverFolderIsShared() {
        listOf("", "Music/").forEach { prefix ->
            val files = files(prefix + "one/Song.mp3", prefix + "Two/Song.mp3", prefix + "Loose.mp3")
            val library = Library.of(phone, files)
            assertEquals(setOf(1L, 2L, 3L), library.tracks.map { it.id }.toSet())
            assertEquals("one", library.file(phone.tracks[0])!!.parentFile.name)
            assertEquals("Two", library.file(phone.tracks[1])!!.parentFile.name)
            assertEquals(2, library.missing)
        }
    }

    @Test
    fun aPathCannotReachOutsideTheFolder() {
        File(temp.root, "secret.mp3").writeText("x")
        assertNull(Library.of(phone, files("Loose.mp3")).file(phone.tracks[4]))
    }

    @Test
    fun playlistsKeepTheirOrderAndMomentsTheirSong() {
        val library = Library.of(phone, files("One/Song.mp3", "Two/Song.mp3", "Loose.mp3"))
        assertEquals(
            listOf(3L, 1L, 3L),
            library.playlists
                .single()
                .tracks
                .map { it.id },
        )
        assertEquals(setOf(2L), library.moments.keys)
    }

    @Test
    fun withoutThePhonesFileTheFolderItselfIsTheLibrary() {
        val library = Library.of(null, files("One/Song.mp3", "Loose.mp3", "cover.jpg", ".stversions/Old.mp3"))
        assertEquals(listOf("Loose", "Song"), library.tracks.map { it.title })
        assertEquals("Music/One/", library.tracks.last().folderPath)
        assertFalse(library.fromPhone)
    }

    private fun event(id: String) = PcEvent.Play(id, "Music/", "a.mp3", 1, 1, 1, 1, true)

    @Test
    fun aListenAfterACutOffLineIsStillReadable() {
        val folder = temp.newFolder()
        val log = ListenLog({ folder }, { YearMonth.of(2026, 12) })
        assertTrue(log.add(event("1")))
        val file = File(folder, "momenta-pc-2026-12.jsonl")
        file.appendText("{\"kind\":\"pl")
        assertTrue(log.add(event("2")))
        assertEquals(listOf("1", "2"), PcSyncFormat.decodeEvents(file.readText()).map { it.id })
    }

    @Test
    fun listensWaitUntilTheFolderIsBack() {
        var folder: File? = null
        val log = ListenLog({ folder })
        assertFalse(log.add(event("1")))
        assertEquals(1, log.all().size)
        folder = temp.newFolder()
        assertTrue(log.retry())
        assertTrue(log.retry())
        assertEquals(1, log.all().size)
    }
}
