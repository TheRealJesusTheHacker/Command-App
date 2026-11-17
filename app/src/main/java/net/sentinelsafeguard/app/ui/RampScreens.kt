package net.sentinelsafeguard.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import net.sentinelsafeguard.app.R
import net.sentinelsafeguard.app.data.api.rampFinance
import net.sentinelsafeguard.app.data.api.rampSaveCredentials
import net.sentinelsafeguard.app.data.api.rampStatus
import net.sentinelsafeguard.app.data.api.rampSyncNow
import net.sentinelsafeguard.app.data.api.rampTestConnection
import net.sentinelsafeguard.app.ui.theme.SentinelMuted

/**
 * RAMP-180 (Command App 1.7.10): the Ramp mirror — Admin →
 * Ramp (owner-only) and the Finance view, native twins of the
 * web's admRamp panel and rampfin view (Ramp Phase 1).
 *
 * SECRECY (the AdminScreens discipline, applied to Ramp): the
 * Client ID and Client Secret are WRITE-ONLY inputs — typed
 * into local form state, sent once in the save request, and
 * cleared the moment the save call returns. They are never
 * read back (the status payload carries only whether they are
 * installed), never pre-filled, never rendered after entry,
 * never persisted, and never passed to Diagnostics or any log.
 */

// ---- shared result reading ----

/** A 2xx body whose `ok` is false carries the refusal in the
 *  server's own words (`error`, falling back to `message`) —
 *  the same dialect callJson surfaces for thrown refusals. */
private fun resultRefusal(obj: JsonObject): String? {
    if (Phase3Logic.bool(obj, "ok") == false) {
        return Phase3Logic.str(obj, "error")
            .ifBlank { Phase3Logic.str(obj, "message") }
            .ifBlank { null }
    }
    return null
}

private fun resultMessage(obj: JsonObject): String =
    Phase3Logic.str(obj, "message")

// ---- Admin → Ramp ----

@Composable
fun AdminRampPanel(viewModel: AppViewModel) {
    val title = stringResource(R.string.ramp_panel_title)
    if (!RampLogic.ownerVisible(viewModel.me?.user)) {
        // The console hides this section for non-owner sessions;
        // this line is the belt-and-braces render if the section
        // is ever reached directly (the web panel's own words).
        MirrorCard(title) {
            Text(
                stringResource(R.string.ramp_owner_only),
                color = SentinelMuted,
            )
        }
        return
    }
    var status by remember { mutableStateOf<RampLogic.Status?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableStateOf(0) }
    LaunchedEffect(reloadKey) {
        try {
            status = RampLogic.parseStatus(viewModel.api.rampStatus())
            loadFailed = false
        } catch (e: Exception) {
            // The web panel's load-failure line, verbatim.
            loadFailed = true
        }
    }
    MirrorCard(title) {
        Text(
            stringResource(R.string.ramp_panel_intro),
            color = SentinelMuted,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(8.dp))
        when {
            loadFailed -> Text(
                stringResource(R.string.ramp_status_owner_only),
                color = MaterialTheme.colorScheme.error,
            )
            status == null -> SkeletonLines(3)
            else -> RampPanelBody(viewModel, status!!) { fresh ->
                status = fresh
            }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedButton(onClick = { reloadKey++ }) {
            Text(stringResource(R.string.ramp_refresh))
        }
    }
}

@Composable
private fun RampPanelBody(
    viewModel: AppViewModel,
    status: RampLogic.Status,
    onStatus: (RampLogic.Status) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var clientId by remember { mutableStateOf("") }
    var clientSecret by remember { mutableStateOf("") }
    var environment by remember { mutableStateOf(status.environment) }
    var envTouched by remember { mutableStateOf(false) }
    LaunchedEffect(status.environment) {
        if (!envTouched) environment = status.environment
    }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    // Action copy hoisted for the click lambdas (web's words,
    // resource-backed like every 1.7.7+ surface).
    val pasteBoth = stringResource(R.string.ramp_paste_both)
    val savedFallback = stringResource(R.string.ramp_saved_fallback)
    val saveFailedFallback = stringResource(R.string.ramp_save_failed_fallback)
    val testingMsg = stringResource(R.string.ramp_testing)
    val testOkFallback = stringResource(R.string.ramp_test_ok_fallback)
    val testCouldNotRun = stringResource(R.string.ramp_test_could_not_run)
    val syncingMsg = stringResource(R.string.ramp_syncing)
    val syncNotConfigured = stringResource(R.string.ramp_sync_not_configured)
    val syncFinishedFallback = stringResource(R.string.ramp_sync_finished_fallback)
    val syncCouldNotRun = stringResource(R.string.ramp_sync_could_not_run)

    // The web detail grid, same labels, same order.
    DetailLine(
        stringResource(R.string.ramp_label_configured),
        stringResource(if (status.configured) R.string.ramp_yes else R.string.ramp_no),
    )
    DetailLine(
        stringResource(R.string.ramp_label_environment),
        RampLogic.environmentLabel(status.environment),
    )
    DetailLine(
        stringResource(R.string.ramp_label_credentials_set),
        RampLogic.credentialsSetText(status),
    )
    DetailLine(
        stringResource(R.string.ramp_label_last_test),
        RampLogic.lastTestText(status),
    )
    DetailLine(
        stringResource(R.string.ramp_label_last_sync),
        RampLogic.lastSyncText(status),
    )
    DetailLine(
        stringResource(R.string.ramp_label_synced_records),
        stringResource(
            R.string.ramp_synced_records_value,
            status.counts.accounts,
            status.counts.transactions,
            status.counts.transfers,
            status.counts.bills,
        ),
    )
    if (status.lastTestDetail.isNotBlank()) {
        Text(
            status.lastTestDetail,
            color = SentinelMuted,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    if (status.lastSyncDetail.isNotBlank()) {
        Text(
            status.lastSyncDetail,
            color = SentinelMuted,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    if (!status.configured) {
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.ramp_not_connected_error),
            color = MaterialTheme.colorScheme.error,
        )
    }
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = clientId,
        onValueChange = { clientId = it },
        label = { Text(stringResource(R.string.ramp_client_id)) },
        placeholder = { Text(stringResource(R.string.ramp_client_id_hint)) },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    )
    OutlinedTextField(
        value = clientSecret,
        onValueChange = { clientSecret = it },
        label = { Text(stringResource(R.string.ramp_client_secret)) },
        placeholder = { Text(stringResource(R.string.ramp_client_secret_hint)) },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    )
    ChoiceMenu(
        stringResource(R.string.ramp_label_environment),
        environment,
        RampLogic.ENVIRONMENTS,
    ) { picked ->
        environment = picked
        envTouched = true
    }
    Spacer(Modifier.height(8.dp))
    Row {
        Button(
            enabled = !busy,
            onClick = {
                if (clientId.isBlank() || clientSecret.isBlank()) {
                    // The web shell's own client-side line; the
                    // fields stay as typed, as web's do.
                    error = pasteBoth
                    message = null
                    return@Button
                }
                busy = true
                message = null
                error = null
                val id = clientId
                val secret = clientSecret
                val env = environment
                scope.launch {
                    try {
                        val r = viewModel.api.rampSaveCredentials(id, secret, env)
                        // Write-only: cleared the moment the save
                        // call returns, whatever it answered.
                        clientId = ""
                        clientSecret = ""
                        val refusal = resultRefusal(r)
                        if (refusal != null) {
                            error = refusal
                        } else {
                            onStatus(RampLogic.parseStatus(r))
                            message = resultMessage(r)
                                .ifBlank { savedFallback }
                        }
                    } catch (e: Exception) {
                        error = plainError(e, saveFailedFallback)
                    } finally {
                        busy = false
                    }
                }
            },
        ) { Text(stringResource(R.string.ramp_save)) }
        OutlinedButton(
            enabled = !busy,
            onClick = {
                busy = true
                message = testingMsg
                error = null
                scope.launch {
                    try {
                        val r = viewModel.api.rampTestConnection()
                        val refusal = resultRefusal(r)
                        if (refusal != null) {
                            error = refusal
                            message = null
                        } else {
                            message = resultMessage(r)
                                .ifBlank { testOkFallback }
                            onStatus(RampLogic.parseStatus(r))
                        }
                    } catch (e: Exception) {
                        error = plainError(e, testCouldNotRun)
                        message = null
                    } finally {
                        busy = false
                    }
                }
            },
        ) { Text(stringResource(R.string.ramp_test)) }
        OutlinedButton(
            enabled = !busy,
            onClick = {
                busy = true
                message = syncingMsg
                error = null
                scope.launch {
                    try {
                        val r = viewModel.api.rampSyncNow()
                        if (Phase3Logic.bool(r, "configured") == false) {
                            error = syncNotConfigured
                            message = null
                        } else {
                            val refusal = resultRefusal(r)
                            if (refusal != null) {
                                error = refusal
                                message = null
                            } else {
                                message = resultMessage(r)
                                    .ifBlank { syncFinishedFallback }
                                val errs = Phase3Logic.arr(r, "errors")
                                if (errs.isNotEmpty()) {
                                    error = errs.joinToString(" · ") { e ->
                                        Phase3Logic.str(e, "section") + ": " +
                                            Phase3Logic.str(e, "error")
                                    }
                                }
                                onStatus(RampLogic.parseStatus(r))
                            }
                        }
                    } catch (e: Exception) {
                        error = plainError(e, syncCouldNotRun)
                        message = null
                    } finally {
                        busy = false
                    }
                }
            },
        ) { Text(stringResource(R.string.ramp_sync)) }
    }
    if (message != null) {
        Spacer(Modifier.height(6.dp))
        Text(message!!)
    }
    ActionErrorText(error)
    Spacer(Modifier.height(8.dp))
    Text(
        stringResource(R.string.ramp_panel_footer),
        color = SentinelMuted,
        style = MaterialTheme.typography.bodySmall,
    )
}

// ---- Finance view ----

@Composable
fun RampFinanceScreen(viewModel: AppViewModel, nav: NavController) {
    var finance by remember { mutableStateOf<RampLogic.Finance?>(null) }
    var refusal by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    val teamOnly = stringResource(R.string.ramp_finance_team_only)
    LaunchedEffect(reloadKey) {
        try {
            val payload = viewModel.api.rampFinance()
            if (RampLogic.financeAuthorized(payload)) {
                finance = RampLogic.parseFinance(payload)
                refusal = null
            } else {
                // A payload without the gate flag renders no
                // bank data — only the refusal line.
                finance = null
                refusal = teamOnly
            }
        } catch (e: Exception) {
            // The server's refusal words ride the exception
            // (callJson surfaces message/error verbatim).
            finance = null
            refusal = plainError(e, teamOnly)
        }
    }
    Column(Modifier.fillMaxSize()) {
        MirrorHeader(
            title = stringResource(R.string.ramp_finance_title),
            subtitle = stringResource(R.string.ramp_finance_subtitle),
        )
        LazyColumn(Modifier.fillMaxSize()) {
            when {
                refusal != null -> item {
                    MirrorCard(stringResource(R.string.ramp_finance_title)) {
                        Text(refusal!!, color = SentinelMuted)
                    }
                }
                finance == null -> item {
                    MirrorCard(stringResource(R.string.ramp_finance_title)) {
                        SkeletonLines(3)
                    }
                }
                else -> {
                    val fin = finance!!
                    if (!fin.state.configured) {
                        item {
                            MirrorCard(stringResource(R.string.ramp_finance_not_connected_title)) {
                                Text(
                                    stringResource(R.string.ramp_finance_not_connected_body),
                                    color = SentinelMuted,
                                )
                            }
                        }
                    }
                    item { RampAccountsCard(fin) }
                    item { RampActivityCard(fin) }
                    if (fin.transfers.isNotEmpty()) {
                        item { RampTransfersCard(fin) }
                    }
                    item { RampBillsCard(fin) }
                }
            }
            item {
                OutlinedButton(onClick = { reloadKey++ }) {
                    Text(stringResource(R.string.ramp_refresh))
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun RampAccountsCard(fin: RampLogic.Finance) {
    MirrorCard(stringResource(R.string.ramp_finance_accounts)) {
        if (fin.accounts.isEmpty()) {
            Text(
                stringResource(R.string.ramp_finance_no_accounts),
                color = SentinelMuted,
            )
        }
        fin.accounts.forEach { account ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        account.displayName.ifBlank {
                            stringResource(R.string.ramp_finance_account_fallback)
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        account.subLine,
                        color = SentinelMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        RampLogic.money(account.balanceCents),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (account.balanceDate.isNotBlank()) {
                            stringResource(
                                R.string.ramp_finance_available,
                                RampLogic.dateSlice(account.balanceDate),
                            )
                        } else {
                            stringResource(R.string.ramp_finance_no_balance)
                        },
                        color = SentinelMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(
                R.string.ramp_finance_last_sync,
                RampLogic.lastSyncStamp(fin.state)
                    ?: stringResource(R.string.ramp_finance_never),
            ),
            color = SentinelMuted,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun RampActivityCard(fin: RampLogic.Finance) {
    MirrorCard(stringResource(R.string.ramp_finance_activity)) {
        if (fin.transactions.isEmpty()) {
            Text(
                stringResource(R.string.ramp_finance_no_activity),
                color = SentinelMuted,
            )
        }
        fin.transactions.forEach { row ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        row.merchant.ifBlank { "—" },
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        listOf(
                            RampLogic.dateSlice(row.occurredAt),
                            stringResource(
                                if (row.isBank) R.string.ramp_finance_source_bank
                                else R.string.ramp_finance_source_card,
                            ),
                            row.state,
                            row.category,
                        ).filter { it.isNotBlank() }.joinToString(" · "),
                        color = SentinelMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    RampLogic.money(row.amountCents),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

@Composable
private fun RampTransfersCard(fin: RampLogic.Finance) {
    MirrorCard(stringResource(R.string.ramp_finance_transfers)) {
        fin.transfers.forEach { transfer ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(RampLogic.dateSlice(transfer.createdAt))
                    if (transfer.state.isNotBlank()) {
                        Text(
                            transfer.state,
                            color = SentinelMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Text(
                    RampLogic.money(transfer.amountCents),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun RampBillsCard(fin: RampLogic.Finance) {
    MirrorCard(stringResource(R.string.ramp_finance_bills)) {
        if (fin.bills.isEmpty()) {
            Text(
                stringResource(R.string.ramp_finance_no_bills),
                color = SentinelMuted,
            )
        }
        fin.bills.forEach { bill ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        bill.vendor.ifBlank {
                            stringResource(R.string.ramp_finance_vendor_fallback)
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        bill.status + if (bill.dueDate.isNotBlank()) {
                            " · " + stringResource(
                                R.string.ramp_finance_due,
                                RampLogic.dateSlice(bill.dueDate),
                            )
                        } else {
                            ""
                        },
                        color = SentinelMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    RampLogic.money(bill.amountCents),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
