package io.github.gativrek.momenta.data.sync

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.gativrek.momenta.data.library.LibraryFoldersStore
import io.github.gativrek.momenta.data.library.LibraryRepository
import io.github.gativrek.momenta.data.playlists.MomentaDatabase
import io.github.gativrek.momenta.data.settings.AppearanceStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How the exchange with the PC is going. */
sealed interface PcSyncState {
    data object Off : PcSyncState

    /** On; [lastSync] is null until the first exchange this session. */
    data class On(
        val lastSync: Long? = null,
    ) : PcSyncState

    /** On, but the folder can't be used: moved, deleted, or the permission is gone. */
    data object Failed : PcSyncState
}

/**
 * Listening on the PC: keeps a folder the user picked up to date and takes in what the PC
 * wrote there. Off until a folder is picked. The app itself sends nothing anywhere: a sync
 * tool of the user's choice carries the folder.
 */
class PcSync(
    private val resolver: ContentResolver,
    private val dataStore: DataStore<Preferences>,
    private val database: MomentaDatabase,
    private val library: LibraryRepository,
    private val folders: LibraryFoldersStore,
    private val appearance: AppearanceStore,
    private val scope: CoroutineScope,
) {
    private val engine by lazy { PcSyncEngine(database) }
    private val opened = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val _state = MutableStateFlow<PcSyncState>(PcSyncState.Off)
    val state: StateFlow<PcSyncState> = _state.asStateFlow()

    private val folder: StateFlow<Uri?> =
        dataStore.data.map { it[FOLDER]?.toUri() }.stateIn(scope, SharingStarted.Eagerly, null)

    /** Exchanges shortly after anything the PC shows changes, and when the app is opened. Call once. */
    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    fun start() {
        scope.launch {
            folder.collectLatest { tree ->
                if (tree == null) {
                    _state.value = PcSyncState.Off
                    return@collectLatest
                }
                _state.value = PcSyncState.On()
                merge(
                    opened,
                    library.tracks.map {},
                    folders.choices.map {},
                    appearance.theme.map {},
                    database.pcEventsDao().observeHistory().map {},
                ).debounce(SETTLE_MS)
                    .collect { exchange(tree) }
            }
        }
    }

    /** The app came to the front: see what the PC left. */
    fun onAppOpened() {
        opened.tryEmit(Unit)
    }

    fun use(tree: Uri) {
        resolver.takePersistableUriPermission(tree, ACCESS)
        val old = folder.value
        if (old != null && old != tree) release(old)
        scope.launch { dataStore.edit { it[FOLDER] = tree.toString() } }
    }

    fun stop() {
        folder.value?.let(::release)
        scope.launch { dataStore.edit { it.remove(FOLDER) } }
    }

    private fun release(tree: Uri) {
        try {
            resolver.releasePersistableUriPermission(tree, ACCESS)
        } catch (e: SecurityException) {
            Log.w(TAG, "The folder permission was already gone", e)
        }
    }

    private suspend fun exchange(tree: Uri) {
        val tracks = library.tracks.first()
        // No audio permission, or storage not mounted yet: don't tell the PC the library is empty.
        if (tracks.isEmpty()) return
        val choices = folders.choices.first()
        val theme = appearance.theme.value?.encode()
        _state.value =
            try {
                val added =
                    withContext(Dispatchers.IO) { engine.sync(PickedFolder(resolver, tree), tracks, choices, theme) }
                if (added > 0) Log.i(TAG, "Took in $added events from the PC")
                PcSyncState.On(System.currentTimeMillis())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Whatever is wrong with the folder, music and history on the phone go on without it.
                Log.w(TAG, "Couldn't exchange with the PC", e)
                PcSyncState.Failed
            }
    }

    private companion object {
        const val TAG = "PcSync"
        const val SETTLE_MS = 3_000L
        const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val FOLDER = stringPreferencesKey("folder")
    }
}
