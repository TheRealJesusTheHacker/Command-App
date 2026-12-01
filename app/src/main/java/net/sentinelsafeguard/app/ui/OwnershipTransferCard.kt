package net.sentinelsafeguard.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import net.sentinelsafeguard.app.R
import net.sentinelsafeguard.app.data.api.ownershipStatus
import net.sentinelsafeguard.app.data.api.ownershipTransfer
import net.sentinelsafeguard.app.ui.theme.SentinelDanger
import net.sentinelsafeguard.app.ui.theme.SentinelMuted
import net.sentinelsafeguard.app.ui.theme.SentinelSurfaceLow

/**
 * OWNERSHIP-TRANSFER-2026-11-30 (Command App 1.7.30): the
 * ownership-transfer flow — the app mirror of the web's
 * Admin → Members → Moderate (own account) → Owner badge
 * row control, carried onto the app's own account surfaces:
 * Settings in the Command shell (content form) and My
 * Profile in the portal shell (card form), the same two
 * seats the per-account recovery-code flow took in 1.7.28.
 *
 * HOLDER-ONLY BY CONSTRUCTION: the surface loads GET
 * /api/app/admin/ownership and renders NOTHING unless the
 * payload answers isOwner && transferAvailable — the
 * server withholds the recipient list from everyone else,
 * and no local user id, name, or badge boolean is ever
 * consulted (OwnershipLogic carries the gate).
 *
 * THE FLOW mirrors the web's three deliberate acts inside
 * one dialog: pick the recipient → the caller's OWN
 * passphrase + a live TOTP code (always both) → type the
 * recipient's exact sign-in name and confirm. Nothing
 * submits on a single tap. The server's answers render
 * verbatim: the success message on the done step (then
 * /api/app/me is re-fetched and the surface re-reads its
 * status, so it leaves itself in the new truth — the
 * caller is no longer the owner and the control is gone),
 * and every refusal in the dialog's error line, in the
 * server's own words, with the flow still open.
 *
 * CONSEQUENCES (AUDIT-E1-H1-2026-12-01): the transfer
 * moves control, not just the badge — the recipient
 * takes the OWNER role in the same transaction, the
 * caller's role becomes Admin, and the caller is signed
 * out everywhere (web sessions ended, app devices
 * revoked, this device included — so after a transfer
 * lands here, the re-read above rides the standing
 * session-expired path and the caller signs back in as
 * Admin). The static copy states exactly this, in the
 * web dialog's own facts; the success message itself
 * still renders verbatim from the server.
 *
 * TRUST MOMENT: no confetti, no celebration motion — plain
 * grave copy, red reserved for the entry action and the
 * final confirm. The passphrase and code live only in this
 * dialog's state and are cleared on EVERY exit path
 * (dismiss, refusal, success) — never persisted, never
 * logged (the API layer's hygiene pin covers the sinks).
 */
@Composable
fun OwnershipTransferContent(viewModel: AppViewModel) {
    var status by remember { mutableStateOf<OwnershipLogic.Status?>(null) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(reload) {
        status = try {
            OwnershipLogic.parseStatus(viewModel.api.ownershipStatus())
        } catch (e: Exception) {
            null
        }
    }
    val current = status
    if (current != null && current.visible) {
        OwnershipTransferBlock(viewModel, current) {
            viewModel.refreshMe()
            reload++
        }
    }
}

/** The card form of the flow for card-based surfaces (the
 *  portal's My Profile): the card itself renders only for
 *  the badge holder — a non-holder sees no card at all. */
@Composable
fun OwnershipTransferCard(viewModel: AppViewModel) {
    var status by remember { mutableStateOf<OwnershipLogic.Status?>(null) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(reload) {
        status = try {
            OwnershipLogic.parseStatus(viewModel.api.ownershipStatus())
        } catch (e: Exception) {
            null
        }
    }
    val current = status
    if (current != null && current.visible) {
        MirrorCard(stringResource(R.string.ownership_title)) {
            OwnershipTransferBlock(viewModel, current) {
                viewModel.refreshMe()
                reload++
            }
        }
    }
}

@Composable
private fun OwnershipTransferBlock(
    viewModel: AppViewModel,
    status: OwnershipLogic.Status,
    onTransferred: () -> Unit,
) {
    var flowOpen by remember { mutableStateOf(false) }
    Text(
        stringResource(R.string.ownership_explainer),
        color = SentinelMuted,
    )
    Spacer(Modifier.height(8.dp))
    Button(
        onClick = { flowOpen = true },
        colors = ButtonDefaults.buttonColors(containerColor = SentinelDanger),
    ) { Text(stringResource(R.string.ownership_button)) }
    if (flowOpen) {
        OwnershipTransferDialog(
            viewModel = viewModel,
            status = status,
            onDismiss = { flowOpen = false },
            onTransferred = {
                flowOpen = false
                onTransferred()
            },
        )
    }
}

@Composable
private fun OwnershipTransferDialog(
    viewModel: AppViewModel,
    status: OwnershipLogic.Status,
    onDismiss: () -> Unit,
    onTransferred: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(0) }
    var recipient by remember { mutableStateOf<OwnershipLogic.Recipient?>(null) }
    var passphrase by remember { mutableStateOf("") }
    var totpCode by remember { mutableStateOf("") }
    var confirmName by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var doneMessage by remember { mutableStateOf<String?>(null) }
    val failedText = stringResource(R.string.ownership_failed)

    fun clearSecrets() {
        passphrase = ""
        totpCode = ""
        confirmName = ""
    }

    fun close() {
        clearSecrets()
        onDismiss()
    }

    fun submit() {
        val target = recipient ?: return
        busy = true
        scope.launch {
            try {
                val r = viewModel.api.ownershipTransfer(
                    target.id, passphrase, totpCode, confirmName,
                )
                clearSecrets()
                doneMessage = OwnershipLogic.successMessage(r)
                error = null
            } catch (e: Exception) {
                // The passphrase and the (now spent or wrong)
                // code never survive a completed attempt; the
                // typed name stays so a name-only refusal can
                // be corrected without re-picking everything.
                passphrase = ""
                totpCode = ""
                error = plainError(e, failedText)
            } finally {
                busy = false
            }
        }
    }

    val title = when {
        doneMessage != null -> stringResource(R.string.ownership_title)
        step == 0 -> stringResource(R.string.ownership_recipient_title)
        step == 1 -> stringResource(R.string.ownership_credentials_title)
        else -> stringResource(
            R.string.ownership_confirm_title,
            recipient?.displayName ?: "",
        )
    }

    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                when {
                    doneMessage != null -> {
                        Text(doneMessage!!)
                    }
                    step == 0 -> {
                        Text(
                            stringResource(R.string.ownership_recipient_body),
                            color = SentinelMuted,
                        )
                        Spacer(Modifier.height(8.dp))
                        status.recipients.forEach { candidate ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(
                                        selected = recipient?.id == candidate.id,
                                        onClick = { recipient = candidate },
                                    )
                                    .padding(vertical = 4.dp),
                            ) {
                                RadioButton(
                                    selected = recipient?.id == candidate.id,
                                    onClick = { recipient = candidate },
                                )
                                Column(Modifier.padding(start = 8.dp)) {
                                    Text(candidate.displayName)
                                    if (candidate.role.isNotBlank()) {
                                        Text(
                                            candidate.role,
                                            color = SentinelMuted,
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    step == 1 -> {
                        Text(
                            stringResource(R.string.ownership_credentials_body),
                            color = SentinelMuted,
                        )
                        OutlinedTextField(
                            value = passphrase,
                            onValueChange = { passphrase = it },
                            label = {
                                Text(stringResource(R.string.ownership_passphrase_label))
                            },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                unfocusedContainerColor = SentinelSurfaceLow,
                                focusedContainerColor = SentinelSurfaceLow,
                            ),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        )
                        OutlinedTextField(
                            value = totpCode,
                            onValueChange = {
                                totpCode = it.filter { c -> c.isDigit() }.take(6)
                            },
                            label = {
                                Text(stringResource(R.string.ownership_totp_label))
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.NumberPassword,
                            ),
                            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                unfocusedContainerColor = SentinelSurfaceLow,
                                focusedContainerColor = SentinelSurfaceLow,
                            ),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        )
                    }
                    else -> {
                        Text(
                            stringResource(
                                R.string.ownership_confirm_body,
                                recipient?.displayName ?: "",
                            ),
                            color = SentinelMuted,
                        )
                        OutlinedTextField(
                            value = confirmName,
                            onValueChange = { confirmName = it },
                            label = {
                                Text(stringResource(R.string.ownership_confirm_name_label))
                            },
                            singleLine = true,
                            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                unfocusedContainerColor = SentinelSurfaceLow,
                                focusedContainerColor = SentinelSurfaceLow,
                            ),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        )
                    }
                }
                ActionErrorText(error)
            }
        },
        confirmButton = {
            when {
                doneMessage != null -> Button(
                    onClick = {
                        clearSecrets()
                        onTransferred()
                    },
                ) { Text(stringResource(R.string.ownership_done)) }
                step == 0 -> Button(
                    onClick = { step = 1 },
                    enabled = recipient != null,
                ) { Text(stringResource(R.string.ownership_continue)) }
                step == 1 -> Button(
                    onClick = { step = 2 },
                    enabled = OwnershipLogic.credentialsReady(
                        recipient?.id, passphrase, totpCode,
                    ),
                ) { Text(stringResource(R.string.ownership_continue)) }
                else -> Button(
                    onClick = { submit() },
                    enabled = !busy && OwnershipLogic.confirmReady(confirmName),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SentinelDanger,
                    ),
                ) { Text(stringResource(R.string.ownership_confirm_button)) }
            }
        },
        dismissButton = {
            if (doneMessage == null) {
                TextButton(
                    onClick = {
                        if (step == 0) close() else step--
                    },
                    enabled = !busy,
                ) {
                    Text(
                        stringResource(
                            if (step == 0) {
                                R.string.ownership_cancel
                            } else {
                                R.string.ownership_back
                            },
                        ),
                    )
                }
            }
        },
    )
}
