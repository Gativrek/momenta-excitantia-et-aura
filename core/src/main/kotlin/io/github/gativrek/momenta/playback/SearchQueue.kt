package io.github.gativrek.momenta.playback

import io.github.gativrek.momenta.data.library.Track
import kotlin.random.Random

/**
 * The queue for a song picked from search: the whole library, starting with that song.
 * The next [ALBUM_SLOTS] songs lean toward its album, the [ARTIST_SLOTS] after that toward
 * its artist, then the rest is the usual shuffle ([ShuffleWeights]).
 *
 * "Lean toward": for each of those slots there's a [LEAN] chance the song comes from the
 * group (if anything's left in it), picked among the group by the usual weights; otherwise
 * it comes from the whole library. So an album or artist usually follows on, but not always.
 */
object SearchQueue {
    const val ALBUM_SLOTS = 2
    const val ARTIST_SLOTS = 2
    const val LEAN = 0.8

    fun build(
        seed: Track,
        library: List<Track>,
        weightOf: (Track) -> Double,
        random: Random = Random,
    ): List<Track> {
        val rest = library.filter { it.id != seed.id }.toMutableList()
        val queue = mutableListOf(seed)
        val artist = seed.artist?.trim()?.lowercase()
        val sameAlbum: (Track) -> Boolean = { it.albumId == seed.albumId }
        val sameArtist: (Track) -> Boolean = { artist != null && it.artist?.trim()?.lowercase() == artist }

        fun draw(group: (Track) -> Boolean) {
            if (rest.isEmpty()) return
            val favoured = rest.filter(group)
            val pool = if (favoured.isNotEmpty() && random.nextDouble() < LEAN) favoured else rest
            val pick = ShuffleWeights.shuffled(pool, random, weightOf).first()
            rest.remove(pick)
            queue += pick
        }
        repeat(ALBUM_SLOTS) { draw(sameAlbum) }
        repeat(ARTIST_SLOTS) { draw(sameArtist) }
        return queue + ShuffleWeights.shuffled(rest, random, weightOf)
    }
}
