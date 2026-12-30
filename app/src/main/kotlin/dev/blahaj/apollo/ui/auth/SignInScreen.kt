package dev.blahaj.apollo.ui.auth

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.auth.AuthTabIntent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.GoogleAuth
import dev.blahaj.apollo.data.AppGraph
import dev.blahaj.apollo.ui.components.ButtonLoading
import dev.blahaj.apollo.ui.components.LabeledField
import dev.blahaj.apollo.ui.nav.apolloSharedBounds
import dev.blahaj.apollo.ui.theme.WordmarkStyle

@Composable
fun SignInScreen(
    graph: AppGraph,
    redirectUrl: String?,
    onRedirectConsumed: () -> Unit,
    sessionEnded: Boolean,
    onSessionEndedCleared: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val vm: SignInViewModel = viewModel(
        key = "sign-in",
        factory = remember(graph) {
            viewModelFactory { initializer { SignInViewModel(graph) } }
        },
    )
    val state = vm.state
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val haptics = LocalHapticFeedback.current
    val keyboard = LocalSoftwareKeyboardController.current
    val clipboard = remember(context) { context.getSystemService(ClipboardManager::class.java) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        when {
            uri != null -> vm.handleRedirect(uri.toString())
            result.resultCode == Activity.RESULT_CANCELED -> vm.googleCanceled()
            result.resultCode == AuthTabIntent.RESULT_VERIFICATION_FAILED ->
                vm.googleFailed("Verification failed. Try again, or use a token instead.")
            result.resultCode == AuthTabIntent.RESULT_VERIFICATION_TIMED_OUT ->
                vm.googleFailed("Verification timed out. Try again, or use a token instead.")
            else -> vm.googleFailed("Sign-in didn't finish. Try again, or use a token instead.")
        }
    }

    DisposableEffect(state.tokenOpen, activity) {
        val window = activity?.window
        if (window != null) {
            if (state.tokenOpen) {
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        onDispose {
            if (state.tokenOpen) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) vm.hideReveal()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) { vm.ensureFresh() }

    LaunchedEffect(sessionEnded) {
        if (sessionEnded) {
            vm.showSessionEnded()
            onSessionEndedCleared()
        }
    }

    LaunchedEffect(redirectUrl) {
        val url = redirectUrl
        if (url != null) {
            vm.handleRedirect(url)
            onRedirectConsumed()
        }
    }

    LaunchedEffect(state.authUrlToLaunch) {
        val url = state.authUrlToLaunch
        if (url != null) {
            vm.authUrlLaunched()
            try {
                AuthTabIntent.Builder().build().launch(launcher, Uri.parse(url), GoogleAuth.REDIRECT_SCHEME)
            } catch (e: Exception) {
                vm.googleFailed(e.message ?: "Couldn't open the Google sign-in page.")
            }
        }
    }

    LaunchedEffect(state.success) {
        if (state.success) {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            keyboard?.hide()
        }
    }

    SignInContent(
        state = state,
        onGoogle = { vm.startGoogle() },
        onCancelGoogle = { vm.cancelGoogle() },
        onOpenToken = { vm.openTokenCard() },
        onCloseToken = { vm.closeTokenCard() },
        onTokenChange = { vm.updateToken(it) },
        onToggleReveal = { vm.toggleReveal() },
        onPaste = {
            val text = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString().orEmpty()
            vm.paste(text)
        },
        onSignIn = { vm.submit() },
        onDemo = {
            keyboard?.hide()
            vm.enterDemo()
        },
        modifier = modifier,
    )
}

@Composable
fun SignInContent(
    state: SignInUiState,
    onGoogle: () -> Unit = {},
    onCancelGoogle: () -> Unit = {},
    onOpenToken: () -> Unit = {},
    onCloseToken: () -> Unit = {},
    onTokenChange: (String) -> Unit = {},
    onToggleReveal: () -> Unit = {},
    onPaste: () -> Unit = {},
    onSignIn: () -> Unit = {},
    onDemo: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(state.tokenOpen, state.focusRequest) {
        if (state.tokenOpen && state.focusRequest > 0) {
            runCatching { focusRequester.requestFocus() }
            keyboard?.show()
        }
    }
    val controls: @Composable ColumnScope.() -> Unit = {
        if (state.sessionEnded) {
            Surface(
                color = scheme.surfaceContainerHigh,
                contentColor = scheme.onSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            ) {
                Text(
                    text = SESSION_ENDED_BANNER,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
        val googleDetail = state.googleFailedDetail
        if (googleDetail != null) {
            Surface(
                color = scheme.errorContainer,
                contentColor = scheme.onErrorContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            painter = painterResource(R.drawable.ic_error),
                            contentDescription = null,
                            tint = scheme.onErrorContainer,
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = GOOGLE_FAILED_BANNER,
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onErrorContainer,
                            )
                            if (googleDetail.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = googleDetail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onErrorContainer,
                                )
                            }
                        }
                    }
                    TextButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = onOpenToken,
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        Text("Use a token", color = scheme.onErrorContainer)
                    }
                }
            }
        }
        Button(
            shapes = ButtonDefaults.shapes(),
            onClick = onGoogle,
            enabled = !state.googleWaiting && !state.validating,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) {
            if (state.googleWaiting) {
                ButtonLoading()
                Spacer(Modifier.width(8.dp))
                Text("Waiting for Google", style = MaterialTheme.typography.titleMedium)
            } else {
                Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                    Text("G", style = MaterialTheme.typography.titleMediumEmphasized)
                }
                Spacer(Modifier.width(8.dp))
                Text("Continue with Google", style = MaterialTheme.typography.titleMedium)
            }
        }
        if (state.googleWaiting) {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onCancelGoogle) { Text("Cancel") }
        }
        Spacer(Modifier.height(8.dp))
        val motion = MaterialTheme.motionScheme
        AnimatedContent(
            targetState = state.tokenOpen,
            transitionSpec = {
                (expandVertically(animationSpec = motion.defaultSpatialSpec()) + fadeIn(animationSpec = motion.defaultEffectsSpec())) togetherWith
                    (shrinkVertically(animationSpec = motion.defaultSpatialSpec()) + fadeOut(animationSpec = motion.defaultEffectsSpec()))
            },
            label = "tokenCard",
        ) { open ->
            if (open) {
                TokenCard(
                    state = state,
                    focusRequester = focusRequester,
                    onClose = onCloseToken,
                    onTokenChange = onTokenChange,
                    onToggleReveal = onToggleReveal,
                    onPaste = onPaste,
                    onSignIn = onSignIn,
                )
            } else {
                FilledTonalButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = onOpenToken,
                    enabled = !state.validating,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_key),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Use a token", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        TextButton(
            shapes = ButtonDefaults.shapes(),
            onClick = onDemo,
            enabled = !state.validating,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) {
            Text("Try the demo", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Unofficial app. Not affiliated with Apollo Social.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.surface)
            .safeDrawingPadding()
            .imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val compact = maxHeight < 560.dp || LocalDensity.current.fontScale >= 1.7f
        if (compact) {
            Column(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(16.dp))
                Wordmark()
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Your friends, today.",
                    style = MaterialTheme.typography.headlineSmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))
                controls()
                Spacer(Modifier.height(16.dp))
            }
        } else {
            Column(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.weight(1f))
                Wordmark()
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Your friends, today.",
                    style = MaterialTheme.typography.headlineSmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.weight(1f))
                controls()
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun Wordmark() {
    val scheme = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val motion = MaterialTheme.motionScheme
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) { alpha.animateTo(1f, motion.defaultEffectsSpec()) }
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val widthPx = with(density) { maxWidth.toPx() }
        val baseStyle = WordmarkStyle.copy(fontSize = 72.sp, lineHeight = 78.sp)
        val measured = measurer.measure(
            text = AnnotatedString("apollo"),
            style = baseStyle,
            maxLines = 1,
            softWrap = false,
        )
        val fit = if (measured.size.width > 0) widthPx / measured.size.width else 1f
        val fontScale = density.fontScale.coerceAtLeast(0.01f)
        val scale = minOf(1f, fit, 1.3f / fontScale)
        val size = 72f * scale
        Text(
            text = "apollo",
            style = WordmarkStyle.copy(fontSize = size.sp, lineHeight = (size * 1.08f).sp),
            color = scheme.onSurface,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .align(Alignment.Center)
                .graphicsLayer { this.alpha = alpha.value }
                .apolloSharedBounds("wordmark")
                .semantics { heading() },
        )
    }
}

@Composable
private fun TokenCard(
    state: SignInUiState,
    focusRequester: FocusRequester,
    onClose: () -> Unit,
    onTokenChange: (String) -> Unit,
    onToggleReveal: () -> Unit,
    onPaste: () -> Unit,
    onSignIn: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Use a token",
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    modifier = Modifier.weight(1f),
                )
                IconButton(shapes = IconButtonDefaults.shapes(), onClick = onClose) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Close token entry",
                    )
                }
            }
            Text(
                text = "Paste an Apollo session token, or the full link you landed on after signing in with Google here.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            LabeledField(
                label = "Token or link",
                value = state.token,
                onValueChange = { if (!state.validating) onTokenChange(it) },
                placeholder = "",
                error = state.error,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done,
                ),
                visualTransformation = if (state.revealed) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailing = {
                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = onToggleReveal, enabled = !state.validating) {
                        Icon(
                            painter = painterResource(
                                if (state.revealed) R.drawable.ic_visibility else R.drawable.ic_visibility_off,
                            ),
                            contentDescription = if (state.revealed) "Hide token" else "Show token",
                        )
                    }
                },
                readOnly = state.validating,
                enabled = true,
                keyboardActions = KeyboardActions(
                    onDone = { if (state.token.isNotBlank() && !state.validating) onSignIn() },
                ),
                focusRequester = focusRequester,
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = onPaste,
                    enabled = !state.validating,
                    modifier = Modifier.height(40.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_content_paste),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Paste")
                }
                Spacer(Modifier.weight(1f))
                val buttonModifier = Modifier.height(40.dp).widthIn(min = 104.dp)
                when {
                    state.success -> Button(shapes = ButtonDefaults.shapes(), onClick = {}, enabled = false, modifier = buttonModifier) {
                        Icon(
                            painter = painterResource(R.drawable.ic_check),
                            contentDescription = "Signed in",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    state.retryable -> Button(
                        shapes = ButtonDefaults.shapes(),
                        onClick = onSignIn,
                        enabled = state.token.isNotBlank(),
                        modifier = buttonModifier,
                    ) { Text("Try again") }
                    state.validating -> Button(
                        shapes = ButtonDefaults.shapes(),
                        onClick = {},
                        enabled = false,
                        modifier = buttonModifier.semantics { stateDescription = "Checking token" },
                    ) {
                        ButtonLoading()
                    }
                    else -> Button(
                        shapes = ButtonDefaults.shapes(),
                        onClick = onSignIn,
                        enabled = state.token.isNotBlank(),
                        modifier = buttonModifier,
                    ) { Text("Sign in") }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_lock),
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Checked with Apollo, then stored encrypted on this phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
