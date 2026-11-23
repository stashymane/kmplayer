package dev.stashy.kmplayer.audio.core

import dev.stashy.kmplayer.audio.core.data.AudioMimeType
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.data.HlsMasterPlaylist
import dev.stashy.kmplayer.audio.core.data.HlsPlaylist
import dev.stashy.kmplayer.audio.core.stream.readAllBytes
import dev.stashy.kmplayer.audio.core.track.SegmentedAudioTrack
import kotlin.coroutines.cancellation.CancellationException

internal suspend fun AudioLoader.loadHls(
    source: AudioSource,
    bitrateBitsPerSecond: Long? = null,
): SegmentedAudioTrack {
    val text = open(source).use { it.readAllBytes() }.decodeToString()
    val preferred = HlsMasterPlaylist.parse(text, source.url).preferred()
    if (preferred != null) {
        return loadHls(source.variantOf(preferred.url), preferred.bitrate ?: bitrateBitsPerSecond)
    }

    val playlist = HlsPlaylist.parse(text, source.url)
    val segments = playlist.segments
    require(segments.isNotEmpty()) { "HLS manifest has no segments: ${source.url}" }

    val first = segments.first()
    val firstSource = source.segmentOf(first.url)
    val metadata = try {
        metadata(firstSource)
    } catch (cause: CancellationException) {
        throw cause
    } catch (_: Exception) {
        AudioLoader.Metadata()
    }
    val seconds = first.duration.inWholeMilliseconds / 1000.0
    val byteRate = bitrateBitsPerSecond?.div(8.0)
        ?: metadata.contentLength?.takeIf { seconds > 0 }?.div(seconds)

    return SegmentedAudioTrack(
        mimeType = hlsMimeType(metadata.mimeType),
        duration = playlist.duration,
        segments = segments,
        byteRate = byteRate,
        url = url(source),
        openSegment = { index -> open(source.segmentOf(segments[index].url)) },
    )
}

/** This manifest's source for the variant at [url]. A variant is the same content, so it shares this source's key. */
internal fun AudioSource.variantOf(url: AudioSource.Url): AudioSource = AudioSource(url, key)

/** This manifest's source for the segment at [url], keyed by this source's [AudioSource.key] plus the segment URL. */
internal fun AudioSource.segmentOf(url: AudioSource.Url): AudioSource =
    AudioSource(url, key.derived(url.value))

internal fun hlsMimeType(declared: AudioMimeType?): AudioMimeType = when {
    declared == null -> AudioMimeType.MP3
    declared.value.equals(AudioMimeType.MP3.value, ignoreCase = true) -> AudioMimeType.MP3
    declared.value.startsWith("audio/", ignoreCase = true) -> AudioMimeType.UNKNOWN
    else -> AudioMimeType.MP3
}

internal fun AudioMimeType.isHls(): Boolean {
    val normalized = value.substringBefore(';')
    return normalized.startsWith("application/", ignoreCase = true) &&
            normalized.substringAfter('/').contains("mpegurl", ignoreCase = true)
}
