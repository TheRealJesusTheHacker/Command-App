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
import net.sentinelsafeguard.app.data.api.stripeClearCredentials
import net.sentinelsafeguard.app.data.api.stripeFinance
import net.sentinelsafeguard.app.data.api.stripeSaveCredentials
import net.sentinelsafeguard.app.data.api.stripeStatus
import net.sentinelsafeguard.app.data.api.stripeTestConnection
import net.sentinelsafeguard.app.ui.theme.SentinelMuted

/**
 * STRIPE-APP-2026-11-25 (Command App 1.7.29): the Stripe
 * mirror — Admin → Stripe (owner-only) and the Finance view,
 * native twins of the web's admStripe panel and stripeFinView
 * (Stripe integration, migration 185). This release replaces
 * the retired Ramp panel in the same seats; the server
 * retired Ramp and its twins answer 404.
 *
 * SECRECY (the AdminScreens discipline, applied to Stripe):
 * the three keys are WRITE-ONLY inputs — typed into local
 * form state, sent once in the save request, and cleared the
 * moment the save call returns. They are never read back
 * (the status payload carries only whether each is installed,
 * its derived mode, and the account snapshot), never
 * pre-filled, never rendered after entry, never persisted,
 * and never passed to Diagnostics or any log.
 */

// ---- shared result reading ----

/** A 2xx body whose `ok` is false carries the refusal in the
 *  server's own words (`error`, falling back to `message`) —
 *  the same dialect callJson surfaces for thrown refusals.
 *  The Stripe handlers answer their validation refusals in
 *  exactly this shape ({ok: false, error}), as the web panel
 *  shows them. */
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

// ---- Admin → Stripe ----

@Composable
fun AdminStripePanel(viewModel: AppViewModel) {
    val title = stringResource(R.string.stripe_panel_title)
    if (!StripeLogic.ownerVisible(viewModel.me?.user)) {
        // The console hides this section for non-owner sessions;
        // this line is the belt-and-braces render if the section
        // is ever reached directly (the web panel's own words).
        MirrorCard(title) {
            Text(
                stringResource(R.string.stripe_owner_only),
                color = SentinelMuted,
            )
        }
        return
    }
    var status by remember { mutableStateOf<StripeLogic.Status?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableStateOf(0) }
    LaunchedEffect(reloadKey) {
        try {
            status = StripeLogic.parseStatus(viewModel.api.stripeStatus())
            loadFailed = false
        } catch (e: Exception) {
            // The web panel's load-failure line, verbatim.
            loadFailed = true
        }
    }
    MirrorCard(title) {
        Text(
            stringResource(R.string.stripe_panel_intro),
            color = SentinelMuted,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(8.dp))
        when {
            loadFailed -> Text(
                stringResource(R.string.stripe_status_owner_only),
                color = MaterialTheme.colorScheme.error,
            )
            status == null -> SkeletonLines(3)
            else -> StripePanelBody(viewModel, status!!) { fresh ->
                status = fresh
            }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedButton(onClick = { reloadKey++ }) {
            Text(stringResource(R.string.stripe_refresh))
        }
    }
}

@Composable
private fun StripePanelBody(
    viewModel: AppViewModel,
    status: StripeLogic.Status,
    onStatus: (StripeLogic.Status) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var publishableKey by remember { mutableStateOf("") }
    var secretKey by remember { mutableStateOf("") }
    var webhookSecret by remember { mutableStateOf("") }
    var clearArmed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    // Action copy hoisted for the click lambdas (web's words,
    // resource-backed like every 1.7.7+ surface).
    val pasteOne = stringResource(R.string.stripe_paste_one)
    val savedFallback = stringResource(R.string.stripe_saved_fallback)
    val saveFailedFallback = stringResource(R.string.stripe_save_failed_fallback)
    val testingMsg = stringResource(R.string.stripe_testing)
    val testOkFallback = stringResource(R.string.stripe_test_ok_fallback)
    val testCouldNotRun = stringResource(R.string.stripe_test_could_not_run)
    val clearArmMessage = stringResource(R.string.stripe_clear_arm_message)
    val clearedFallback = stringResource(R.string.stripe_cleared_fallback)
    val clearFailedFallback = stringResource(R.string.stripe_clear_failed_fallback)

    // The web detail grid, same labels, same order.
    DetailLine(
        stringResource(R.string.stripe_label_configured),
        stringResource(if (status.configured) R.string.stripe_yes else R.string.stripe_no),
    )
    DetailLine(
        stringResource(R.string.stripe_label_mode),
        StripeLogic.modeLabel(status.mode),
    )
    DetailLine(
        stringResource(R.string.stripe_label_publishable),
        stringResource(if (status.publishableSet) R.string.stripe_saved else R.string.stripe_not_saved),
    )
    DetailLine(
        stringResource(R.string.stripe_label_webhook),
        stringResource(if (status.webhookSecretSet) R.string.stripe_saved else R.string.stripe_not_saved),
    )
    DetailLine(
        stringResource(R.string.stripe_label_credentials_set),
        StripeLogic.credentialsSetText(status),
    )
    DetailLine(
        stringResource(R.string.stripe_label_last_test),
        StripeLogic.lastTestText(status),
    )
    DetailLine(
        stringResource(R.string.stripe_label_account),
        StripeLogic.accountText(status),
    )
    DetailLine(
        stringResource(R.string.stripe_label_charges_payouts),
        StripeLogic.chargesPayoutsText(status),
    )
    if (status.lastTestDetail.isNotBlank()) {
        Text(
            status.lastTestDetail,
            color = SentinelMuted,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    // The web panel's mode + connection notes, in its order:
    // TEST is unmistakable, a mismatched pair warns plainly,
    // and an unconnected Stripe says how to connect.
    if (status.configured && status.mode == StripeLogic.MODE_TEST) {
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.stripe_test_mode_banner),
            color = MaterialTheme.colorScheme.error,
            fontWeight = FontWeight.SemiBold,
        )
    }
    if (status.configured && status.mode == StripeLogic.MODE_LIVE) {
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.stripe_live_mode_banner),
            color = SentinelMuted,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    if (status.configured && !status.modeConsistent) {
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.stripe_mode_mismatch),
            color = MaterialTheme.colorScheme.error,
        )
    }
    if (!status.configured) {
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.stripe_not_connected_error),
            color = MaterialTheme.colorScheme.error,
        )
    }
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = publishableKey,
        onValueChange = { publishableKey = it },
        label = { Text(stringResource(R.string.stripe_label_publishable)) },
        placeholder = { Text(stringResource(R.string.stripe_publishable_hint)) },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    )
    OutlinedTextField(
        value = secretKey,
        onValueChange = { secretKey = it },
        label = { Text(stringResource(R.string.stripe_secret_key)) },
        placeholder = { Text(stringResource(R.string.stripe_secret_hint)) },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    )
    OutlinedTextField(
        value = webhookSecret,
        onValueChange = { webhookSecret = it },
        label = { Text(stringResource(R.string.stripe_webhook_key_label)) },
        placeholder = { Text(stringResource(R.string.stripe_webhook_hint)) },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    )
    Spacer(Modifier.height(8.dp))
    Row {
        Button(
            enabled = !busy,
            onClick = {
                val pub = publishableKey.trim()
                val sec = secretKey.trim()
                val whk = webhookSecret.trim()
                if (pub.isBlank() && sec.isBlank() && whk.isBlank()) {
                    // The web shell's own client-side line; the
                    // fields stay as typed, as web's do (blank
                    // fields keep the saved values server-side).
                    error = pasteOne
                    message = null
                    return@Button
                }
                busy = true
                message = null
                error = null
                clearArmed = false
                scope.launch {
                    try {
                        val r = viewModel.api.stripeSaveCredentials(pub, sec, whk)
                        // Write-only: cleared the moment the save
                        // call returns, whatever it answered.
                        publishableKey = ""
                        secretKey = ""
                        webhookSecret = ""
                        val refusal = resultRefusal(r)
                        if (refusal != null) {
                            error = refusal
                        } else {
                            onStatus(StripeLogic.parseStatus(r))
                            message = resultMessage(r)
                                .ifBlank { savedFallback }
                        }
                    } catch (e: Exception) {
                        publishableKey = ""
                        secretKey = ""
                        webhookSecret = ""
                        error = plainError(e, saveFailedFallback)
                    } finally {
                        busy = false
                    }
                }
            },
        ) { Text(stringResource(R.string.stripe_save)) }
        OutlinedButton(
            enabled = !busy,
            onClick = {
                busy = true
                message = testingMsg
                error = null
                clearArmed = false
                scope.launch {
                    try {
                        val r = viewModel.api.stripeTestConnection()
                        val refusal = resultRefusal(r)
                        if (refusal != null) {
                            error = refusal
                            message = null
                        } else {
                            message = resultMessage(r)
                                .ifBlank { testOkFallback }
                            onStatus(StripeLogic.parseStatus(r))
                        }
                    } catch (e: Exception) {
                        error = plainError(e, testCouldNotRun)
                        message = null
                    } finally {
                        busy = false
                    }
                }
            },
        ) { Text(stringResource(R.string.stripe_test)) }
        OutlinedButton(
            enabled = !busy,
            onClick = {
                if (!clearArmed) {
                    // Web's two-step removal: the first click
                    // arms and explains; the second confirms.
                    clearArmed = true
                    message = clearArmMessage
                    error = null
                    return@OutlinedButton
                }
                busy = true
                message = null
                error = null
                scope.launch {
                    try {
                        val r = viewModel.api.stripeClearCredentials()
                        val refusal = resultRefusal(r)
                        if (refusal != null) {
                            error = refusal
                        } else {
                            onStatus(StripeLogic.parseStatus(r))
                            message = resultMessage(r)
                                .ifBlank { clearedFallback }
                        }
                    } catch (e: Exception) {
                        error = plainError(e, clearFailedFallback)
                    } finally {
                        clearArmed = false
                        busy = false
                    }
                }
            },
        ) {
            Text(
                stringResource(
                    if (clearArmed) R.string.stripe_clear_confirm
                    else R.string.stripe_clear,
                ),
            )
        }
    }
    if (message != null) {
        Spacer(Modifier.height(6.dp))
        Text(message!!)
    }
    ActionErrorText(error)
    Spacer(Modifier.height(8.dp))
    Text(
        stringResource(R.string.stripe_panel_footer),
        color = SentinelMuted,
        style = MaterialTheme.typography.bodySmall,
    )
}

// ---- Finance view ----

@Composable
fun StripeFinanceScreen(viewModel: AppViewModel, nav: NavController) {
    var finance by remember { mutableStateOf<StripeLogic.Finance?>(null) }
    var refusal by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    val teamOnly = stringResource(R.string.stripe_finance_team_only)
    LaunchedEffect(reloadKey) {
        try {
            val payload = viewModel.api.stripeFinance()
            if (StripeLogic.financeAuthorized(payload)) {
                finance = StripeLogic.parseFinance(payload)
                refusal = null
            } else {
                // A payload without the gate flag renders no
                // money data — only the refusal line.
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
            title = stringResource(R.string.stripe_finance_title),
            subtitle = stringResource(R.string.stripe_finance_subtitle),
        )
        LazyColumn(Modifier.fillMaxSize()) {
            when {
                refusal != null -> item {
                    MirrorCard(stringResource(R.string.stripe_finance_title)) {
                        Text(refusal!!, color = SentinelMuted)
                    }
                }
                finance == null -> item {
                    MirrorCard(stringResource(R.string.stripe_finance_title)) {
                        SkeletonLines(3)
                    }
                }
                else -> {
                    val fin = finance!!
                    // The web paint order: the TEST banner,
                    // the not-connected card, the account
                    // snapshot, then the five sections — each
                    // section renders its own data or its own
                    // refusal, never the whole view's.
                    if (fin.state.mode == StripeLogic.MODE_TEST) {
                        item {
                            MirrorCard(stringResource(R.string.stripe_finance_test_mode_title)) {
                                Text(
                                    stringResource(R.string.stripe_finance_test_mode_body),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                    if (!fin.state.configured) {
                        item {
                            MirrorCard(stringResource(R.string.stripe_finance_not_connected_title)) {
                                Text(
                                    stringResource(R.string.stripe_finance_not_connected_body),
                                    color = SentinelMuted,
                                )
                            }
                        }
                    }
                    if (fin.state.hasAccount) {
                        item { StripeAccountCard(fin.state) }
                    }
                    item { StripeBalanceCard(fin.balance) }
                    item { StripeChargesCard(fin.charges) }
                    item { StripePayoutsCard(fin.payouts) }
                    item { StripeCustomersCard(fin.customers) }
                    item { StripeInvoicesCard(fin.invoices) }
                }
            }
            item {
                OutlinedButton(onClick = { reloadKey++ }) {
                    Text(stringResource(R.string.stripe_refresh))
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** A section Stripe refused renders the refusal in that
 *  section only, in the web's own words. */
@Composable
private fun SectionRefusal(error: String) {
    Text(
        stringResource(R.string.stripe_finance_section_refused, error),
        color = MaterialTheme.colorScheme.error,
    )
}

@Composable
private fun StripeAccountCard(state: StripeLogic.Status) {
    MirrorCard(stringResource(R.string.stripe_finance_account)) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    state.accountName.ifBlank { state.accountId },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    StripeLogic.accountSubLine(state),
                    color = SentinelMuted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(
                StripeLogic.chargesPayoutsText(state),
                color = SentinelMuted,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Text(
            stringResource(R.string.stripe_finance_account_snapshot_note),
            color = SentinelMuted,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun StripeBalanceCard(balance: StripeLogic.Balance) {
    MirrorCard(stringResource(R.string.stripe_finance_balance)) {
        when {
            balance.error != null -> SectionRefusal(balance.error)
            balance.available.isEmpty() && balance.pending.isEmpty() -> Text(
                stringResource(R.string.stripe_finance_no_balance),
                color = SentinelMuted,
            )
            else -> {
                balance.available.forEach { amount ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.stripe_finance_available),
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            StripeLogic.money(amount.amountCents) +
                                if (amount.currency.isNotBlank()) {
                                    " " + amount.currency
                                } else {
                                    ""
                                },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                balance.pending.forEach { amount ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.stripe_finance_pending),
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            StripeLogic.money(amount.amountCents) +
                                if (amount.currency.isNotBlank()) {
                                    " " + amount.currency
                                } else {
                                    ""
                                },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StripeChargesCard(section: StripeLogic.Section<StripeLogic.Charge>) {
    MirrorCard(stringResource(R.string.stripe_finance_charges)) {
        when {
            section.error != null -> SectionRefusal(section.error)
            section.items.isEmpty() -> Text(
                stringResource(R.string.stripe_finance_no_charges),
                color = SentinelMuted,
            )
            else -> section.items.forEach { charge ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            charge.displayTitle,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            listOf(
                                StripeLogic.dayText(charge.createdMs),
                                charge.status,
                                if (charge.refunded) {
                                    stringResource(R.string.stripe_finance_refunded)
                                } else {
                                    ""
                                },
                            ).filter { it.isNotBlank() }.joinToString(" · "),
                            color = SentinelMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text(
                        StripeLogic.money(charge.amountCents),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun StripePayoutsCard(section: StripeLogic.Section<StripeLogic.Payout>) {
    MirrorCard(stringResource(R.string.stripe_finance_payouts)) {
        when {
            section.error != null -> SectionRefusal(section.error)
            section.items.isEmpty() -> Text(
                stringResource(R.string.stripe_finance_no_payouts),
                color = SentinelMuted,
            )
            else -> section.items.forEach { payout ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            StripeLogic.dayText(
                                payout.arrivalMs?.takeIf { it > 0 }
                                    ?: payout.createdMs,
                            ),
                        )
                        Text(
                            listOf(payout.status, payout.method)
                                .filter { it.isNotBlank() }
                                .joinToString(" · "),
                            color = SentinelMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text(
                        StripeLogic.money(payout.amountCents),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun StripeCustomersCard(section: StripeLogic.Section<StripeLogic.Customer>) {
    MirrorCard(stringResource(R.string.stripe_finance_customers)) {
        when {
            section.error != null -> SectionRefusal(section.error)
            section.items.isEmpty() -> Text(
                stringResource(R.string.stripe_finance_no_customers),
                color = SentinelMuted,
            )
            else -> section.items.forEach { customer ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            customer.displayName,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            listOf(
                                customer.email,
                                if (customer.createdMs != null && customer.createdMs > 0) {
                                    stringResource(
                                        R.string.stripe_finance_since,
                                        StripeLogic.dayText(customer.createdMs),
                                    )
                                } else {
                                    ""
                                },
                            ).filter { it.isNotBlank() }.joinToString(" · "),
                            color = SentinelMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (customer.showsBalance) {
                        Text(
                            StripeLogic.money(customer.balanceCents),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StripeInvoicesCard(section: StripeLogic.Section<StripeLogic.Invoice>) {
    MirrorCard(stringResource(R.string.stripe_finance_invoices)) {
        when {
            section.error != null -> SectionRefusal(section.error)
            section.items.isEmpty() -> Text(
                stringResource(R.string.stripe_finance_no_invoices),
                color = SentinelMuted,
            )
            else -> section.items.forEach { invoice ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            invoice.displayTitle,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            listOf(
                                invoice.status,
                                if (invoice.dueMs != null && invoice.dueMs > 0) {
                                    stringResource(
                                        R.string.stripe_finance_due,
                                        StripeLogic.dayText(invoice.dueMs),
                                    )
                                } else {
                                    ""
                                },
                            ).filter { it.isNotBlank() }.joinToString(" · "),
                            color = SentinelMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            StripeLogic.money(invoice.amountDueCents),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            stringResource(
                                R.string.stripe_finance_paid,
                                StripeLogic.money(invoice.amountPaidCents),
                            ),
                            color = SentinelMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}
