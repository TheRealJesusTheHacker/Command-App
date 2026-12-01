package net.sentinelsafeguard.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import net.sentinelsafeguard.app.R
import net.sentinelsafeguard.app.data.api.approveOnboarding
import net.sentinelsafeguard.app.data.api.onboardingQueue
import net.sentinelsafeguard.app.data.api.rejectOnboarding
import net.sentinelsafeguard.app.ui.theme.SentinelMuted

/**
 * APP-PARITY-B1-2026-11-30 (Command App 1.7.32): the staff
 * onboarding review queue — the app mirror of the web panel
 * (cfgetonboardingqueue / cfapproveonboarding /
 * cfrejectonboarding, contract §1.3) that reviews portal
 * onboarding submissions and CSV-import staging. Approve
 * applies the submission in one server transaction (the
 * web's "Approve + apply"); reject REQUIRES the note the
 * client will see. Every answer — the applied message, the
 * refusal — renders in the handler's own words.
 */
@Composable
fun OnboardingQueueScreen(viewModel: AppViewModel, nav: NavController) {
    val state = rememberJsonScreen { viewModel.api.onboardingQueue() }
    val scope = rememberCoroutineScope()
    var actionError by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var approveTarget by remember { mutableStateOf<JsonObject?>(null) }
    var rejectTarget by remember { mutableStateOf<JsonObject?>(null) }
    var rejectNote by remember { mutableStateOf("") }

    Column {
        MirrorHeader("Onboarding Queue", MirrorCopy.subtitle("onboarding"))
        when {
            state.error != null && state.data == null ->
                ErrorBox(state.error!!) { state.reloadKey++ }
            state.data == null -> SkeletonList()
            else -> {
                val data = state.data!!
                val pending = Phase3Logic.arr(data, "pending")
                val decided = Phase3Logic.arr(data, "decided")
                val drafts = Phase3Logic.int(data, "draftCount") ?: 0
                LazyColumn {
                    item {
                        if (notice != null) {
                            Text(
                                notice!!,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                        if (actionError != null) {
                            Text(
                                actionError!!,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                    }
                    if (pending.isEmpty()) {
                        item {
                            EmptyBox(
                                stringResource(R.string.onboarding_empty_title),
                                stringResource(R.string.onboarding_empty_body),
                            )
                        }
                    }
                    items(pending) { row ->
                        MirrorCard(ParityB1Logic.submissionTitle(row)) {
                            ParityB1Logic.submissionSummaryLines(row).forEach { line ->
                                Text(
                                    line,
                                    color = SentinelMuted,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(vertical = 1.dp),
                                )
                            }
                            Phase3Logic.long(row, "submittedAt")?.let {
                                if (it > 0) {
                                    Text(
                                        "Submitted ${formatEpochMs(it)}",
                                        color = SentinelMuted,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row {
                                Button(
                                    onClick = { approveTarget = row },
                                    modifier = Modifier.padding(end = 8.dp),
                                ) { Text(stringResource(R.string.onboarding_approve)) }
                                OutlinedButton(onClick = {
                                    rejectNote = ""
                                    rejectTarget = row
                                }) { Text(stringResource(R.string.onboarding_reject)) }
                            }
                        }
                    }
                    if (drafts > 0) {
                        item {
                            Text(
                                stringResource(R.string.onboarding_drafts_note, drafts),
                                color = SentinelMuted,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    }
                    if (decided.isNotEmpty()) {
                        item { SectionHeader("Decided", decided.size) }
                        items(decided) { row ->
                            ItemRow(
                                title = ParityB1Logic.decidedLine(row),
                                subtitle = Phase3Logic.long(row, "reviewedAt")
                                    ?.takeIf { it > 0 }
                                    ?.let { formatEpochMs(it) },
                            )
                        }
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }

    approveTarget?.let { row ->
        val id = Phase3Logic.int(row, "id")
        ConfirmGate(
            title = stringResource(R.string.onboarding_approve_confirm_title),
            body = stringResource(
                R.string.onboarding_approve_confirm_body,
                ParityB1Logic.submissionTitle(row),
            ),
            confirmLabel = stringResource(R.string.onboarding_approve),
            onDismiss = { approveTarget = null },
            onConfirm = {
                approveTarget = null
                if (id != null) {
                    scope.launch {
                        try {
                            val r = viewModel.api.approveOnboarding(id)
                            notice = Phase3Logic.str(r, "message")
                                .ifBlank { "Submission approved." }
                            actionError = null
                            state.reloadKey++
                        } catch (e: Exception) {
                            actionError = plainError(
                                e,
                                "That submission could not be approved. Try again.",
                            )
                        }
                    }
                }
            },
        )
    }

    rejectTarget?.let { row ->
        val id = Phase3Logic.int(row, "id")
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { rejectTarget = null },
            title = { Text(stringResource(R.string.onboarding_reject_confirm_title)) },
            text = {
                Column {
                    Text(
                        stringResource(
                            R.string.onboarding_reject_confirm_body,
                            ParityB1Logic.submissionTitle(row),
                        ),
                    )
                    Spacer(Modifier.height(12.dp))
                    androidx.compose.material3.OutlinedTextField(
                        value = rejectNote,
                        onValueChange = { rejectNote = it },
                        label = {
                            Text(stringResource(R.string.onboarding_reject_note_label))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        rejectTarget = null
                        if (id != null) {
                            scope.launch {
                                try {
                                    val r = viewModel.api.rejectOnboarding(
                                        id, rejectNote.trim(),
                                    )
                                    notice = Phase3Logic.str(r, "message")
                                        .ifBlank { "Submission rejected." }
                                    actionError = null
                                    state.reloadKey++
                                } catch (e: Exception) {
                                    actionError = plainError(
                                        e,
                                        "That submission could not be rejected. Try again.",
                                    )
                                }
                            }
                        }
                    },
                    enabled = ParityB1Logic.rejectReady(rejectNote),
                ) { Text(stringResource(R.string.onboarding_reject)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { rejectTarget = null },
                ) { Text(stringResource(R.string.onboarding_cancel)) }
            },
        )
    }
}
