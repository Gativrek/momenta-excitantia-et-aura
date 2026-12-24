package io.github.gativrek.momenta.data.sync

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import io.github.gativrek.momenta.data.listening.PlayEntity
import io.github.gativrek.momenta.sync.PcEvent
import kotlinx.coroutines.flow.Flow

/** An event from the PC that is already in the history. Kept for good: it is what stops it counting twice. */
@Entity(tableName = "pc_events")
data class PcEventEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "applied_at") val appliedAt: Long,
)

@Dao
interface PcEventsDao {
    @Query("SELECT id FROM pc_events")
    suspend fun ids(): List<String>

    /** -1 if this event was applied before. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun remember(event: PcEventEntity): Long

    @Insert
    suspend fun insertPlay(play: PlayEntity)

    @Query(
        """
        UPDATE moments SET heard_count = heard_count + 1
        WHERE id = (SELECT id FROM moments WHERE song_id = :songId AND start_ms = :startMs AND end_ms = :endMs LIMIT 1)
        """,
    )
    suspend fun countMoment(
        songId: Long,
        startMs: Long,
        endMs: Long,
    )

    /**
     * Adds [event] to the history of the song row [songId] and remembers it, both or neither.
     * Does nothing the second time. A Moment that was since deleted or moved counts nowhere.
     */
    @Transaction
    suspend fun apply(
        event: PcEvent,
        songId: Long,
        now: Long,
    ): Boolean {
        if (remember(PcEventEntity(event.id, now)) == -1L) return false
        when (event) {
            is PcEvent.Play ->
                insertPlay(
                    PlayEntity(
                        songId = songId,
                        startedAt = event.startedAt,
                        listenedMs = event.listenedMs,
                        completed = event.completed,
                    ),
                )
            is PcEvent.MomentHeard -> countMoment(songId, event.startMs, event.endMs)
        }
        return true
    }

    /** Emits on every new listen, song row, and Moment or playlist edit, for knowing when to write the phone's file again. */
    @Query(
        """
        SELECT (SELECT COUNT(*) FROM plays) + (SELECT COUNT(*) FROM moments) + (SELECT COUNT(*) FROM songs)
            + (SELECT COUNT(*) FROM playlists) + (SELECT COUNT(*) FROM playlist_entries)
        """,
    )
    fun observeHistory(): Flow<Long>
}
