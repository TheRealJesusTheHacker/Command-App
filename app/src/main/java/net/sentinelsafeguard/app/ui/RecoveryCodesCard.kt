package net.sentinelsafeguard.app.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import net.sentinelsafeguard.app.R
import net.sentinelsafeguard.app.data.api.adminRecoveryCodes
import net.sentinelsafeguard.app.ui.theme.SentinelMuted
import net.sentinelsafeguard.app.ui.theme.SentinelSurfaceLow

/**
 * SOC2-G07-2026-11-25 (Command App 1.7.28): per-account
 * recovery-code regeneration — the SAME flow the Admin
 * console's Security section has always carried (current
 * passphrase gate, codes shown ONCE, in-session only, never
 * persisted or logged), now surfaced where EVERY signed-in
 * account reaches it: Settings in the Command shell and My
 * Profile in the portal shell. Since the G-07 deploy the
 * handler (a_regeneraterecoverycodes) admits any signed-in
 * account regenerating ITS OWN codes — it still verifies the
 * current passphrase and invalidates every prior unused code.
 * The server stays the gate: a refusal renders in its own
 * words through [plainError].
 */
@Composable
fun RecoveryCodesContent(viewModel: AppViewModel) {
    var currentPass by remember { mutableStateOf("") }
    var codes by remember { mutableStateOf<List<String>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val failedText = stringResource(R.string.recovery_codes_failed)
    val copyLabel = stringResource(R.string.recovery_codes_copy)
    Text(
        stringResource(R.string.recovery_codes_explainer),
        color = SentinelMuted,
    )
    OutlinedTextField(
        value = currentPass,
        onValueChange = { currentPass = it },
        label = { Text(stringResource(R.string.recovery_codes_passphrase_label)) },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true,
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = SentinelSurfaceLow,
            focusedContainerColor = SentinelSurfaceLow,
        ),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    )
    Button(
        onClick = {
            busy = true
            scope.launch {
                try {
                    val r = viewModel.api.adminRecoveryCodes(currentPass)
                    currentPass = ""
                    codes = Phase8bLogic.recoveryCodeLines(r)
                    error = null
                } catch (e: Exception) {
                    currentPass = ""
                    error = plainError(e, failedText)
                } finally {
                    busy = false
                }
            }
        },
        enabled = !busy && currentPass.isNotEmpty(),
    ) { Text(stringResource(R.string.recovery_codes_button)) }
    if (codes.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
    }
    codes.forEach { code ->
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                code,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            // E2 M-5 (1.7.37): a recovery code is a standalone
            // account-recovery credential — it copies through
            // the SENSITIVE clipboard path (EXTRA_IS_SENSITIVE),
            // never the plain one.
            TextButton(onClick = { copySensitive(context, code) }) {
                Text(copyLabel)
            }
        }
    }
    if (codes.isNotEmpty()) {
        // E2 M-5 (1.7.37): Done clears the on-screen codes AND
        // the clipboard — the last copied code does not linger
        // in clipboard history after the codes are dismissed.
        OutlinedButton(onClick = {
            codes = emptyList()
            clearClipboard(context)
        }) {
            Text(stringResource(R.string.recovery_codes_done))
        }
    }
    ActionErrorText(error)
}

/** The card form of [RecoveryCodesContent] for card-based
 *  surfaces (the portal's My Profile). Settings renders the
 *  content directly under its own section header instead. */
@Composable
fun RecoveryCodesCard(viewModel: AppViewModel) {
    MirrorCard(stringResource(R.string.recovery_codes_title)) {
        RecoveryCodesContent(viewModel)
    }
}
