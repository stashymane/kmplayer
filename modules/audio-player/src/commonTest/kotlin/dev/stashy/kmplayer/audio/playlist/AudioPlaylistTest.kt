package dev.stashy.kmplayer.audio.playlist

import dev.stashy.kmplayer.audio.core.data.AudioSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AudioPlaylistTest {
    private fun url(n: Int) = AudioSource.of("https://example.com/$n.mp3")

    @Test
    fun constructionSelectsFirstTrack() {
        val playlist = AudioPlaylist(listOf(url(1), url(2)))

        assertEquals(listOf(url(1), url(2)), playlist.items.value)
        assertEquals(0, playlist.currentIndex.value)
        assertEquals(url(1), playlist.currentSource.value)
        assertEquals(2, playlist.size.value)
        assertTrue(playlist.hasNext.value)
    }

    @Test
    fun addSelectsFirstTrackWhenEmpty() {
        val playlist = AudioPlaylist()
        assertNull(playlist.currentIndex.value)
        assertNull(playlist.currentSource.value)
        assertEquals(0, playlist.size.value)

        playlist.add(url(1))
        assertEquals(listOf(url(1)), playlist.items.value)
        assertEquals(0, playlist.currentIndex.value)
        assertEquals(url(1), playlist.currentSource.value)
        assertEquals(1, playlist.size.value)
        assertTrue(playlist.hasNext.value.not())

        playlist.add(url(2))
        assertEquals(0, playlist.currentIndex.value) // adding at the end keeps the current track
        assertTrue(playlist.hasNext.value)
    }

    @Test
    fun addBeforeCurrentShiftsIndex() {
        val playlist = AudioPlaylist(listOf(url(1), url(2), url(3)))
        playlist.select(2)

        playlist.add(url(0), index = 0)
        assertEquals(3, playlist.currentIndex.value)
        assertEquals(url(3), playlist.currentSource.value)
        assertEquals(listOf(url(0), url(1), url(2), url(3)), playlist.items.value)
    }

    @Test
    fun addOutOfRangeThrows() {
        val playlist = AudioPlaylist(listOf(url(1)))
        assertFailsWith<IllegalArgumentException> { playlist.add(url(2), index = 5) }
    }

    @Test
    fun removeAtAdjustsIndex() {
        val playlist = AudioPlaylist(listOf(url(1), url(2), url(3)))

        playlist.select(2)
        playlist.removeAt(0) // before current
        assertEquals(1, playlist.currentIndex.value)
        assertEquals(url(3), playlist.currentSource.value)

        playlist.removeAt(1) // the current (last) track
        assertEquals(0, playlist.currentIndex.value)
        assertEquals(listOf(url(2)), playlist.items.value)

        playlist.removeAt(0)
        assertNull(playlist.currentIndex.value)
        assertNull(playlist.currentSource.value)
        assertEquals(0, playlist.size.value)
    }

    @Test
    fun removingCurrentTrackSelectsNextSource() {
        val playlist = AudioPlaylist(listOf(url(1), url(2)))

        playlist.removeAt(0)
        assertEquals(0, playlist.currentIndex.value) // now points at url(2)
        assertEquals(url(2), playlist.currentSource.value)
        assertEquals(1, playlist.size.value)
    }

    @Test
    fun moveKeepsCurrentIndexOnSameTrack() {
        val playlist = AudioPlaylist(listOf(url(1), url(2), url(3)))
        playlist.select(0)

        playlist.move(0, 2)
        assertEquals(listOf(url(2), url(3), url(1)), playlist.items.value)
        assertEquals(2, playlist.currentIndex.value)
        assertEquals(url(1), playlist.currentSource.value)

        playlist.move(2, 0)
        assertEquals(0, playlist.currentIndex.value)
    }

    @Test
    fun clearResetsEverything() {
        val playlist = AudioPlaylist(listOf(url(1), url(2)))
        playlist.clear()
        assertEquals(0, playlist.size.value)
        assertNull(playlist.currentIndex.value)
        assertNull(playlist.currentSource.value)
        assertTrue(playlist.hasNext.value.not())
    }

    @Test
    fun selectUpdatesCurrentSource() {
        val playlist = AudioPlaylist(listOf(url(1), url(2)))
        playlist.select(1)
        assertEquals(1, playlist.currentIndex.value)
        assertEquals(url(2), playlist.currentSource.value)
        assertTrue(playlist.hasNext.value.not())
    }

    @Test
    fun selectOutOfRangeThrows() {
        val playlist = AudioPlaylist(listOf(url(1)))
        assertFailsWith<IllegalArgumentException> { playlist.select(5) }
    }
}
