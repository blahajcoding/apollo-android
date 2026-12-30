package dev.blahaj.apollo.ui.profile

import android.content.Context
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Picked photos live in cacheDir; saved state keeps only the path, never image bytes. */
object PhotoCache {
    const val COVER_LOST = "Cover photo was removed because the file is no longer available."
    const val AVATAR_LOST = "Your new photo was removed because the file is no longer available."

    fun newFile(context: Context, folder: String, name: String): File =
        File(File(context.cacheDir, folder).apply { mkdirs() }, name)

    suspend fun write(file: File, bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeBytes(bytes)
            true
        }.getOrDefault(false)
    }

    suspend fun readBytes(file: File?): ByteArray? {
        if (file == null) return null
        return withContext(Dispatchers.IO) {
            runCatching { if (file.isFile && file.length() > 0) file.readBytes() else null }.getOrNull()
        }
    }

    /** A path that still points at a non-empty file; null means the cache file is gone. */
    fun usable(path: String?): File? = path?.let { File(it) }?.takeIf { it.isFile && it.length() > 0 }

    fun delete(path: String?) {
        if (path != null) runCatching { File(path).delete() }
    }
}
