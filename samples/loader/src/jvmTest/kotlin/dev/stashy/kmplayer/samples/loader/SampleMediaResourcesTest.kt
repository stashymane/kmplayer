package dev.stashy.kmplayer.samples.loader

import dev.stashy.kmplayer.audio.core.data.AudioMimeType
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.stream.readAllBytes
import dev.stashy.kmplayer.audio.core.track.SegmentedAudioTrack
import dev.stashy.kmplayer.audio.core.track.StreamingAudioTrack
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Verifies the bundled Compose resources are packaged, streamed and seekable on the JVM. */
class SampleMediaResourcesTest {
    private val loader = sampleResourceLoader()

    @Test
    fun fullTrackStreamsFromResources() = runTest {
        val track = assertIs<StreamingAudioTrack>(loader.load(AudioSource.of(SampleSources.FULL_TRACK)))
        assertEquals(AudioMimeType.MP3, track.mimeType)
        val length = track.contentLength
        assertTrue(length != null && length > 0)

        val bytes = track.openStream(0).use { it.readAllBytes() }
        assertEquals(length, bytes.size.toLong())

        val offset = length / 2
        val tail = track.openStream(offset).use { it.readAllBytes() }
        assertTrue(tail.contentEquals(bytes.copyOfRange(offset.toInt(), bytes.size)))
    }

    @Test
    fun segmentedTrackStreamsAllSegmentsFromResources() = runTest {
        val track = assertIs<SegmentedAudioTrack>(loader.load(AudioSource.of(SampleSources.PLAYLIST)))
        assertEquals(26, track.segments.size)
        assertTrue(track.supportsRanges)

        val expectedLength = track.segments.sumOf { segment ->
            loader.metadata(AudioSource.of(segment.url.value)).contentLength
                ?: error("Missing length for ${segment.url.value}")
        }
        val bytes = track.openStream(0).use { it.readAllBytes() }
        assertEquals(expectedLength, bytes.size.toLong())
    }
}
