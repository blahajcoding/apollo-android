package dev.blahaj.apollo.ui.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.blahaj.apollo.client.ApolloApiException
import dev.blahaj.apollo.client.GoogleAuth
import dev.blahaj.apollo.data.AppGraph
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

const val TOKEN_BAD = "Apollo didn't accept this token. It may have expired or been signed out. Paste a new one."
const val TOKEN_LINK_MISMATCH = "This link belongs to a different sign-in. Tap Continue with Google, then paste the new link."
const val TOKEN_LINK_EXPIRED = "This link has expired. Tap Continue with Google to get a new one."
const val TOKEN_INVALID = "That doesn't look like a token or sign-in link."
const val TOKEN_OFFLINE = "Couldn't reach Apollo. Your token hasn't been checked yet."
const val GOOGLE_LINK_UNRELATED = "That sign-in link has expired or belongs to a different sign-in. Start Google sign-in again."
const val SESSION_ENDED_BANNER = "Your session ended. Sign in again to keep going."
const val GOOGLE_FAILED_BANNER = "Google sign-in didn't finish. Try again, or use a token instead."

data class SignInUiState(
    val tokenOpen: Boolean = false,
    val token: String = "",
    val revealed: Boolean = false,
    val validating: Boolean = false,
    val success: Boolean = false,
    val error: String? = null,
    val retryable: Boolean = false,
    val focusRequest: Int = 0,
    val googleWaiting: Boolean = false,
    val googleFailedDetail: String? = null,
    val sessionEnded: Boolean = false,
    val authUrlToLaunch: String? = null,
)

class SignInViewModel(private val graph: AppGraph) : ViewModel() {
    var state by mutableStateOf(SignInUiState())
        private set

    private var validationJob: Job? = null
    private var googleJob: Job? = null
    private var cancelGoogleJob: Job? = null
    private var redirectHandled = false

    fun ensureFresh() {
        if (state.success) state = SignInUiState()
    }

    fun showSessionEnded() {
        cancelGoogleJob?.cancel()
        googleJob?.cancel()
        validationJob?.cancel()
        state = SignInUiState(
            sessionEnded = true,
            tokenOpen = true,
            focusRequest = state.focusRequest + 1,
        )
    }

    fun openTokenCard() {
        cancelGoogleJob?.cancel()
        state = state.copy(
            tokenOpen = true,
            error = null,
            retryable = false,
            googleWaiting = false,
            googleFailedDetail = null,
            authUrlToLaunch = null,
            focusRequest = state.focusRequest + 1,
        )
    }

    fun closeTokenCard() {
        validationJob?.cancel()
        validationJob = null
        state = state.copy(
            tokenOpen = false,
            token = "",
            revealed = false,
            validating = false,
            error = null,
            retryable = false,
        )
    }

    fun updateToken(value: String) {
        if (state.validating) return
        state = state.copy(token = value, error = null, retryable = false)
    }

    fun toggleReveal() {
        if (state.validating) return
        state = state.copy(revealed = !state.revealed)
    }

    fun hideReveal() {
        if (state.revealed) state = state.copy(revealed = false)
    }

    fun paste(text: String) {
        if (state.validating) return
        val cleaned = text.trim()
        if (cleaned.isNotEmpty()) {
            state = state.copy(token = cleaned, error = null, retryable = false)
        }
    }

    fun submit() {
        if (state.validating) return
        val raw = state.token.trim()
        if (raw.isEmpty()) return
        val cleaned = if (raw.startsWith("Bearer ", ignoreCase = true)) {
            raw.substring("Bearer ".length).trim()
        } else {
            raw
        }
        if (cleaned.isEmpty()) return
        if (cleaned.any { it.isWhitespace() }) {
            setLocalError(TOKEN_INVALID)
            return
        }
        val isLink = cleaned.contains("code=") || cleaned.startsWith(GoogleAuth.REDIRECT_SCHEME + ":")
        if (isLink) {
            if (!cleaned.startsWith(GoogleAuth.REDIRECT_SCHEME + ":")) {
                setLocalError(TOKEN_LINK_MISMATCH)
                return
            }
        } else if (cleaned.startsWith("http://", ignoreCase = true) || cleaned.startsWith("https://", ignoreCase = true) || cleaned.contains("://")) {
            setLocalError(TOKEN_INVALID)
            return
        }
        validationJob?.cancel()
        state = state.copy(validating = true, error = null, retryable = false, success = false)
        validationJob = viewModelScope.launch {
            val result = graph.signInWithToken(cleaned)
            result.fold(
                onSuccess = {
                    state = state.copy(
                        validating = false,
                        success = true,
                        tokenOpen = false,
                        token = "",
                        revealed = false,
                        error = null,
                        retryable = false,
                        googleFailedDetail = null,
                        sessionEnded = false,
                    )
                },
                onFailure = { throwable ->
                    val (message, retryable) = mapTokenError(throwable)
                    state = state.copy(
                        validating = false,
                        revealed = false,
                        error = message,
                        retryable = retryable,
                        focusRequest = if (retryable) state.focusRequest else state.focusRequest + 1,
                    )
                },
            )
        }
    }

    private fun setLocalError(message: String) {
        state = state.copy(
            error = message,
            retryable = false,
            revealed = false,
            focusRequest = state.focusRequest + 1,
        )
    }

    fun startGoogle() {
        if (state.googleWaiting || state.validating) return
        cancelGoogleJob?.cancel()
        googleJob?.cancel()
        redirectHandled = false
        state = state.copy(
            googleWaiting = true,
            googleFailedDetail = null,
            authUrlToLaunch = null,
        )
        googleJob = viewModelScope.launch {
            val result = graph.beginGoogleSignIn()
            result.fold(
                onSuccess = { url ->
                    if (state.googleWaiting) state = state.copy(authUrlToLaunch = url)
                },
                onFailure = { throwable ->
                    state = state.copy(
                        googleWaiting = false,
                        googleFailedDetail = googleErrorDetail(throwable),
                    )
                },
            )
        }
    }

    fun authUrlLaunched() {
        if (state.authUrlToLaunch != null) state = state.copy(authUrlToLaunch = null)
    }

    fun cancelGoogle() {
        googleJob?.cancel()
        cancelGoogleJob?.cancel()
        state = state.copy(
            googleWaiting = false,
            authUrlToLaunch = null,
            googleFailedDetail = null,
        )
    }

    fun googleCanceled() {
        cancelGoogleJob?.cancel()
        cancelGoogleJob = viewModelScope.launch {
            delay(800)
            if (state.googleWaiting && state.authUrlToLaunch == null && !redirectHandled) {
                state = state.copy(googleWaiting = false)
            }
        }
    }

    fun googleFailed(detail: String) {
        cancelGoogleJob?.cancel()
        state = state.copy(
            googleWaiting = false,
            authUrlToLaunch = null,
            googleFailedDetail = detail,
        )
    }

    fun handleRedirect(url: String) {
        // Any app or page can open our address. One that isn't ours must not disturb a sign-in in progress.
        if (!graph.isPendingRedirect(url)) {
            if (!state.googleWaiting) state = state.copy(googleFailedDetail = GOOGLE_LINK_UNRELATED)
            return
        }
        cancelGoogleJob?.cancel()
        googleJob?.cancel()
        redirectHandled = true
        state = state.copy(
            googleWaiting = true,
            authUrlToLaunch = null,
            googleFailedDetail = null,
        )
        googleJob = viewModelScope.launch {
            val result = graph.completeGoogleSignIn(url)
            result.fold(
                onSuccess = {
                    state = state.copy(
                        googleWaiting = false,
                        success = true,
                        tokenOpen = false,
                        token = "",
                        revealed = false,
                        error = null,
                        retryable = false,
                        googleFailedDetail = null,
                        sessionEnded = false,
                    )
                },
                onFailure = { throwable ->
                    state = state.copy(
                        googleWaiting = false,
                        googleFailedDetail = googleErrorDetail(throwable),
                    )
                },
            )
        }
    }

    fun dismissGoogleError() {
        state = state.copy(googleFailedDetail = null)
    }

    fun enterDemo() {
        validationJob?.cancel()
        googleJob?.cancel()
        cancelGoogleJob?.cancel()
        state = SignInUiState()
        graph.enterDemo()
    }

    private fun mapTokenError(e: Throwable): Pair<String, Boolean> {
        val message = e.message.orEmpty()
        return when {
            e is ApolloApiException -> when {
                e.status == 401 -> TOKEN_BAD to false
                e.status >= 500 -> TOKEN_OFFLINE to true
                else -> (e.apiMessage ?: TOKEN_BAD) to false
            }
            e is IllegalStateException && message.contains("expired", ignoreCase = true) -> TOKEN_LINK_EXPIRED to false
            e is IllegalArgumentException && (
                message.contains("state", ignoreCase = true) ||
                    message.contains("callback", ignoreCase = true) ||
                    message.contains("oauth", ignoreCase = true) ||
                    message.contains("code", ignoreCase = true)
                ) -> TOKEN_LINK_MISMATCH to false
            message.contains("token exchange failed", ignoreCase = true) -> TOKEN_LINK_EXPIRED to false
            e is IOException -> TOKEN_OFFLINE to true
            message.contains("didn't work", ignoreCase = true) -> TOKEN_BAD to false
            else -> TOKEN_BAD to false
        }
    }

    private fun googleErrorDetail(e: Throwable): String {
        val message = e.message.orEmpty()
        return when {
            e is IllegalStateException && message.contains("expired", ignoreCase = true) ->
                "That sign-in link expired. Start Google sign-in again."
            e is IllegalArgumentException && (
                message.contains("state", ignoreCase = true) ||
                    message.contains("callback", ignoreCase = true) ||
                    message.contains("oauth", ignoreCase = true) ||
                    message.contains("code", ignoreCase = true)
                ) -> "This link belongs to a different sign-in. Start Google sign-in again."
            message.contains("token exchange failed", ignoreCase = true) ->
                "Google didn't complete the sign-in. Start again to get a new link."
            e is ApolloApiException -> e.apiMessage ?: "Apollo returned ${e.status}."
            e is IOException -> "Couldn't reach Apollo. Check your connection and try again."
            message.isNotBlank() -> message
            else -> "Something went wrong."
        }
    }
}
