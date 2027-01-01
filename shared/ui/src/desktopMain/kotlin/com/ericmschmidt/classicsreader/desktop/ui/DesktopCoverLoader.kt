package com.ericmschmidt.classicsreader.desktop.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

/** Decodes and caches bundled WebP/PNG cover art from classpath resources via Skiko. */
object DesktopCoverLoader {
    private val cache = ConcurrentHashMap<String, ImageBitmap>()

    fun load(coverKey: String, openResource: (String) -> InputStream?): ImageBitmap? {
        if (coverKey.isBlank()) return null
        cache[coverKey]?.let { return it }
        val candidates = listOf(
            "covers/$coverKey.webp",
            "covers/$coverKey.png",
            "covers/work_default_1.webp",
        )
        for (path in candidates) {
            val bytes = openResource(path)?.use { it.readBytes() } ?: continue
            val bitmap = runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
            if (bitmap != null) {
                cache[coverKey] = bitmap
                return bitmap
            }
        }
        return null
    }
}

@Composable
fun rememberCoverBitmap(
    coverKey: String,
    openResource: (String) -> InputStream?,
): ImageBitmap? = remember(coverKey) {
    DesktopCoverLoader.load(coverKey, openResource)
}
