package dev.stashy.kmplayer.audio.core

import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.data.HlsPlaylist
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class HlsPlaylistTest {
    private val baseUrl = AudioSource.Url("https://example.com/media/playlist.m3u8")

    @Test
    fun parsesMediaPlaylistResolvingRelativeUris() {
        val text = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:10
            #EXTINF:9.98,
            seg0.mp3
            #EXTINF:10.0,
            https://cdn.example.com/x/seg1.mp3
            #EXT-X-ENDLIST
        """.trimIndent()

        val playlist = HlsPlaylist.parse(text, baseUrl)

        assertEquals(2, playlist.segments.size)
        assertEquals("https://example.com/media/seg0.mp3", playlist.segments[0].url.value)
        assertEquals(9.98.seconds, playlist.segments[0].duration)
        assertEquals("https://cdn.example.com/x/seg1.mp3", playlist.segments[1].url.value)
        assertEquals(10.seconds, playlist.segments[1].duration)
        assertEquals(19.98.seconds, playlist.duration)
    }

    @Test
    fun absolutePathsResolveAgainstTheOrigin() {
        val playlist = HlsPlaylist.parse(
            "#EXTM3U\n#EXTINF:1.0,\n/other/seg.mp3\n",
            AudioSource.Url("https://example.com:8443/media/playlist.m3u8"),
        )
        assertEquals("https://example.com:8443/other/seg.mp3", playlist.segments.single().url.value)
    }

    @Test
    fun `relative entries resolve against local manifest paths`() {
        val playlist = HlsPlaylist.parse(
            "#EXTM3U\n#EXTINF:1.0,\nseg.mp3\n",
            AudioSource.Url("segments/playlist.m3u8"),
        )

        assertEquals("segments/seg.mp3", playlist.segments.single().url.value)
    }

    @Test
    fun ignoresEntriesWithoutExtinfAndUnknownTags() {
        val text = """
            #EXTM3U
            #EXT-X-DISCONTINUITY
            stray.mp3
            #EXT-X-PROGRAM-DATE-TIME:2026-01-01T00:00:00Z
            #EXTINF:4.2,
            seg.mp3
        """.trimIndent()

        val playlist = HlsPlaylist.parse(text, baseUrl)

        assertEquals(1, playlist.segments.size)
        assertEquals("https://example.com/media/seg.mp3", playlist.segments.single().url.value)
        assertEquals(4.2.seconds, playlist.segments.single().duration)
    }

    @Test
    fun emptyPlaylistYieldsNoSegments() {
        assertTrue(HlsPlaylist.parse("#EXTM3U\n#EXT-X-ENDLIST\n", baseUrl).segments.isEmpty())
    }

    @Test
    fun detectsManifestUris() {
        assertTrue(HlsPlaylist.isManifestUrl(AudioSource.Url("https://example.com/a.m3u8?token=1")))
        assertTrue(HlsPlaylist.isManifestUrl(AudioSource.Url("local.M3U8")))
        assertFalse(HlsPlaylist.isManifestUrl(AudioSource.Url("https://example.com/a.mp3")))
    }

    @Test
    fun serializesBackToMediaPlaylist() {
        val playlist = HlsPlaylist.parse(
            """
                #EXTM3U
                #EXTINF:59.988,
                seg0.mp3
                #EXTINF:14.712,
                seg1.mp3
            """.trimIndent(),
            baseUrl,
        )

        val text = playlist.toText()
        assertTrue(text.startsWith("#EXTM3U\n"))
        assertTrue(text.contains("#EXT-X-TARGETDURATION:60\n"))
        assertTrue(text.contains("#EXTINF:59.988,\nhttps://example.com/media/seg0.mp3\n"))
        assertTrue(text.endsWith("#EXT-X-ENDLIST\n"))

        // parses back to exactly the same segments
        assertEquals(playlist.segments, HlsPlaylist.parse(text, baseUrl).segments)
    }
}
