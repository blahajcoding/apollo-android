package dev.blahaj.apollo.data

enum class Appearance { System, Light, Dark }

enum class StoryFilter { All, FriendsOnly, Public }

enum class StorySort { Recent, Popular }

/** Follows the wallpaper, like other Android apps. The name of an `ApolloAccent`. */
const val DEFAULT_ACCENT = "Dynamic"

data class AppSettings(
    val appearance: Appearance = Appearance.System,
    val accent: String = DEFAULT_ACCENT,
    val showScores: Boolean = true,
    val storyFilter: StoryFilter = StoryFilter.All,
    val storySort: StorySort = StorySort.Recent,
    val giphyApiKey: String = "",
)
