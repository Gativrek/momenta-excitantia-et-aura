package io.github.gativrek.momenta.sync

import io.github.gativrek.momenta.data.listening.Listen

/**
 * The phone's history plus what the PC heard that the phone hasn't taken in yet, so the PC's
 * Aura is right before a sync and doesn't count twice after it.
 */
object PcAura {
    fun waiting(
        phone: PhoneData,
        events: List<PcEvent>,
    ): List<PcEvent> {
        val applied = phone.applied.toHashSet()
        return events.filter { it.id !in applied }.distinctBy { it.id }
    }

    /** Every listen, oldest first, as AuraStats takes them. */
    fun listens(
        phone: PhoneData,
        waiting: List<PcEvent>,
    ): List<Listen> {
        val byId = phone.songs.associateBy { it.id }
        val songs = phone.songs.associateBy { it.path to it.file }
        val tracks = phone.tracks.associateBy { it.folderPath to it.displayName }
        // Songs first heard on the PC have no row on the phone yet: numbers no row uses.
        val newIds = mutableMapOf<Pair<String, String>, Long>()

        val onPhone =
            phone.plays.mapNotNull { play ->
                byId[play.song]?.let {
                    Listen(it.id, it.title, it.artist, it.album, it.path, play.startedAt, play.listenedMs)
                }
            }
        val onPc =
            waiting.filterIsInstance<PcEvent.Play>().map { play ->
                val key = play.path to play.file
                val song = songs[key]
                val track = tracks[key]
                Listen(
                    songId = song?.id ?: newIds.getOrPut(key) { -1L - newIds.size },
                    title = track?.title ?: song?.title ?: play.file,
                    artist = if (track != null) track.artist else song?.artist,
                    album = if (track != null) track.album else song?.album,
                    folderPath = play.path,
                    startedAt = play.startedAt,
                    listenedMs = play.listenedMs,
                )
            }
        return (onPhone + onPc).sortedBy { it.startedAt }
    }

    /** The phone's Moments, with the times they were heard here added. */
    fun moments(
        phone: PhoneData,
        waiting: List<PcEvent>,
    ): List<PhoneMoment> {
        val songs = phone.songs.associateBy { it.id }
        val heard =
            waiting
                .filterIsInstance<PcEvent.MomentHeard>()
                .groupingBy { listOf(it.path, it.file, it.startMs, it.endMs) }
                .eachCount()
        if (heard.isEmpty()) return phone.moments
        return phone.moments.map { moment ->
            val song = songs[moment.song] ?: return@map moment
            val more = heard[listOf(song.path, song.file, moment.startMs, moment.endMs)] ?: 0
            moment.copy(heardCount = moment.heardCount + more)
        }
    }
}
