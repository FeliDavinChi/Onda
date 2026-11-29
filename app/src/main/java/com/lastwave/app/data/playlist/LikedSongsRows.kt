package com.lastwave.app.data.playlist

import com.lastwave.app.data.generate.StoredTrack
import com.lastwave.app.data.generate.distinctSongs
import com.lastwave.app.data.generate.toGenerated
import com.lastwave.app.data.generate.toStored
import com.lastwave.app.data.local.db.SavedPlaylistEntity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val likedSongsJson = Json { ignoreUnknownKeys = true }

internal fun mergeLikedSongsRows(
    local: List<SavedPlaylistEntity>,
    incoming: List<SavedPlaylistEntity>,
): SavedPlaylistEntity? {
    val rows = local + incoming.sortedWith(
        compareByDescending<SavedPlaylistEntity> { it.createdAtMillis }.thenByDescending { it.id },
    )
    val canonical = rows.firstOrNull() ?: return null
    if (rows.size == 1) return canonical

    // Fail the transaction if a source is unreadable so its saved songs remain recoverable.
    val tracks = rows.flatMap { likedSongsJson.decodeFromString<List<StoredTrack>>(it.tracksJson) }
        .map { it.toGenerated() }
        .distinctSongs()
        .map { it.toStored() }
    return canonical.copy(
        title = LIKED_SONGS_TITLE,
        tracksJson = likedSongsJson.encodeToString(tracks),
        customCoverUri = rows.firstNotNullOfOrNull { it.customCoverUri },
        isPinned = rows.any { it.isPinned },
    )
}
