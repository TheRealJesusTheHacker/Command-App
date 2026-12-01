package net.sentinelsafeguard.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.serialization.json.JsonObject
import net.sentinelsafeguard.app.R
import net.sentinelsafeguard.app.data.api.partnerProfile
import net.sentinelsafeguard.app.data.api.partners
import net.sentinelsafeguard.app.ui.theme.SentinelMuted
import net.sentinelsafeguard.app.ui.theme.SentinelOutline
import net.sentinelsafeguard.app.ui.theme.SentinelSurfaceTop

/**
 * APP-PARITY-B1-2026-11-30 (Command App 1.7.32): Partners —
 * the app mirror of the web's Partners section (PARTNERS-
 * 2026-11-24), riding GET /api/app/partners +
 * /api/app/partners/{id} (contract §1.1: the web handlers
 * themselves behind device-token auth). Partners live in
 * their own section, exactly as on web: the Clients list
 * never carries them (the server's clients payload excludes
 * partner-kind) and this list never carries clients (the
 * handler returns partner-kind only). Partners carry no
 * Family/Friends tier — no tier surface renders here.
 */

@Composable
fun PartnersScreen(viewModel: AppViewModel, nav: NavController) {
    val state = rememberJsonScreen { viewModel.api.partners() }
    Column {
        MirrorHeader("Partners", MirrorCopy.subtitle("partners"))
        when {
            state.error != null && state.data == null ->
                ErrorBox(state.error!!) { state.reloadKey++ }
            state.data == null -> SkeletonList()
            else -> {
                val rows = ParityB1Logic.partnerRows(state.data)
                val active = rows.filter { !it.archived }
                val archived = rows.filter { it.archived }
                LazyColumn {
                    if (active.isEmpty() && archived.isEmpty()) {
                        item {
                            EmptyBox(
                                stringResource(R.string.partners_empty_title),
                                stringResource(R.string.partners_empty_body),
                            )
                        }
                    }
                    items(active) { row ->
                        ItemRow(
                            title = row.name,
                            subtitle = row.subtitle.ifBlank { null },
                            badge = row.stage.ifBlank { null },
                            onClick = { nav.navigate("partner/${row.id}") },
                        )
                    }
                    if (archived.isNotEmpty()) {
                        item { SectionHeader("Archived", archived.size) }
                        items(archived) { row ->
                            ItemRow(
                                title = row.name,
                                subtitle = row.subtitle.ifBlank { null },
                                badge = row.stage.ifBlank { null },
                                onClick = { nav.navigate("partner/${row.id}") },
                            )
                        }
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}

@Composable
fun PartnerProfileScreen(viewModel: AppViewModel, nav: NavController, partnerId: Int) {
    val state = rememberJsonScreen(partnerId) { viewModel.api.partnerProfile(partnerId) }
    val context = LocalContext.current
    Column {
        MirrorHeader("Partners") {
            TextButton(onClick = { nav.popBackStack() }) {
                Text(stringResource(R.string.partners_back))
            }
        }
        when {
            state.error != null && state.data == null ->
                ErrorBox(state.error!!) { state.reloadKey++ }
            state.data == null -> SkeletonList(4)
            else -> {
                val data = state.data!!
                val partner = ParityB1Logic.partnerRecord(data)
                if (partner == null) {
                    // The handler's honest shape for a
                    // client-kind or unknown id — rendered
                    // as itself, never dressed as a profile.
                    EmptyBox(
                        stringResource(R.string.partners_not_partner_title),
                        stringResource(R.string.partners_not_partner_body),
                    )
                } else {
                    LazyColumn {
                        item { PartnerHeaderCard(partner) }
                        item {
                            MirrorCard("Contact") {
                                JsonLines(
                                    partner,
                                    "contactName" to "Contact",
                                    "contactTitle" to "Title",
                                    "email" to "Email",
                                    "phone" to "Phone",
                                )
                                DetailLine(
                                    "Address",
                                    listOf(
                                        Phase3Logic.str(partner, "street"),
                                        Phase3Logic.str(partner, "city"),
                                        Phase3Logic.str(partner, "state"),
                                        Phase3Logic.str(partner, "zip"),
                                    ).filter { it.isNotBlank() }
                                        .joinToString(", ").ifBlank { null },
                                )
                                val phone = Phase3Logic.str(partner, "phone")
                                val email = Phase3Logic.str(partner, "email")
                                if (phone.isNotBlank() || email.isNotBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (phone.isNotBlank()) {
                                            Button(onClick = {
                                                context.startActivity(
                                                    Intent(
                                                        Intent.ACTION_DIAL,
                                                        Uri.parse("tel:$phone"),
                                                    )
                                                )
                                            }) { Text(stringResource(R.string.partners_call)) }
                                        }
                                        if (email.isNotBlank()) {
                                            Button(onClick = {
                                                context.startActivity(
                                                    Intent(
                                                        Intent.ACTION_SENDTO,
                                                        Uri.parse("mailto:$email"),
                                                    )
                                                )
                                            }) { Text(stringResource(R.string.partners_email)) }
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            MirrorCard("Partner details") {
                                JsonLines(
                                    partner,
                                    "legalName" to "Legal name",
                                    "dba" to "DBA / company",
                                    "type" to "Type",
                                    "status" to "Status",
                                    "stage" to "Partnership stage",
                                    "industry" to "Industry",
                                    "source" to "Source",
                                    "tags" to "Tags",
                                    "notes" to "Notes",
                                )
                                Phase3Logic.long(partner, "createdAt")?.let {
                                    if (it > 0) DetailLine("Created", formatEpochMs(it))
                                }
                                Phase3Logic.long(partner, "updatedAt")?.let {
                                    if (it > 0) DetailLine("Last updated", formatEpochMs(it))
                                }
                            }
                        }
                        item { LinkedWorkCard(data, nav) }
                        val score = Phase3Logic.obj(data, "securityScore")
                        if (score != null) {
                            item {
                                MirrorCard("Security score") {
                                    Text(
                                        "Score ${Phase3Logic.str(score, "score")} of 100 · " +
                                            "baseline ${Phase3Logic.str(score, "baseline")}",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Phase3Logic.arr(score, "factors").forEach { factor ->
                                        val pts = Phase3Logic.int(factor, "points") ?: 0
                                        Text(
                                            "${if (pts >= 0) "+" else ""}$pts · " +
                                                Phase3Logic.str(factor, "label"),
                                            color = SentinelMuted,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.padding(vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                        }
                        val verifications = Phase3Logic.arr(data, "verifications")
                        if (verifications.isNotEmpty()) {
                            item {
                                MirrorCard("Sentinel Verified", verifications.size) {
                                    verifications.forEach { v ->
                                        Text(
                                            listOfNotNull(
                                                Phase3Logic.str(v, "category")
                                                    .takeIf { it.isNotBlank() },
                                                Phase3Logic.str(v, "status")
                                                    .takeIf { it.isNotBlank() },
                                                Phase3Logic.strOrNull(v, "issuedDate")
                                                    ?.takeIf { it.isNotBlank() },
                                            ).joinToString(" · "),
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.padding(vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                        }
                        val contacts = Phase3Logic.arr(data, "contacts")
                        if (contacts.isNotEmpty()) {
                            item {
                                MirrorCard("Contacts", contacts.size) {
                                    contacts.forEach { contact ->
                                        Text(
                                            listOfNotNull(
                                                Phase3Logic.str(contact, "name")
                                                    .takeIf { it.isNotBlank() },
                                                Phase3Logic.str(contact, "title")
                                                    .takeIf { it.isNotBlank() },
                                                Phase3Logic.str(contact, "email")
                                                    .takeIf { it.isNotBlank() },
                                                Phase3Logic.str(contact, "phone")
                                                    .takeIf { it.isNotBlank() },
                                            ).joinToString(" · "),
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.padding(vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                        }
                        val sites = Phase3Logic.arr(data, "siteProfiles")
                        if (sites.isNotEmpty()) {
                            item {
                                MirrorCard("Site profiles", sites.size) {
                                    sites.forEach { site ->
                                        Text(
                                            listOfNotNull(
                                                Phase3Logic.str(site, "name")
                                                    .takeIf { it.isNotBlank() }
                                                    ?: Phase3Logic.str(site, "label")
                                                        .takeIf { it.isNotBlank() },
                                                Phase3Logic.str(site, "url")
                                                    .takeIf { it.isNotBlank() },
                                            ).joinToString(" · "),
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.padding(vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                        }
                        item {
                            Text(
                                stringResource(R.string.partners_portal_note),
                                color = SentinelMuted,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        item { Spacer(Modifier.height(16.dp)) }
                    }
                }
            }
        }
    }
}

/** The profile header banner — the client profile's own shape
 *  (SurfaceTop card, 56dp monogram, name + sub-line, chips),
 *  carrying the partner's stage and its Partner marking. No
 *  tier chip ever renders here: partners carry no tier. */
@Composable
private fun PartnerHeaderCard(partner: JsonObject) {
    val name = Phase3Logic.str(partner, "legalName")
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        border = BorderStroke(1.dp, SentinelOutline),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .background(sentinelCardBrush(SentinelSurfaceTop), RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MonogramDisc(name, 56.dp)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(name, style = MaterialTheme.typography.titleLarge)
                    Text(
                        listOfNotNull(
                            Phase3Logic.str(partner, "dba").takeIf { it.isNotBlank() },
                            Phase3Logic.str(partner, "contactName").takeIf { it.isNotBlank() }
                                ?: "No contact named",
                        ).joinToString(" · "),
                        color = SentinelMuted,
                    )
                }
            }
            Row(
                Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MirrorChip("Partner")
                Phase3Logic.str(partner, "stage").takeIf { it.isNotBlank() }
                    ?.let { MirrorChip(it) }
                Phase3Logic.str(partner, "status").takeIf { it.isNotBlank() }
                    ?.let { MirrorChip(it) }
                if (Phase3Logic.long(partner, "archivedAt") != null) {
                    MirrorChip("Archived")
                }
            }
        }
    }
}

/** Linked work — the web detail's own summary (count + the
 *  first names per kind), with each kind's rows opening the
 *  existing detail screens where the app has one. */
@Composable
private fun LinkedWorkCard(data: JsonObject, nav: NavController) {
    MirrorCard("Linked work") {
        LinkedKind(data, "tickets", "Tickets", nav, "ticket")
        LinkedKind(data, "cases", "Cases", nav, "case")
        LinkedKind(data, "assets", "Assets", nav, "asset")
        LinkedKind(data, "invoices", "Invoices", nav, "invoice")
        LinkedKind(data, "forms", "Forms", nav, null)
    }
}

@Composable
private fun LinkedKind(
    data: JsonObject,
    key: String,
    label: String,
    nav: NavController,
    route: String?,
) {
    val rows = Phase3Logic.arr(data, key)
    DetailLine(label, if (rows.isEmpty()) "None" else "${rows.size}")
    rows.take(5).forEach { row ->
        val id = Phase3Logic.int(row, "id")
        val title = Phase3Logic.str(row, "title")
            .ifBlank { Phase3Logic.str(row, "name") }
            .ifBlank { Phase3Logic.str(row, "invoiceNumber") }
            .ifBlank { id?.let { "#$it" } ?: "" }
        val status = Phase3Logic.str(row, "status")
        if (route != null && id != null) {
            TextButton(onClick = { nav.navigate("$route/$id") }) {
                Text(if (status.isBlank()) title else "$title · $status")
            }
        } else {
            Text(
                if (status.isBlank()) title else "$title · $status",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = 2.dp),
            )
        }
    }
    if (rows.size > 5) {
        Text(
            "… and ${rows.size - 5} more",
            color = SentinelMuted,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
