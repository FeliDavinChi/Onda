package com.lastwave.app.data.local.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.lastwave.app.data.playlist.LIKED_SONGS_MODE
import com.lastwave.app.data.playlist.LIKED_SONGS_TITLE
import com.lastwave.app.data.playlist.mergeLikedSongsRows

/**
 * Port of the original's `lw_playlists` localStorage array (playlist.js's
 * _plSave/_plLoad): one row per saved playlist. [tracksJson] holds the
 * track list serialized as JSON (name/artist/url/image/listeners/playcount/
 * match/album per entry) rather than a normalized child table — this
 * mirrors the original's `{ id, title, subtitle, mode, tracks, date }` shape
 * exactly and keeps read/write a single round trip, same as the original's
 * single localStorage key.
 *
 * [discoverSignature] is only set for mode == "discover" (Save As Playlist's
 * order-preserving track-set signature, used to detect "this exact Discover
 * feed is already saved" — see _discTrackSignature in the original).
 */
@Entity(tableName = "saved_playlists")
data class SavedPlaylistEntity(
    @PrimaryKey val id: Long,
    val title: String,
    val subtitle: String,
    val mode: String,
    val tracksJson: String,
    val createdAtMillis: Long,
    val discoverSignature: String? = null,
    val customCoverUri: String? = null,
    val isPinned: Boolean = false,
)

@Dao
interface SavedPlaylistDao {
    /** Newest-last, matching the original's storage order (it reverses for
     *  display in _plRenderSaved — done in the repository/UI layer instead). */
    @Query("SELECT * FROM saved_playlists ORDER BY createdAtMillis ASC")
    suspend fun getAll(): List<SavedPlaylistEntity>

    @Query("SELECT * FROM saved_playlists WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SavedPlaylistEntity?

    @Query("SELECT * FROM saved_playlists WHERE mode = '$LIKED_SONGS_MODE' ORDER BY createdAtMillis DESC, id DESC")
    suspend fun getLikedSongsRows(): List<SavedPlaylistEntity>

    @Query("SELECT * FROM saved_playlists WHERE title = '$LIKED_SONGS_TITLE' COLLATE NOCASE ORDER BY createdAtMillis DESC, id DESC LIMIT 1")
    suspend fun getLegacyLikedSongs(): SavedPlaylistEntity?

    @Query("SELECT COALESCE(MAX(id), 0) FROM saved_playlists")
    suspend fun highestId(): Long

    @Upsert
    suspend fun upsert(entity: SavedPlaylistEntity)

    @Query("UPDATE saved_playlists SET tracksJson = :tracksJson WHERE id = :id AND tracksJson = :expectedTracksJson")
    suspend fun updateTracksIfUnchanged(id: Long, expectedTracksJson: String, tracksJson: String): Int

    @Upsert
    suspend fun upsertAll(entities: List<SavedPlaylistEntity>)

    @Query("DELETE FROM saved_playlists WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT COUNT(*) FROM saved_playlists")
    suspend fun count(): Int

    @Query("SELECT id FROM saved_playlists WHERE mode NOT IN ('custom', 'liked') AND isPinned = 0 ORDER BY createdAtMillis DESC")
    suspend fun getUnpinnedGeneratedIds(): List<Long>

    /** Keeps pinned/generated playlists plus the newest [max] unpinned ones. */
    @Transaction
    suspend fun trimGeneratedToNewest(max: Int) {
        val ids = getUnpinnedGeneratedIds()
        if (ids.size > max) {
            ids.drop(max).forEach { deleteById(it) }
        }
    }

    @Query("DELETE FROM saved_playlists")
    suspend fun clear()

    @Transaction
    suspend fun ensureLikedSongs(): SavedPlaylistEntity {
        mergePlaylistSnapshot(emptyList())?.let { return it }
        val now = System.currentTimeMillis()
        val legacy = getLegacyLikedSongs()
        val created = SavedPlaylistEntity(
            id = legacy?.id ?: maxOf(now, highestId() + 1),
            title = LIKED_SONGS_TITLE,
            subtitle = "Songs you like in Onda",
            mode = LIKED_SONGS_MODE,
            tracksJson = legacy?.tracksJson ?: "[]",
            createdAtMillis = legacy?.createdAtMillis ?: now,
            customCoverUri = legacy?.customCoverUri,
            isPinned = true,
        )
        upsert(created)
        return created
    }

    @Transaction
    suspend fun mergePlaylistSnapshot(entities: List<SavedPlaylistEntity>): SavedPlaylistEntity? {
        val localLikes = getLikedSongsRows()
        val (importedLikes, otherPlaylists) = entities.partition { it.mode == LIKED_SONGS_MODE }
        val protectedIds = (localLikes + importedLikes).mapTo(mutableSetOf()) { it.id }
        require(otherPlaylists.none { it.id in protectedIds }) { "Conflicting playlist IDs in backup" }
        val liked = mergeLikedSongsRows(localLikes, importedLikes)
        if (otherPlaylists.isNotEmpty()) upsertAll(otherPlaylists)
        if (liked != null) {
            val current = getById(liked.id)
            require(current == null || current.mode == LIKED_SONGS_MODE) { "Conflicting Liked Songs ID in backup" }
            if (liked != current) upsert(liked)
            localLikes.filter { it.id != liked.id }.forEach { deleteById(it.id) }
        }
        return liked
    }

    @Transaction
    suspend fun replaceAll(entities: List<SavedPlaylistEntity>) {
        clear()
        mergePlaylistSnapshot(entities)
    }
}
