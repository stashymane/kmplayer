package dev.stashy.kmplayer.audio.core.track

import dev.stashy.kmplayer.audio.core.data.AudioMimeType
import dev.stashy.kmplayer.audio.core.data.AudioSegment
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.stream.AudioStream
import dev.stashy.kmplayer.audio.core.stream.ByteArrayAudioStream
import dev.stashy.kmplayer.audio.core.stream.readAllBytes
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class SegmentedAudioTrackTest {
    private fun bufferOf(bytes: ByteArray): AudioStream = ByteArrayAudioStream(bytes)

    private fun track(segments: List<ByteArray>, byteRate: Double? = 4.0): SegmentedAudioTrack =
        SegmentedAudioTrack(
            mimeType = AudioMimeType.MP3,
            duration = segments.size.seconds,
            segments = segments.indices.map { AudioSegment(AudioSource.Url("https://example.com/s$it.mp3"), 1.seconds) },
            byteRate = byteRate,
            openSegment = { index -> bufferOf(segments[index]) },
        )

    private val segments = listOf(byteArrayOf(1, 2, 3, 4), byteArrayOf(5, 6, 7, 8))

    @Test
    fun concatenatesAllSegments() = runTest {
        val track = track(segments)
        assertEquals(
            (segments[0] + segments[1]).toList(),
            track.openStream(0).use { it.readAllBytes() }.toList(),
        )
    }

    @Test
    fun mapsOffsetsAcrossSegments() = runTest {
        val track = track(segments)
        assertTrue(track.supportsRanges)
        // byteRate is 4 B/s: offset 6 is 2 bytes into the second segment
        assertEquals(listOf<Byte>(7, 8), track.openStream(6).use { it.readAllBytes() }.toList())
        // offset at an exact segment boundary starts that segment
        assertEquals(segments[1].toList(), track.openStream(4).use { it.readAllBytes() }.toList())
    }

    @Test
    fun withoutByteRateOffsetsAreIgnored() = runTest {
        val track = track(segments, byteRate = null)
        assertFalse(track.supportsRanges)
        assertEquals(
            (segments[0] + segments[1]).toList(),
            track.openStream(6).use { it.readAllBytes() }.toList(),
        )
    }
}
