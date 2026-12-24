package io.github.gativrek.momenta.pc.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.gativrek.momenta.data.aura.AuraRank
import io.github.gativrek.momenta.data.aura.AuraRanks
import io.github.gativrek.momenta.data.aura.MonthRank
import io.github.gativrek.momenta.pc.Aura
import io.github.gativrek.momenta.ui.theme.moment
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

private val EMBLEMS =
    listOf("static", "spark", "glow", "resonance", "main_character", "overdrive", "overflow", "aura_farmer")
private val NAMES =
    listOf(
        "Static",
        "Spark",
        "Glow",
        "Resonance",
        "Main Character",
        "Overdrive",
        "Aura Overflow",
        "The Aura Farmer",
    )

private fun rankName(
    rank: AuraRank,
    larry: Boolean = false,
) = if (larry) "Larper Larry" else NAMES[rank.tier]

@Composable
private fun rankColor(
    rank: AuraRank,
    larry: Boolean = false,
) = when {
    larry -> MaterialTheme.colorScheme.error
    rank.isTop -> MaterialTheme.colorScheme.moment
    else -> MaterialTheme.colorScheme.primary
}

private fun monthName(month: YearMonth) = month.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.ENGLISH)

/** The phone's Aura page: its history and what was heard here, together. */
@Composable
fun AuraPage(aura: Aura) {
    val profile = aura.profile
    if (profile.isEmpty) {
        Empty("aura", "Your Aura is still blank", "Play some music. What you listen to, and how, shows up here.")
        return
    }
    LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
        item { Hero(profile.thisMonth) }
        item {
            Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile(formatSpan(profile.totalListenedMs), "listening", Modifier.weight(1f))
                Tile(formatSpan(aura.hypeMs), "in hype", Modifier.weight(1f), MaterialTheme.colorScheme.moment)
                val label = if (profile.songsHeard == 1) "song heard" else "songs heard"
                Tile(profile.songsHeard.toString(), label, Modifier.weight(1f))
            }
        }
        ladder(profile.thisMonth)
        if (profile.pastMonths.isNotEmpty()) {
            item { Section("Past months") }
            items(profile.pastMonths) { month ->
                val name = "${monthName(month.month)} ${month.month.year}"
                Line(
                    title = rankName(month.rank, month.larry),
                    subtitle = month.era?.let { "$name · the ${it.name} era" } ?: name,
                    value = formatSpan(month.listenedMs),
                ) { Emblem(month.rank, 28.dp, month.larry, glow = false) }
            }
        }
        if (profile.topSongs.isNotEmpty()) item { Section("Most played") }
        itemsIndexed(profile.topSongs) { index, song ->
            Line(song.title, song.artist ?: UNKNOWN_ARTIST, formatSpan(song.listenedMs)) { Place(index + 1) }
        }
        if (profile.topArtists.isNotEmpty()) item { Section("Top artists") }
        itemsIndexed(profile.topArtists) { index, artist ->
            Line(artist.name, null, formatSpan(artist.listenedMs)) { Place(index + 1) }
        }
        if (profile.onThisDay.isNotEmpty()) item { Section("On this day") }
        items(profile.onThisDay.flatMap { day -> day.songs.map { day.yearsAgo to it } }) { (years, song) ->
            Line(song.title, if (years == 1) "1 year ago" else "$years years ago", formatSpan(song.listenedMs)) {}
        }
    }
}

@Composable
private fun Hero(month: MonthRank) {
    val rank = month.rank
    val next = AuraRanks.next(rank)
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Your Aura in ${monthName(month.month)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    rankName(rank, month.larry),
                    style = MaterialTheme.typography.displaySmall,
                    color = rankColor(rank, month.larry),
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(
                    "${formatSpan(month.listenedMs)} listened this month",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Emblem(rank, 112.dp, month.larry)
        }
        if (month.larry) {
            Text(
                "Static for over a week, so you’re Larry now. One hour this month gets you out.",
                style = MaterialTheme.typography.bodyMedium,
                color = rankColor(rank, larry = true),
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        LinearProgressIndicator(
            progress = { AuraRanks.progress(month.listenedMs, rank) },
            color = rankColor(next ?: rank),
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
            drawStopIndicator = {},
        )
        if (next != null) {
            // Rounded up to the minute, so "x more" really is enough.
            val left = formatSpan((next.minMs - month.listenedMs + 59_999) / 60_000 * 60_000)
            Text("$left more for ${rankName(next)}", style = MaterialTheme.typography.bodyMedium)
        } else {
            Text("Top of the ladder. It’s yours until the 1st.", style = MaterialTheme.typography.bodyMedium)
            Text(
                "Watch out for Larper Larry.",
                style = MaterialTheme.typography.bodySmall,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (rank.tier > 0) {
            val days = month.month.lengthOfMonth() - LocalDate.now().dayOfMonth + 1
            Text(
                if (days == 1) "Back to Static tomorrow" else "Back to Static in $days days",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

private fun LazyListScope.ladder(month: MonthRank) {
    item { Section("The ladder") }
    items(AuraRanks.LADDER.reversed()) { rank ->
        val here = rank == month.rank
        val larry = here && month.larry
        val reached = rank.tier <= month.rank.tier
        val value = if (rank.minMinutes == 0L) "Where every month starts" else "${rank.minMinutes / 60} h a month"
        Line(
            title = rankName(rank, larry),
            subtitle = if (here) "You’re here" else null,
            value = value,
            titleColor =
                when {
                    here -> rankColor(rank, larry)
                    reached -> MaterialTheme.colorScheme.onSurface
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
        ) {
            Emblem(
                rank,
                28.dp,
                larry,
                glow = false,
                tint = if (reached) null else MaterialTheme.colorScheme.outlineVariant,
            )
        }
    }
}

@Composable
private fun Tile(
    value: String,
    label: String,
    modifier: Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    Surface(
        modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.7f),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, color = color, maxLines = 1)
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Place(place: Int) =
    Text(
        place.toString(),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.width(28.dp),
    )

@Composable
private fun Line(
    title: String,
    subtitle: String?,
    value: String,
    titleColor: Color = Color.Unspecified,
    lead: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        lead()
        TwoLines(title, subtitle, Modifier.weight(1f).padding(horizontal = 16.dp), titleColor)
        Quiet(value)
    }
}

/** A rank's emblem, with rings behind it that grow with the rank. */
@Composable
private fun Emblem(
    rank: AuraRank,
    size: Dp,
    larry: Boolean = false,
    glow: Boolean = true,
    tint: Color? = null,
) {
    val color = tint ?: rankColor(rank, larry)
    val rings = if (glow && !larry) rank.tier else 0
    Box(
        Modifier.size(size).drawBehind {
            for (i in 0 until rings) {
                val radius = this.size.minDimension / 2 * (1f - i / AuraRanks.LADDER.size.toFloat() * 0.8f)
                drawCircle(color.copy(alpha = 0.06f), radius)
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon("rank_" + if (larry) "larper_larry" else EMBLEMS[rank.tier]),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(if (glow) size * 0.6f else size),
        )
    }
}

/** "45 s", "18 min", "3 h 12 min". */
private fun formatSpan(ms: Long): String {
    val minutes = ms / 60_000
    return when {
        ms <= 0 -> "0 min"
        minutes == 0L -> "${ms / 1_000} s"
        minutes < 60 -> "$minutes min"
        minutes % 60 == 0L -> "${minutes / 60} h"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }
}
