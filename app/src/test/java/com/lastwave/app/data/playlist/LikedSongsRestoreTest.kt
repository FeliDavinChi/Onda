package com.lastwave.app.data.playlist

import android.app.Application
import androidx.room.Room
import com.lastwave.app.data.generate.StoredTrack
import com.lastwave.app.data.local.db.AppDatabase
import com.lastwave.app.data.local.db.SavedPlaylistEntity
import com.lastwave.app.util.FileExportHelper
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE, application = Application::class)
class LikedSongsRestoreTest {
    private val database = Room.inMemoryDatabaseBuilder(
        RuntimeEnvironment.getApplication(), AppDatabase::class.java,
    ).build()
    private val dao = database.savedPlaylistDao()
    private val files = mockk<FileExportHelper>()
    private val mirror = PlaylistPublicMirror(dao, files)

    @After
    fun close() = database.close()

    @Test
    fun importingAnotherInstallMergesTracksWithoutChangingTheLocalId() = runBlocking {
        val custom = row(2, "custom", "Custom song")
        dao.upsertAll(listOf(row(1, LIKED_SONGS_MODE, "Local song"), custom))
        coEvery { files.writePublicPlaylistMirror(any()) } returns Result.success(Unit)
        val imported = snapshot(
            entry(1, "Older copy"),
            entry(99, "Local song", "Imported song"),
        )

        repeat(2) { assertTrue(mirror.importAndMerge(imported).isSuccess) }

        assertEquals(custom, dao.getById(2))
        assertLikedSongs(1, "Local song", "Imported song", "Older copy")
    }

    @Test
    fun delayedRecoveryMergesWithThePlaylistCreatedWhileReading() = runBlocking {
        val reading = CompletableDeferred<Unit>()
        val completeRead = CompletableDeferred<Unit>()
        coEvery { files.readPublicPlaylistMirror() } coAnswers {
            reading.complete(Unit)
            completeRead.await()
            Result.success(snapshot(entry(99, "Recovered song")))
        }
        coEvery { files.readPublicPlaylistRecovery() } returns Result.success(null)

        val restore = async { mirror.restoreIfDatabaseEmpty() }
        reading.await()
        dao.upsert(row(1, LIKED_SONGS_MODE, "New like"))
        completeRead.complete(Unit)
        assertEquals(1, restore.await())

        assertLikedSongs(1, "New like", "Recovered song")
    }

    @Test
    fun aBackupWithDuplicatesKeepsTheNewestIdAndTracksFromEachCopy() = runBlocking {
        dao.replaceAll(listOf(
            row(1, LIKED_SONGS_MODE, "Older song"),
            row(5, LIKED_SONGS_MODE, "Recent song"),
        ))

        assertLikedSongs(5, "Recent song", "Older song")
    }

    private suspend fun assertLikedSongs(id: Long, vararg titles: String) {
        val liked = dao.getAll().single { it.mode == LIKED_SONGS_MODE }
        assertEquals(id, liked.id)
        assertEquals(titles.toList(), Json.decodeFromString<List<StoredTrack>>(liked.tracksJson).map { it.name })
    }

    private fun song(title: String) = StoredTrack(name = title, artist = "Artist")

    private fun row(id: Long, mode: String, song: String) = SavedPlaylistEntity(
        id, LIKED_SONGS_TITLE, "Test playlist", mode, Json.encodeToString(listOf(song(song))), id,
    )

    private fun entry(id: Long, vararg songs: String) = PlaylistMirrorEntry(
        id, LIKED_SONGS_TITLE, "Test playlist", LIKED_SONGS_MODE, songs.map(::song), id,
    )

    private fun snapshot(vararg entries: PlaylistMirrorEntry) = Json.encodeToString(
        PlaylistMirrorFile(updatedAtMillis = 1, playlists = entries.toList()),
    )
}
