package net.sentinelsafeguard.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import net.sentinelsafeguard.app.R
import net.sentinelsafeguard.app.ui.theme.SentinelMuted
import net.sentinelsafeguard.app.data.api.assetWarrantySave
import net.sentinelsafeguard.app.data.api.clientLicenseDelete
import net.sentinelsafeguard.app.data.api.clientLicenseSave
import net.sentinelsafeguard.app.data.api.clientLocationRecords
import net.sentinelsafeguard.app.data.api.clientNetworkDelete
import net.sentinelsafeguard.app.data.api.clientNetworkSave
import net.sentinelsafeguard.app.data.api.clientRecordLocation
import net.sentinelsafeguard.app.data.api.clientUnifiedTimeline
import net.sentinelsafeguard.app.data.api.warrantyDelete

/**
 * APP-PARITY-B2 (1.7.33): the client record's registers +
 * location-grouped records + unified timeline (contract
 * §2.4–§2.6), seated on the client profile under the locations
 * editor. One payload (GET /clients/{id}/location-records)
 * feeds the Networks / Licenses / Warranties cards and the
 * Records-by-location card; every write rides its Batch 2
 * route and refusals render verbatim. Network entries never
 * store credentials — the form has no credential-shaped field
 * to send (the server refuses those by design).
 */

private fun locationOption(loc: JsonObject): String =
    "${Phase3Logic.str(loc, "name")} (#${Phase3Logic.int(loc, "id") ?: 0})"

private fun locationIdOf(option: String): Int? =
    Regex("""\(#(\d+)\)$""").find(option)?.groupValues?.get(1)?.toIntOrNull()

@Composable
fun ClientRegistersSection(viewModel: AppViewModel, clientId: Int) {
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }

    LaunchedEffect(clientId, reloadKey) {
        try {
            data = viewModel.api.clientLocationRecords(clientId)
        } catch (e: Exception) {
            if (data == null) {
                error = plainError(e, "The registers could not be loaded. Try again.")
            } else {
                error = plainError(e, "That could not be done. Try again.")
            }
        }
    }

    val act = rememberAction({ error = it }, { reloadKey++ })

    if (data == null) {
        if (error != null) {
            MirrorCard(stringResource(R.string.networks_title)) {
                Text(error!!, color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = { reloadKey++ }) { Text("Retry") }
            }
        }
        return
    }
    val payload = data!!
    val locations = Phase3Logic.arr(payload, "locations")
    ActionErrorText(error)
    if (notice != null) {
        Text(notice!!, color = SentinelMuted, modifier = Modifier.padding(horizontal = 16.dp))
    }

    NetworksCard(viewModel, clientId, payload, locations, act) { notice = it }
    LicensesCard(viewModel, clientId, payload, locations, act) { notice = it }
    WarrantiesCard(viewModel, clientId, payload, act) { notice = it }
    LocationRecordsCard(viewModel, clientId, payload, locations, act) { notice = it }
}

@Composable
private fun NetworksCard(
    viewModel: AppViewModel,
    clientId: Int,
    payload: JsonObject,
    locations: List<JsonObject>,
    act: (suspend () -> Unit) -> Unit,
    onNotice: (String) -> Unit,
) {
    val rows = ParityB2Logic.networkRows(payload)
    var editingId by remember { mutableStateOf<Int?>(null) }
    var location by remember { mutableStateOf<String?>(null) }
    var subnet by remember { mutableStateOf("") }
    var vlan by remember { mutableStateOf("") }
    var gateway by remember { mutableStateOf("") }
    var dhcp by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf<JsonObject?>(null) }

    fun reset() {
        editingId = null
        location = null
        subnet = ""
        vlan = ""
        gateway = ""
        dhcp = ""
        address = ""
    }

    MirrorCard(stringResource(R.string.networks_title), rows.size) {
        if (rows.isEmpty()) {
            Text(stringResource(R.string.networks_empty), color = SentinelMuted)
        }
        rows.forEach { n ->
            Text(ParityB2Logic.networkLine(n), style = MaterialTheme.typography.bodyMedium)
            Phase3Logic.str(n, "gatewayNote").takeIf { it.isNotBlank() }?.let {
                DetailLine("Gateway", it)
            }
            Phase3Logic.str(n, "dhcpRangeNote").takeIf { it.isNotBlank() }?.let {
                DetailLine("DHCP", it)
            }
            Phase3Logic.str(n, "addressNotes").takeIf { it.isNotBlank() }?.let {
                DetailLine("Addresses", it)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    editingId = Phase3Logic.int(n, "id")
                    location = locations.firstOrNull {
                        Phase3Logic.int(it, "id") == Phase3Logic.int(n, "locationId")
                    }?.let { locationOption(it) }
                    subnet = Phase3Logic.str(n, "subnet")
                    vlan = Phase3Logic.int(n, "vlanId")?.toString() ?: ""
                    gateway = Phase3Logic.str(n, "gatewayNote")
                    dhcp = Phase3Logic.str(n, "dhcpRangeNote")
                    address = Phase3Logic.str(n, "addressNotes")
                }) { Text(stringResource(R.string.networks_edit)) }
                OutlinedButton(onClick = { confirmDelete = n }) {
                    Text(stringResource(R.string.register_remove))
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        Text(stringResource(R.string.networks_note), color = SentinelMuted)
        if (locations.isEmpty()) {
            Text(
                stringResource(R.string.networks_need_location),
                color = SentinelMuted,
            )
        } else {
            val options = locations.map { locationOption(it) }
            ChoiceMenu(
                stringResource(R.string.networks_location_label),
                location ?: options.first(),
                options,
            ) { location = it }
            TextFieldRow(
                stringResource(R.string.networks_subnet_label), subnet, { subnet = it },
            )
            TextFieldRow(
                stringResource(R.string.networks_vlan_label), vlan, { vlan = it },
            )
            TextFieldRow(
                stringResource(R.string.networks_gateway_label), gateway, { gateway = it },
            )
            TextFieldRow(
                stringResource(R.string.networks_dhcp_label), dhcp, { dhcp = it },
            )
            TextFieldRow(
                stringResource(R.string.networks_address_label), address, { address = it },
                singleLine = false, minLines = 2,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val lid = locationIdOf(location ?: options.first())
                    if (lid == null) return@Button
                    act {
                        val out = viewModel.api.clientNetworkSave(
                            clientId,
                            ParityB2Logic.networkSaveBody(
                                editingId, lid, subnet, vlan, gateway, dhcp, address,
                            ),
                        )
                        onNotice(Phase3Logic.str(out, "message"))
                        reset()
                    }
                }) { Text(stringResource(R.string.networks_save)) }
                if (editingId != null) {
                    OutlinedButton(onClick = { reset() }) {
                        Text(stringResource(R.string.register_cancel_edit))
                    }
                }
            }
        }
    }
    confirmDelete?.let { n ->
        ConfirmGate(
            stringResource(R.string.networks_delete_title),
            ParityB2Logic.networkLine(n),
            stringResource(R.string.register_remove),
            onDismiss = { confirmDelete = null },
            onConfirm = {
                confirmDelete = null
                val nid = Phase3Logic.int(n, "id") ?: 0
                act {
                    val out = viewModel.api.clientNetworkDelete(clientId, nid)
                    onNotice(Phase3Logic.str(out, "message"))
                }
            },
        )
    }
}

@Composable
private fun LicensesCard(
    viewModel: AppViewModel,
    clientId: Int,
    payload: JsonObject,
    locations: List<JsonObject>,
    act: (suspend () -> Unit) -> Unit,
    onNotice: (String) -> Unit,
) {
    val rows = ParityB2Logic.licenseRows(payload)
    var editingId by remember { mutableStateOf<Int?>(null) }
    var location by remember { mutableStateOf<String?>(null) }
    var product by remember { mutableStateOf("") }
    var vendor by remember { mutableStateOf("") }
    var seats by remember { mutableStateOf("") }
    var seatsUsed by remember { mutableStateOf("") }
    var renewal by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var period by remember { mutableStateOf("monthly") }
    var notes by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf<JsonObject?>(null) }

    fun reset() {
        editingId = null
        location = null
        product = ""
        vendor = ""
        seats = ""
        seatsUsed = ""
        renewal = ""
        cost = ""
        period = "monthly"
        notes = ""
    }

    MirrorCard(stringResource(R.string.licenses_title), rows.size) {
        ParityB2Logic.licenseRollupLine(
            Phase3Logic.obj(payload, "licenseRollup"),
        )?.let { Text(it, color = SentinelMuted) }
        if (rows.isEmpty()) {
            Text(stringResource(R.string.licenses_empty), color = SentinelMuted)
        }
        rows.forEach { l ->
            Text(ParityB2Logic.licenseLine(l), style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    editingId = Phase3Logic.int(l, "id")
                    location = locations.firstOrNull {
                        Phase3Logic.int(it, "id") == Phase3Logic.int(l, "locationId")
                    }?.let { locationOption(it) }
                    product = Phase3Logic.str(l, "product")
                    vendor = Phase3Logic.str(l, "vendor")
                    seats = Phase3Logic.int(l, "seats")?.toString() ?: ""
                    seatsUsed = Phase3Logic.int(l, "seatsUsed")?.toString() ?: ""
                    renewal = Phase3Logic.str(l, "renewalDate")
                    cost = ((Phase3Logic.long(l, "costCents") ?: 0) / 100.0).toString()
                    period = Phase3Logic.str(l, "period").ifBlank { "monthly" }
                    notes = Phase3Logic.str(l, "notes")
                }) { Text(stringResource(R.string.licenses_edit)) }
                OutlinedButton(onClick = { confirmDelete = l }) {
                    Text(stringResource(R.string.register_remove))
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        val noLocation = stringResource(R.string.locrecords_unscoped)
        val options = listOf(noLocation) + locations.map { locationOption(it) }
        ChoiceMenu(
            stringResource(R.string.networks_location_label),
            location ?: noLocation,
            options,
        ) { location = it }
        TextFieldRow(stringResource(R.string.licenses_product_label), product, { product = it })
        TextFieldRow(stringResource(R.string.licenses_vendor_label), vendor, { vendor = it })
        TextFieldRow(stringResource(R.string.licenses_seats_label), seats, { seats = it })
        TextFieldRow(
            stringResource(R.string.licenses_seats_used_label), seatsUsed, { seatsUsed = it },
        )
        TextFieldRow(stringResource(R.string.licenses_renewal_label), renewal, { renewal = it })
        TextFieldRow(stringResource(R.string.licenses_cost_label), cost, { cost = it })
        ChoiceMenu(
            stringResource(R.string.licenses_period_label),
            period, listOf("monthly", "annual"),
        ) { period = it }
        TextFieldRow(stringResource(R.string.licenses_notes_label), notes, { notes = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val lid = location?.let { locationIdOf(it) }
                act {
                    val out = viewModel.api.clientLicenseSave(
                        clientId,
                        ParityB2Logic.licenseSaveBody(
                            editingId, lid, product, vendor, seats, seatsUsed,
                            renewal, cost, period, notes,
                        ),
                    )
                    onNotice(Phase3Logic.str(out, "message"))
                    reset()
                }
            }) { Text(stringResource(R.string.licenses_save)) }
            if (editingId != null) {
                OutlinedButton(onClick = { reset() }) {
                    Text(stringResource(R.string.register_cancel_edit))
                }
            }
        }
    }
    confirmDelete?.let { l ->
        ConfirmGate(
            stringResource(R.string.licenses_delete_title),
            ParityB2Logic.licenseLine(l),
            stringResource(R.string.register_remove),
            onDismiss = { confirmDelete = null },
            onConfirm = {
                confirmDelete = null
                val lid = Phase3Logic.int(l, "id") ?: 0
                act {
                    val out = viewModel.api.clientLicenseDelete(clientId, lid)
                    onNotice(Phase3Logic.str(out, "message"))
                }
            },
        )
    }
}

@Composable
private fun WarrantiesCard(
    viewModel: AppViewModel,
    clientId: Int,
    payload: JsonObject,
    act: (suspend () -> Unit) -> Unit,
    onNotice: (String) -> Unit,
) {
    val rows = ParityB2Logic.warrantyRows(payload)
    var editingId by remember { mutableStateOf<Int?>(null) }
    var assetId by remember { mutableStateOf("") }
    var provider by remember { mutableStateOf("") }
    var coverage by remember { mutableStateOf("") }
    var starts by remember { mutableStateOf("") }
    var ends by remember { mutableStateOf("") }
    var claim by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf<JsonObject?>(null) }

    fun reset() {
        editingId = null
        assetId = ""
        provider = ""
        coverage = ""
        starts = ""
        ends = ""
        claim = ""
    }

    MirrorCard(stringResource(R.string.warranties_title), rows.size) {
        if (rows.isEmpty()) {
            Text(stringResource(R.string.warranties_empty), color = SentinelMuted)
        }
        rows.forEach { w ->
            Text(ParityB2Logic.warrantyLine(w), style = MaterialTheme.typography.bodyMedium)
            Phase3Logic.str(w, "coverageNotes").takeIf { it.isNotBlank() }?.let {
                DetailLine("Coverage", it)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    editingId = Phase3Logic.int(w, "id")
                    assetId = Phase3Logic.int(w, "assetId")?.toString() ?: ""
                    provider = Phase3Logic.str(w, "provider")
                    coverage = Phase3Logic.str(w, "coverageNotes")
                    starts = Phase3Logic.str(w, "startsOn")
                    ends = Phase3Logic.str(w, "endsOn")
                    claim = Phase3Logic.str(w, "claimRef")
                }) { Text(stringResource(R.string.warranties_edit)) }
                OutlinedButton(onClick = { confirmDelete = w }) {
                    Text(stringResource(R.string.register_remove))
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        TextFieldRow(stringResource(R.string.warranties_asset_label), assetId, { assetId = it })
        TextFieldRow(
            stringResource(R.string.warranties_provider_label), provider, { provider = it },
        )
        TextFieldRow(
            stringResource(R.string.warranties_coverage_label), coverage, { coverage = it },
            singleLine = false, minLines = 2,
        )
        TextFieldRow(stringResource(R.string.warranties_starts_label), starts, { starts = it })
        TextFieldRow(stringResource(R.string.warranties_ends_label), ends, { ends = it })
        TextFieldRow(stringResource(R.string.warranties_claim_label), claim, { claim = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val aid = assetId.trim().toIntOrNull() ?: return@Button
                act {
                    val out = viewModel.api.assetWarrantySave(
                        aid,
                        ParityB2Logic.warrantySaveBody(
                            editingId, provider, coverage, starts, ends, claim,
                        ),
                    )
                    onNotice(Phase3Logic.str(out, "message"))
                    reset()
                }
            }) { Text(stringResource(R.string.warranties_save)) }
            if (editingId != null) {
                OutlinedButton(onClick = { reset() }) {
                    Text(stringResource(R.string.register_cancel_edit))
                }
            }
        }
    }
    confirmDelete?.let { w ->
        ConfirmGate(
            stringResource(R.string.warranties_delete_title),
            ParityB2Logic.warrantyLine(w),
            stringResource(R.string.register_remove),
            onDismiss = { confirmDelete = null },
            onConfirm = {
                confirmDelete = null
                val wid = Phase3Logic.int(w, "id") ?: 0
                act {
                    val out = viewModel.api.warrantyDelete(wid)
                    onNotice(Phase3Logic.str(out, "message"))
                }
            },
        )
    }
}

@Composable
private fun LocationRecordsCard(
    viewModel: AppViewModel,
    clientId: Int,
    payload: JsonObject,
    locations: List<JsonObject>,
    act: (suspend () -> Unit) -> Unit,
    onNotice: (String) -> Unit,
) {
    val groups = ParityB2Logic.locationRecordGroups(payload)
    val unscoped = stringResource(R.string.locrecords_unscoped)
    val options = listOf(unscoped) + locations.map { locationOption(it) }
    MirrorCard(stringResource(R.string.locrecords_title)) {
        groups.forEach { g ->
            val gid = Phase3Logic.int(g, "locationId")
            val gname = locations.firstOrNull {
                Phase3Logic.int(it, "id") == gid
            }?.let { Phase3Logic.str(it, "name") } ?: unscoped
            SectionHeader(gname)
            listOf(
                "tickets" to stringResource(R.string.locrecords_tickets),
                "assets" to stringResource(R.string.locrecords_assets),
                "contacts" to stringResource(R.string.locrecords_contacts),
            ).forEach { (key, label) ->
                val records = ParityB2Logic.groupRecords(g, key)
                if (records.isNotEmpty()) {
                    Text(label, color = SentinelMuted)
                    records.forEach { r ->
                        val rid = Phase3Logic.int(r, "id") ?: 0
                        val title = Phase3Logic.str(r, "title")
                            .ifBlank { Phase3Logic.str(r, "name") }
                            .ifBlank { Phase3Logic.str(r, "legalName") }
                            .ifBlank { "#$rid" }
                        Text(title, style = MaterialTheme.typography.bodyMedium)
                        val current = locations.firstOrNull {
                            Phase3Logic.int(it, "id") == gid
                        }?.let { locationOption(it) } ?: unscoped
                        ChoiceMenu(
                            stringResource(R.string.locrecords_move_label),
                            current, options,
                        ) { picked ->
                            val target = locationIdOf(picked)
                            act {
                                val out = viewModel.api.clientRecordLocation(
                                    clientId,
                                    key.removeSuffix("s"),
                                    rid, target,
                                )
                                onNotice(Phase3Logic.str(out, "message"))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

/**
 * §2.4: the client's unified timeline — one merged stream
 * across tickets, invoices, assessments, letters, engagements,
 * documents and activity, newest first, with the payload's own
 * kind filter and paging.
 */
@Composable
fun UnifiedTimelineCard(viewModel: AppViewModel, clientId: Int) {
    val scope = rememberCoroutineScope()
    var events by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var kinds by remember { mutableStateOf<List<String>>(listOf("All")) }
    var kind by remember { mutableStateOf("All") }
    var page by remember { mutableStateOf(1) }
    var hasMore by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(clientId, kind) {
        try {
            val out = viewModel.api.clientUnifiedTimeline(
                clientId, kind.takeIf { it != "All" }, 1,
            )
            events = ParityB2Logic.timelineEvents(out)
            kinds = ParityB2Logic.timelineKindOptions(out)
            page = 1
            hasMore = ParityB2Logic.timelineHasMore(out)
            loaded = true
        } catch (e: Exception) {
            error = plainError(e, "The timeline could not be loaded. Try again.")
        }
    }

    MirrorCard(stringResource(R.string.timeline_title)) {
        if (error != null && !loaded) {
            Text(error!!, color = MaterialTheme.colorScheme.error)
        } else if (!loaded) {
            SkeletonLines(3)
        } else {
            ChoiceMenu(
                stringResource(R.string.timeline_kind_label), kind, kinds,
            ) { kind = it }
            if (events.isEmpty()) {
                Text(stringResource(R.string.timeline_empty), color = SentinelMuted)
            }
            events.forEach { e ->
                Text(
                    ParityB2Logic.timelineLine(e),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
            if (hasMore) {
                OutlinedButton(onClick = {
                    scope.launch {
                        try {
                            val out = viewModel.api.clientUnifiedTimeline(
                                clientId, kind.takeIf { it != "All" }, page + 1,
                            )
                            events = events + ParityB2Logic.timelineEvents(out)
                            page += 1
                            hasMore = ParityB2Logic.timelineHasMore(out)
                        } catch (e: Exception) {
                            error = plainError(e, "That could not be done. Try again.")
                        }
                    }
                }) { Text(stringResource(R.string.timeline_more)) }
            }
            ActionErrorText(error.takeIf { loaded })
        }
    }
}
