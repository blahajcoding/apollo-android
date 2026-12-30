package dev.blahaj.apollo.ui.stories

import dev.blahaj.apollo.client.Story

/** In-memory hand-off from profile/home to the story viewer; keeps only the latest four sources. */
object StoryViewerSource {
    private const val MAX_KEYS = 4
    private val entries = LinkedHashMap<String, List<Story>>()

    @Synchronized
    fun put(key: String, stories: List<Story>) {
        entries.remove(key)
        entries[key] = stories.toList()
        while (entries.size > MAX_KEYS) {
            val oldest = entries.keys.first()
            entries.remove(oldest)
        }
    }

    @Synchronized
    fun get(key: String): List<Story>? = entries[key]
}
