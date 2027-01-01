package dev.blahaj.apollo.data

enum class Appearance { System, Light, Dark }

enum class StoryFilter { All, FriendsOnly, Public }

enum class StorySort { Recent, Popular }

/** Follows the wallpaper, like other Android apps. The name of an `ApolloAccent`. */
const val DEFAULT_ACCENT = "Dynamic"

/** The accent's own. The name of an `AppBackground`. */
const val DEFAULT_BACKGROUND = "Accent"

/** What the text size can be set to, in steps of a tenth. */
val TEXT_SIZES = 0.8f..1.5f

data class AppSettings(
    val appearance: Appearance = Appearance.System,
    val accent: String = DEFAULT_ACCENT,
    /** The name of an `AppBackground`. */
    val background: String = DEFAULT_BACKGROUND,
    /** On top of the text size set in Android. */
    val textSize: Float = 1f,
    val showScores: Boolean = true,
    val storyFilter: StoryFilter = StoryFilter.All,
    val storySort: StorySort = StorySort.Recent,
    val giphyApiKey: String = "",
)
