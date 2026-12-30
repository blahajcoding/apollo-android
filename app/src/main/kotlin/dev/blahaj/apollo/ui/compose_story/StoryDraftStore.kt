package dev.blahaj.apollo.ui.compose_story

import java.io.File
import java.io.InputStream
import java.util.UUID
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Story drafts live in app-private cache as JSON plus image files. Only paths are serialised,
 * never bitmaps, so a draft survives process death.
 */
class StoryDraftStore(directory: File) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val draftsDir = File(directory, "drafts")
    private val mediaDir = File(directory, "media")

    init {
        pruneOlderThan(DRAFT_MAX_AGE_MS)
    }

    /** Removes drafts and their owned media older than [maxAgeMillis]; called on store start. */
    fun pruneOlderThan(maxAgeMillis: Long, now: Long = System.currentTimeMillis()) {
        val cutoff = now - maxAgeMillis
        val files = draftsDir.listFiles { file -> file.isFile && file.name.endsWith(".json") } ?: return
        for (file in files) {
            if (file.lastModified() < cutoff) {
                val draft = try {
                    json.decodeFromString<StoryDraft>(file.readText())
                } catch (_: Exception) {
                    null
                }
                if (draft != null) delete(draft) else file.delete()
            }
        }
    }

    fun newId(): String = UUID.randomUUID().toString()

    fun newMediaFile(extension: String): File {
        mediaDir.mkdirs()
        val clean = extension.trim().removePrefix(".").lowercase().ifEmpty { "jpg" }
        return File(mediaDir, "${UUID.randomUUID()}.$clean")
    }

    fun copyToMedia(input: InputStream, extension: String): File {
        val target = newMediaFile(extension)
        input.use { source -> target.outputStream().use { sink -> source.copyTo(sink) } }
        return target
    }

    fun save(draft: StoryDraft) {
        draftsDir.mkdirs()
        draftFile(draft.id).writeText(json.encodeToString(draft))
    }

    fun load(id: String): StoryDraft? {
        val file = draftFile(id)
        if (!file.isFile) return null
        return try {
            json.decodeFromString<StoryDraft>(file.readText())
        } catch (_: Exception) {
            null
        }
    }

    fun list(): List<StoryDraft> {
        val files = draftsDir.listFiles { file -> file.isFile && file.name.endsWith(".json") } ?: return emptyList()
        return files.mapNotNull { file ->
            try {
                json.decodeFromString<StoryDraft>(file.readText())
            } catch (_: Exception) {
                null
            }
        }
    }

    /** Marks a draft whose posting was started and hasn't succeeded, so it can be offered again after a restart. */
    fun setUnsent(id: String, unsent: Boolean) {
        val mark = File(draftsDir, "${safe(id)}.unsent")
        if (unsent) runCatching { draftsDir.mkdirs(); mark.createNewFile() } else mark.delete()
    }

    /** The newest such draft. */
    fun unsent(): String? = draftsDir.listFiles { file -> file.name.endsWith(".unsent") }.orEmpty()
        .sortedByDescending { it.lastModified() }
        .map { it.name.removeSuffix(".unsent") }
        .firstOrNull { load(it) != null }

    /** Removes the draft and its cached media files (only files this store created). */
    fun delete(draft: StoryDraft) {
        draftFile(draft.id).delete()
        setUnsent(draft.id, false)
        deleteIfOwned(draft.backgroundImagePath)
        deleteIfOwned(draft.video?.source?.takeIf { it.startsWith("file:") }?.let { android.net.Uri.parse(it).path })
        draft.layers.forEach { layer -> deleteIfOwned(layer.imagePath) }
    }

    fun deleteById(id: String): Boolean {
        val draft = load(id) ?: return false
        delete(draft)
        return true
    }

    private fun deleteIfOwned(path: String?) {
        val file = path?.let { File(it) } ?: return
        val canonical = try {
            file.canonicalFile
        } catch (_: Exception) {
            return
        }
        val mediaCanonical = try {
            mediaDir.canonicalFile
        } catch (_: Exception) {
            return
        }
        if (canonical.path.startsWith(mediaCanonical.path + File.separator)) {
            canonical.delete()
        }
    }

    private fun draftFile(id: String): File {
        return File(draftsDir, "${safe(id)}.json")
    }

    private fun safe(id: String) = id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }

    private companion object {
        const val DRAFT_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
    }
}

/** Remembers the last audience choice; Friends (false) on first run. */
interface StoryAudiencePreference {
    var lastPublic: Boolean
}

class SharedStoryAudiencePreference(private val prefs: android.content.SharedPreferences) : StoryAudiencePreference {
    override var lastPublic: Boolean
        get() = prefs.getBoolean(KEY_PUBLIC, false)
        set(value) {
            prefs.edit().putBoolean(KEY_PUBLIC, value).apply()
        }

    private companion object {
        const val KEY_PUBLIC = "last_story_public"
    }
}

class InMemoryStoryAudiencePreference(initial: Boolean = false) : StoryAudiencePreference {
    override var lastPublic: Boolean = initial
}
