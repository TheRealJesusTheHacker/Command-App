package net.sentinelsafeguard.app.ui

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * APP-PARITY-B2 (1.7.33): pure shaping for the Batch 2 surfaces
 * (frozen contract APP-PARITY-CONTRACT-2026-11-30.md §2.1–
 * §2.12). Every gate and label reads SERVER facts — payload
 * fields, the /me role fact — never a local id or name check;
 * server refusals render verbatim and are never pre-empted
 * here. The ParityB2Test pins hold the body builders to the
 * exact key sets the web forms send.
 */
object ParityB2Logic {

    // ---------- §2.1 Ticket templates ----------

    fun templateRows(payload: JsonObject): List<JsonObject> =
        Phase3Logic.arr(payload, "templates")

    /** The {var} vocabulary the list payload advertises. */
    fun templateVariables(payload: JsonObject): List<String> =
        Phase3Logic.arrRaw(payload, "variables")
            .mapNotNull { (it as? JsonPrimitive)?.content }

    /** The save body: the template object itself, flat — the
     *  web form's shape. Blank optionals ride as empty strings
     *  (the server normalizes them); id rides only on edit. */
    fun templateSaveBody(
        id: Int?,
        name: String,
        title: String,
        body: String,
        priority: String,
        category: String,
        tags: String,
    ): JsonObject = buildJsonObject {
        id?.let { put("id", it) }
        put("name", name)
        put("title", title)
        put("body", body)
        put("priority", priority)
        put("category", category)
        put("tags", tags)
    }

    fun templateLine(t: JsonObject): String {
        val name = Phase3Logic.str(t, "name")
        val title = Phase3Logic.str(t, "title")
        val priority = Phase3Logic.str(t, "priority")
        return listOf(name, title.takeIf { it.isNotBlank() }, priority)
            .filterNotNull().joinToString(" · ")
    }

    /** The apply answer's rendered draft (apply-to-ticket saves
     *  nothing — the draft is shown, never posted onward). */
    fun applyDraft(payload: JsonObject): JsonObject? =
        Phase3Logic.obj(payload, "draft")

    fun draftLines(draft: JsonObject): List<Pair<String, String>> = listOf(
        "Title" to Phase3Logic.str(draft, "title"),
        "Priority" to Phase3Logic.str(draft, "priority"),
        "Category" to Phase3Logic.str(draft, "category"),
        "Tags" to Phase3Logic.str(draft, "tags"),
        "Body" to Phase3Logic.str(draft, "body"),
    ).filter { it.second.isNotBlank() }

    // ---------- §2.2 Bulk ticket actions ----------

    fun bulkStatusOperation(status: String): JsonObject = buildJsonObject {
        put("kind", "status")
        put("status", status)
    }

    /** userId null = unassign (a real operation server-side). */
    fun bulkAssignOperation(userId: Int?): JsonObject = buildJsonObject {
        put("kind", "assign")
        if (userId == null) put("userId", JsonNull) else put("userId", userId)
    }

    fun bulkTagOperation(tag: String, mode: String): JsonObject = buildJsonObject {
        put("kind", "tag")
        put("tag", tag)
        put("mode", mode)
    }

    /** Per-record outcome lines from the bulk answer's results
     *  — the ONLY outcome rendering the surface offers. */
    fun bulkOutcomeLines(payload: JsonObject): List<String> =
        Phase3Logic.arr(payload, "results").map { r ->
            val id = Phase3Logic.int(r, "id")
            val outcome = Phase3Logic.str(r, "outcome")
            val reason = Phase3Logic.str(r, "reason")
            buildString {
                append("#").append(id ?: "?").append(" — ").append(outcome)
                if (reason.isNotBlank()) append(" (").append(reason).append(")")
            }
        }

    // ---------- §2.3 Service plans + rollup ----------

    val PLAN_CADENCES = listOf("monthly", "quarterly", "annual", "custom")

    fun planRows(payload: JsonObject): List<JsonObject> =
        Phase3Logic.arr(payload, "plans")

    fun planDraftRows(payload: JsonObject): List<JsonObject> =
        Phase3Logic.arr(payload, "drafts")

    fun planLine(p: JsonObject): String {
        val name = Phase3Logic.str(p, "name")
        val client = Phase3Logic.str(p, "clientName")
        val cadence = Phase3Logic.str(p, "cadence")
        val mode = Phase3Logic.str(p, "mode")
        val next = Phase3Logic.str(p, "nextDueDate")
        return listOf(
            name,
            client.takeIf { it.isNotBlank() },
            cadence.takeIf { it.isNotBlank() },
            mode.takeIf { it.isNotBlank() }?.let { "mode: $it" },
            next.takeIf { it.isNotBlank() }?.let { "next due $it" },
        ).filterNotNull().joinToString(" · ")
    }

    /** The save body rides under {plan} (the API wrapper adds
     *  the envelope); blank optionals stay out so the server's
     *  defaults apply — id rides only on edit. */
    fun planSaveBody(
        id: Int?,
        clientId: Int,
        name: String,
        cadence: String,
        customDays: String,
        ticketTitle: String,
        ticketCategory: String,
        ticketPriority: String,
        ticketNotes: String,
        startDate: String,
        active: Boolean,
    ): JsonObject = buildJsonObject {
        id?.let { put("id", it) }
        put("clientId", clientId)
        put("name", name)
        put("cadence", cadence)
        customDays.trim().toIntOrNull()?.let { put("customDays", it) }
        if (ticketTitle.isNotBlank()) put("ticketTitle", ticketTitle)
        if (ticketCategory.isNotBlank()) put("ticketCategory", ticketCategory)
        put("ticketPriority", ticketPriority)
        if (ticketNotes.isNotBlank()) put("ticketNotes", ticketNotes)
        if (startDate.isNotBlank()) put("startDate", startDate)
        put("active", active)
    }

    /** The set-live switch renders only for the owner — the
     *  server-supplied /me role fact (the handler refuses
     *  everyone else with "Owner only."). */
    fun planLiveSwitchVisible(meRole: String?): Boolean =
        TierLogic.isOwner(meRole)

    fun draftLine(d: JsonObject): String {
        val period = Phase3Logic.str(d, "periodStart")
        val state = Phase3Logic.str(d, "state")
        val would = Phase3Logic.obj(d, "would")
        val title = would?.let { Phase3Logic.str(it, "title") } ?: ""
        val ticketId = Phase3Logic.int(d, "ticketId")
        return listOf(
            period.takeIf { it.isNotBlank() }?.let { "period $it" },
            title.takeIf { it.isNotBlank() },
            state.takeIf { it.isNotBlank() },
            ticketId?.let { "ticket #$it" },
        ).filterNotNull().joinToString(" · ")
    }

    /** A draft can still create its ticket until the payload
     *  says it already did. */
    fun draftCanCreateTicket(d: JsonObject): Boolean =
        Phase3Logic.int(d, "ticketId") == null

    // ---------- Ticket rollup (§2.3) ----------

    fun formatDuration(totalSeconds: Long): String {
        val s = if (totalSeconds < 0) 0 else totalSeconds
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return when {
            h > 0 -> "${h}h ${m.toString().padStart(2, '0')}m"
            m > 0 -> "${m}m ${sec.toString().padStart(2, '0')}s"
            else -> "${sec}s"
        }
    }

    /** Rollup detail lines. On a Family-linked ticket the
     *  server nulls the money fields and answers rollupRefused
     *  — the refusal sentence renders and NO money line is
     *  invented from the nulls. */
    fun rollupLines(payload: JsonObject): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        val total = Phase3Logic.long(payload, "totalSeconds") ?: 0
        out += "Total time" to formatDuration(total)
        val billable = Phase3Logic.long(payload, "billableSeconds") ?: 0
        out += "Billable time" to formatDuration(billable)
        Phase3Logic.obj(payload, "running")?.let { run ->
            val started = Phase3Logic.str(run, "startedAt")
            val who = Phase3Logic.str(run, "userName")
            out += "Running now" to listOf(who, started)
                .filter { it.isNotBlank() }.joinToString(" · ")
                .ifBlank { "yes" }
        }
        val refused = Phase3Logic.str(payload, "rollupRefused")
        if (refused.isNotBlank()) {
            out += "Billing" to refused
        } else {
            Phase3Logic.long(payload, "billableAmountCents")?.let {
                out += "Billable amount" to MirrorVocab.formatCents(it)
            }
            Phase3Logic.long(payload, "unbilledBillableAmountCents")?.let {
                out += "Unbilled" to MirrorVocab.formatCents(it)
            }
            (Phase3Logic.int(payload, "unratedBillableEntries") ?: 0).let {
                if (it > 0) out += "Unrated billable entries" to it.toString()
            }
        }
        return out
    }

    fun rollupEntryLines(payload: JsonObject): List<String> =
        Phase3Logic.arr(payload, "entries").map { e ->
            val who = Phase3Logic.str(e, "userName")
            val secs = Phase3Logic.long(e, "seconds") ?: 0
            val note = Phase3Logic.str(e, "note")
            val billable = Phase3Logic.bool(e, "billable") == true
            listOf(
                who.takeIf { it.isNotBlank() },
                formatDuration(secs),
                if (billable) "billable" else null,
                note.takeIf { it.isNotBlank() },
            ).filterNotNull().joinToString(" · ")
        }

    // ---------- §2.4 Unified timeline ----------

    fun timelineEvents(payload: JsonObject): List<JsonObject> =
        Phase3Logic.arr(payload, "events")

    /** Filter options: "All" + the payload's own kind list. */
    fun timelineKindOptions(payload: JsonObject): List<String> =
        listOf("All") + Phase3Logic.arrRaw(payload, "kinds")
            .mapNotNull { (it as? JsonPrimitive)?.content }

    fun timelineLine(e: JsonObject): String {
        val kind = Phase3Logic.str(e, "kind")
        val title = Phase3Logic.str(e, "title")
        val at = Phase3Logic.str(e, "at")
        val detail = Phase3Logic.str(e, "detail")
        return listOf(
            kind.takeIf { it.isNotBlank() },
            title.takeIf { it.isNotBlank() },
            detail.takeIf { it.isNotBlank() },
            at.takeIf { it.isNotBlank() },
        ).filterNotNull().joinToString(" · ")
    }

    fun timelineHasMore(payload: JsonObject): Boolean {
        val page = Phase3Logic.int(payload, "page") ?: 1
        val pages = Phase3Logic.int(payload, "pages") ?: 1
        return page < pages
    }

    // ---------- §2.5 Registers ----------

    fun networkRows(payload: JsonObject): List<JsonObject> =
        Phase3Logic.arr(payload, "networks")

    fun networkLine(n: JsonObject): String {
        val subnet = Phase3Logic.str(n, "subnet")
        val vlan = Phase3Logic.int(n, "vlanId")
        val loc = Phase3Logic.str(n, "locationName")
        return listOf(
            subnet.takeIf { it.isNotBlank() },
            vlan?.let { "VLAN $it" },
            loc.takeIf { it.isNotBlank() },
        ).filterNotNull().joinToString(" · ")
    }

    /** The network save body rides under {network}. Only the
     *  contract's fields exist — there is deliberately NO
     *  credential-shaped key the form could send (the server
     *  refuses those by design). */
    fun networkSaveBody(
        id: Int?,
        locationId: Int,
        subnet: String,
        vlanId: String,
        gatewayNote: String,
        dhcpRangeNote: String,
        addressNotes: String,
    ): JsonObject = buildJsonObject {
        id?.let { put("id", it) }
        put("locationId", locationId)
        put("subnet", subnet)
        vlanId.trim().toIntOrNull()?.let { put("vlanId", it) }
        if (gatewayNote.isNotBlank()) put("gatewayNote", gatewayNote)
        if (dhcpRangeNote.isNotBlank()) put("dhcpRangeNote", dhcpRangeNote)
        if (addressNotes.isNotBlank()) put("addressNotes", addressNotes)
    }

    fun licenseRows(payload: JsonObject): List<JsonObject> =
        Phase3Logic.arr(payload, "licenses")

    fun licenseLine(l: JsonObject): String {
        val product = Phase3Logic.str(l, "product")
        val vendor = Phase3Logic.str(l, "vendor")
        val seats = Phase3Logic.int(l, "seats")
        val used = Phase3Logic.int(l, "seatsUsed")
        val renewal = Phase3Logic.str(l, "renewalDate")
        val state = Phase3Logic.str(l, "state")
        return listOf(
            product.takeIf { it.isNotBlank() },
            vendor.takeIf { it.isNotBlank() },
            if (seats != null) "seats ${used ?: 0}/$seats" else null,
            renewal.takeIf { it.isNotBlank() }?.let { "renews $it" },
            state.takeIf { it.isNotBlank() },
        ).filterNotNull().joinToString(" · ")
    }

    fun licenseSaveBody(
        id: Int?,
        locationId: Int?,
        product: String,
        vendor: String,
        seats: String,
        seatsUsed: String,
        renewalDate: String,
        costDollars: String,
        period: String,
        notes: String,
    ): JsonObject = buildJsonObject {
        id?.let { put("id", it) }
        locationId?.let { put("locationId", it) }
        put("product", product)
        if (vendor.isNotBlank()) put("vendor", vendor)
        seats.trim().toIntOrNull()?.let { put("seats", it) }
        seatsUsed.trim().toIntOrNull()?.let { put("seatsUsed", it) }
        if (renewalDate.isNotBlank()) put("renewalDate", renewalDate)
        dollarsToCents(costDollars)?.let { put("costCents", it) }
        put("period", period)
        if (notes.isNotBlank()) put("notes", notes)
    }

    fun licenseRollupLine(rollup: JsonObject?): String? {
        if (rollup == null) return null
        val count = Phase3Logic.int(rollup, "licenseCount") ?: return null
        val monthly = Phase3Logic.long(rollup, "monthlyEquivalentCents") ?: 0
        return "$count license(s) · ${MirrorVocab.formatCents(monthly)}/mo equivalent"
    }

    fun warrantyRows(payload: JsonObject): List<JsonObject> =
        Phase3Logic.arr(payload, "warranties")

    fun warrantyLine(w: JsonObject): String {
        val provider = Phase3Logic.str(w, "provider")
        val asset = Phase3Logic.str(w, "assetName")
        val ends = Phase3Logic.str(w, "endsOn")
        val state = Phase3Logic.str(w, "state")
        return listOf(
            provider.takeIf { it.isNotBlank() },
            asset.takeIf { it.isNotBlank() }?.let { "on $it" },
            ends.takeIf { it.isNotBlank() }?.let { "ends $it" },
            state.takeIf { it.isNotBlank() },
        ).filterNotNull().joinToString(" · ")
    }

    fun warrantySaveBody(
        id: Int?,
        provider: String,
        coverageNotes: String,
        startsOn: String,
        endsOn: String,
        claimRef: String,
    ): JsonObject = buildJsonObject {
        id?.let { put("id", it) }
        put("provider", provider)
        if (coverageNotes.isNotBlank()) put("coverageNotes", coverageNotes)
        if (startsOn.isNotBlank()) put("startsOn", startsOn)
        if (endsOn.isNotBlank()) put("endsOn", endsOn)
        if (claimRef.isNotBlank()) put("claimRef", claimRef)
    }

    /** "12.50" -> 1250; blank/unparseable -> null (the field
     *  stays out of the body and the server default applies). */
    fun dollarsToCents(text: String): Long? {
        val t = text.trim().removePrefix("$").replace(",", "")
        if (t.isBlank()) return null
        val v = t.toDoubleOrNull() ?: return null
        return Math.round(v * 100)
    }

    // ---------- §2.6 Location records ----------

    fun locationRecordGroups(payload: JsonObject): List<JsonObject> {
        val groups = Phase3Logic.obj(payload, "groups") ?: return emptyList()
        return groups.values.mapNotNull { it as? JsonObject }
    }

    fun groupRecords(group: JsonObject, key: String): List<JsonObject> =
        Phase3Logic.arr(group, key)

    // ---------- §2.7 Proposals authoring ----------

    /** The save body rides under {proposal}. quoteId is
     *  required server-side ("A proposal packet needs a quote
     *  to reference.") — the form sends it or the refusal
     *  renders verbatim. */
    fun proposalSaveBody(
        id: Int?,
        clientId: Int,
        title: String,
        summary: String,
        quoteId: Int?,
        contractId: Int?,
    ): JsonObject = buildJsonObject {
        id?.let { put("id", it) }
        put("clientId", clientId)
        if (title.isNotBlank()) put("title", title)
        if (summary.isNotBlank()) put("summary", summary)
        quoteId?.let { put("quoteId", it) }
        contractId?.let { put("contractId", it) }
    }

    /** Only a draft proposal can be edited — the payload's own
     *  status fact gates the Edit affordance. */
    fun proposalEditable(p: JsonObject): Boolean =
        Phase3Logic.str(p, "status") == "draft"

    // ---------- §2.8 Change requests authoring ----------

    /** One CR line: priced lines carry priceItemId + quantity
     *  (the rate snapshots from the book server-side — no rate
     *  key exists here); an included line carries its
     *  description and included=true. */
    fun changeLineBody(
        priceItemId: Int?,
        description: String,
        quantity: String,
        included: Boolean,
    ): JsonObject = buildJsonObject {
        if (included) {
            put("included", true)
            if (description.isNotBlank()) put("description", description)
        } else {
            priceItemId?.let { put("priceItemId", it) }
            if (description.isNotBlank()) put("description", description)
            put("quantity", quantity.trim().toDoubleOrNull() ?: 1.0)
            put("included", false)
        }
    }

    /** The save body rides under {changeRequest}; exactly one
     *  of caseId / ticketId scopes it (the server requires a
     *  scope). */
    fun changeRequestSaveBody(
        id: Int?,
        clientId: Int,
        title: String,
        description: String,
        caseId: Int?,
        ticketId: Int?,
        lines: List<JsonObject>,
    ): JsonObject = buildJsonObject {
        id?.let { put("id", it) }
        put("clientId", clientId)
        put("title", title)
        if (description.isNotBlank()) put("description", description)
        caseId?.let { put("caseId", it) }
        ticketId?.let { put("ticketId", it) }
        put("lines", JsonArray(lines))
    }

    fun changeEditable(cr: JsonObject): Boolean =
        Phase3Logic.str(cr, "status") == "draft"

    // ---------- §2.10 Staff authorizations ----------

    fun authorizationRows(payload: JsonObject): List<JsonObject> =
        Phase3Logic.arr(payload, "authorizations")

    fun authorizationLine(a: JsonObject): String {
        val title = Phase3Logic.str(a, "title")
        val kind = Phase3Logic.str(a, "sourceKind")
        val status = Phase3Logic.str(a, "status")
        val signer = Phase3Logic.obj(a, "signature")
            ?.let { Phase3Logic.str(it, "signerName") }
        return listOf(
            title.takeIf { it.isNotBlank() },
            kind.takeIf { it.isNotBlank() },
            status.takeIf { it.isNotBlank() }?.let { "status: $it" },
            signer?.takeIf { it.isNotBlank() }?.let { "signed by $it" },
        ).filterNotNull().joinToString(" · ")
    }

    /** Verify renders only for a SIGNED authorization — the
     *  payload's signature fact, not a guess. */
    fun authorizationVerifiable(a: JsonObject): Boolean =
        Phase3Logic.obj(a, "signature") != null

    fun verifyLines(payload: JsonObject): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        Phase3Logic.str(payload, "message").takeIf { it.isNotBlank() }
            ?.let { out += "Result" to it }
        out += "Match" to if (Phase3Logic.bool(payload, "match") == true) "yes" else "no"
        Phase3Logic.str(payload, "storedHash").takeIf { it.isNotBlank() }
            ?.let { out += "Stored hash" to it }
        Phase3Logic.str(payload, "recomputedHash").takeIf { it.isNotBlank() }
            ?.let { out += "Recomputed hash" to it }
        return out
    }

    // ---------- §2.11 Client import ----------

    /** Parses the pasted client array for the direct import.
     *  Anything that isn't a JSON array of objects returns
     *  null — the form says so and sends nothing. */
    fun parseClientArray(text: String): JsonArray? {
        val el: JsonElement = try {
            kotlinx.serialization.json.Json.parseToJsonElement(text.trim())
        } catch (e: Exception) {
            return null
        }
        val arr = el as? JsonArray ?: return null
        if (arr.any { it !is JsonObject }) return null
        return arr
    }

    // ---------- §2.12 Invoice completion ----------

    /** The complete-payment action renders only when the
     *  DETAIL payload carries a Stripe session id (the server
     *  attaches it only for actors who may complete) and the
     *  invoice isn't already Paid. */
    fun invoiceCompletable(inv: JsonObject): Boolean =
        Phase3Logic.str(inv, "stripeSessionId").isNotBlank() &&
            Phase3Logic.str(inv, "status") != "Paid"
}
