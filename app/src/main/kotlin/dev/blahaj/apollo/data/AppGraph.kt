package dev.blahaj.apollo.data

import android.content.Context
import coil3.ImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import dev.blahaj.apollo.SendingService
import dev.blahaj.apollo.client.ApolloClient
import dev.blahaj.apollo.client.DEFAULT_APOLLO_BASE_URL
import dev.blahaj.apollo.ui.chat.exportChatVideo
import dev.blahaj.apollo.ui.video.PhoneVideoTools
import java.io.File
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.Interceptor
import okhttp3.OkHttpClient

class AppGraph(
    context: Context,
    val session: SessionStore = SessionStore(context.applicationContext),
    private val transport: Interceptor? = null,
) {
    private val appContext = context.applicationContext
    val settings = SettingsStore(appContext)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val foregroundFlow = MutableStateFlow(true)
    val foreground: StateFlow<Boolean> = foregroundFlow.asStateFlow()

    private val apiHost: String = URI(DEFAULT_APOLLO_BASE_URL).host

    @Volatile
    private var tokenInMemory: String? = session.getToken()

    private val apiHttp = OkHttpClient.Builder()
        .callTimeout(18, TimeUnit.SECONDS)
        .apply { transport?.let(::addInterceptor) }
        .build()

    private val imageHttp = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val request = chain.request()
            val token = tokenInMemory
            if (request.url.isHttps && request.url.host == apiHost && !token.isNullOrEmpty()) {
                chain.proceed(request.newBuilder().header("Authorization", "Bearer $token").build())
            } else {
                chain.proceed(request)
            }
        }
        .apply { transport?.let(::addInterceptor) }
        .build()

    val imageLoader: ImageLoader = ImageLoader.Builder(appContext)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { imageHttp }))
            add(AnimatedImageDecoder.Factory()) // Without it GIFs stay on their first frame.
        }
        .build()

    private val _repo = MutableStateFlow<ApolloRepository?>(null)
    val repo: StateFlow<ApolloRepository?> = _repo.asStateFlow()

    private val _sessionExpired = MutableStateFlow(false)
    val sessionExpired: StateFlow<Boolean> = _sessionExpired.asStateFlow()

    /** Android asks for a notification while the app keeps running for this. */
    val sending = Sending(
        foreground = foreground,
        onStart = { SendingService.start(appContext) },
        onNotSent = { SendingService.tellNotSent(appContext, it) },
    )

    /** Knows no session: updates come from GitHub. */
    val updater = Updater(
        context = appContext,
        http = OkHttpClient.Builder().apply { transport?.let(::addInterceptor) }.build(),
        scope = scope,
        sending = sending,
    )

    val auth: AuthManager = AuthManager(
        session = session,
        http = apiHttp,
        installSession = { token -> installSession(token) },
    )

    init {
        val existing = session.getToken()
        if (!existing.isNullOrEmpty()) {
            tokenInMemory = existing
            _repo.value = createLive(existing)
        }
    }

    fun setForeground(active: Boolean) {
        foregroundFlow.value = active
    }

    fun clearSessionExpired() {
        _sessionExpired.value = false
    }

    suspend fun signInWithToken(raw: String): Result<Unit> = auth.signInWithToken(raw)

    suspend fun beginGoogleSignIn(): Result<String> = auth.beginGoogleSignIn()

    fun isPendingRedirect(redirectUrl: String): Boolean = auth.isPendingRedirect(redirectUrl)

    suspend fun completeGoogleSignIn(redirectUrl: String): Result<Unit> = auth.completeGoogleSignIn(redirectUrl)

    fun signIn(token: String) {
        session.saveToken(token)
        tokenInMemory = token
        closeCurrent()
        clearLocalData()
        _sessionExpired.value = false
        _repo.value = createLive(token)
    }

    fun enterDemo() {
        session.clearToken()
        session.clearPendingOAuth()
        tokenInMemory = null
        closeCurrent()
        clearLocalData()
        _sessionExpired.value = false
        _repo.value = DemoApolloRepository(scope, clock = { System.currentTimeMillis() / 1000 })
    }

    fun signOut() {
        val current = _repo.value
        session.clearToken()
        session.clearPendingOAuth()
        tokenInMemory = null
        _repo.value = null
        clearLocalData()
        _sessionExpired.value = false
        if (current != null) {
            if (!current.isDemo) {
                scope.launch {
                    runCatching { current.logout() }
                    current.close()
                }
            } else {
                current.close()
            }
        }
    }

    suspend fun deleteAccount(): Result<Unit> {
        val current = _repo.value ?: return Result.success(Unit)
        val result = current.deleteAccount()
        if (result.isSuccess) {
            clearSessionLocally()
        }
        return result
    }

    private fun clearSessionLocally() {
        session.clearToken()
        session.clearPendingOAuth()
        tokenInMemory = null
        closeCurrent()
        clearLocalData()
        _sessionExpired.value = false
    }

    private suspend fun installSession(token: String): Result<Unit> = try {
        session.saveToken(token)
        tokenInMemory = token
        closeCurrent()
        clearLocalData()
        _sessionExpired.value = false
        val live = createLive(token)
        _repo.value = live
        live.refresh()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        session.clearToken()
        tokenInMemory = null
        closeCurrent()
        Result.failure(e)
    }

    private fun onUnauthorized(token: String) {
        // A late reply from an earlier session must not end the current one.
        if (tokenInMemory != token) return
        session.clearToken()
        session.clearPendingOAuth()
        tokenInMemory = null
        closeCurrent()
        clearLocalData()
        _sessionExpired.value = true
    }

    private fun createLive(token: String): LiveApolloRepository {
        val client = ApolloClient(token = token, baseUrl = DEFAULT_APOLLO_BASE_URL, http = apiHttp)
        return LiveApolloRepository(
            client = client,
            scope = scope,
            foreground = foregroundFlow.asStateFlow(),
            onUnauthorized = { onUnauthorized(token) },
            sending = sending,
            outbox = Outbox(File(appContext.filesDir, OUTBOX)) { exportChatVideo(appContext, PhoneVideoTools, it) },
        )
    }

    private fun closeCurrent() {
        _repo.value?.close()
        _repo.value = null
    }

    /** Nothing of one account may reach the next: pictures, unposted story drafts, recent emoji and the last audience choice. */
    private fun clearLocalData() {
        appContext.getSharedPreferences("story_prefs", Context.MODE_PRIVATE).edit().clear().apply()
        // Where the emoji picker keeps the recently used ones.
        appContext.getSharedPreferences("androidx.emoji2.emojipicker.preferences", Context.MODE_PRIVATE).edit().clear().apply()
        imageLoader.memoryCache?.clear()
        dev.blahaj.apollo.ui.components.clearDisplayedImages()
        scope.launch(Dispatchers.IO) {
            imageLoader.diskCache?.clear()
        }
        File(appContext.filesDir, "story_drafts").deleteRecursively()
        File(appContext.filesDir, OUTBOX).deleteRecursively()
        // Picked covers, avatars and camera shots. The image loader owns its own folder and clears it above.
        val imageCache = imageLoader.diskCache?.directory?.toFile()
        appContext.cacheDir.listFiles()?.filter { it != imageCache }?.forEach { it.deleteRecursively() }
    }

    companion object {
        private const val OUTBOX = "outbox"

        @Volatile
        private var instance: AppGraph? = null

        fun get(context: Context): AppGraph = instance ?: synchronized(this) {
            instance ?: AppGraph(context.applicationContext).also { instance = it }
        }
    }
}
