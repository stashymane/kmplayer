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
    fun fullTracksStreamFromResources() = runTest {
        for (track in SampleSources.TRACKS) {
            val loaded = assertIs<StreamingAudioTrack>(loader.load(track.full), track.name)
            assertEquals(AudioMimeType.MP3, loaded.mimeType, track.name)
            val length = loaded.contentLength
            assertTrue(length != null && length > 0, track.name)

            val bytes = loaded.openStream(0).use { it.readAllBytes() }
            assertEquals(length, bytes.size.toLong(), track.name)

            val offset = length / 2
            val tail = loaded.openStream(offset).use { it.readAllBytes() }
            assertTrue(tail.contentEquals(bytes.copyOfRange(offset.toInt(), bytes.size)), track.name)
        }
    }

    @Test
    fun segmentedTracksStreamAllSegmentsFromResources() = runTest {
        for (track in SampleSources.TRACKS) {
            val loaded = assertIs<SegmentedAudioTrack>(loader.load(track.segmented), track.name)
            assertTrue(loaded.segments.isNotEmpty(), track.name)
            assertTrue(loaded.supportsRanges, track.name)

            val expectedLength = loaded.segments.sumOf { segment ->
                loader.metadata(AudioSource.of(segment.url.value)).contentLength
                    ?: error("Missing length for ${segment.url.value}")
            }
            val bytes = loaded.openStream(0).use { it.readAllBytes() }
            assertEquals(expectedLength, bytes.size.toLong(), track.name)

            // the segments of a track byte-concatenate into its full file
            val full = loader.load(track.full)
            val fullBytes = assertIs<StreamingAudioTrack>(full, track.name).openStream(0).use { it.readAllBytes() }
            assertTrue(bytes.contentEquals(fullBytes), track.name)
        }
    }
}
