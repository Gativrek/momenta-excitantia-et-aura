package io.github.gativrek.momenta.pc

import io.github.gativrek.momenta.data.aura.AuraProfile
import io.github.gativrek.momenta.data.aura.AuraStats
import io.github.gativrek.momenta.data.library.Track
import io.github.gativrek.momenta.data.sorting.PlayMatching
import io.github.gativrek.momenta.playback.ShuffleWeights
import io.github.gativrek.momenta.sync.PcAura
import io.github.gativrek.momenta.sync.PcEvent
import io.github.gativrek.momenta.sync.PcSyncFormat
import io.github.gativrek.momenta.sync.PhoneData
import io.github.gativrek.momenta.ui.theme.ThemeSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.util.Properties
import java.util.UUID

data class Aura(
    val profile: AuraProfile,
    val hypeMs: Long,
    /** How often each Moment was heard, phone and PC together, by Moment ID. */
    val momentsHeard: Map<Long, Int>,
)

data class Shown(
    val musicFolder: File? = null,
    val syncFolder: File? = null,
    val library: Library = Library.EMPTY,
    val theme: ThemeSpec = ThemeSpec.Default,
    val aura: Aura? = null,
    /** False until the folders were read once. */
    val ready: Boolean = false,
    /** The last listen couldn't be saved: there's no folder for the phone, or it can't be written to. */
    val listensWaiting: Boolean = false,
)

/** Everything behind the window: the folders, what's in them, the player and the listen log. */
class MomentaPc(
    private val home: File,
    decoder: Decoder,
    output: AudioOutput,
) : AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val changed = Channel<Unit>(Channel.CONFLATED)
    private val settingsFile = File(home, "settings.properties")
    private val settings =
        Properties().apply {
            home.mkdirs()
            if (settingsFile.isFile) settingsFile.inputStream().use(::load)
        }

    private val _shown = MutableStateFlow(Shown())
    val shown: StateFlow<Shown> = _shown.asStateFlow()

    private val log = ListenLog({ shown.value.syncFolder }, pc = ownName())

    @Volatile private var phone: PhoneData? = null

    @Volatile private var lookEvery = LOOK_EVERY_MS

    @Volatile private var lastPlayed: Map<Pair<String, String>, Long> = emptyMap()

    val player =
        Player(
            decoder,
            output,
            fileOf = {
                shown.value.library
                    .file(it)
                    ?.takeIf(File::isFile)
            },
            momentsOf = {
                shown.value.library.moments[it.id]
                    .orEmpty()
            },
            weightOf = {
                ShuffleWeights.weight(lastPlayed[it.folderPath to it.displayName], System.currentTimeMillis())
            },
            onHeard = ::save,
        )

    init {
        _shown.value =
            Shown(
                musicFolder = settings.getProperty(MUSIC)?.let(::File),
                syncFolder = settings.getProperty(SYNC)?.let(::File),
            )
        player.setVolume(settings.getProperty(VOLUME)?.toFloatOrNull() ?: 1f)
        player.setShuffle(settings.getProperty(SHUFFLE) == "true")
        player.setRepeat(Repeat.entries.firstOrNull { it.name == settings.getProperty(REPEAT) } ?: Repeat.Off)
        scope.launch { watch() }
    }

    /** Without a window, nobody is waiting to see what the phone sent. */
    fun windowOpen(open: Boolean) {
        lookEvery = if (open) LOOK_EVERY_MS else LOOK_EVERY_HIDDEN_MS
        if (open) changed.trySend(Unit)
    }

    fun useMusicFolder(folder: File) = use(MUSIC, folder) { it.copy(musicFolder = folder) }

    fun useSyncFolder(folder: File) = use(SYNC, folder) { it.copy(syncFolder = folder) }

    private fun use(
        key: String,
        folder: File,
        change: (Shown) -> Shown,
    ) {
        settings.setProperty(key, folder.path)
        saveSettings()
        update(change)
        changed.trySend(Unit)
    }

    /** Looks at the folders every few seconds: a sync tool changes them whenever it likes. */
    private suspend fun watch() {
        var phone: PhoneData? = null
        var phoneStamp: Any? = null
        var files: Map<String, File>? = null
        var phoneChanged: Boolean
        var day: LocalDate? = null
        while (true) {
            try {
                val now = shown.value
                val phoneFile = now.syncFolder?.let { File(it, PcSyncFormat.PHONE_FILE) }?.takeIf { it.isFile }
                val stamp = phoneFile?.let { Triple(it.path, it.lastModified(), it.length()) }
                phoneChanged = false
                if (stamp != phoneStamp) {
                    val read = phoneFile?.let { PcSyncFormat.decodePhone(it.readText()) }
                    // Cut off or gone for a moment: go on with what we had.
                    if (read != null) {
                        phoneChanged = true
                        phone = read
                    }
                    phoneStamp = stamp
                }
                val found =
                    now.musicFolder
                        ?.takeIf { it.isDirectory }
                        ?.let(Library::scan)
                        .orEmpty()
                val filesChanged = found != files
                files = found
                if (phoneChanged || filesChanged) {
                    val library = Library.of(phone, found)
                    val theme = ThemeSpec.decode(phone?.theme) ?: ThemeSpec.Default
                    update { it.copy(library = library, theme = theme) }
                }
                val caughtUp = log.retry()
                if (phoneChanged || filesChanged || day != LocalDate.now() || !shown.value.ready) {
                    day = LocalDate.now()
                    this.phone = phone
                    refreshAura()
                }
                update { it.copy(ready = true, listensWaiting = !caughtUp) }
            } catch (e: IOException) {
                System.err.println("Couldn't read the folders: $e")
            }
            withTimeoutOrNull(lookEvery) { changed.receive() }
        }
    }

    private fun save(event: PcEvent) {
        // Written here and now, so closing the window can't lose it; the sums can follow.
        val saved = log.add(event)
        scope.launch {
            refreshAura()
            update { it.copy(listensWaiting = !saved) }
        }
    }

    @Synchronized
    private fun refreshAura() {
        val library = shown.value.library
        val data =
            phone ?: PhoneData(
                writtenAt = 0,
                tracks = library.tracks,
                songs = emptyList(),
                plays = emptyList(),
                moments = emptyList(),
                applied = emptyList(),
            )
        val waiting = PcAura.waiting(data, log.all())
        val profile =
            AuraStats.profile(PcAura.listens(data, waiting), System.currentTimeMillis(), ZoneId.systemDefault())
        val moments = PcAura.moments(data, waiting)
        lastPlayed = lastPlayed(data, waiting)
        update {
            it.copy(
                aura =
                    Aura(
                        profile,
                        AuraStats.hypeMs(moments.map { moment -> moment.toEntity() }),
                        moments.associate { moment -> moment.id to moment.heardCount },
                    ),
            )
        }
    }

    /** When each file was last heard, skips left out, for the shuffle. */
    private fun lastPlayed(
        data: PhoneData,
        waiting: List<PcEvent>,
    ): Map<Pair<String, String>, Long> {
        val songs = data.songs.associateBy { it.id }
        val heard = mutableMapOf<Pair<String, String>, Long>()

        fun add(
            key: Pair<String, String>,
            at: Long,
        ) = heard.merge(key, at, ::maxOf)
        data.plays
            .filter { it.completed || it.listenedMs >= PlayMatching.COUNTED_MS }
            .forEach { play -> songs[play.song]?.let { add(it.path to it.file, play.startedAt) } }
        waiting
            .filterIsInstance<PcEvent.Play>()
            .filter { it.completed || it.listenedMs >= PlayMatching.COUNTED_MS }
            .forEach { add(it.path to it.file, it.startedAt) }
        return heard
    }

    fun play(saved: SavedMoment) = player.play(listOf(saved.track), fromMs = saved.moment.runUpStartMs)

    fun play(
        tracks: List<Track>,
        track: Track,
    ) = player.play(tracks, tracks.indexOf(track).coerceAtLeast(0))

    @Synchronized
    private fun update(change: (Shown) -> Shown) {
        _shown.value = change(_shown.value)
    }

    /** Made up on the first start and kept: two PCs that share a folder must not write to one file. */
    private fun ownName(): String =
        settings.getProperty(PC) ?: UUID.randomUUID().toString().take(8).also {
            settings.setProperty(PC, it)
            saveSettings()
        }

    private fun saveSettings() {
        try {
            settingsFile.outputStream().use { settings.store(it, null) }
        } catch (e: IOException) {
            System.err.println("Couldn't save the settings: $e")
        }
    }

    /** Counts the song that was playing and writes everything down. */
    override fun close() {
        val state = player.state.value
        settings.setProperty(VOLUME, state.volume.toString())
        settings.setProperty(SHUFFLE, state.shuffle.toString())
        settings.setProperty(REPEAT, state.repeat.name)
        saveSettings()
        player.close()
        scope.cancel()
    }

    private companion object {
        const val LOOK_EVERY_MS = 10_000L
        const val LOOK_EVERY_HIDDEN_MS = 60_000L
        const val MUSIC = "music"
        const val SYNC = "sync"
        const val PC = "pc"
        const val VOLUME = "volume"
        const val SHUFFLE = "shuffle"
        const val REPEAT = "repeat"
    }
}
