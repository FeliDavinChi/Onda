package com.lastwave.app.data.ytmusic

import android.app.Application
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubePlaylistSummary
import com.lastwave.app.data.playlist.LIKED_SONGS_MODE
import com.lastwave.app.data.playlist.LIKED_SONGS_TITLE
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.playlist.SavedPlaylist
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE, application = Application::class)
class LikedSongsMirrorTest {
    private val api = mockk<InnerTubeMusicApi>(relaxed = true)
    private val preferences = mockk<YtMusicPreferences>(relaxed = true)
    private val repository = mockk<PlaylistRepository>()
    private val auth = mockk<YtMusicAuthManager>(relaxed = true)
    private val liked = SavedPlaylist(1, LIKED_SONGS_TITLE, "", LIKED_SONGS_MODE, emptyList(), 1)

    init {
        every { preferences.playlistSyncMutex } returns Mutex()
        every { preferences.syncedPlaylistIds } returns MutableStateFlow(null)
        coEvery { preferences.isSyncActive() } returns true
        every { auth.connection } returns MutableStateFlow(YtConnection(mapOf("test" to "value"), "Test"))
        coEvery { repository.getAll() } returns listOf(liked)
    }

    @Test
    fun unreadableLinkIsKeptWithoutCreatingAReplacement() = runTest {
        val mapping = mapOf(liked.id to YtPlaylistMapping("linked", LIKED_SONGS_TITLE))
        coEvery { preferences.mappings() } returns mapping
        coEvery { api.fetchOwnedPlaylist("linked") } returns null

        YtMusicSyncManager(repository, api, auth, preferences, mockk(relaxed = true), backgroundScope).syncNow()

        coVerify(exactly = 1) { api.fetchOwnedPlaylist("linked") }
        coVerify(exactly = 0) { preferences.setMappings(any()) }
        coVerify(exactly = 0) { api.createRemotePlaylist(any()) }
    }

    @Test
    fun consolidatedLocalIdKeepsTheRemotePlaylistAndDoesNotCreateAnother() = runTest {
        val mapping = mapOf(2L to YtPlaylistMapping("old-link", LIKED_SONGS_TITLE))
        coEvery { preferences.mappings() } returns mapping
        coEvery { api.fetchLibraryPlaylists(requireComplete = true) } returns
            listOf(YouTubePlaylistSummary("old-link", LIKED_SONGS_TITLE))

        YtMusicSyncManager(repository, api, auth, preferences, mockk(relaxed = true), backgroundScope).syncNow()

        coVerify(exactly = 1) { preferences.setMappings(emptyMap()) }
        coVerify(exactly = 0) { api.deleteRemotePlaylist(any()) }
        coVerify(exactly = 0) { api.createRemotePlaylist(any()) }
    }
}
