package io.github.gativrek.momenta.pc

import io.github.gativrek.momenta.data.library.Album
import io.github.gativrek.momenta.data.library.Artist
import io.github.gativrek.momenta.data.library.LibraryGrouping
import io.github.gativrek.momenta.data.library.Track
import io.github.gativrek.momenta.data.library.TrackFields
import io.github.gativrek.momenta.data.moments.MomentEntity
import io.github.gativrek.momenta.sync.PhoneData
import java.io.File
import java.util.Locale

/** A playlist with the songs that are here. */
data class Playlist(
    val id: Long,
    val name: String,
    val tracks: List<Track>,
)

data class SavedMoment(
    val track: Track,
    val moment: MomentEntity,
)

/** The phone's library, as far as its files are on this PC. */
class Library(
    /** By title. */
    val tracks: List<Track>,
    private val files: Map<Long, File>,
    val playlists: List<Playlist> = emptyList(),
    /** By track ID, in song order. */
    val moments: Map<Long, List<MomentEntity>> = emptyMap(),
    /** Songs the phone has and this PC doesn't (yet). */
    val missing: Int = 0,
    val fromPhone: Boolean = false,
) {
    val albums: List<Album> by lazy { LibraryGrouping.albums(tracks) }
    val artists: List<Artist> by lazy { LibraryGrouping.artists(tracks) }

    /** The folders with songs directly in them, by path. */
    val folders: List<Pair<String, List<Track>>> by lazy {
        tracks
            .groupBy { it.folderPath }
            .toSortedMap(String.CASE_INSENSITIVE_ORDER)
            .map { (path, inside) -> path to inside.sortedBy { it.displayName.lowercase() } }
    }

    /** Newest first. */
    val savedMoments: List<SavedMoment> by lazy {
        tracks
            .flatMap { track -> moments[track.id].orEmpty().map { SavedMoment(track, it) } }
            .sortedByDescending { it.moment.createdAt }
    }

    fun file(track: Track): File? = files[track.id]

    companion object {
        val EMPTY = Library(emptyList(), emptyMap())
        private val AUDIO = setOf("mp3", "m4a", "aac", "ogg", "oga", "opus", "flac", "wav", "wma")

        /** Every file below [root], as "Album/Song.mp3". Hidden folders (sync tools keep theirs so) are left out. */
        fun scan(root: File): Map<String, File> =
            root
                .walkTopDown()
                .onEnter { it == root || !it.name.startsWith(".") }
                .filter { it.isFile }
                .associateBy { it.relativeTo(root).invariantSeparatorsPath }

        fun of(
            phone: PhoneData?,
            files: Map<String, File>,
        ): Library = if (phone == null) fromFiles(files) else fromPhone(phone, files)

        private fun fromPhone(
            phone: PhoneData,
            files: Map<String, File>,
        ): Library {
            val byPath = files.entries.associate { it.key.lowercase(Locale.ROOT) to it.value }
            val found =
                phone.tracks
                    .mapNotNull { track -> find(track, byPath)?.let { track.id to it } }
                    .toMap()
            val here = phone.tracks.filter { it.id in found }
            val byId = here.associateBy { it.id }
            val songs = phone.songs.associateBy { it.id }
            val trackOf = here.associateBy { it.folderPath to it.displayName }
            return Library(
                tracks = here.sortedWith(TrackFields.titleComparator()),
                files = found,
                playlists =
                    phone.playlists.map { list -> Playlist(list.id, list.name, list.tracks.mapNotNull(byId::get)) },
                moments =
                    phone.moments
                        .mapNotNull { moment ->
                            val track = songs[moment.song]?.let { trackOf[it.path to it.file] }
                            track?.let { it.id to moment.toEntity() }
                        }.groupBy({ it.first }, { it.second })
                        .mapValues { (_, list) -> list.sortedBy { it.startMs } },
                missing = phone.tracks.size - here.size,
                fromPhone = true,
            )
        }

        /**
         * The chosen folder may stand for the phone's storage, its Music folder or one below:
         * tries the whole path first, then without its first folders. Only ever finds files
         * that are in the folder, whatever the path says.
         */
        private fun find(
            track: Track,
            byPath: Map<String, File>,
        ): File? {
            var path = (track.folderPath + track.displayName).lowercase(Locale.ROOT)
            while (true) {
                byPath[path]?.let { return it }
                val slash = path.indexOf('/')
                if (slash < 0) return null
                path = path.substring(slash + 1)
            }
        }

        /** Nothing from the phone yet: the files alone, named after themselves. */
        private fun fromFiles(files: Map<String, File>): Library {
            val music = files.entries.filter { it.value.extension.lowercase() in AUDIO }.sortedBy { it.key }
            val folderIds = mutableMapOf<String, Long>()
            val found = mutableMapOf<Long, File>()
            val tracks =
                music.mapIndexed { index, (path, file) ->
                    // As the phone would call it if this is its Music folder.
                    val folder = "Music/" + path.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
                    val id = index + 1L
                    found[id] = file
                    Track(
                        id = id,
                        title = file.nameWithoutExtension,
                        artist = null,
                        album = file.parentFile?.name,
                        albumId = folderIds.getOrPut(folder) { folderIds.size + 1L },
                        artistId = 0,
                        durationMs = 0,
                        trackNumber = null,
                        discNumber = null,
                        year = null,
                        folderPath = folder,
                        displayName = file.name,
                        sizeBytes = file.length(),
                        mimeType = null,
                        dateAddedSeconds = file.lastModified() / 1000,
                    )
                }
            return Library(tracks.sortedWith(TrackFields.titleComparator()), found)
        }
    }
}

fun io.github.gativrek.momenta.sync.PhoneMoment.toEntity() =
    MomentEntity(
        id = id,
        songId = song,
        startMs = startMs,
        endMs = endMs,
        name = name,
        leadInMs = leadInMs,
        boostPercent = boostPercent,
        heardCount = heardCount,
        createdAt = createdAt,
    )
