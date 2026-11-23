package dev.stashy.kmplayer.audio.core

import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.data.HlsMasterPlaylist
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HlsMasterPlaylistTest {
    @Test
    fun parsesVariantsWithBitrates() {
        val text = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=32000,AVERAGE-BANDWIDTH=16000,CODECS="mp4a.40.2,avc1.4d401f"
            low/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=128000
            https://cdn.example.com/high/index.m3u8
            #EXT-X-I-FRAME-STREAM-INF:BANDWIDTH=999
        """.trimIndent()

        val master = HlsMasterPlaylist.parse(text, AudioSource.Url("https://example.com/media/master.m3u8"))

        assertEquals(2, master.variants.size)
        assertEquals("https://example.com/media/low/index.m3u8", master.variants[0].url.value)
        assertEquals(32000L, master.variants[0].bandwidth)
        assertEquals(16000L, master.variants[0].averageBandwidth)
        assertEquals(16000L, master.variants[0].bitrate) // average preferred
        assertEquals(128000L, master.variants[1].bitrate)
        assertEquals(master.variants[0], master.preferred())
    }

    @Test
    fun mediaPlaylistYieldsNoVariants() {
        val master = HlsMasterPlaylist.parse(
            "#EXTM3U\n#EXTINF:1.0,\nseg.mp3\n",
            AudioSource.Url("https://example.com/p.m3u8"),
        )
        assertTrue(master.variants.isEmpty())
    }
}
