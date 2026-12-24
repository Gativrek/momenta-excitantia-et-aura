package io.github.gativrek.momenta.data.sync

import io.github.gativrek.momenta.data.library.FolderChoices
import io.github.gativrek.momenta.data.library.Track
import io.github.gativrek.momenta.data.listening.ListeningDao
import io.github.gativrek.momenta.data.listening.SongEntity
import io.github.gativrek.momenta.data.moments.MomentsDao
import io.github.gativrek.momenta.data.playlists.MomentaDatabase
import io.github.gativrek.momenta.data.playlists.PlaylistDao
import io.github.gativrek.momenta.data.playlists.TrackMatcher
import io.github.gativrek.momenta.sync.PcEvent
import io.github.gativrek.momenta.sync.PcSyncFormat
import io.github.gativrek.momenta.sync.PhoneData
import io.github.gativrek.momenta.sync.PhoneMoment
import io.github.gativrek.momenta.sync.PhonePlay
import io.github.gativrek.momenta.sync.PhonePlaylist
import io.github.gativrek.momenta.sync.PhoneSong
import kotlinx.coroutines.flow.first

/** One exchange with the PC: takes in what was heard there, then writes what the PC shows. */
class PcSyncEngine(
    database: MomentaDatabase,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val events: PcEventsDao = database.pcEventsDao()
    private val listening: ListeningDao = database.listeningDao()
    private val moments: MomentsDao = database.momentsDao()
    private val playlists: PlaylistDao = database.playlistDao()

    /** Returns how many events from the PC were new. */
    suspend fun sync(
        folder: SyncFolder,
        tracks: List<Track>,
        choices: FolderChoices,
        theme: String?,
    ): Int {
        val names = folder.names()
        val fromPc =
            names
                .filter(PcSyncFormat::isPcFile)
                .sorted()
                .flatMap { PcSyncFormat.decodeEvents(folder.read(it)) }
        val added = takeIn(fromPc, tracks)

        val applied = events.ids().toSet()
        val data = phoneData(tracks, choices, theme, fromPc.map { it.id }.distinct().filter { it in applied })
        val old =
            if (PcSyncFormat.PHONE_FILE in
                names
            ) {
                PcSyncFormat.decodePhone(folder.read(PcSyncFormat.PHONE_FILE))
            } else {
                null
            }
        // Unchanged but for the time: leave the file alone, so nothing is sent.
        if (old?.copy(writtenAt = 0) != data) {
            folder.write(PcSyncFormat.PHONE_FILE, PcSyncFormat.encode(data.copy(writtenAt = now())))
        }
        return added
    }

    private suspend fun takeIn(
        fromPc: List<PcEvent>,
        tracks: List<Track>,
    ): Int {
        val known = events.ids().toSet()
        val fresh = fromPc.filter { it.id !in known }
        if (fresh.isEmpty()) return 0
        val matcher = TrackMatcher(tracks)
        return fresh.count { event ->
            // A song this phone doesn't know (yet): the event waits in the PC's file and is tried again.
            val song = songFor(event, matcher) ?: return@count false
            events.apply(event, song, now())
        }
    }

    /** The song row for [event]: the file in the library now, else a song that is gone but has a history. */
    private suspend fun songFor(
        event: PcEvent,
        matcher: TrackMatcher,
    ): Long? {
        val fingerprint =
            SongEntity(
                mediaStoreId = NO_ID,
                relativePath = event.path,
                displayName = event.file,
                durationMs = event.durationMs,
                sizeBytes = event.size,
                title = event.file,
                artist = null,
                album = null,
            )
        matcher.find(fingerprint)?.let { return listening.songFor(it) }
        // Heard before the PC had this phone's library: it knew neither the length nor the real folder.
        if (event.durationMs == 0L) {
            matcher.findByNameAndSize(event.file, event.size)?.let { return listening.songFor(it) }
        }
        val known =
            listening.songByPath(event.path, event.file)
                ?: listening.songByFingerprint(
                    event.file,
                    event.size,
                    event.durationMs,
                    TrackMatcher.DURATION_TOLERANCE_MS,
                )
        return known?.id
    }

    private suspend fun phoneData(
        tracks: List<Track>,
        choices: FolderChoices,
        theme: String?,
        applied: List<String>,
    ): PhoneData {
        // Folders left out of the library are left out of Aura on the phone, so here too.
        val songs = listening.allSongs().filter { choices.isIncluded(it.relativePath) }
        val ids = songs.mapTo(HashSet()) { it.id }
        return PhoneData(
            writtenAt = 0,
            theme = theme,
            tracks = tracks.sortedBy { it.id },
            songs =
                songs.map {
                    PhoneSong(
                        it.id,
                        it.relativePath,
                        it.displayName,
                        it.sizeBytes,
                        it.durationMs,
                        it.title,
                        it.artist,
                        it.album,
                    )
                },
            plays =
                listening
                    .allPlays()
                    .filter { it.songId in ids }
                    .map { PhonePlay(it.songId, it.startedAt, it.listenedMs, it.completed) },
            moments =
                moments
                    .observeAll()
                    .first()
                    .map { it.moment }
                    .filter { it.songId in ids }
                    .sortedBy { it.id }
                    .map {
                        PhoneMoment(
                            it.id,
                            it.songId,
                            it.startMs,
                            it.endMs,
                            it.name,
                            it.leadInMs,
                            it.boostPercent,
                            it.heardCount,
                            it.createdAt,
                        )
                    },
            playlists = phonePlaylists(TrackMatcher(tracks)),
            applied = applied,
        )
    }

    private suspend fun phonePlaylists(matcher: TrackMatcher): List<PhonePlaylist> =
        playlists.allPlaylists().map { playlist ->
            val found =
                playlists.entries(playlist.id).mapNotNull {
                    (matcher.resolve(it) as? TrackMatcher.Match.Found)?.track?.id
                }
            PhonePlaylist(playlist.id, playlist.name, found)
        }

    private companion object {
        const val NO_ID = -1L
    }
}
