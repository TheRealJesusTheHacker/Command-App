package net.sentinelsafeguard.app.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import net.sentinelsafeguard.app.R
import net.sentinelsafeguard.app.data.api.changePassphrase
import net.sentinelsafeguard.app.data.api.totpConfirm
import net.sentinelsafeguard.app.data.api.totpEnroll
import net.sentinelsafeguard.app.ui.theme.SentinelMuted
import net.sentinelsafeguard.app.ui.theme.SentinelSurfaceLow

/**
 * APP-PARITY-B1-2026-11-30 (Command App 1.7.32): the own-account
 * security flows — the app twins of web's changepassphrase /
 * enrolltotp / confirmtotp (contract §1.5). One content pair,
 * two seats: Settings → Sign-in & security (voluntary) and the
 * forced-flow screens AppRoot confines a flagged session to
 * (the route-aware _app_blocked_flow mirror). The server is
 * the gate throughout; its answers render verbatim.
 */

@Composable
private fun fieldColors() = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
    unfocusedContainerColor = SentinelSurfaceLow,
    focusedContainerColor = SentinelSurfaceLow,
)

/**
 * Change passphrase. On success the handler has revoked EVERY
 * app device on the account including this one, so success is
 * the end of this session by the server's design: the form
 * gives way to the server's own message and the one way
 * forward — sign in again with the new passphrase. The
 * passphrases ride the one request body and clear on every
 * exit path (success and refusal alike); they are never
 * logged or persisted.
 */
@Composable
fun ChangePassphraseContent(viewModel: AppViewModel) {
    var current by remember { mutableStateOf("") }
    var newPass by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var doneMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val failedText = stringResource(R.string.account_passphrase_failed)

    val done = doneMessage
    if (done != null) {
        Text(
            done,
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.account_passphrase_done_note),
            color = SentinelMuted,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { viewModel.signOut { } },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.account_sign_in_again)) }
        return
    }

    Text(
        stringResource(R.string.account_passphrase_explainer),
        color = SentinelMuted,
        style = MaterialTheme.typography.bodyMedium,
    )
    OutlinedTextField(
        value = current,
        onValueChange = { current = it },
        label = { Text(stringResource(R.string.account_current_passphrase_label)) },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true,
        colors = fieldColors(),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    )
    OutlinedTextField(
        value = newPass,
        onValueChange = { newPass = it },
        label = { Text(stringResource(R.string.account_new_passphrase_label)) },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true,
        colors = fieldColors(),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    )
    OutlinedTextField(
        value = confirm,
        onValueChange = { confirm = it },
        label = { Text(stringResource(R.string.account_confirm_passphrase_label)) },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true,
        colors = fieldColors(),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    )
    if (newPass.isNotEmpty() && confirm.isNotEmpty() && newPass != confirm) {
        Text(
            stringResource(R.string.account_passphrase_mismatch),
            color = SentinelMuted,
            style = MaterialTheme.typography.bodySmall,
        )
    }
    Button(
        onClick = {
            busy = true
            error = null
            scope.launch {
                try {
                    val r = viewModel.api.changePassphrase(current, newPass)
                    doneMessage = Phase3Logic.str(r, "message")
                        .ifBlank { "Passphrase changed." }
                } catch (e: Exception) {
                    error = plainError(e, failedText)
                } finally {
                    current = ""
                    newPass = ""
                    confirm = ""
                    busy = false
                }
            }
        },
        enabled = !busy &&
            ParityB1Logic.passphraseChangeReady(current, newPass, confirm),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Text(
            stringResource(
                if (busy) R.string.account_passphrase_saving
                else R.string.account_passphrase_button
            ),
        )
    }
    ActionErrorText(error)
}

/**
 * Two-factor enrollment. Start (or restart) asks the server
 * for a pending secret — shown exactly once, here: the manual
 * key in large type with a copy button, and the otpauth URI
 * copyable for desktop authenticators (the app carries no QR
 * renderer; the key IS the secret the web's QR encodes). An
 * already-active factor keeps working until the new code
 * confirms, so restarting is safe. Confirm sends the 6-digit
 * code; the server's answer renders verbatim and /me is
 * re-read so every surface (and a forced flow confining this
 * session) settles into the new truth.
 */
@Composable
fun TotpEnrollmentContent(viewModel: AppViewModel) {
    var start by remember { mutableStateOf<ParityB1Logic.EnrollStart?>(null) }
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val failedText = stringResource(R.string.account_totp_failed)
    val copyLabel = stringResource(R.string.account_copy)
    val enrolled = viewModel.me?.user?.totpEnrolled == true

    if (notice != null) {
        Text(
            notice!!,
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(8.dp))
    }
    val pending = start
    if (pending == null) {
        Text(
            stringResource(
                if (enrolled) R.string.account_totp_on_explainer
                else R.string.account_totp_off_explainer
            ),
            color = SentinelMuted,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                busy = true
                error = null
                scope.launch {
                    try {
                        start = ParityB1Logic.parseEnrollStart(
                            viewModel.api.totpEnroll(),
                        )
                        code = ""
                        notice = null
                    } catch (e: Exception) {
                        error = plainError(e, failedText)
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                stringResource(
                    when {
                        busy -> R.string.account_totp_starting
                        enrolled -> R.string.account_totp_restart_button
                        else -> R.string.account_totp_start_button
                    }
                ),
            )
        }
    } else {
        if (pending.message.isNotBlank()) {
            Text(
                pending.message,
                color = SentinelMuted,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
        }
        Text(
            stringResource(R.string.account_totp_key_label),
            color = SentinelMuted,
            style = MaterialTheme.typography.labelLarge,
        )
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                pending.manualKey,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            // E2 M-5 (1.7.37): the manual key IS the TOTP seed
            // and the otpauth URI carries it — both copy
            // through the SENSITIVE clipboard path
            // (EXTRA_IS_SENSITIVE), never the plain one.
            TextButton(onClick = {
                copySensitive(context, pending.manualKey)
            }) { Text(copyLabel) }
        }
        OutlinedButton(onClick = {
            copySensitive(context, pending.otpauthUri)
        }) { Text(stringResource(R.string.account_totp_copy_uri)) }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = code,
            onValueChange = { code = it.filter { c -> c.isDigit() }.take(6) },
            label = { Text(stringResource(R.string.account_totp_code_label)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            colors = fieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                busy = true
                error = null
                scope.launch {
                    try {
                        val r = viewModel.api.totpConfirm(code)
                        notice = Phase3Logic.str(r, "message")
                            .ifBlank { "Two-factor authentication is on." }
                        start = null
                        code = ""
                        viewModel.refreshMe()
                    } catch (e: Exception) {
                        error = plainError(e, failedText)
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy && ParityB1Logic.totpCodeReady(code),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                stringResource(
                    if (busy) R.string.account_totp_confirming
                    else R.string.account_totp_confirm_button
                ),
            )
        }
        TextButton(
            onClick = {
                start = null
                code = ""
                error = null
            },
            enabled = !busy,
        ) { Text(stringResource(R.string.account_totp_cancel)) }
    }
    ActionErrorText(error)
}

/** The card form of [ChangePassphraseContent] for card-based
 *  surfaces; Settings renders the contents directly under its
 *  section headers instead. */
@Composable
fun ChangePassphraseCard(viewModel: AppViewModel) {
    MirrorCard(stringResource(R.string.account_passphrase_title)) {
        ChangePassphraseContent(viewModel)
    }
}

@Composable
fun TotpEnrollmentCard(viewModel: AppViewModel) {
    MirrorCard(stringResource(R.string.account_totp_title)) {
        TotpEnrollmentContent(viewModel)
    }
}
