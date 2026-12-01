package net.sentinelsafeguard.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.navigation.NavController
import java.io.File
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import net.sentinelsafeguard.app.R
import net.sentinelsafeguard.app.data.api.devProjectDownload
import net.sentinelsafeguard.app.data.api.devProjects
import net.sentinelsafeguard.app.data.api.portalBook
import net.sentinelsafeguard.app.data.api.portalBookingCancel
import net.sentinelsafeguard.app.data.api.portalBookingSlots
import net.sentinelsafeguard.app.data.api.portalEmergencyContacts
import net.sentinelsafeguard.app.data.api.portalMaintenanceWindows
import net.sentinelsafeguard.app.data.api.portalMyBookings
import net.sentinelsafeguard.app.data.api.portalMyChecklists
import net.sentinelsafeguard.app.data.api.portalMyLocations
import net.sentinelsafeguard.app.data.api.portalMySiteProfiles
import net.sentinelsafeguard.app.data.api.portalRetainer
import net.sentinelsafeguard.app.data.api.portalSecretView
import net.sentinelsafeguard.app.data.api.portalSecrets
import net.sentinelsafeguard.app.data.api.portalWizard
import net.sentinelsafeguard.app.data.api.portalWizardStep
import net.sentinelsafeguard.app.data.api.portalWizardSubmit
import net.sentinelsafeguard.app.data.api.subcontractorJobs
import net.sentinelsafeguard.app.data.api.subcontractorUpload
import net.sentinelsafeguard.app.ui.theme.SentinelMuted

/**
 * APP-PARITY-B3 (1.7.34): the Batch 3 portal & platform
 * screens — the portal "my" sections, booking + onboarding
 * wizard, shared secrets, the subcontractor's own surface,
 * and the Developer section (frozen contract
 * APP-PARITY-CONTRACT-2026-11-30.md §3.1–§3.4). Payloads are
 * the web handlers' own; the client identity comes from the
 * token server-side — no screen here names a client id.
 * Secret values are display-once: held in memory only while
 * their dialog is open, never stored, never logged.
 */

@Composable
private fun B3PortalShell(
    title: String,
    subtitleKey: String,
    content: @Composable () -> Unit,
) {
    LazyColumn {
        item {
            MirrorHeader(title, MirrorCopy.subtitle(subtitleKey)) {
                MirrorChip("● Client portal")
            }
        }
        item { content() }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

/** Generic payload rows for the portal "my" sections — the
 *  rows are the handlers' own tables, title-first. */
@Composable
private fun B3Rows(rows: List<JsonObject>, emptyText: String) {
    if (rows.isEmpty()) {
        Text(emptyText, color = SentinelMuted)
    }
    rows.forEach { row ->
        ItemRow(
            title = Phase8bLogic.rowTitle(row),
            subtitle = Phase8bLogic.rowMeta(row).ifBlank { null },
        )
    }
}

// ---- §3.1 Portal "my" sections ----

@Composable
fun PortalMyScreen(viewModel: AppViewModel, nav: NavController) {
    B3PortalShell(stringResource(R.string.b3_portal_my_title), "portal_my") {
        Column(Modifier.padding(horizontal = 16.dp)) {
            AsyncCard(
                stringResource(R.string.b3_my_retainer), "retainers",
                loader = { viewModel.api.portalRetainer() },
            ) { data, _ ->
                B3Rows(
                    Phase3Logic.arr(data, "retainers"),
                    stringResource(R.string.b3_my_retainer_empty),
                )
                Phase3Logic.arr(data, "retainers").forEach { retainer ->
                    Phase3Logic.arr(retainer, "entries").forEach { entry ->
                        ItemRow(
                            title = Phase8bLogic.rowTitle(entry),
                            subtitle = Phase8bLogic.rowMeta(entry).ifBlank { null },
                        )
                    }
                    Phase3Logic.dbl(retainer, "balanceHours")?.let { hours ->
                        DetailLine(
                            stringResource(R.string.b3_my_retainer_balance),
                            hours.toString(),
                        )
                    }
                }
            }
            AsyncCard(
                stringResource(R.string.b3_my_windows), "windows",
                loader = { viewModel.api.portalMaintenanceWindows() },
            ) { data, _ ->
                B3Rows(
                    Phase3Logic.arr(data, "windows"),
                    stringResource(R.string.b3_my_windows_empty),
                )
            }
            AsyncCard(
                stringResource(R.string.b3_my_emergency), "contacts",
                loader = { viewModel.api.portalEmergencyContacts() },
            ) { data, _ ->
                B3Rows(
                    Phase3Logic.arr(data, "contacts"),
                    stringResource(R.string.b3_my_emergency_empty),
                )
            }
            AsyncCard(
                stringResource(R.string.b3_my_locations), "locations",
                loader = { viewModel.api.portalMyLocations() },
            ) { data, _ ->
                if (Phase3Logic.bool(data, "linked") == false) {
                    EmptyBox(
                        stringResource(R.string.b3_unlinked_title),
                        stringResource(R.string.b3_unlinked_body),
                    )
                } else {
                    B3Rows(
                        Phase3Logic.arr(data, "locations"),
                        stringResource(R.string.b3_my_locations_empty),
                    )
                    val groups = Phase3Logic.arr(data, "groups")
                    if (groups.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            stringResource(R.string.b3_my_location_groups),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        B3Rows(groups, "")
                    }
                }
            }
            AsyncCard(
                stringResource(R.string.b3_my_site_profiles), "siteProfiles",
                loader = { viewModel.api.portalMySiteProfiles() },
            ) { data, _ ->
                if (Phase3Logic.bool(data, "linked") == false) {
                    EmptyBox(
                        stringResource(R.string.b3_unlinked_title),
                        stringResource(R.string.b3_unlinked_body),
                    )
                } else {
                    B3Rows(
                        Phase3Logic.arr(data, "siteProfiles"),
                        stringResource(R.string.b3_my_site_profiles_empty),
                    )
                }
            }
            AsyncCard(
                stringResource(R.string.b3_my_checklists), "runs",
                loader = { viewModel.api.portalMyChecklists() },
            ) { data, _ ->
                B3Rows(
                    Phase3Logic.arr(data, "runs"),
                    stringResource(R.string.b3_my_checklists_empty),
                )
            }
        }
    }
}

// ---- §3.2 Booking + onboarding wizard ----

@Composable
fun PortalBookingsScreen(viewModel: AppViewModel, nav: NavController) {
    B3PortalShell(stringResource(R.string.b3_bookings_title), "portal_bookings") {
        Column(Modifier.padding(horizontal = 16.dp)) {
            BookingCard(viewModel)
            WizardCard(viewModel)
        }
    }
}

@Composable
private fun BookingCard(viewModel: AppViewModel) {
    val scope = rememberCoroutineScope()
    var serviceName by remember { mutableStateOf("") }
    var fromDate by remember {
        mutableStateOf(
            java.time.LocalDate.now()
                .format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE),
        )
    }
    var days by remember { mutableStateOf("7") }
    var slotsData by remember { mutableStateOf<JsonObject?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var bookTarget by remember { mutableStateOf<JsonObject?>(null) }
    var cancelTarget by remember { mutableStateOf<JsonObject?>(null) }
    var cancelNote by remember { mutableStateOf("") }

    MirrorCard(stringResource(R.string.b3_book_service)) {
        TextFieldRow(
            stringResource(R.string.b3_book_service_name), serviceName,
            { serviceName = it },
        )
        TextFieldRow(
            stringResource(R.string.b3_book_from_date), fromDate,
            { fromDate = it },
        )
        TextFieldRow(stringResource(R.string.b3_book_days), days, { days = it })
        Button(onClick = {
            scope.launch {
                try {
                    val r = viewModel.api.portalBookingSlots(
                        serviceName.ifBlank { null },
                        fromDate.ifBlank { null },
                        days.toIntOrNull(),
                    )
                    slotsData = r
                    val chosen = Phase3Logic.str(r, "serviceName")
                    if (chosen.isNotBlank()) serviceName = chosen
                    error = null
                } catch (e: Exception) {
                    error = plainError(e, "The open slots could not be loaded. Try again.")
                }
            }
        }) { Text(stringResource(R.string.b3_book_see_slots)) }
        val services = slotsData?.let { Phase3Logic.arr(it, "services") } ?: emptyList()
        if (services.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.b3_book_services),
                style = MaterialTheme.typography.titleSmall,
            )
            services.forEach { svc ->
                TextButton(onClick = {
                    serviceName = Phase3Logic.str(svc, "name")
                }) {
                    Text(
                        listOfNotNull(
                            Phase3Logic.str(svc, "name").ifBlank { null },
                            Phase3Logic.int(svc, "durationMinutes")
                                ?.let { "$it min" },
                        ).joinToString(" · "),
                    )
                }
            }
        }
        val slots = slotsData?.let { Phase3Logic.arr(it, "slots") } ?: emptyList()
        if (slotsData != null) {
            Spacer(Modifier.height(6.dp))
            if (slots.isEmpty()) {
                Text(
                    stringResource(R.string.b3_book_no_slots),
                    color = SentinelMuted,
                )
            }
            slots.forEach { slot ->
                Row {
                    Text(
                        ParityB3Logic.bookingSlotLabel(slot),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = { bookTarget = slot }) {
                        Text(stringResource(R.string.b3_book_book))
                    }
                }
            }
        }
    }

    AsyncCard(
        stringResource(R.string.b3_book_mine), "bookings",
        loader = { viewModel.api.portalMyBookings() },
    ) { data, reload ->
        val rule = Phase3Logic.str(data, "cancelRule")
        if (rule.isNotBlank()) {
            Text(rule, color = SentinelMuted, style = MaterialTheme.typography.bodySmall)
        }
        val bookings = Phase3Logic.arr(data, "bookings")
        if (bookings.isEmpty()) {
            Text(stringResource(R.string.b3_book_none), color = SentinelMuted)
        }
        bookings.forEach { booking ->
            val bid = Phase3Logic.int(booking, "id")
            Row {
                Column(Modifier.weight(1f)) {
                    Text(
                        listOfNotNull(
                            Phase3Logic.str(booking, "serviceName").ifBlank { null },
                            Phase3Logic.str(booking, "workDate").ifBlank { null },
                            Phase3Logic.str(booking, "startTime").ifBlank { null },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        Phase3Logic.str(booking, "status"),
                        color = SentinelMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (bid != null &&
                    Phase3Logic.str(booking, "status") != "cancelled"
                ) {
                    TextButton(onClick = {
                        cancelNote = ""
                        cancelTarget = booking
                    }) { Text(stringResource(R.string.b3_book_cancel)) }
                }
            }
        }
        if (notice != null) Text(notice!!)
        ActionErrorText(error)

        if (bookTarget != null) {
            val slot = bookTarget!!
            ConfirmGate(
                stringResource(R.string.b3_book_confirm_title),
                stringResource(
                    R.string.b3_book_confirm_body,
                    Phase3Logic.str(slot, "serviceName").ifBlank { serviceName },
                    ParityB3Logic.bookingSlotLabel(slot),
                ),
                stringResource(R.string.b3_book_book),
                onDismiss = { bookTarget = null },
                onConfirm = {
                    bookTarget = null
                    scope.launch {
                        try {
                            val r = viewModel.api.portalBook(
                                Phase3Logic.str(slot, "serviceName")
                                    .ifBlank { serviceName },
                                Phase3Logic.str(slot, "workDate"),
                                Phase3Logic.str(slot, "startTime"),
                            )
                            notice = Phase3Logic.str(r, "message")
                                .ifBlank { "Booked." }
                            error = null
                            reload()
                        } catch (e: Exception) {
                            error = plainError(e, "That booking could not be made. Try again.")
                        }
                    }
                },
            )
        }
        if (cancelTarget != null) {
            val booking = cancelTarget!!
            val bid = Phase3Logic.int(booking, "id")
            AlertDialog(
                onDismissRequest = { cancelTarget = null },
                title = { Text(stringResource(R.string.b3_book_cancel_title)) },
                text = {
                    Column {
                        Text(stringResource(R.string.b3_book_cancel_body))
                        TextFieldRow(
                            stringResource(R.string.b3_book_cancel_note),
                            cancelNote, { cancelNote = it },
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        cancelTarget = null
                        if (bid != null) scope.launch {
                            try {
                                val r = viewModel.api.portalBookingCancel(
                                    bid, cancelNote.ifBlank { null },
                                )
                                notice = Phase3Logic.str(r, "message")
                                    .ifBlank { "Cancelled." }
                                error = null
                                reload()
                            } catch (e: Exception) {
                                error = plainError(
                                    e, "That booking could not be cancelled. Try again.",
                                )
                            }
                        }
                    }) { Text(stringResource(R.string.b3_book_cancel)) }
                },
                dismissButton = {
                    TextButton(onClick = { cancelTarget = null }) {
                        Text(stringResource(R.string.b3_cancel))
                    }
                },
            )
        }
    }
}

@Composable
private fun WizardCard(viewModel: AppViewModel) {
    val scope = rememberCoroutineScope()
    var notice by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmSubmit by remember { mutableStateOf(false) }
    AsyncCard(
        stringResource(R.string.b3_wizard_title),
        loader = { viewModel.api.portalWizard() },
    ) { data, reload ->
        if (Phase3Logic.bool(data, "linked") == false) {
            EmptyBox(
                stringResource(R.string.b3_unlinked_title),
                stringResource(R.string.b3_unlinked_body),
            )
            return@AsyncCard
        }
        val submission = Phase3Logic.obj(data, "submission")
        val status = submission?.let { Phase3Logic.str(it, "status") } ?: ""
        val canEdit = Phase3Logic.bool(data, "canEdit") == true ||
            (submission == null)
        if (submission != null) {
            DetailLine(stringResource(R.string.b3_wizard_status), status)
            val reviewNote = Phase3Logic.str(submission, "reviewNote")
            if (reviewNote.isNotBlank()) {
                Text(reviewNote, color = SentinelMuted)
            }
        }
        if (status == "pending") {
            Text(
                stringResource(R.string.b3_wizard_frozen),
                color = SentinelMuted,
            )
        }
        if (canEdit && status != "pending") {
            val payload = submission?.let { Phase3Logic.obj(it, "payload") }
            WizardStepForms(
                payload = payload,
                onSave = { step, section ->
                    scope.launch {
                        try {
                            val r = viewModel.api.portalWizardStep(step, section)
                            notice = Phase3Logic.str(r, "message")
                                .ifBlank { "Progress saved." }
                            error = null
                            reload()
                        } catch (e: Exception) {
                            error = plainError(e, "That step could not be saved. Try again.")
                        }
                    }
                },
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = { confirmSubmit = true }) {
                Text(stringResource(R.string.b3_wizard_submit))
            }
        }
        if (notice != null) Text(notice!!)
        ActionErrorText(error)
        if (confirmSubmit) {
            ConfirmGate(
                stringResource(R.string.b3_wizard_submit_title),
                stringResource(R.string.b3_wizard_submit_body),
                stringResource(R.string.b3_wizard_submit),
                onDismiss = { confirmSubmit = false },
                onConfirm = {
                    confirmSubmit = false
                    scope.launch {
                        try {
                            val r = viewModel.api.portalWizardSubmit(3, null)
                            notice = Phase3Logic.str(r, "message")
                                .ifBlank { "Submitted." }
                            error = null
                            reload()
                        } catch (e: Exception) {
                            error = plainError(e, "The wizard could not be submitted. Try again.")
                        }
                    }
                },
            )
        }
    }
}

/** The four wizard step editors (business / contacts / assets /
 *  concerns), prefilled from the draft's own payload; each
 *  section saves on its own, merging server-side exactly as
 *  the handler merges. */
@Composable
private fun WizardStepForms(
    payload: JsonObject?,
    onSave: (Int, JsonObject) -> Unit,
) {
    val business = payload?.let { Phase3Logic.obj(it, "business") }
    // POLISH-1735 (1.7.35): fields carry human labels — the raw
    // payload keys ("legalName", "dba", …) never render as form
    // labels. The keys themselves (and the save payload) are
    // untouched; labels preserve the label-driven field-kind
    // inferences (name/email/phone) TextFieldRow relies on.
    val bizFields = listOf(
        "legalName" to R.string.b3_wizard_legal_name_label,
        "dba" to R.string.b3_wizard_dba_label,
        "type" to R.string.b3_wizard_type_label,
        "industry" to R.string.b3_wizard_industry_label,
        "contactName" to R.string.b3_wizard_contact_name_label,
        "contactTitle" to R.string.b3_wizard_contact_title_label,
        "email" to R.string.b3_wizard_email_label,
        "phone" to R.string.b3_wizard_phone_label,
        "street" to R.string.b3_wizard_street_label,
        "city" to R.string.b3_wizard_city_label,
        "state" to R.string.b3_wizard_state_label,
        "zip" to R.string.b3_wizard_zip_label,
    )
    val bizState = remember(payload) {
        bizFields.map { (field, _) ->
            mutableStateOf(business?.let { Phase3Logic.str(it, field) } ?: "")
        }
    }
    Text(
        stringResource(R.string.b3_wizard_business),
        style = MaterialTheme.typography.titleSmall,
    )
    bizFields.forEachIndexed { i, (_, labelRes) ->
        TextFieldRow(stringResource(labelRes), bizState[i].value, { bizState[i].value = it })
    }
    Button(onClick = {
        onSave(0, buildJsonObject {
            put("business", buildJsonObject {
                bizFields.forEachIndexed { i, (field, _) ->
                    put(field, bizState[i].value)
                }
            })
        })
    }) { Text(stringResource(R.string.b3_wizard_save_step)) }

    Spacer(Modifier.height(10.dp))
    val contactRows = remember(payload) {
        val existing = payload?.let { Phase3Logic.arr(it, "contacts") } ?: emptyList()
        mutableStateOf(
            existing.map { row ->
                listOf("name", "title", "email", "phone").map { field ->
                    mutableStateOf(Phase3Logic.str(row, field))
                }
            }.ifEmpty { listOf(newWizardRow(4)) },
        )
    }
    Text(
        stringResource(R.string.b3_wizard_contacts),
        style = MaterialTheme.typography.titleSmall,
    )
    contactRows.value.forEachIndexed { ri, row ->
        Text(
            stringResource(R.string.b3_wizard_contact_n, ri + 1),
            color = SentinelMuted, style = MaterialTheme.typography.bodySmall,
        )
        listOf(
            R.string.b3_wizard_name_label, R.string.b3_wizard_title_label,
            R.string.b3_wizard_email_label, R.string.b3_wizard_phone_label,
        ).forEachIndexed { fi, labelRes ->
            TextFieldRow(stringResource(labelRes), row[fi].value, { row[fi].value = it })
        }
    }
    Row {
        TextButton(onClick = {
            if (contactRows.value.size < 10) {
                contactRows.value = contactRows.value + listOf(newWizardRow(4))
            }
        }) { Text(stringResource(R.string.b3_wizard_add_contact)) }
        Button(onClick = {
            onSave(1, buildJsonObject {
                put("contacts", buildJsonArray {
                    contactRows.value.forEach { row ->
                        add(buildJsonObject {
                            put("name", row[0].value)
                            put("title", row[1].value)
                            put("email", row[2].value)
                            put("phone", row[3].value)
                        })
                    }
                })
            })
        }) { Text(stringResource(R.string.b3_wizard_save_step)) }
    }

    Spacer(Modifier.height(10.dp))
    val assetRows = remember(payload) {
        val existing = payload?.let { Phase3Logic.arr(it, "assets") } ?: emptyList()
        mutableStateOf(
            existing.map { row ->
                listOf("name", "type", "identifier").map { field ->
                    mutableStateOf(Phase3Logic.str(row, field))
                }
            }.ifEmpty { listOf(newWizardRow(3)) },
        )
    }
    Text(
        stringResource(R.string.b3_wizard_assets),
        style = MaterialTheme.typography.titleSmall,
    )
    assetRows.value.forEachIndexed { ri, row ->
        Text(
            stringResource(R.string.b3_wizard_asset_n, ri + 1),
            color = SentinelMuted, style = MaterialTheme.typography.bodySmall,
        )
        listOf(
            R.string.b3_wizard_name_label, R.string.b3_wizard_type_label,
            R.string.b3_wizard_identifier_label,
        ).forEachIndexed { fi, labelRes ->
            TextFieldRow(stringResource(labelRes), row[fi].value, { row[fi].value = it })
        }
    }
    Row {
        TextButton(onClick = {
            if (assetRows.value.size < 50) {
                assetRows.value = assetRows.value + listOf(newWizardRow(3))
            }
        }) { Text(stringResource(R.string.b3_wizard_add_asset)) }
        Button(onClick = {
            onSave(2, buildJsonObject {
                put("assets", buildJsonArray {
                    assetRows.value.forEach { row ->
                        add(buildJsonObject {
                            put("name", row[0].value)
                            put("type", row[1].value)
                            put("identifier", row[2].value)
                        })
                    }
                })
            })
        }) { Text(stringResource(R.string.b3_wizard_save_step)) }
    }

    Spacer(Modifier.height(10.dp))
    var concerns by remember(payload) {
        mutableStateOf(payload?.let { Phase3Logic.str(it, "concerns") } ?: "")
    }
    var goals by remember(payload) {
        mutableStateOf(payload?.let { Phase3Logic.str(it, "goals") } ?: "")
    }
    Text(
        stringResource(R.string.b3_wizard_concerns),
        style = MaterialTheme.typography.titleSmall,
    )
    TextFieldRow(
        stringResource(R.string.b3_wizard_concerns_label), concerns,
        { concerns = it }, singleLine = false, minLines = 3,
    )
    TextFieldRow(
        stringResource(R.string.b3_wizard_goals_label), goals,
        { goals = it }, singleLine = false, minLines = 2,
    )
    Button(onClick = {
        onSave(3, buildJsonObject {
            put("concerns", concerns)
            put("goals", goals)
        })
    }) { Text(stringResource(R.string.b3_wizard_save_step)) }
}

private fun newWizardRow(fields: Int): List<androidx.compose.runtime.MutableState<String>> =
    List(fields) { mutableStateOf("") }

// ---- §3.3 Shared secrets (portal) ----

@Composable
fun PortalSecretsScreen(viewModel: AppViewModel, nav: NavController) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var viewTarget by remember { mutableStateOf<JsonObject?>(null) }
    var shownSecret by remember { mutableStateOf<Pair<String, String>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadRef by remember { mutableStateOf<(() -> Unit)?>(null) }
    B3PortalShell(stringResource(R.string.b3_secrets_title), "portal_secrets") {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text(
                stringResource(R.string.b3_secrets_intro),
                color = SentinelMuted,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            AsyncCard(
                stringResource(R.string.b3_secrets_title), "secrets",
                loader = { viewModel.api.portalSecrets() },
            ) { data, reload ->
                reloadRef = reload
                val secrets = Phase3Logic.arr(data, "secrets")
                if (secrets.isEmpty()) {
                    Text(stringResource(R.string.b3_secrets_empty), color = SentinelMuted)
                }
                secrets.forEach { row ->
                    val sid = Phase3Logic.int(row, "id")
                    Row {
                        Column(Modifier.weight(1f)) {
                            Text(
                                ParityB3Logic.secretRowTitle(row),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                Phase8bLogic.rowMeta(row),
                                color = SentinelMuted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (sid != null) {
                            Button(onClick = { viewTarget = row }) {
                                Text(stringResource(R.string.b3_secrets_view))
                            }
                        }
                    }
                }
                ActionErrorText(error)
            }
        }
    }
    if (viewTarget != null) {
        val row = viewTarget!!
        val sid = Phase3Logic.int(row, "id")
        ConfirmGate(
            stringResource(R.string.b3_secrets_burn_title),
            stringResource(R.string.b3_secrets_burn_body),
            stringResource(R.string.b3_secrets_view),
            onDismiss = { viewTarget = null },
            onConfirm = {
                viewTarget = null
                if (sid != null) scope.launch {
                    try {
                        val r = viewModel.api.portalSecretView(sid)
                        // Display-once: the value lives only in
                        // this state, only while the dialog is
                        // open; dismissing clears it. It is never
                        // written to storage or logs.
                        shownSecret = Phase3Logic.str(r, "label") to
                            Phase3Logic.str(r, "value")
                        error = null
                        // The secret is burned server-side —
                        // the list re-reads so it shows as gone.
                        reloadRef?.invoke()
                    } catch (e: Exception) {
                        error = plainError(e, "That secret could not be viewed. Try again.")
                    }
                }
            },
        )
    }
    if (shownSecret != null) {
        val (label, value) = shownSecret!!
        AlertDialog(
            onDismissRequest = { shownSecret = null },
            title = { Text(label.ifBlank { stringResource(R.string.b3_secrets_title) }) },
            text = { Text(value) },
            confirmButton = {
                TextButton(onClick = {
                    val clipboard = context.getSystemService(
                        Context.CLIPBOARD_SERVICE,
                    ) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
                }) { Text(stringResource(R.string.b3_copy)) }
            },
            dismissButton = {
                TextButton(onClick = { shownSecret = null }) {
                    Text(stringResource(R.string.b3_close))
                }
            },
        )
    }
}

// ---- §3.3 Subcontractor own surface ----

@Composable
fun SubcontractorJobsScreen(viewModel: AppViewModel, nav: NavController) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var uploadJobId by remember { mutableStateOf<Int?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadRef by remember { mutableStateOf<(() -> Unit)?>(null) }
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        val jobId = uploadJobId
        uploadJobId = null
        if (uri != null && jobId != null) {
            scope.launch {
                try {
                    val bytes = context.contentResolver.openInputStream(uri)
                        ?.readBytes() ?: throw IllegalStateException("unreadable")
                    val name = uri.lastPathSegment?.substringAfterLast('/')
                        ?: "upload.bin"
                    val type = context.contentResolver.getType(uri)
                        ?: "application/octet-stream"
                    val r = viewModel.api.subcontractorUpload(jobId, bytes, name, type)
                    notice = Phase3Logic.str(r, "message")
                        .ifBlank { "Uploaded." }
                    error = null
                    reloadRef?.invoke()
                } catch (e: Exception) {
                    error = plainError(e, "That file could not be uploaded. Try again.")
                }
            }
        }
    }
    LazyColumn {
        item {
            MirrorHeader(
                stringResource(R.string.b3_subjobs_title),
                MirrorCopy.subtitle("subjobs"),
            )
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                AsyncCard(
                    stringResource(R.string.b3_subjobs_title), "jobs",
                    loader = { viewModel.api.subcontractorJobs() },
                ) { data, reload ->
                    reloadRef = reload
                    val jobs = Phase3Logic.arr(data, "jobs")
                    if (jobs.isEmpty()) {
                        Text(
                            stringResource(R.string.b3_subjobs_empty),
                            color = SentinelMuted,
                        )
                    }
                    jobs.forEach { job ->
                        val jid = Phase3Logic.int(job, "id")
                        Row {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    Phase8bLogic.rowTitle(job),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    Phase8bLogic.rowMeta(job),
                                    color = SentinelMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            if (jid != null) {
                                Button(onClick = {
                                    uploadJobId = jid
                                    picker.launch("*/*")
                                }) { Text(stringResource(R.string.b3_subjobs_upload)) }
                            }
                        }
                    }
                    if (notice != null) Text(notice!!)
                    ActionErrorText(error)
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

// ---- §3.4 Developer section ----

@Composable
fun DevProjectsScreen(viewModel: AppViewModel, nav: NavController) {
    // E2 M-4 (1.7.37): the Developer section refuses at ENTRY
    // on the same /me badge facts the drawer entry rides
    // (ParityB3Logic.devNavVisible) — drawer hiding is no
    // longer the only client barrier. The server checks the
    // download on every call regardless.
    if (!ParityB3Logic.devNavVisible(
            viewModel.me?.user?.ownerBadge == true,
            viewModel.me?.user?.devBadge == true,
        )
    ) {
        LazyColumn {
            item {
                MirrorHeader(
                    stringResource(R.string.b3_dev_title),
                    MirrorCopy.subtitle("dev"),
                )
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    MirrorCard(stringResource(R.string.b3_dev_title)) {
                        Text(
                            stringResource(R.string.dev_gate_refusal),
                            color = SentinelMuted,
                        )
                    }
                }
            }
        }
        return
    }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var notice by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var downloading by remember { mutableStateOf<String?>(null) }
    LazyColumn {
        item {
            MirrorHeader(
                stringResource(R.string.b3_dev_title),
                MirrorCopy.subtitle("dev"),
            )
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                AsyncCard(
                    stringResource(R.string.b3_dev_title), "projects",
                    loader = { viewModel.api.devProjects() },
                ) { data, _ ->
                    val projects = Phase3Logic.arr(data, "projects")
                    if (projects.isEmpty()) {
                        Text(stringResource(R.string.b3_dev_empty), color = SentinelMuted)
                    }
                    projects.forEach { project ->
                        val file = Phase3Logic.str(project, "file")
                        Row {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    Phase3Logic.str(project, "name"),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    listOfNotNull(
                                        Phase3Logic.str(project, "sizeLabel")
                                            .ifBlank { null },
                                        Phase3Logic.str(project, "sha256")
                                            .take(12).ifBlank { null },
                                    ).joinToString(" · "),
                                    color = SentinelMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            if (file.isNotBlank()) {
                                Button(
                                    enabled = downloading == null,
                                    onClick = {
                                        downloading = file
                                        scope.launch {
                                            val dir = File(
                                                context.cacheDir, "updates",
                                            ).apply { mkdirs() }
                                            val out = File(dir, file)
                                            try {
                                                out.outputStream().buffered().use { sink ->
                                                    viewModel.api.devProjectDownload(
                                                        file,
                                                    ) { chunk -> sink.write(chunk) }
                                                }
                                                shareB3File(context, out)
                                                notice = "Downloaded $file."
                                                error = null
                                            } catch (e: Exception) {
                                                out.delete()
                                                // A refusal arrives with
                                                // NO bytes — the partial
                                                // file is never kept.
                                                error = plainError(
                                                    e,
                                                    "That bundle could not be downloaded. Try again.",
                                                )
                                            } finally {
                                                downloading = null
                                            }
                                        }
                                    },
                                ) { Text(stringResource(R.string.b3_dev_download)) }
                            }
                        }
                    }
                    if (notice != null) Text(notice!!)
                    ActionErrorText(error)
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

/** Shares a downloaded file through the system share sheet —
 *  the FileProvider pattern of the backup-bundle share. */
private fun shareB3File(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(
        context, context.packageName + ".files", file,
    )
    val mime = when {
        file.name.endsWith(".zip", ignoreCase = true) -> "application/zip"
        file.name.endsWith(".gz", ignoreCase = true) -> "application/gzip"
        file.name.endsWith(".tar", ignoreCase = true) -> "application/x-tar"
        else -> "application/octet-stream"
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, file.name))
}

// ---- §3.12 DEFCON band (rendered at the head of Today) ----

/** The DEFCON band: each side renders only what the payload
 *  carries (ParityB3Logic.defconSide) — level, name, computed
 *  time, and the stale/pending flags exactly as stated. A
 *  null side hides; when both sides are null the band is
 *  absent entirely. */
@Composable
fun DefconBand(payload: JsonObject?) {
    if (payload == null || !ParityB3Logic.defconBandVisible(payload)) return
    MirrorCard(stringResource(R.string.b3_defcon_title)) {
        listOf("cyber" to R.string.b3_defcon_cyber, "geo" to R.string.b3_defcon_geo)
            .forEach { (key, labelRes) ->
                val side = ParityB3Logic.defconSide(payload, key)
                if (side != null) {
                    Row {
                        Text(
                            stringResource(labelRes),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            "DEFCON ${side.level}" +
                                side.name.takeIf { it.isNotBlank() }
                                    ?.let { " — $it" }.orEmpty(),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    Row {
                        if (side.computedAt.isNotBlank()) {
                            Text(
                                ParityB3Logic.defconComputedLabel(side.computedAt),
                                color = SentinelMuted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (side.stale) {
                            MirrorChip(stringResource(R.string.b3_defcon_stale))
                        }
                        if (side.pending) {
                            MirrorChip(stringResource(R.string.b3_defcon_pending))
                        }
                    }
                }
            }
    }
}

// ---- §3.8 Automations: the config form ----

/** The automation configuration form (contract §3.8) —
 *  fields are the deployed handler's real set (see the
 *  discrepancy note in ParityB3Logic): five bounded numbers
 *  plus the enabled switch. A non-numeric entry builds NO
 *  body and sends nothing (the form says so). */
@Composable
fun AutomationConfigForm(
    config: JsonObject?,
    onSave: (JsonObject) -> Unit,
) {
    var expiry by remember(config) {
        mutableStateOf(
            ParityB3Logic.automationConfigValue(config, "expiry_lead_days")
                ?.toString() ?: "",
        )
    }
    var stale by remember(config) {
        mutableStateOf(
            ParityB3Logic.automationConfigValue(config, "stale_days")
                ?.toString() ?: "",
        )
    }
    var timer by remember(config) {
        mutableStateOf(
            ParityB3Logic.automationConfigValue(config, "timer_hours")
                ?.toString() ?: "",
        )
    }
    var kb by remember(config) {
        mutableStateOf(
            ParityB3Logic.automationConfigValue(config, "kb_months")
                ?.toString() ?: "",
        )
    }
    var renewal by remember(config) {
        mutableStateOf(
            ParityB3Logic.automationConfigValue(config, "renewal_horizon_days")
                ?.toString() ?: "",
        )
    }
    var enabled by remember(config) {
        mutableStateOf(config?.let { Phase3Logic.bool(it, "enabled") })
    }
    var formError by remember { mutableStateOf<String?>(null) }
    Spacer(Modifier.height(10.dp))
    Text(
        stringResource(R.string.b3_auto_config_title),
        style = MaterialTheme.typography.titleSmall,
    )
    TextFieldRow(stringResource(R.string.b3_auto_expiry), expiry, { expiry = it })
    TextFieldRow(stringResource(R.string.b3_auto_stale), stale, { stale = it })
    TextFieldRow(stringResource(R.string.b3_auto_timer), timer, { timer = it })
    TextFieldRow(stringResource(R.string.b3_auto_kb), kb, { kb = it })
    TextFieldRow(stringResource(R.string.b3_auto_renewal), renewal, { renewal = it })
    // POLISH-1735 (1.7.35): the shared SwitchRow — the same
    // switch control the settings surfaces use.
    SwitchRow(stringResource(R.string.b3_auto_enabled), enabled == true) { enabled = it }
    Button(onClick = {
        val body = ParityB3Logic.automationConfigBody(
            expiry, stale, timer, kb, renewal, enabled,
        )
        if (body == null) {
            formError = "Every field must be a whole number — nothing was sent."
        } else {
            formError = null
            onSave(body)
        }
    }) { Text(stringResource(R.string.b3_auto_save)) }
    ActionErrorText(formError)
}
