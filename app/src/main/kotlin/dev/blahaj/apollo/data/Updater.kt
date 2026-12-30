package dev.blahaj.apollo.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import androidx.core.content.edit
import dev.blahaj.apollo.BuildConfig
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

const val RELEASES_PAGE = "https://github.com/blahajcoding/apollo-android/releases/latest"
private const val LATEST = "https://api.github.com/repos/blahajcoding/apollo-android/releases/latest"
private const val DOWNLOADS = "https://github.com/blahajcoding/apollo-android/releases/download/"

/** A published version, with the file to install. */
@Serializable
data class AppRelease(val version: String, val notes: String, val apkUrl: String, val bytes: Long, val sha256: String)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class CheckFailed(val message: String) : UpdateState
    data class Available(val release: AppRelease, val problem: String? = null) : UpdateState
    data class Downloading(val release: AppRelease, val progress: Float) : UpdateState
    data class Ready(val release: AppRelease, val file: File) : UpdateState
}

/** What is known about a newer version, whatever is happening with it. */
val UpdateState.release: AppRelease?
    get() = when (this) {
        is UpdateState.Available -> release
        is UpdateState.Downloading -> release
        is UpdateState.Ready -> release
        else -> null
    }

/**
 * Finds new versions among the GitHub releases and downloads them. Nothing about the person or their account goes along: [http] must be a
 * client that knows no session. Android itself asks before anything is installed.
 */
class Updater(
    context: Context,
    private val http: OkHttpClient,
    private val scope: CoroutineScope,
    private val sending: Sending = Sending(),
    private val current: String = BuildConfig.VERSION_NAME,
    private val clock: () -> Long = { System.currentTimeMillis() },
    /** Says what is wrong with a downloaded file, if anything. */
    private val problemWith: (File) -> String? = { problemWithApk(context.applicationContext, it) },
) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val directory = File(app.filesDir, "updates")

    private val _state = MutableStateFlow(remembered()?.let { UpdateState.Available(it) } ?: UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state

    private val _shown = MutableStateFlow(false)

    /** Whether the sheet about the new version is open. */
    val shown: StateFlow<Boolean> = _shown

    private var checking: Job? = null
    private var downloading: Job? = null

    private fun remembered(): AppRelease? = prefs.getString(KEY_FOUND, null)
        ?.let { runCatching { json.decodeFromString(AppRelease.serializer(), it) }.getOrNull() }
        ?.takeIf { isNewer(it.version, current) }

    /**
     * When the app is opened or comes back to the foreground: asks GitHub again, unless it asked less than
     * [CHECK_DEBOUNCE_MS] ago, and speaks up whenever a newer version is available. Never installs anything.
     */
    fun checkNowAndThen(surface: Boolean = true) {
        if (clock() - prefs.getLong(KEY_CHECKED, 0) in 0 until CHECK_DEBOUNCE_MS) {
            if (surface) surface()
        } else {
            check(quietly = true, surface = surface)
        }
    }

    /** Shows the sheet about a newer version that is already known, unless it is already open. */
    private fun surface() {
        if (_shown.value) return
        if (_state.value.release == null) return
        show()
    }

    fun check(quietly: Boolean = false, surface: Boolean = true) {
        if (checking?.isActive == true || downloading?.isActive == true || _state.value is UpdateState.Ready) return
        val before = _state.value
        if (!quietly) _state.value = UpdateState.Checking
        checking = scope.launch(Dispatchers.IO) {
            try {
                val found = latest()?.takeIf { isNewer(it.version, current) }
                prefs.edit {
                    putLong(KEY_CHECKED, clock())
                    if (found == null) remove(KEY_FOUND) else putString(KEY_FOUND, json.encodeToString(AppRelease.serializer(), found))
                }
                _state.value = if (found == null) UpdateState.UpToDate else UpdateState.Available(found)
                if (found == null) directory.deleteRecursively() else if (surface || !quietly) show()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.value = if (quietly) before else UpdateState.CheckFailed("Couldn't check for updates. Try again later.")
            }
        }
    }

    private fun mention() {
        val version = _state.value.release?.version ?: return
        if (prefs.getString(KEY_MENTIONED, null) == version) return
        show()
    }

    fun show() {
        val version = _state.value.release?.version ?: return
        prefs.edit { putString(KEY_MENTIONED, version) }
        _shown.value = true
    }

    /** The sheet closes; a download goes on. */
    fun hide() {
        _shown.value = false
    }

    private suspend fun latest(): AppRelease? {
        val request = Request.Builder().url(LATEST).header("Accept", "application/vnd.github+json").header("User-Agent", "Apollo-Android").build()
        return runInterruptible {
            http.newCall(request).execute().use { response ->
                if (response.code == 404) return@use null
                if (!response.isSuccessful) throw IOException("GitHub returned ${response.code}")
                parseRelease(response.body.string())
            }
        }
    }

    fun download() {
        val release = (_state.value as? UpdateState.Available)?.release ?: return
        if (downloading?.isActive == true) return
        checking?.cancel()
        _state.value = UpdateState.Downloading(release, 0f)
        downloading = scope.launch(Dispatchers.IO) {
            val part = File(directory, "download.part")
            _state.value = try {
                sending.during(SendingItem("Downloading Apollo ${release.version}")) {
                    directory.deleteRecursively()
                    directory.mkdirs()
                    fetch(release, part)
                    val file = File(directory, "Apollo-${release.version}.apk")
                    if (!part.renameTo(file)) throw IOException("Couldn't save the update")
                    val problem = problemWith(file)
                    if (problem != null) {
                        file.delete()
                        UpdateState.Available(release, problem)
                    } else {
                        UpdateState.Ready(release, file)
                    }
                }
            } catch (e: CancellationException) {
                part.delete()
                _state.value = UpdateState.Available(release)
                throw e
            } catch (_: Exception) {
                part.delete()
                UpdateState.Available(release, "The download didn't finish. Try again.")
            }
        }
    }

    fun cancelDownload() {
        downloading?.cancel()
    }

    private suspend fun fetch(release: AppRelease, target: File) {
        val job = coroutineContext
        val digest = MessageDigest.getInstance("SHA-256")
        http.newCall(Request.Builder().url(release.apkUrl).header("User-Agent", "Apollo-Android").build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("GitHub returned ${response.code}")
            var done = 0L
            var percent = 0
            target.outputStream().use { out ->
                val input = response.body.byteStream()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    job.ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    done += count
                    if (done > release.bytes) throw IOException("Larger than announced")
                    digest.update(buffer, 0, count)
                    out.write(buffer, 0, count)
                    val now = (done * 100 / release.bytes).toInt()
                    if (now != percent) {
                        percent = now
                        _state.value = UpdateState.Downloading(release, now / 100f)
                    }
                }
            }
            if (done != release.bytes || digest.digest().hex() != release.sha256) throw IOException("Not the announced file")
        }
    }

    /** Opens Android's own installer, which asks first and offers to open the app again afterwards. */
    fun installer(file: File): Intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(FileProvider.getUriForFile(app, "${app.packageName}.updates", file), "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)

    internal companion object {
        private const val CHECK_DEBOUNCE_MS = 60 * 1000L
        private const val KEY_CHECKED = "checked"
        private const val KEY_FOUND = "found"
        private const val KEY_MENTIONED = "mentioned"
        private val json = Json { ignoreUnknownKeys = true }

        @Serializable
        private class GitHubRelease(@SerialName("tag_name") val tag: String, val body: String? = null, val assets: List<Asset> = emptyList())

        @Serializable
        private class Asset(
            val name: String,
            val size: Long = 0,
            val digest: String? = null,
            @SerialName("browser_download_url") val url: String = "",
        )

        /** Null when the release has nothing to install, or doesn't say how to recognise it. */
        fun parseRelease(text: String): AppRelease? {
            val release = json.decodeFromString(GitHubRelease.serializer(), text)
            val apk = release.assets.firstOrNull { it.name.endsWith(".apk") && it.url.startsWith(DOWNLOADS) } ?: return null
            val sha256 = apk.digest?.removePrefix("sha256:")?.lowercase()?.takeIf { it.length == 64 && it != apk.digest } ?: return null
            if (apk.size <= 0) return null
            return AppRelease(release.tag.removePrefix("v"), plainNotes(release.body.orEmpty()), apk.url, apk.size, sha256)
        }

        /** Release notes are Markdown; only lists and plain lines are used there. */
        fun plainNotes(body: String): String = body.lines()
            .filterNot { it.contains("Full Changelog") || it.startsWith("#") }
            .joinToString("\n") { it.trim().replace(Regex("^[-*] "), "• ").replace("**", "").replace("`", "") }
            .trim()

        /** 0.10.0 is newer than 0.9.9. Anything that isn't a version never is. */
        fun isNewer(version: String, than: String): Boolean {
            fun parts(value: String): List<Int>? = value.split(".").map { it.toIntOrNull() ?: return null }
            val (a, b) = (parts(version) ?: return false) to (parts(than) ?: return false)
            for (i in 0 until maxOf(a.size, b.size)) {
                val difference = (a.getOrNull(i) ?: 0) - (b.getOrNull(i) ?: 0)
                if (difference != 0) return difference > 0
            }
            return false
        }

        private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

        /** Android refuses these too, but doesn't say why. */
        private fun problemWithApk(context: Context, file: File): String? {
            val packages = context.packageManager
            val flags = PackageManager.GET_SIGNING_CERTIFICATES
            val update = packages.getPackageArchiveInfo(file.path, flags)
            val installed = packages.getPackageInfo(context.packageName, flags)
            fun signers(info: PackageInfo) = info.signingInfo?.apkContentsSigners.orEmpty().mapTo(HashSet()) { it.toCharsString() }
            return when {
                update == null || update.packageName != context.packageName -> "This download can't be used. Try again later."
                signers(update) != signers(installed) ->
                    "This copy of Apollo didn't come from GitHub, so it can't be updated from there. Uninstall it first, then install the new version."
                else -> null
            }
        }
    }
}
