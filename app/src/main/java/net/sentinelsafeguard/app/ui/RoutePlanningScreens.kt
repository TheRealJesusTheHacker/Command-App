package net.sentinelsafeguard.app.ui

import androidx.compose.foundation.layout.Column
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
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import net.sentinelsafeguard.app.R
import net.sentinelsafeguard.app.data.api.clientLocationDelete
import net.sentinelsafeguard.app.data.api.clientLocations
import net.sentinelsafeguard.app.data.api.geocodeClientLocation
import net.sentinelsafeguard.app.data.api.packetsConfig
import net.sentinelsafeguard.app.data.api.packetsRoute
import net.sentinelsafeguard.app.data.api.packetsRouteOrder
import net.sentinelsafeguard.app.data.api.saveClientLocation
import net.sentinelsafeguard.app.ui.theme.SentinelMuted

/**
 * ROUTE-PLANNING-2026-11-20 (Command App 1.7.25): the native
 * route-planning surfaces, mirroring the web editor + planner
 * (spec §5) against the live /api/app twins (§4).
 *
 * Locations editor: each client location is an editable form
 * (name + address + notes) with Latitude/Longitude fields, the
 * coordinate status line in the web's plain language, a
 * Fill-from-address button riding the geocode twin (persists
 * nothing — the fields fill, the user confirms, the save
 * stores), and the provenance send-rules of
 * [RoutePlanningLogic]: untouched pair omitted, fill asserts
 * 'auto', a hand edit after a fill records 'manual', a
 * deliberate clear is sent as the clear.
 *
 * Route planner: a date pick re-reads the route twin and the
 * stops render IN PAYLOAD ORDER — the server's order is the
 * route order (geography may override times, owner's ruling);
 * the app never re-sorts and never geocodes per view.
 */

// ---- Locations editor (client profile) ----

@Composable
fun ClientLocationsSection(viewModel: AppViewModel, clientId: Int) {
    var locations by remember(clientId) { mutableStateOf<List<RoutePlanningLogic.ClientLocation>?>(null) }
    var error by remember(clientId) { mutableStateOf<String?>(null) }
    var notice by remember(clientId) { mutableStateOf<String?>(null) }
    var reloadKey by remember(clientId) { mutableStateOf(0) }
    var showNew by remember(clientId) { mutableStateOf(false) }

    LaunchedEffect(clientId, reloadKey) {
        error = null
        try {
            locations = RoutePlanningLogic.parseLocations(viewModel.api.clientLocations(clientId))
        } catch (e: Exception) {
            error = plainError(e, "Locations could not be loaded. Try again.")
        }
    }

    MirrorCard("Locations", locations?.size) {
        Text(
            "Coordinates are filled from the address automatically when a " +
                "location is saved, and can be corrected by hand. The route " +
                "planner reads the stored coordinates only.",
            color = SentinelMuted,
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))
        notice?.let {
            Text(it, color = SentinelMuted, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(6.dp))
        }
        when {
            error != null -> {
                Text(error!!, color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = { reloadKey++ }) { Text("Retry") }
            }
            locations == null -> SkeletonLines(3)
            else -> {
                if (locations!!.isEmpty() && !showNew) {
                    Text("No locations on file.", color = SentinelMuted)
                    Spacer(Modifier.height(6.dp))
                }
                locations!!.forEach { loc ->
                    LocationEditorForm(
                        viewModel = viewModel,
                        clientId = clientId,
                        location = loc,
                        onSaved = { line ->
                            notice = line
                            reloadKey++
                        },
                    )
                    Spacer(Modifier.height(10.dp))
                }
                if (showNew) {
                    LocationEditorForm(
                        viewModel = viewModel,
                        clientId = clientId,
                        location = null,
                        onSaved = { line ->
                            notice = line
                            showNew = false
                            reloadKey++
                        },
                    )
                } else {
                    OutlinedButton(onClick = { showNew = true }) { Text("Add location") }
                }
            }
        }
    }
}

@Composable
private fun LocationEditorForm(
    viewModel: AppViewModel,
    clientId: Int,
    location: RoutePlanningLogic.ClientLocation?,
    onSaved: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var name by remember(location?.id) { mutableStateOf(location?.name ?: "") }
    var street by remember(location?.id) { mutableStateOf(location?.street ?: "") }
    var city by remember(location?.id) { mutableStateOf(location?.city ?: "") }
    var state by remember(location?.id) { mutableStateOf(location?.state ?: "") }
    var zip by remember(location?.id) { mutableStateOf(location?.zip ?: "") }
    var notes by remember(location?.id) { mutableStateOf(location?.notes ?: "") }
    var coords by remember(location?.id) {
        mutableStateOf(
            location?.let { RoutePlanningLogic.initialCoordState(it) }
                ?: RoutePlanningLogic.CoordState(),
        )
    }
    var localError by remember(location?.id) { mutableStateOf<String?>(null) }
    var fillNote by remember(location?.id) { mutableStateOf<String?>(null) }
    var busy by remember(location?.id) { mutableStateOf(false) }
    // APP-PARITY-B2 (1.7.33): the location delete confirm.
    var confirmDeleteLocation by remember(location?.id) { mutableStateOf(false) }

    // Re-sync from the server record whenever the parent hands
    // down a changed one (a save's auto-fill lands this way).
    val fingerprint = location?.let {
        listOf(
            it.name, it.street, it.city, it.state, it.zip, it.notes,
            it.latitude?.toString() ?: "", it.longitude?.toString() ?: "",
            it.coordsSource, it.coordsAddress,
        ).joinToString("|")
    }
    var syncedFingerprint by remember(location?.id) { mutableStateOf(fingerprint) }
    LaunchedEffect(fingerprint) {
        if (fingerprint != null && fingerprint != syncedFingerprint) {
            syncedFingerprint = fingerprint
            location?.let {
                name = it.name; street = it.street; city = it.city
                state = it.state; zip = it.zip; notes = it.notes
                coords = RoutePlanningLogic.initialCoordState(it)
            }
        }
    }

    Column {
        if (location != null) {
            Text(
                location.name.ifBlank { "Location" },
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                RoutePlanningLogic.coordStatusLine(location),
                color = SentinelMuted,
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(4.dp))
        } else {
            Text("New location", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
        }
        TextFieldRow("Name", name, { name = it })
        TextFieldRow("Street", street, { street = it })
        TextFieldRow("City", city, { city = it })
        TextFieldRow("State", state, { state = it })
        TextFieldRow("ZIP", zip, { zip = it })
        TextFieldRow("Notes", notes, { notes = it }, singleLine = false, minLines = 2)
        TextFieldRow("Latitude", coords.latText, { v ->
            coords = coords.edited(v, coords.lngText)
        })
        TextFieldRow("Longitude", coords.lngText, { v ->
            coords = coords.edited(coords.latText, v)
        })
        if (coords.fromGeocode) {
            Text(
                "Filled from the address — save to store these coordinates, " +
                    "or edit them by hand first.",
                color = SentinelMuted,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        fillNote?.let {
            Text(it, color = SentinelMuted, style = MaterialTheme.typography.bodySmall)
        }
        Row {
            OutlinedButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    fillNote = null
                    localError = null
                    scope.launch {
                        try {
                            val body = buildJsonObject {
                                if (street.isBlank() && city.isBlank() &&
                                    state.isBlank() && zip.isBlank() && location?.id != null
                                ) {
                                    put("locationId", location.id!!)
                                } else {
                                    put("street", street)
                                    put("city", city)
                                    put("state", state)
                                    put("zip", zip)
                                }
                            }
                            val res = viewModel.api.geocodeClientLocation(clientId, body)
                            if (Phase3Logic.bool(res, "found") == true) {
                                val lat = Phase3Logic.dbl(res, "latitude")
                                val lng = Phase3Logic.dbl(res, "longitude")
                                if (lat != null && lng != null) {
                                    coords = coords.filled(lat, lng)
                                    fillNote = "Filled from the address."
                                } else {
                                    fillNote = "The lookup answered without coordinates."
                                }
                            } else {
                                fillNote = Phase3Logic.str(res, "message")
                                    .ifBlank { "No coordinates found for that address." }
                            }
                        } catch (e: Exception) {
                            localError = plainError(e, "The coordinate lookup could not run. Try again.")
                        } finally {
                            busy = false
                        }
                    }
                },
            ) { Text("Fill from address") }
            Button(
                enabled = !busy,
                onClick = {
                    val coordError = RoutePlanningLogic.coordValidationError(coords)
                    if (name.isBlank()) {
                        localError = "Give the location a name (e.g. Main office)."
                        return@Button
                    }
                    if (coordError != null) {
                        localError = coordError
                        return@Button
                    }
                    val payload = RoutePlanningLogic.buildLocationSave(
                        id = location?.id,
                        name = name,
                        street = street,
                        city = city,
                        state = state,
                        zip = zip,
                        notes = notes,
                        coords = coords,
                    )
                    if (payload == null) {
                        localError = coordError ?: "The coordinates could not be saved."
                        return@Button
                    }
                    busy = true
                    localError = null
                    scope.launch {
                        try {
                            val res = viewModel.api.saveClientLocation(clientId, payload)
                            onSaved(
                                RoutePlanningLogic.geocodeStatusLine(
                                    RoutePlanningLogic.geocodeStatusOf(res),
                                ),
                            )
                        } catch (e: Exception) {
                            localError = plainError(e, "The location could not be saved. Try again.")
                        } finally {
                            busy = false
                        }
                    }
                },
                modifier = Modifier.padding(start = 8.dp),
            ) { Text("Save location") }
        }
        // APP-PARITY-B2 (1.7.33): delete location (contract
        // §2.6). The server refuses in its own words while
        // records are still scoped to the location — the
        // refusal renders verbatim below.
        if (location != null) {
            OutlinedButton(
                enabled = !busy,
                onClick = { confirmDeleteLocation = true },
                modifier = Modifier.padding(top = 8.dp),
            ) { Text(stringResource(R.string.location_delete)) }
        }
        ActionErrorText(localError)
    }
    if (confirmDeleteLocation && location != null) {
        ConfirmGate(
            stringResource(R.string.location_delete_title),
            stringResource(
                R.string.location_delete_body,
                location.name.ifBlank { "Location" },
            ),
            stringResource(R.string.location_delete),
            onDismiss = { confirmDeleteLocation = false },
            onConfirm = {
                confirmDeleteLocation = false
                val locId = location.id
                if (locId != null) {
                    busy = true
                    scope.launch {
                        try {
                            val res = viewModel.api.clientLocationDelete(
                                clientId, locId,
                            )
                            onSaved(Phase3Logic.str(res, "message"))
                        } catch (e: Exception) {
                            localError = plainError(
                                e, "The location could not be deleted. Try again.",
                            )
                        } finally {
                            busy = false
                        }
                    }
                }
            },
        )
    }
}

// ---- Day route planner (Packets & Routes) ----

@Composable
fun RoutePlannerCard(viewModel: AppViewModel) {
    var date by remember {
        mutableStateOf(java.time.LocalDate.now().toString())
    }
    var data by remember { mutableStateOf<kotlinx.serialization.json.JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(date, reloadKey) {
        error = null
        try {
            data = viewModel.api.packetsRoute(date.ifBlank { null })
        } catch (e: Exception) {
            error = plainError(e, "The route could not be loaded. Try again.")
        }
    }

    MirrorCard("Day route planner") {
        DateFieldRow("Route date", date, { date = it })
        when {
            data == null && error == null -> SkeletonLines(3)
            error != null && data == null -> {
                Text(error!!, color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = { reloadKey++ }) { Text("Retry") }
            }
            data != null -> {
                val route = RoutePlanningLogic.parseRoute(data!!)
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(6.dp))
                }
                DetailLine("Date", route.date)
                Text(
                    RoutePlanningLogic.countsLine(route),
                    style = MaterialTheme.typography.bodyMedium,
                )
                route.driveMiles?.let {
                    Text(
                        "Estimated straight-line distance: " +
                            RoutePlanningLogic.formatCoord(it) + " mi.",
                        color = SentinelMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (route.driveNote.isNotBlank()) {
                    Text(
                        route.driveNote,
                        color = SentinelMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (route.method.isNotBlank()) {
                    Text(
                        route.method,
                        color = SentinelMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (route.stops.isEmpty()) {
                    Text("No stops for this day.", color = SentinelMuted)
                }
                route.stops.forEach { stop ->
                    Column {
                        Text(
                            RoutePlanningLogic.stopHeadline(stop),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        val meta = RoutePlanningLogic.stopMeta(stop)
                        if (meta.isNotBlank()) {
                            Text(
                                meta,
                                color = SentinelMuted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (!stop.mapped && stop.mapNote.isNotBlank()) {
                            Text(
                                stop.mapNote,
                                color = SentinelMuted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
                Row {
                    OutlinedButton(onClick = {
                        scope.launch {
                            try {
                                viewModel.api.packetsRouteOrder(
                                    buildJsonObject {
                                        put(
                                            "order",
                                            kotlinx.serialization.json.JsonArray(emptyList()),
                                        )
                                    },
                                )
                                actionError = null
                                reloadKey++
                            } catch (e: Exception) {
                                actionError = plainError(e, "That could not be done. Try again.")
                            }
                        }
                    }) { Text("Save routing") }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                try {
                                    viewModel.api.packetsConfig(
                                        buildJsonObject { put("note", "route order") },
                                    )
                                    actionError = null
                                    reloadKey++
                                } catch (e: Exception) {
                                    actionError = plainError(e, "That could not be done. Try again.")
                                }
                            }
                        },
                        modifier = Modifier.padding(start = 8.dp),
                    ) { Text("Save this order as a note") }
                }
                ActionErrorText(actionError)
            }
        }
    }
}
