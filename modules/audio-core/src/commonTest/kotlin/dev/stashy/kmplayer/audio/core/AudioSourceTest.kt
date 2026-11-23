package dev.stashy.kmplayer.audio.core

import dev.stashy.kmplayer.audio.core.data.AudioSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AudioSourceTest {
    @Test
    fun urlReportsScheme() {
        assertEquals("https", AudioSource.Url("https://example.com/a.mp3").scheme)
        assertEquals("file", AudioSource.Url("file:///music/a.mp3").scheme)
        assertEquals("", AudioSource.Url("media/a.mp3").scheme)
    }

    @Test
    fun missingKeyDefaultsToTheFullUrl() {
        val source = AudioSource.of("https://example.com/a.mp3?token=1")
        assertEquals(AudioSource.Key("https://example.com/a.mp3?token=1"), source.key)
        assertEquals(AudioSource.Key("https://example.com/a.mp3"), AudioSource.of("https://example.com/a.mp3").key)
    }

    @Test
    fun userKeyIsRetainedAsIs() {
        val source = AudioSource.of("https://example.com/stream?token=1", "episode-42")
        assertEquals(AudioSource.Key("episode-42"), source.key)
        assertEquals(AudioSource.Url("https://example.com/stream?token=1"), source.url)
    }

    @Test
    fun derivedKeysAreDistinctAndBelongToTheirParent() {
        val parent = AudioSource.Key("episode-42")
        val first = parent.derived("https://example.com/s0.mp3")
        val second = parent.derived("https://example.com/s1.mp3")

        assertNotEquals(first, second)
        assertTrue(first.belongsTo(parent))
        assertTrue(second.belongsTo(parent))
        assertTrue(parent.belongsTo(parent))
    }

    @Test
    fun unrelatedKeysDoNotBelongToEachOther() {
        val parent = AudioSource.Key("episode-4")
        // a shared prefix alone is not enough
        assertFalse(AudioSource.Key("episode-42").belongsTo(parent))
        assertFalse(parent.derived("seg").belongsTo(AudioSource.Key("episode-42")))
        // a key derived from one parent does not belong to another
        assertFalse(parent.derived("seg").belongsTo(AudioSource.Key("episode")))
    }

    @Test
    fun sameUrlAndKeyIsEqual() {
        assertEquals(
            AudioSource.of("https://example.com/a.mp3", "1"),
            AudioSource.of("https://example.com/a.mp3", "1"),
        )
        assertNotEquals(
            AudioSource.of("https://example.com/a", "1"),
            AudioSource.of("https://example.com/a", "2"),
        )
    }
}
