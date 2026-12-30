package dev.blahaj.apollo.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Response
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class UpdaterTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val server = FakeServer()
    private val apk = "a new version"
    private val digest = MessageDigest.getInstance("SHA-256").digest(apk.toByteArray()).joinToString("") { "%02x".format(it) }
    private var time = 1_800_000_000_000L
    private var problem: String? = null

    @After
    fun stop() = scope.cancel()

    private fun updater(current: String = "0.1.2") = Updater(
        context, OkHttpClient.Builder().addInterceptor(server).build(), scope, current = current, clock = { time }, problemWith = { problem },
    )

    private fun release(version: String, sha: String = digest, url: String = "https://github.com/blahajcoding/apollo-android/releases/download/v$version/A.apk") =
        """{"tag_name":"v$version","body":"- **Fixed** things\n\n**Full Changelog**: https://github.com/x","assets":[
        {"name":"A.apk.sha256","size":9,"digest":"sha256:00","browser_download_url":"https://github.com/x"},
        {"name":"A.apk","size":${apk.length},"digest":"sha256:$sha","browser_download_url":"$url"}]}"""

    private fun serve(latest: String, file: (FakeServer.Recorded) -> Response = { server.ok(it, apk) }) {
        server.handler = { if (it.host == "api.github.com") server.ok(it, latest) else file(it) }
    }

    private suspend fun Updater.until(what: (UpdateState) -> Boolean) = withTimeout(5_000) { while (!what(state.value)) delay(5) }

    @Test
    fun comparesVersionsAsNumbers() {
        assertTrue(Updater.isNewer("0.10.0", "0.9.9"))
        assertTrue(Updater.isNewer("1.0", "0.99.99"))
        assertFalse(Updater.isNewer("0.1.2", "0.1.2"))
        assertFalse(Updater.isNewer("0.1.1", "0.1.2"))
        assertFalse(Updater.isNewer("nightly", "0.1.2"))
    }

    @Test
    fun onlyTakesFilesFromOurReleasesWithAChecksum() {
        assertEquals("• Fixed things", Updater.parseRelease(release("0.1.3"))!!.notes)
        assertNull(Updater.parseRelease(release("0.1.3", url = "https://example.com/A.apk")))
        assertNull(Updater.parseRelease(release("0.1.3").replace("\"digest\":\"sha256:$digest\",", "")))
    }

    @Test
    fun findsDownloadsAndOffersAVersion() = runBlocking {
        serve(release("0.1.3"))
        val updater = updater()
        updater.checkNowAndThen()
        updater.until { it is UpdateState.Available && updater.shown.value }
        updater.download()
        updater.until { it is UpdateState.Ready }
        assertEquals(apk, (updater.state.value as UpdateState.Ready).file.readText())
        assertTrue(server.records.none { it.header("Authorization") != null })
    }

    @Test
    fun surfacesAnAvailableVersionEachTimeTheAppOpensAndDebouncesChecks() = runBlocking {
        serve(release("0.1.3"))
        val first = updater()
        first.checkNowAndThen()
        first.until { first.shown.value }
        first.hide()
        // Opened again straight away: no second request, but the known update is offered again.
        first.checkNowAndThen()
        assertTrue(first.shown.value)
        assertEquals(1, server.records.size)
        first.hide()

        // After the debounce, opening checks GitHub again and offers the update.
        time += 2 * 60 * 1000
        first.checkNowAndThen()
        first.until { first.shown.value }
        assertEquals(2, server.records.size)

        // Known after a restart too, and gone once installed.
        assertEquals("0.1.3", updater().state.value.release?.version)
        assertNull(updater(current = "0.1.3").state.value.release)

        time += 7 * 60 * 60 * 1000
        serve(release("0.1.4"))
        first.checkNowAndThen()
        first.until { it.release?.version == "0.1.4" && first.shown.value }
    }

    @Test
    fun aDamagedOrForeignFileIsNeverOffered() = runBlocking {
        serve(release("0.1.3")) { server.ok(it, "a bad version") }
        val updater = updater()
        updater.check()
        updater.until { it is UpdateState.Available }
        updater.download()
        updater.until { (it as? UpdateState.Available)?.problem != null }
        assertTrue(File(context.filesDir, "updates").list().orEmpty().isEmpty())

        serve(release("0.1.3"))
        problem = "Signed by someone else"
        updater.download()
        updater.until { (it as? UpdateState.Available)?.problem == problem }
        assertTrue(File(context.filesDir, "updates").list().orEmpty().isEmpty())
    }

    @Test
    fun staysQuietWhenGitHubCantBeReached() = runBlocking {
        server.handler = { throw IOException("no route") }
        val updater = updater()
        updater.checkNowAndThen()
        withTimeout(5_000) { while (server.records.isEmpty()) delay(5) }
        delay(50)
        assertEquals(UpdateState.Idle, updater.state.value)
        updater.check()
        updater.until { it is UpdateState.CheckFailed }
        assertFalse(updater.shown.value)
    }
}
