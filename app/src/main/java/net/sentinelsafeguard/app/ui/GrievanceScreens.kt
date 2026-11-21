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
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import net.sentinelsafeguard.app.R
import net.sentinelsafeguard.app.data.api.ApiException
import net.sentinelsafeguard.app.data.api.Grievance
import net.sentinelsafeguard.app.data.api.GrievanceQueueResponse
import net.sentinelsafeguard.app.data.api.fileGrievance
import net.sentinelsafeguard.app.data.api.grievance
import net.sentinelsafeguard.app.data.api.grievanceQueue
import net.sentinelsafeguard.app.data.api.myGrievances
import net.sentinelsafeguard.app.data.api.updateGrievance
import net.sentinelsafeguard.app.ui.theme.SentinelMuted

/**
 * GRIEVANCE-2026-11-21 (Command App 1.7.27): the native twins
 * of the web's Grievance and Grievance Tickets views
 * (production contract: GRIEVANCES-2026-11-21 RECORD §6).
 *
 * Grievance: the filing form (the filer is the signed-in
 * account — no name or email fields) over the filer's own
 * grievances from /mine. The filer shape carries NO admin
 * data, so nothing admin-side can render here.
 *
 * Grievance Tickets: the admin queue — standing counts, a
 * status filter, the queue, and the handle form (status +
 * action taken). The nav entry keys off the session role
 * (GrievanceLogic.queueVisible); the server is the real gate,
 * and its refusal renders in its own words below.
 */

// ---- Grievance (filer) ----

@Composable
fun GrievanceScreen(viewModel: AppViewModel, nav: NavController) {
    val scope = rememberCoroutineScope()
    var mine by remember { mutableStateOf<List<Grievance>?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }

    var category by remember { mutableStateOf(GrievanceLogic.CATEGORIES.first()) }
    var details by remember { mutableStateOf("") }
    var incidentDate by remember { mutableStateOf("") }
    var desiredOutcome by remember { mutableStateOf("") }
    var contactOk by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var filedReference by remember { mutableStateOf<String?>(null) }
    var filedMessage by remember { mutableStateOf<String?>(null) }

    val mineFailed = stringResource(R.string.grievance_mine_failed)
    val fileFailed = stringResource(R.string.grievance_file_failed)
    LaunchedEffect(reloadKey) {
        try {
            mine = viewModel.api.myGrievances()
            loadError = null
        } catch (e: Exception) {
            loadError = plainError(e, mineFailed)
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            MirrorHeader(
                stringResource(R.string.grievance_title),
                MirrorCopy.subtitle("grievance"),
            )
        }
        if (filedMessage != null) {
            item {
                MirrorCard(stringResource(R.string.grievance_filed_title), topTier = true) {
                    Text(
                        filedReference ?: "",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(filedMessage ?: "")
                }
            }
        }
        item {
            MirrorCard(stringResource(R.string.grievance_form_title), topTier = filedMessage == null) {
                ChoiceMenu(
                    stringResource(R.string.grievance_category_label),
                    category,
                    GrievanceLogic.CATEGORIES,
                ) { picked -> category = picked }
                Spacer(Modifier.height(8.dp))
                DateFieldRow(
                    stringResource(R.string.grievance_incident_label),
                    incidentDate,
                ) { picked -> incidentDate = picked }
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it.take(GrievanceLogic.DETAILS_MAX) },
                    label = { Text(stringResource(R.string.grievance_details_label)) },
                    placeholder = { Text(stringResource(R.string.grievance_details_hint)) },
                    minLines = 4,
                    supportingText = {
                        Text(
                            stringResource(
                                R.string.grievance_char_count,
                                details.length, GrievanceLogic.DETAILS_MAX,
                            ),
                        )
                    },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                )
                OutlinedTextField(
                    value = desiredOutcome,
                    onValueChange = { desiredOutcome = it.take(GrievanceLogic.OUTCOME_MAX) },
                    label = { Text(stringResource(R.string.grievance_outcome_label)) },
                    minLines = 2,
                    supportingText = {
                        Text(
                            stringResource(
                                R.string.grievance_char_count,
                                desiredOutcome.length, GrievanceLogic.OUTCOME_MAX,
                            ),
                        )
                    },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                )
                SwitchRow(stringResource(R.string.grievance_contact_label), contactOk) {
                    contactOk = it
                }
                if (formError != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(formError!!, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    enabled = !busy,
                    onClick = {
                        val problem = GrievanceLogic.formError(
                            category, details, incidentDate, desiredOutcome,
                        )
                        if (problem != null) {
                            formError = problem
                            return@Button
                        }
                        formError = null
                        busy = true
                        scope.launch {
                            try {
                                val filed = viewModel.api.fileGrievance(
                                    category, details, incidentDate, desiredOutcome, contactOk,
                                )
                                filedReference = filed.reference
                                filedMessage = filed.message
                                details = ""
                                incidentDate = ""
                                desiredOutcome = ""
                                contactOk = false
                                category = GrievanceLogic.CATEGORIES.first()
                                reloadKey++
                            } catch (e: Exception) {
                                formError = plainError(e, fileFailed)
                            }
                            busy = false
                        }
                    },
                ) {
                    Text(
                        stringResource(
                            if (busy) R.string.grievance_filing else R.string.grievance_file_button,
                        ),
                    )
                }
            }
        }
        item {
            MirrorCard(
                stringResource(R.string.grievance_mine_title),
                count = mine?.size,
            ) {
                when {
                    loadError != null -> ErrorBox(loadError!!) { reloadKey++ }
                    mine == null -> SkeletonLines(3)
                    mine!!.isEmpty() -> Text(
                        stringResource(R.string.grievance_mine_empty),
                        color = SentinelMuted,
                    )
                    else -> mine!!.forEachIndexed { index, g ->
                        ItemRow(
                            title = g.reference,
                            subtitle = grievanceMetaLine(g),
                            badge = GrievanceLogic.statusLabel(g.status),
                            entranceIndex = index,
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

/** A filer row's second line: category · incident date when
 *  given · when it was filed. */
@Composable
private fun grievanceMetaLine(g: Grievance): String {
    val parts = mutableListOf(g.category)
    if (g.incidentDate.isNotBlank()) {
        parts += stringResource(R.string.grievance_row_incident, g.incidentDate)
    }
    parts += stringResource(R.string.grievance_row_filed, formatEpochMs(g.createdAt))
    return parts.joinToString(" · ")
}

// ---- Grievance Tickets (admin queue) ----

@Composable
fun GrievanceQueueScreen(viewModel: AppViewModel, nav: NavController) {
    var filter by remember { mutableStateOf<String?>(null) }
    var queue by remember { mutableStateOf<GrievanceQueueResponse?>(null) }
    var refusal by remember { mutableStateOf<String?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    var selectedId by remember { mutableStateOf<Int?>(null) }
    var detail by remember { mutableStateOf<Grievance?>(null) }
    var detailError by remember { mutableStateOf<String?>(null) }

    val queueFailed = stringResource(R.string.grievancequeue_failed)
    val detailFailed = stringResource(R.string.grievance_detail_failed)
    LaunchedEffect(filter, reloadKey) {
        try {
            queue = viewModel.api.grievanceQueue(filter)
            refusal = null
            loadError = null
        } catch (e: ApiException) {
            // The server is the real gate: its refusal renders
            // in its own words, never a paraphrase, no crash.
            if (e.status == 403) refusal = e.message else loadError = e.message
        } catch (e: Exception) {
            loadError = plainError(e, queueFailed)
        }
    }
    LaunchedEffect(selectedId) {
        detail = null
        detailError = null
        val id = selectedId ?: return@LaunchedEffect
        try {
            detail = viewModel.api.grievance(id)
        } catch (e: Exception) {
            detailError = plainError(e, detailFailed)
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            MirrorHeader(
                stringResource(R.string.grievancequeue_title),
                MirrorCopy.subtitle("grievancequeue"),
            )
        }
        when {
            refusal != null -> item { ErrorBox(refusal!!) }
            loadError != null -> item { ErrorBox(loadError!!) { reloadKey++ } }
            queue == null -> item {
                MirrorCard(stringResource(R.string.grievancequeue_title)) { SkeletonLines(4) }
            }
            else -> {
                val q = queue!!
                item {
                    MirrorCard(stringResource(R.string.grievancequeue_counts_title)) {
                        Row(Modifier.fillMaxWidth()) {
                            GrievanceCountCell(
                                q.counts.open,
                                GrievanceLogic.statusLabel(GrievanceLogic.STATUS_OPEN),
                                Modifier.weight(1f),
                            )
                            GrievanceCountCell(
                                q.counts.underReview,
                                GrievanceLogic.statusLabel(GrievanceLogic.STATUS_UNDER_REVIEW),
                                Modifier.weight(1f),
                            )
                            GrievanceCountCell(
                                q.counts.resolved,
                                GrievanceLogic.statusLabel(GrievanceLogic.STATUS_RESOLVED),
                                Modifier.weight(1f),
                            )
                        }
                    }
                }
                item {
                    MirrorCard(stringResource(R.string.grievancequeue_list_title), count = q.grievances.size) {
                        ChoiceMenu(
                            stringResource(R.string.grievancequeue_filter_label),
                            GrievanceLogic.filterLabel(filter),
                            GrievanceLogic.FILTER_LABELS,
                        ) { picked ->
                            filter = GrievanceLogic.filterValue(picked)
                            selectedId = null
                            detail = null
                        }
                        Spacer(Modifier.height(8.dp))
                        if (q.grievances.isEmpty()) {
                            Text(
                                stringResource(R.string.grievancequeue_empty),
                                color = SentinelMuted,
                            )
                        } else {
                            q.grievances.forEachIndexed { index, g ->
                                ItemRow(
                                    title = g.reference,
                                    subtitle = grievanceQueueMetaLine(g),
                                    badge = GrievanceLogic.statusLabel(g.status),
                                    entranceIndex = index,
                                    onClick = { selectedId = g.id },
                                )
                            }
                        }
                    }
                }
                if (selectedId != null) {
                    item {
                        when {
                            detailError != null -> ErrorBox(detailError!!)
                            detail == null -> MirrorCard(
                                stringResource(R.string.grievance_detail_title),
                            ) { SkeletonLines(4) }
                            else -> GrievanceHandleCard(viewModel, detail!!) { saved ->
                                detail = saved
                                reloadKey++
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun GrievanceCountCell(count: Int, label: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            count.toString(),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
        )
        Text(label, color = SentinelMuted, style = MaterialTheme.typography.bodySmall)
    }
}

/** A queue row's second line: who filed it · category · when. */
@Composable
private fun grievanceQueueMetaLine(g: Grievance): String {
    val parts = mutableListOf<String>()
    if (!g.filerName.isNullOrBlank()) parts += g.filerName!!
    parts += g.category
    parts += stringResource(R.string.grievance_row_filed, formatEpochMs(g.createdAt))
    return parts.joinToString(" · ")
}

/** The handle form: one grievance in full (admin shape), its
 *  status picker and the action taken — the filer never sees
 *  the action; their shape never carries it. */
@Composable
private fun GrievanceHandleCard(
    viewModel: AppViewModel,
    g: Grievance,
    onSaved: (Grievance) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var status by remember(g.id) { mutableStateOf(g.status) }
    var action by remember(g.id) { mutableStateOf(g.adminAction ?: "") }
    var error by remember(g.id) { mutableStateOf<String?>(null) }
    var savedNote by remember(g.id) { mutableStateOf<String?>(null) }
    var busy by remember(g.id) { mutableStateOf(false) }
    val saveFailed = stringResource(R.string.grievance_save_failed)
    val savedText = stringResource(R.string.grievance_saved)

    MirrorCard("${g.reference} — ${g.category}", topTier = true) {
        Text(
            stringResource(
                R.string.grievance_detail_filed_by,
                g.filerName ?: "", formatEpochMs(g.createdAt),
            ),
            color = SentinelMuted,
            style = MaterialTheme.typography.bodyMedium,
        )
        if (g.incidentDate.isNotBlank()) {
            Text(
                stringResource(R.string.grievance_detail_incident, g.incidentDate),
                color = SentinelMuted,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Text(
            stringResource(
                R.string.grievance_detail_contact,
                stringResource(
                    if (g.contactOk) R.string.grievance_yes else R.string.grievance_no,
                ),
            ),
            color = SentinelMuted,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.grievance_detail_details),
            color = SentinelMuted,
            style = MaterialTheme.typography.labelLarge,
        )
        Text(g.details)
        if (g.desiredOutcome.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.grievance_detail_outcome),
                color = SentinelMuted,
                style = MaterialTheme.typography.labelLarge,
            )
            Text(g.desiredOutcome)
        }
        Spacer(Modifier.height(12.dp))
        ChoiceMenu(
            stringResource(R.string.grievance_detail_status),
            GrievanceLogic.statusLabel(status),
            GrievanceLogic.STATUSES.map { GrievanceLogic.statusLabel(it) },
        ) { picked ->
            GrievanceLogic.statusForLabel(picked)?.let { status = it }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = action,
            onValueChange = { action = it.take(GrievanceLogic.ADMIN_ACTION_MAX) },
            label = { Text(stringResource(R.string.grievance_detail_action)) },
            placeholder = { Text(stringResource(R.string.grievance_detail_action_hint)) },
            minLines = 3,
            supportingText = {
                Text(
                    stringResource(
                        R.string.grievance_char_count,
                        action.length, GrievanceLogic.ADMIN_ACTION_MAX,
                    ),
                )
            },
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        )
        if (error != null) {
            Text(error!!, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(6.dp))
        }
        if (savedNote != null) {
            Text(savedNote!!, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
        }
        Button(
            enabled = !busy,
            onClick = {
                val problem = GrievanceLogic.handleError(status, action)
                if (problem != null) {
                    error = problem
                    savedNote = null
                    return@Button
                }
                error = null
                busy = true
                scope.launch {
                    try {
                        val saved = viewModel.api.updateGrievance(g.id, status, action)
                        savedNote = savedText
                        onSaved(saved)
                    } catch (e: Exception) {
                        error = plainError(e, saveFailed)
                    }
                    busy = false
                }
            },
        ) {
            Text(stringResource(R.string.grievance_save))
        }
    }
}
