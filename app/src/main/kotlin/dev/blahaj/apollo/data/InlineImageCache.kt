package dev.blahaj.apollo.data

import android.graphics.Bitmap

/** A small thread-safe, least-recently-used cache of pictures that arrive inline. */
internal class InlineImageCache(private val maxBytes: Int = 8 * 1024 * 1024) {
    private val entries = LinkedHashMap<String, Bitmap>(16, 0.75f, true)
    private var bytes = 0L

    private fun size(key: String, bitmap: Bitmap): Long = bitmap.byteCount.toLong() + key.length * 2L

    @Synchronized
    fun get(key: String): Bitmap? = entries[key]

    @Synchronized
    fun put(key: String, bitmap: Bitmap) {
        entries.remove(key)?.let { bytes -= size(key, it) }
        val added = size(key, bitmap)
        if (added > maxBytes) return
        entries[key] = bitmap
        bytes += added
        val iterator = entries.entries.iterator()
        while (bytes > maxBytes && iterator.hasNext()) {
            val oldest = iterator.next()
            bytes -= size(oldest.key, oldest.value)
            iterator.remove()
        }
    }

    @Synchronized
    fun evictAll() {
        entries.clear()
        bytes = 0
    }
}
