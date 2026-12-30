package dev.blahaj.apollo.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.client.PhoneStatus
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.userMessage
import dev.blahaj.apollo.ui.components.ApolloSheet
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.ConfirmDialog
import kotlinx.coroutines.launch

/**
 * Phone status & verification sheet. Checks GET /phone first and gates the verification flow
 * cleanly whenever the server reports available = false.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PhoneSheet(
    repo: ApolloRepository,
    onMessage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<PhoneStatus?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var phoneInput by remember { mutableStateOf("") }
    var codeInput by remember { mutableStateOf("") }
    var codeSent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var askRemove by remember { mutableStateOf(false) }

    fun refreshStatus() {
        loading = true
        error = null
        scope.launch {
            repo.getPhoneStatus()
                .onSuccess {
                    status = it
                    loading = false
                }
                .onFailure {
                    error = it.userMessage()
                    loading = false
                }
        }
    }

    LaunchedEffect(Unit) { refreshStatus() }

    if (askRemove) {
        ConfirmDialog(
            title = "Remove phone number?",
            body = "Friends will no longer be able to match your phone number from contacts.",
            confirm = "Remove",
            destructive = true,
            onConfirm = {
                askRemove = false
                busy = true
                scope.launch {
                    repo.removePhoneNumber()
                        .onSuccess {
                            busy = false
                            onMessage("Phone number removed")
                            refreshStatus()
                        }
                        .onFailure {
                            busy = false
                            onMessage(it.userMessage())
                        }
                }
            },
            onDismiss = { askRemove = false },
        )
    }

    ApolloSheet(title = "Phone & contacts", onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val current = status
            when {
                loading -> Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                    CenterLoading()
                }
                error != null -> {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = ::refreshStatus, modifier = Modifier.fillMaxWidth()) {
                        Text("Try again")
                    }
                }
                current == null || !current.available -> {
                    Text(
                        text = "Phone verification and contact matching aren't enabled on Apollo yet.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = "Share your @handle to add friends in the meantime.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                current.verified -> {
                    Text(
                        text = "Your phone number is verified for contact matching.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    OutlinedButton(
                        enabled = !busy,
                        onClick = { askRemove = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Remove phone number")
                    }
                }
                else -> {
                    Text(
                        text = "Verify your phone number (E.164 format, e.g. +447700900000) to match contacts.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = phoneInput,
                        onValueChange = { phoneInput = it },
                        label = { Text("Phone number") },
                        singleLine = true,
                        enabled = !busy && !codeSent,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (codeSent) {
                        OutlinedTextField(
                            value = codeInput,
                            onValueChange = { codeInput = it },
                            label = { Text("Verification code") },
                            singleLine = true,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            shapes = ButtonDefaults.shapes(),
                            enabled = !busy && codeInput.isNotBlank(),
                            onClick = {
                                busy = true
                                scope.launch {
                                    repo.checkPhoneVerification(phoneInput.trim(), codeInput.trim())
                                        .onSuccess {
                                            busy = false
                                            onMessage("Phone verified")
                                            refreshStatus()
                                        }
                                        .onFailure {
                                            busy = false
                                            onMessage(it.userMessage())
                                        }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (busy) "Verifying..." else "Verify code")
                        }
                    } else {
                        Button(
                            shapes = ButtonDefaults.shapes(),
                            enabled = !busy && phoneInput.isNotBlank(),
                            onClick = {
                                busy = true
                                scope.launch {
                                    repo.startPhoneVerification(phoneInput.trim())
                                        .onSuccess {
                                            busy = false
                                            codeSent = true
                                            onMessage("Verification code sent")
                                        }
                                        .onFailure {
                                            busy = false
                                            onMessage(it.userMessage())
                                        }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (busy) "Sending..." else "Send verification code")
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
