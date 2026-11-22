@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.stashy.kmplayer.audio.player.internal

import dev.stashy.kmplayer.audio.core.data.AudioMimeType
import org.khronos.webgl.Uint8Array
import org.khronos.webgl.set
import org.w3c.dom.url.URL
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag

internal actual fun ByteArray.toBlobUrl(mimeType: AudioMimeType): String {
    val bytes = Uint8Array(size)
    for (index in indices) bytes[index] = this[index]
    return URL.createObjectURL(Blob(arrayOf<JsAny?>(bytes).toJsArray(), BlobPropertyBag(type = mimeType.value)))
}
