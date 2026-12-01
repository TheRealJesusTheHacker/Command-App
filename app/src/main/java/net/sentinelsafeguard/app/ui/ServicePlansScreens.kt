package net.sentinelsafeguard.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.serialization.json.JsonObject
import net.sentinelsafeguard.app.R
import net.sentinelsafeguard.app.ui.theme.SentinelMuted
import net.sentinelsafeguard.app.data.api.servicePlanDelete
import net.sentinelsafeguard.app.data.api.servicePlanDraftTicket
import net.sentinelsafeguard.app.data.api.servicePlanLive
import net.sentinelsafeguard.app.data.api.servicePlanSave
import net.sentinelsafeguard.app.data.api.servicePlans
import net.sentinelsafeguard.app.data.api.servicePlansEvaluate

/**
 * APP-PARITY-B2 (1.7.33): Service Plans — the app mirror of
 * the web's recurring service plans (contract §2.3), riding
 * GET/POST/DELETE /api/app/service-plans + evaluate + the
 * draft create-ticket leg. Plans are LIVE by default on the
 * server (its own note rides the payload and renders here);
 * the set-live switch renders ONLY for the owner — the
 * server-supplied /me role fact — because the handler refuses
 * everyone else with "Owner only." Refusals render verbatim.
 */
@Composable
fun ServicePlansScreen(viewModel: AppViewModel, nav: NavController) {
    val state = rememberJsonScreen { viewModel.api.servicePlans() }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val act = rememberAction({ error = it }, { state.reloadKey++ })
    val isOwner = ParityB2Logic.planLiveSwitchVisible(viewModel.me?.user?.role)

    // The plan form (create + edit share it, the B1 form rule).
    var editingId by remember { mutableStateOf<Int?>(null) }
    var clientId by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var cadence by remember { mutableStateOf("monthly") }
    var customDays by remember { mutableStateOf("") }
    var ticketTitle by remember { mutableStateOf("") }
    var ticketCategory by remember { mutableStateOf("") }
    var ticketPriority by remember { mutableStateOf("Normal") }
    var ticketNotes by remember { mutableStateOf("") }
    var startDate by remember { mutableStateOf("") }
    var active by remember { mutableStateOf(true) }
    var confirmDelete by remember { mutableStateOf<JsonObject?>(null) }
    var confirmLive by remember { mutableStateOf<Pair<JsonObject, Boolean>?>(null) }
    val clientIdRequired = stringResource(R.string.form_client_id_required)

    fun resetForm() {
        editingId = null
        clientId = ""
        name = ""
        cadence = "monthly"
        customDays = ""
        ticketTitle = ""
        ticketCategory = ""
        ticketPriority = "Normal"
        ticketNotes = ""
        startDate = ""
        active = true
    }

    fun startEdit(p: JsonObject) {
        editingId = Phase3Logic.int(p, "id")
        clientId = Phase3Logic.int(p, "clientId")?.toString() ?: ""
        name = Phase3Logic.str(p, "name")
        cadence = Phase3Logic.str(p, "cadence").ifBlank { "monthly" }
        customDays = Phase3Logic.int(p, "customDays")?.toString() ?: ""
        ticketTitle = Phase3Logic.str(p, "ticketTitle")
        ticketCategory = Phase3Logic.str(p, "ticketCategory")
        ticketPriority = Phase3Logic.str(p, "ticketPriority").ifBlank { "Normal" }
        ticketNotes = Phase3Logic.str(p, "ticketNotes")
        startDate = Phase3Logic.str(p, "startDate")
        active = Phase3Logic.bool(p, "active") != false
    }

    Column {
        MirrorHeader(
            stringResource(R.string.svcplans_title),
            MirrorCopy.subtitle("svcplans"),
        )
        when {
            state.error != null && state.data == null ->
                ErrorBox(state.error!!) { state.reloadKey++ }
            state.data == null -> SkeletonList()
            else -> {
                val data = state.data!!
                val plans = ParityB2Logic.planRows(data)
                val drafts = ParityB2Logic.planDraftRows(data)
                LazyColumn {
                    item {
                        ActionErrorText(error)
                        if (notice != null) {
                            Text(
                                notice!!, color = SentinelMuted,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                        Phase3Logic.str(data, "note").takeIf { it.isNotBlank() }?.let {
                            Text(
                                it, color = SentinelMuted,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(onClick = {
                                act {
                                    val out = viewModel.api.servicePlansEvaluate()
                                    notice = Phase3Logic.str(out, "message")
                                }
                            }) { Text(stringResource(R.string.svcplans_evaluate)) }
                        }
                    }
                    if (plans.isEmpty()) {
                        item {
                            Text(
                                stringResource(R.string.svcplans_empty),
                                color = SentinelMuted,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                    items(plans.size) { idx ->
                        val p = plans[idx]
                        val pid = Phase3Logic.int(p, "id") ?: 0
                        MirrorCard(Phase3Logic.str(p, "name")) {
                            Text(ParityB2Logic.planLine(p))
                            DetailLine(
                                "Next due",
                                Phase3Logic.str(p, "nextDueDate").ifBlank { null },
                            )
                            if (isOwner) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        stringResource(R.string.svcplans_live_label),
                                        modifier = Modifier.padding(top = 12.dp),
                                    )
                                    Switch(
                                        checked = Phase3Logic.bool(p, "live") == true,
                                        onCheckedChange = { want ->
                                            confirmLive = p to want
                                        },
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { startEdit(p) }) {
                                    Text(stringResource(R.string.svcplans_edit))
                                }
                                OutlinedButton(onClick = { confirmDelete = p }) {
                                    Text(stringResource(R.string.svcplans_delete))
                                }
                            }
                        }
                    }
                    item {
                        MirrorCard(stringResource(R.string.svcplans_drafts_title)) {
                            if (drafts.isEmpty()) {
                                Text(
                                    stringResource(R.string.svcplans_drafts_empty),
                                    color = SentinelMuted,
                                )
                            }
                            drafts.forEach { d ->
                                Text(ParityB2Logic.draftLine(d))
                                if (ParityB2Logic.draftCanCreateTicket(d)) {
                                    OutlinedButton(onClick = {
                                        val did = Phase3Logic.int(d, "id") ?: 0
                                        act {
                                            val out = viewModel.api
                                                .servicePlanDraftTicket(did)
                                            notice = Phase3Logic.str(out, "message")
                                        }
                                    }) { Text(stringResource(R.string.svcplans_draft_create)) }
                                }
                                Spacer(Modifier.height(6.dp))
                            }
                        }
                    }
                    item {
                        MirrorCard(
                            stringResource(
                                if (editingId == null) R.string.svcplans_new
                                else R.string.svcplans_edit,
                            ),
                        ) {
                            TextFieldRow(
                                stringResource(R.string.svcplans_client_label),
                                clientId, { clientId = it },
                            )
                            TextFieldRow(
                                stringResource(R.string.svcplans_name_label),
                                name, { name = it },
                            )
                            ChoiceMenu(
                                stringResource(R.string.svcplans_cadence_label),
                                cadence, ParityB2Logic.PLAN_CADENCES,
                            ) { cadence = it }
                            if (cadence == "custom") {
                                TextFieldRow(
                                    stringResource(R.string.svcplans_custom_days_label),
                                    customDays, { customDays = it },
                                )
                            }
                            TextFieldRow(
                                stringResource(R.string.svcplans_ticket_title_label),
                                ticketTitle, { ticketTitle = it },
                            )
                            TextFieldRow(
                                stringResource(R.string.svcplans_ticket_category_label),
                                ticketCategory, { ticketCategory = it },
                            )
                            ChoiceMenu(
                                stringResource(R.string.svcplans_ticket_priority_label),
                                ticketPriority, MirrorVocab.PRIORITIES,
                            ) { ticketPriority = it }
                            TextFieldRow(
                                stringResource(R.string.svcplans_ticket_notes_label),
                                ticketNotes, { ticketNotes = it },
                                singleLine = false, minLines = 2,
                            )
                            TextFieldRow(
                                stringResource(R.string.svcplans_start_label),
                                startDate, { startDate = it },
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    stringResource(R.string.svcplans_active_label),
                                    modifier = Modifier.padding(top = 12.dp),
                                )
                                Switch(checked = active, onCheckedChange = { active = it })
                            }
                            ActionErrorText(error)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = {
                                    val cid = clientId.trim().toIntOrNull()
                                    if (cid == null) {
                                        error = clientIdRequired
                                        return@Button
                                    }
                                    act {
                                        val out = viewModel.api.servicePlanSave(
                                            ParityB2Logic.planSaveBody(
                                                editingId, cid, name, cadence,
                                                customDays, ticketTitle,
                                                ticketCategory, ticketPriority,
                                                ticketNotes, startDate, active,
                                            ),
                                        )
                                        notice = Phase3Logic.str(out, "message")
                                        resetForm()
                                    }
                                }) { Text(stringResource(R.string.svcplans_save)) }
                                if (editingId != null) {
                                    OutlinedButton(onClick = { resetForm() }) {
                                        Text(stringResource(R.string.register_cancel_edit))
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }

    confirmDelete?.let { p ->
        ConfirmGate(
            stringResource(R.string.svcplans_delete_title),
            stringResource(
                R.string.svcplans_delete_body, Phase3Logic.str(p, "name"),
            ),
            stringResource(R.string.svcplans_delete),
            onDismiss = { confirmDelete = null },
            onConfirm = {
                confirmDelete = null
                val pid = Phase3Logic.int(p, "id") ?: 0
                act {
                    val out = viewModel.api.servicePlanDelete(pid)
                    notice = Phase3Logic.str(out, "message")
                }
            },
        )
    }
    confirmLive?.let { (p, want) ->
        ConfirmGate(
            stringResource(R.string.svcplans_live_confirm_title),
            stringResource(R.string.svcplans_live_confirm_body),
            stringResource(R.string.svcplans_live_label),
            onDismiss = { confirmLive = null },
            onConfirm = {
                confirmLive = null
                val pid = Phase3Logic.int(p, "id") ?: 0
                act {
                    val out = viewModel.api.servicePlanLive(pid, want)
                    notice = Phase3Logic.str(out, "message")
                }
            },
        )
    }
}
