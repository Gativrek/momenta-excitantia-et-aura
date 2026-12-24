package io.github.gativrek.momenta.data.playlists

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import io.github.gativrek.momenta.data.listening.ListeningDao
import io.github.gativrek.momenta.data.listening.PlayEntity
import io.github.gativrek.momenta.data.listening.SongEntity
import io.github.gativrek.momenta.data.moments.MomentEntity
import io.github.gativrek.momenta.data.moments.MomentsDao
import io.github.gativrek.momenta.data.notes.LinerNoteEntity
import io.github.gativrek.momenta.data.notes.LinerNotesDao
import io.github.gativrek.momenta.data.sync.PcEventEntity
import io.github.gativrek.momenta.data.sync.PcEventsDao

/**
 * The app's only database: playlists, listening history, Moments and liner notes. The library itself is never copied here
 * (MediaStore is the source of truth). Schemas are exported to app/schemas/ so every
 * future version ships with a real migration, never a destructive one.
 */
@Database(
    entities = [
        PlaylistEntity::class,
        PlaylistEntryEntity::class,
        SongEntity::class,
        PlayEntity::class,
        MomentEntity::class,
        LinerNoteEntity::class,
        PcEventEntity::class,
    ],
    version = 7,
    exportSchema = true,
    // New tables and columns only, so Room derives each migration. 2: listening history (songs, plays).
    // 3: moments. 4: liner notes. 5: a clip for each Moment. 6: where the clip plays.
    // 7: events taken in from the PC.
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
    ],
)
abstract class MomentaDatabase : RoomDatabase() {
    abstract fun playlistDao(): PlaylistDao

    abstract fun listeningDao(): ListeningDao

    abstract fun momentsDao(): MomentsDao

    abstract fun linerNotesDao(): LinerNotesDao

    abstract fun pcEventsDao(): PcEventsDao

    companion object {
        fun create(context: Context): MomentaDatabase =
            Room
                .databaseBuilder(context.applicationContext, MomentaDatabase::class.java, "momenta.db")
                .build()
    }
}
