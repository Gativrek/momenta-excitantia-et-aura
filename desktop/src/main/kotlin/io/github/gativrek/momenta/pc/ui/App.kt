package io.github.gativrek.momenta.pc.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.gativrek.momenta.data.library.Album
import io.github.gativrek.momenta.data.library.LibrarySearch
import io.github.gativrek.momenta.data.library.Track
import io.github.gativrek.momenta.pc.Covers
import io.github.gativrek.momenta.pc.Library
import io.github.gativrek.momenta.pc.MomentaPc
import io.github.gativrek.momenta.pc.PlayerState
import io.github.gativrek.momenta.pc.Problem
import io.github.gativrek.momenta.pc.Shown
import io.github.gativrek.momenta.ui.format.formatDuration
import io.github.gativrek.momenta.ui.theme.MomentaLogo
import io.github.gativrek.momenta.ui.theme.MomentaTheme
import io.github.gativrek.momenta.ui.theme.animatedTheme
import io.github.gativrek.momenta.ui.theme.moment
import java.io.File
import javax.swing.JFileChooser
import javax.swing.SwingUtilities

enum class Page(
    val label: String,
    val icon: String,
) {
    Playlists("Playlists", "nav_playlists"),
    Artists("Artists", "nav_artists"),
    Albums("Albums", "nav_albums"),
    Songs("Songs", "nav_songs"),
    Folders("Folders", "nav_folders"),
    Aura("Your Aura", "aura"),
    Moments("Your Moments", "moment"),
    Setup("Folders on this PC", "library_access"),
}

/** An album, artist, playlist or folder that was opened. Found again by [id] when the library changes. */
internal data class Opened(
    val page: Page,
    val id: Any,
)

/** Where in the app one is. Kept outside the window, which goes away while Momenta is in the tray. */
class Place(
    page: Page = Page.Songs,
) {
    var page by mutableStateOf(page)
    internal var opened by mutableStateOf<Opened?>(null)
    var queueShown by mutableStateOf(false)
}

private class Songs(
    val title: String,
    val subtitle: String?,
    val tracks: List<Track>,
)

/**
 * The window: navigation down the left with Aura and Moments below it and the cover
 * in the corner; search on top, the songs below it, and the player along the bottom of those.
 */
@Composable
fun App(
    momenta: MomentaPc,
    covers: Covers?,
    keys: Keys,
    place: Place = remember { Place() },
    startQuery: String = "",
) {
    val shown by momenta.shown.collectAsState()
    val state by momenta.player.state.collectAsState()
    val player = momenta.player
    val theme = animatedTheme(shown.theme, shown.theme)
    var page by place::page
    var opened by place::opened
    var query by remember { mutableStateOf(startQuery) }
    var queueShown by place::queueShown
    var searchBounds by remember { mutableStateOf(Rect.Zero) }
    val searchFocus = remember { FocusRequester() }
    val focus = LocalFocusManager.current

    fun go(
        to: Page,
        open: Opened? = null,
    ) {
        page = to
        opened = open
        query = ""
        focus.clearFocus()
    }

    SideEffect {
        keys.onSearch = { searchFocus.requestFocus() }
        keys.onToggleQueue = { queueShown = !queueShown }
        keys.onBack = {
            when {
                keys.typing || query.isNotEmpty() -> {
                    query = ""
                    focus.clearFocus()
                    true
                }
                opened != null -> {
                    opened = null
                    true
                }
                else -> false
            }
        }
    }

    CompositionLocalProvider(LocalCovers provides covers) {
        MomentaTheme(theme) {
            val glowing = animateFloatAsState(if (state.inMoment) 1f else 0f, tween(GLOW_MS))
            val glow = remember { { glowing.value } }
            Box(
                // A click anywhere else is done with searching: the space bar pauses again.
                Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val at = event.changes.first().position
                            if (event.type == PointerEventType.Press && keys.typing && at !in searchBounds) {
                                focus.clearFocus()
                            }
                        }
                    }
                },
            ) {
                Backdrop(theme, Modifier.fillMaxSize(), glow)
                Row(Modifier.fillMaxSize()) {
                    Sidebar(page, shown, state, onGo = { go(it) })
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Box(Modifier.weight(1f)) {
                        Column {
                            SearchField(query, { query = it }, searchFocus, { keys.typing = it }, { searchBounds = it })
                            Notices(shown, state, onSetup = { go(Page.Setup) }, onClose = player::clearProblem)
                            Row(Modifier.weight(1f)) {
                                Box(Modifier.weight(1f).fillMaxHeight()) {
                                    val setUp = shown.musicFolder != null
                                    when {
                                        !shown.ready -> Unit
                                        page == Page.Setup || !setUp -> Setup(shown, momenta)
                                        query.isNotBlank() ->
                                            Results(query, shown.library, state, momenta) { to, id ->
                                                go(to, Opened(to, id))
                                            }
                                        else ->
                                            Content(page, opened, shown, state, momenta) { id ->
                                                opened = id?.let { Opened(page, it) }
                                            }
                                    }
                                }
                                if (queueShown) Queue(shown.library, state, momenta)
                            }
                            PlayerBar(
                                player,
                                state,
                                state.current?.let { shown.library.moments[it.id] }.orEmpty(),
                                queueShown,
                                onToggleQueue = { queueShown = !queueShown },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Sidebar(
    page: Page,
    shown: Shown,
    state: PlayerState,
    onGo: (Page) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.6f),
        modifier = Modifier.width(236.dp).fillMaxHeight(),
    ) {
        Column {
            Row(
                Modifier.padding(start = 8.dp, end = 8.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MomentaLogo(size = 56.dp)
                Text("Momenta", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { onGo(Page.Setup) }) {
                    Icon(
                        icon(Page.Setup.icon),
                        contentDescription = Page.Setup.label,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            listOf(Page.Playlists, Page.Artists, Page.Albums, Page.Songs, Page.Folders).forEach {
                NavItem(it, it == page, onGo)
            }
            Spacer(Modifier.weight(1f))
            listOf(Page.Aura, Page.Moments).forEach { NavItem(it, it == page, onGo) }
            HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                NowCover(state.current?.let(shown.library::file), 204.dp)
            }
        }
    }
}

@Composable
private fun NavItem(
    page: Page,
    selected: Boolean,
    onGo: (Page) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val color = if (selected) colors.primary else colors.onSurface
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 1.dp)
            .clip(MaterialTheme.shapes.small)
            .clickable { onGo(page) }
            .then(if (selected) Modifier.clip(MaterialTheme.shapes.small) else Modifier)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon(page.icon), contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
        Text(page.label, Modifier.padding(start = 14.dp), color = color, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun SearchField(
    query: String,
    onQuery: (String) -> Unit,
    focus: FocusRequester,
    onFocused: (Boolean) -> Unit,
    onPlaced: (Rect) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
        Surface(
            shape = CircleShape,
            color = colors.surfaceContainerHigh.copy(alpha = 0.85f),
            modifier =
                Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .onGloballyPositioned { onPlaced(it.boundsInRoot()) },
        ) {
            Row(
                Modifier.height(44.dp).padding(start = 20.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text("Search", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                    }
                    BasicTextField(
                        query,
                        onQuery,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                        cursorBrush = SolidColor(colors.primary),
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .focusRequester(focus)
                                .onFocusChanged { onFocused(it.isFocused) },
                    )
                }
                IconButton(onClick = { if (query.isEmpty()) focus.requestFocus() else onQuery("") }) {
                    Icon(
                        icon(if (query.isEmpty()) "search" else "close"),
                        contentDescription = if (query.isEmpty()) "Search" else "Clear the search",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/** What stands in the way, if anything: a song that won't play, or listens the phone can't get. */
@Composable
private fun Notices(
    shown: Shown,
    state: PlayerState,
    onSetup: () -> Unit,
    onClose: () -> Unit,
) {
    val problem = state.problem
    val text =
        when {
            problem is Problem.CantPlay -> "Couldn’t play ${problem.title}."
            problem is Problem.NoSound -> "No sound device. Connect one and press play."
            !shown.ready || shown.musicFolder == null -> return
            shown.syncFolder == null -> "Choose the folder you share with your phone, so listening here counts."
            shown.listensWaiting -> "Listening here can’t be saved: the folder shared with your phone is gone."
            !shown.library.fromPhone ->
                "Nothing from your phone yet. Your listening is kept and will count once it’s there."
            else -> return
        }
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f).padding(vertical = 10.dp), style = MaterialTheme.typography.bodyMedium)
            IconButton(onClick = if (problem != null) onClose else onSetup) {
                Icon(
                    icon(if (problem != null) "close" else "chevron_right"),
                    contentDescription = if (problem != null) "Close" else Page.Setup.label,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun Queue(
    library: Library,
    state: PlayerState,
    momenta: MomentaPc,
) {
    val list = rememberLazyListState((state.position - 1).coerceAtLeast(0))
    Column(Modifier.width(336.dp).fillMaxHeight().padding(end = 12.dp)) {
        Text("Queue", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(12.dp))
        LazyColumn(state = list) {
            itemsIndexed(state.queue, key = { _, item -> item.id }) { index, item ->
                val current = index == state.position
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .clickable { momenta.player.jumpTo(index) }
                        .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(library.file(item.track), 36.dp)
                    val colors = MaterialTheme.colorScheme
                    TwoLines(
                        item.track.title,
                        item.track.artist ?: UNKNOWN_ARTIST,
                        Modifier.weight(1f).padding(horizontal = 12.dp),
                        if (current) colors.primary else colors.onSurface,
                    )
                    if (!current) {
                        IconButton(onClick = { momenta.player.remove(index) }) {
                            Icon(
                                icon("close"),
                                contentDescription = "Remove from the queue",
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Content(
    page: Page,
    opened: Opened?,
    shown: Shown,
    state: PlayerState,
    momenta: MomentaPc,
    onOpen: (Any?) -> Unit,
) {
    val library = shown.library
    if (page == Page.Aura) {
        shown.aura?.let { AuraPage(it) }
        return
    }
    if (library.tracks.isEmpty()) {
        Empty("nav_songs", "No music here yet", "Songs show up as soon as they’re in ${shown.musicFolder}.")
        return
    }
    val open = opened?.takeIf { it.page == page }?.let { songsOf(it, library) }
    if (open != null) {
        // Its own scroll position for each one opened.
        key(opened) { TrackList(open, library, state, momenta, onBack = { onOpen(null) }) }
        return
    }
    when (page) {
        Page.Songs -> {
            val left = if (library.missing > 0) " · ${library.missing} more on your phone" else ""
            TrackList(Songs("Songs", songs(library.tracks.size) + left, library.tracks), library, state, momenta)
        }
        Page.Albums -> AlbumGrid(library.albums, library) { onOpen(it.id) }
        Page.Artists ->
            NameList(
                library.artists,
                name = { it.name ?: UNKNOWN_ARTIST },
                detail = { songs(it.tracks.size) },
                file = { library.file(it.tracks.first()) },
                onOpen = { onOpen(it.id) },
            )
        Page.Folders ->
            NameList(
                library.folders,
                name = { it.first.trimEnd('/').substringAfterLast('/') },
                detail = { songs(it.second.size) },
                file = { library.file(it.second.first()) },
                onOpen = { onOpen(it.first) },
            )
        Page.Playlists ->
            if (library.playlists.isEmpty()) {
                Empty("nav_playlists", "No playlists yet", "The playlists on your phone show up here.")
            } else {
                NameList(
                    library.playlists,
                    name = { it.name },
                    detail = { songs(it.tracks.size) },
                    file = { list -> list.tracks.firstOrNull()?.let(library::file) },
                    onOpen = { onOpen(it.id) },
                )
            }
        Page.Moments -> MomentList(shown, momenta)
        Page.Aura, Page.Setup -> Unit
    }
}

private fun songsOf(
    opened: Opened,
    library: Library,
): Songs? =
    when (opened.page) {
        Page.Albums ->
            library.albums.firstOrNull { it.id == opened.id }?.let {
                Songs(it.title ?: "Unknown album", albumArtist(it), it.tracks)
            }
        Page.Artists ->
            library.artists.firstOrNull { it.id == opened.id }?.let {
                Songs(it.name ?: UNKNOWN_ARTIST, songs(it.tracks.size), it.tracks)
            }
        Page.Playlists ->
            library.playlists.firstOrNull { it.id == opened.id }?.let {
                Songs(
                    it.name,
                    songs(it.tracks.size),
                    it.tracks,
                )
            }
        Page.Folders ->
            library.folders.firstOrNull { it.first == opened.id }?.let { (path, tracks) ->
                Songs(path.trimEnd('/').substringAfterLast('/'), path, tracks)
            }
        else -> null
    }

private fun albumArtist(album: Album) = album.artist ?: if (album.isVarious) "Various artists" else UNKNOWN_ARTIST

@Composable
private fun TrackList(
    songs: Songs,
    library: Library,
    state: PlayerState,
    momenta: MomentaPc,
    onBack: (() -> Unit)? = null,
) {
    val player = momenta.player
    val actions = remember(player) { TrackActions(player::playNext, player::addToQueue) }
    LazyColumn(contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 16.dp)) {
        item {
            Row(
                Modifier.padding(start = 12.dp, bottom = 12.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack != null) {
                    IconButton(onClick = onBack) {
                        Icon(icon("back"), contentDescription = "Back", modifier = Modifier.size(24.dp))
                    }
                }
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        songs.title,
                        style = MaterialTheme.typography.headlineMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    songs.subtitle?.let { Quiet(it) }
                }
                Button(onClick = { player.play(songs.tracks, shuffle = false) }, enabled = songs.tracks.isNotEmpty()) {
                    Text("Play all")
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = { player.play(songs.tracks, songs.tracks.indices.random(), shuffle = true) },
                    enabled = songs.tracks.isNotEmpty(),
                ) { Text("Shuffle") }
            }
        }
        itemsIndexed(songs.tracks) { index, track ->
            TrackRow(track, library.file(track), track.id == state.current?.id, actions) {
                player.play(songs.tracks, index)
            }
        }
    }
}

@Composable
private fun AlbumGrid(
    albums: List<Album>,
    library: Library,
    onOpen: (Album) -> Unit,
) {
    LazyVerticalGrid(
        GridCells.Adaptive(148.dp),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
    ) {
        items(albums, key = { it.id }) { album ->
            Column(
                Modifier
                    .clip(MaterialTheme.shapes.medium)
                    .clickable { onOpen(album) }
                    .padding(8.dp),
            ) {
                Artwork(library.file(album.coverTrack), 132.dp, large = true)
                TwoLines(album.title ?: "Unknown album", albumArtist(album), Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun <T> NameList(
    entries: List<T>,
    name: (T) -> String,
    detail: (T) -> String,
    file: (T) -> File?,
    onOpen: (T) -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 16.dp)) {
        items(entries) { entry -> NameRow(name(entry), detail(entry), file(entry)) { onOpen(entry) } }
    }
}

@Composable
private fun NameRow(
    name: String,
    detail: String,
    file: File?,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(file, 48.dp)
        TwoLines(name, detail, Modifier.padding(horizontal = 16.dp))
    }
}

@Composable
private fun MomentList(
    shown: Shown,
    momenta: MomentaPc,
) {
    val saved = shown.library.savedMoments
    if (saved.isEmpty()) {
        Empty("moment", "No Moments yet", "The Moments you save on your phone show up here.")
        return
    }
    LazyColumn(contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 16.dp)) {
        items(saved, key = { it.moment.id }) { entry ->
            val named = !entry.moment.name.isNullOrBlank()
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .clickable { momenta.play(entry) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(shown.library.file(entry.track), 48.dp)
                TwoLines(
                    if (named) entry.moment.name.orEmpty() else entry.track.title,
                    if (named) entry.track.title else entry.track.artist ?: UNKNOWN_ARTIST,
                    Modifier.weight(1f).padding(horizontal = 16.dp),
                )
                Column(horizontalAlignment = Alignment.End) {
                    Quiet(formatDuration(entry.moment.startMs), color = MaterialTheme.colorScheme.moment)
                    val heard = shown.aura?.momentsHeard?.get(entry.moment.id) ?: 0
                    if (heard > 0) Quiet("heard $heard×")
                }
            }
        }
    }
}

@Composable
private fun Results(
    query: String,
    library: Library,
    state: PlayerState,
    momenta: MomentaPc,
    onOpen: (Page, Any) -> Unit,
) {
    val found =
        remember(query, library) { LibrarySearch.search(query, library.tracks, library.albums, library.artists) }
    if (found.isEmpty) {
        Empty("search", "Nothing found", "No song, album or artist matches “$query”.")
        return
    }
    val player = momenta.player
    val actions = remember(player) { TrackActions(player::playNext, player::addToQueue) }
    LazyColumn(contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 16.dp)) {
        if (found.tracks.isNotEmpty()) item { Section("Songs") }
        itemsIndexed(found.tracks) { index, track ->
            TrackRow(track, library.file(track), track.id == state.current?.id, actions) {
                player.play(found.tracks, index)
            }
        }
        if (found.albums.isNotEmpty()) item { Section("Albums") }
        items(found.albums) { album ->
            NameRow(album.title ?: "Unknown album", albumArtist(album), library.file(album.coverTrack)) {
                onOpen(Page.Albums, album.id)
            }
        }
        if (found.artists.isNotEmpty()) item { Section("Artists") }
        items(found.artists) { artist ->
            NameRow(artist.name ?: UNKNOWN_ARTIST, songs(artist.tracks.size), library.file(artist.tracks.first())) {
                onOpen(Page.Artists, artist.id)
            }
        }
    }
}

@Composable
private fun Setup(
    shown: Shown,
    momenta: MomentaPc,
) {
    Column(Modifier.padding(horizontal = 24.dp)) {
        Text("Folders on this PC", style = MaterialTheme.typography.headlineMedium)
        FolderChoice(
            "Music",
            "The copy of your phone’s music folder that your sync tool keeps here.",
            shown.musicFolder,
            momenta::useMusicFolder,
        )
        FolderChoice(
            "Shared with your phone",
            "The folder you picked on your phone under Your Aura, Listening on your PC. Your library, theme and " +
                "Aura come from it, and your listening here goes back through it.",
            shown.syncFolder,
            momenta::useSyncFolder,
        )
    }
}

@Composable
private fun FolderChoice(
    title: String,
    body: String,
    folder: File?,
    onChoose: (File) -> Unit,
) {
    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 28.dp))
    Text(
        body,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { choose(folder, onChoose) }) { Text(if (folder == null) "Choose" else "Change") }
        folder?.let { Quiet(it.path, Modifier.padding(start = 12.dp)) }
    }
}

private fun choose(
    from: File?,
    onChoose: (File) -> Unit,
) = SwingUtilities.invokeLater {
    val chooser = JFileChooser(from).apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY }
    if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) onChoose(chooser.selectedFile)
}

private const val GLOW_MS = 500
