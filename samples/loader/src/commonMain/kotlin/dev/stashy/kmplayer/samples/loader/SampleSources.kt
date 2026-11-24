package dev.stashy.kmplayer.samples.loader

import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.loader.compose.ComposeResourceAudioLoader

/** The playable versions of a [SampleTrack]. */
enum class SampleTrackVersion(val label: String) {
    /** The whole track as a single file. */
    Full("Full"),

    /** The track as an HLS-style playlist of segments. */
    Segmented("Segmented"),
}

/**
 * A bundled sample track, stored under `files/<folder>/` as `track.mp3` (the [SampleTrackVersion.Full]
 * version) and `segments/playlist.m3u8` + `segments/segment_XX.mp3` (the [SampleTrackVersion.Segmented]
 * version).
 */
data class SampleTrack(
    /** Display name of the track. */
    val name: String,
    /** Resource folder of the track under `files/`. */
    val folder: String,
) {
    /** The [SampleTrackVersion.Full] source of this track. */
    val full: AudioSource = source("$folder/track.mp3")

    /** The [SampleTrackVersion.Segmented] source of this track. */
    val segmented: AudioSource = source("$folder/segments/playlist.m3u8")

    /** This track's versions, in display order. */
    val versions: List<Pair<SampleTrackVersion, AudioSource>> = listOf(
        SampleTrackVersion.Full to full,
        SampleTrackVersion.Segmented to segmented,
    )

    /** The source of this track's [version]. */
    fun source(version: SampleTrackVersion): AudioSource = when (version) {
        SampleTrackVersion.Full -> full
        SampleTrackVersion.Segmented -> segmented
    }

    /** The version of this track that [source] points to, or null when [source] is not this track. */
    fun versionOf(source: AudioSource): SampleTrackVersion? =
        versions.firstOrNull { (_, candidate) -> candidate == source }?.first

    private fun source(path: String): AudioSource =
        AudioSource.of("${ComposeResourceAudioLoader.SCHEME}://${SampleSources.FILES}/$path")
}

object SampleSources {
    /** Resource folder (under `composeResources/dev.stashy.kmplayer.samples.loader/`) holding the tracks. */
    const val FILES: String = "files"

    /** All bundled sample tracks. */
    val TRACKS: List<SampleTrack> = listOf(
        SampleTrack("eternal plane", "eternal-plane"),
        SampleTrack("cyberworld 2", "cyberworld-2"),
        SampleTrack("sweet", "sweet"),
        SampleTrack("winter palace", "winter-palace"),
        SampleTrack("one", "one"),
    )

    /** The track and version a [source] refers to, or null when it is not a bundled sample. */
    fun trackOf(source: AudioSource): Pair<SampleTrack, SampleTrackVersion>? =
        TRACKS.firstNotNullOfOrNull { track ->
            track.versionOf(source)?.let { version -> track to version }
        }
}
