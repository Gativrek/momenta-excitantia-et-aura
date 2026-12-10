package io.github.gativrek.momenta.playback

import io.github.gativrek.momenta.data.library.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SearchQueueTest {
    private fun track(
        id: Long,
        artist: String?,
        albumId: Long,
    ) = Track(
        id = id,
        title = "Song $id",
        artist = artist,
        album = "Album $albumId",
        albumId = albumId,
        artistId = 0,
        durationMs = 200_000,
        trackNumber = null,
        discNumber = null,
        year = null,
        folderPath = "Music/",
        displayName = "$id.mp3",
        sizeBytes = 1,
        mimeType = "audio/mpeg",
        dateAddedSeconds = 0,
    )

    // The seed's album has 3 songs (1 to 3), its artist 3 more on another album (4 to 6),
    // and 40 other songs by others.
    private val seed = track(1, "Ado", albumId = 10)
    private val library =
        listOf(seed, track(2, "Ado", 10), track(3, "ado ", 10)) +
            (4L..6L).map { track(it, "Ado", 11) } +
            (7L..46L).map { track(it, "Someone ${it % 5}", 20 + it % 7) }

    private fun build(random: Random) = SearchQueue.build(seed, library, { 1.0 }, random)

    @Test
    fun `starts with the picked song and queues the whole library once`() {
        val queue = build(Random(3))
        assertEquals(seed, queue.first())
        assertEquals(library.map { it.id }.sorted(), queue.map { it.id }.sorted())
    }

    @Test
    fun `album leads the next two, then the artist the two after, most of the time`() {
        val random = Random(11)
        val runs = 2_000
        var album = 0
        var artist = 0
        repeat(runs) {
            val q = build(random)
            album += (1..2).count { q[it].albumId == 10L }
            artist += (3..4).count { q[it].artist?.trim()?.lowercase() == "ado" }
        }
        // Each slot leans its way 80% of the time (a bit more, as a free pick can land there too).
        val albumShare = album / (2.0 * runs)
        val artistShare = artist / (2.0 * runs)
        assertTrue("album share $albumShare", albumShare in 0.75..0.9)
        assertTrue("artist share $artistShare", artistShare in 0.75..0.9)
    }

    @Test
    fun `an artist with nothing else just shuffles`() {
        val loner = track(99, null, albumId = 99)
        val queue = SearchQueue.build(loner, library + loner, { 1.0 }, Random(5))
        assertEquals(loner, queue.first())
        assertEquals(library.size + 1, queue.size)
    }
}
