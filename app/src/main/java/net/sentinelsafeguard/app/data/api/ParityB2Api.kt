package net.sentinelsafeguard.app.data.api

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * APP-PARITY-B2 (1.7.33): the app twins of the parity Batch 2
 * server routes — work & money depth (frozen contract
 * APP-PARITY-CONTRACT-2026-11-30.md §2.1–§2.12). Every route
 * rides the SAME web handler code path server-side; bodies carry
 * EXACTLY the keys the web forms send (the ParityB1Test /
 * ParityB2Test wire pins hold this file to them). Server
 * refusals surface verbatim through ApiException — the mirror
 * never paraphrases a gate.
 */

private fun JsonObject.toBodyB2(): String = toString()

private fun SentinelApi.qsB2(params: Map<String, String?>): String {
    val parts = params.entries.filter { !it.value.isNullOrBlank() }
        .map { "${it.key}=${encodeQuery(it.value!!)}" }
    return if (parts.isEmpty()) "" else "?" + parts.joinToString("&")
}

// ---------- §2.1 Ticket templates ----------

/** GET /api/app/ticket-templates — {templates[], variables[]}. */
suspend fun SentinelApi.ticketTemplates(): JsonObject =
    callJson("GET", "/api/app/ticket-templates")

/** POST /api/app/ticket-templates — save (create when id absent).
 *  Body = the template object itself (the web form's shape). */
suspend fun SentinelApi.ticketTemplateSave(template: JsonObject): JsonObject =
    callJson("POST", "/api/app/ticket-templates", template.toBodyB2())

/** DELETE /api/app/ticket-templates/{id}. */
suspend fun SentinelApi.ticketTemplateDelete(id: Int): JsonObject =
    callJson("DELETE", "/api/app/ticket-templates/$id")

/** POST /api/app/ticket-templates/{id}/apply — with ticketId the
 *  server renders a draft and saves nothing; with clientId it
 *  creates the ticket from the template. */
suspend fun SentinelApi.ticketTemplateApply(
    id: Int,
    ticketId: Int? = null,
    clientId: Int? = null,
): JsonObject = callJson(
    "POST", "/api/app/ticket-templates/$id/apply",
    buildJsonObject {
        ticketId?.let { put("ticketId", it) }
        clientId?.let { put("clientId", it) }
    }.toBodyB2(),
)

// ---------- §2.2 Bulk ticket actions ----------

/** POST /api/app/tickets/bulk — {ids[], operation{kind, …}}.
 *  The answer carries per-record outcomes (updated / unchanged /
 *  refused + reason); the mirror renders them, never a blanket
 *  "done" the payload doesn't support. */
suspend fun SentinelApi.ticketsBulk(ids: List<Int>, operation: JsonObject): JsonObject =
    callJson(
        "POST", "/api/app/tickets/bulk",
        buildJsonObject {
            put("ids", JsonArray(ids.map { JsonPrimitive(it) }))
            put("operation", operation)
        }.toBodyB2(),
    )

// ---------- §2.3 Service plans + ticket rollup ----------

/** GET /api/app/service-plans — {plans[], drafts[], cadences[],
 *  note}. */
suspend fun SentinelApi.servicePlans(): JsonObject =
    callJson("GET", "/api/app/service-plans")

/** POST /api/app/service-plans — body {plan}. */
suspend fun SentinelApi.servicePlanSave(plan: JsonObject): JsonObject =
    callJson(
        "POST", "/api/app/service-plans",
        buildJsonObject { put("plan", plan) }.toBodyB2(),
    )

/** DELETE /api/app/service-plans/{id}. */
suspend fun SentinelApi.servicePlanDelete(id: Int): JsonObject =
    callJson("DELETE", "/api/app/service-plans/$id")

/** POST /api/app/service-plans/evaluate — runs every plan's
 *  due periods; live plans create real tickets server-side. */
suspend fun SentinelApi.servicePlansEvaluate(): JsonObject =
    callJson("POST", "/api/app/service-plans/evaluate", "{}")

/** POST /api/app/service-plans/{id}/live — body {live}. The
 *  server refuses non-owners in-handler ("Owner only."); the
 *  mirror gates the switch on the server-supplied owner fact
 *  and renders the refusal verbatim if it ever answers. */
suspend fun SentinelApi.servicePlanLive(id: Int, live: Boolean): JsonObject =
    callJson(
        "POST", "/api/app/service-plans/$id/live",
        buildJsonObject { put("live", live) }.toBodyB2(),
    )

/** POST /api/app/service-plans/drafts/{draftId}/create-ticket. */
suspend fun SentinelApi.servicePlanDraftTicket(draftId: Int): JsonObject =
    callJson("POST", "/api/app/service-plans/drafts/$draftId/create-ticket", "{}")

/** GET /api/app/tickets/{id}/rollup — the ticket's time and
 *  billing rollup. Family-linked tickets answer the money
 *  fields as null with the rollupRefused sentence — rendered
 *  verbatim, never a zero. */
suspend fun SentinelApi.ticketRollup(id: Int): JsonObject =
    callJson("GET", "/api/app/tickets/$id/rollup")

// ---------- §2.4 Unified timeline ----------

/** GET /api/app/clients/{id}/unified-timeline — the client's
 *  merged cross-kind event stream, newest first, paged. */
suspend fun SentinelApi.clientUnifiedTimeline(
    clientId: Int,
    kind: String? = null,
    page: Int = 1,
): JsonObject {
    val params = linkedMapOf<String, String?>(
        "page" to page.toString(),
        "kind" to kind,
    )
    return callJson(
        "GET",
        "/api/app/clients/$clientId/unified-timeline" + qsB2(params),
    )
}

// ---------- §2.5 Client registers: networks / licenses /
// warranties ----------

/** GET /api/app/clients/{id}/networks — {networks[]}. */
suspend fun SentinelApi.clientNetworks(clientId: Int): JsonObject =
    callJson("GET", "/api/app/clients/$clientId/networks")

/** POST /api/app/clients/{id}/networks — body {network} or the
 *  flat field shape; the mirror sends the wrapped shape.
 *  Credential-shaped fields are refused by design server-side —
 *  the form never offers one. */
suspend fun SentinelApi.clientNetworkSave(clientId: Int, network: JsonObject): JsonObject =
    callJson(
        "POST", "/api/app/clients/$clientId/networks",
        buildJsonObject { put("network", network) }.toBodyB2(),
    )

/** DELETE /api/app/clients/{id}/networks/{networkId}. */
suspend fun SentinelApi.clientNetworkDelete(clientId: Int, networkId: Int): JsonObject =
    callJson("DELETE", "/api/app/clients/$clientId/networks/$networkId")

/** POST /api/app/clients/{id}/licenses — body {license} or
 *  flat; the mirror sends the wrapped shape. The answer carries
 *  the client's license rollup. */
suspend fun SentinelApi.clientLicenseSave(clientId: Int, license: JsonObject): JsonObject =
    callJson(
        "POST", "/api/app/clients/$clientId/licenses",
        buildJsonObject { put("license", license) }.toBodyB2(),
    )

/** DELETE /api/app/clients/{id}/licenses/{licenseId}. */
suspend fun SentinelApi.clientLicenseDelete(clientId: Int, licenseId: Int): JsonObject =
    callJson("DELETE", "/api/app/clients/$clientId/licenses/$licenseId")

/** POST /api/app/assets/{assetId}/warranties — body {warranty}
 *  or flat; the mirror sends the wrapped shape. */
suspend fun SentinelApi.assetWarrantySave(assetId: Int, warranty: JsonObject): JsonObject =
    callJson(
        "POST", "/api/app/assets/$assetId/warranties",
        buildJsonObject { put("warranty", warranty) }.toBodyB2(),
    )

/** DELETE /api/app/warranties/{id}. */
suspend fun SentinelApi.warrantyDelete(id: Int): JsonObject =
    callJson("DELETE", "/api/app/warranties/$id")

// ---------- §2.6 Locations completion ----------

/** DELETE /api/app/clients/{id}/locations/{locationId} — the
 *  server refuses in its own words while records are still
 *  scoped to the location. */
suspend fun SentinelApi.clientLocationDelete(clientId: Int, locationId: Int): JsonObject =
    callJson("DELETE", "/api/app/clients/$clientId/locations/$locationId")

/** GET /api/app/clients/{id}/location-records — {locations[],
 *  groups, licenses[], licenseRollup, networks[],
 *  warranties[]} — the location-grouped record view. */
suspend fun SentinelApi.clientLocationRecords(clientId: Int): JsonObject =
    callJson("GET", "/api/app/clients/$clientId/location-records")

/** POST /api/app/clients/{id}/record-location — body
 *  {recordType, recordId, locationId}; locationId null clears
 *  the record's location scope. */
suspend fun SentinelApi.clientRecordLocation(
    clientId: Int,
    recordType: String,
    recordId: Int,
    locationId: Int?,
): JsonObject = callJson(
    "POST", "/api/app/clients/$clientId/record-location",
    buildJsonObject {
        put("recordType", recordType)
        put("recordId", recordId)
        if (locationId == null) {
            put("locationId", JsonElementNull)
        } else {
            put("locationId", locationId)
        }
    }.toBodyB2(),
)

/** The JSON null literal for explicit-clear bodies. */
private val JsonElementNull: JsonElement = JsonNull

// ---------- §2.7 Proposals authoring ----------

/** GET /api/app/pipeline-packets/proposals/{id} — the single
 *  read; a missing id answers 200 with proposal: null (the web
 *  handler's own shape, preserved deliberately). */
suspend fun SentinelApi.pipelineProposal(id: Int): JsonObject =
    callJson("GET", "/api/app/pipeline-packets/proposals/$id")

/** POST /api/app/pipeline-packets/proposals — body {proposal}
 *  or flat; the mirror sends the wrapped shape. */
suspend fun SentinelApi.pipelineProposalSave(proposal: JsonObject): JsonObject =
    callJson(
        "POST", "/api/app/pipeline-packets/proposals",
        buildJsonObject { put("proposal", proposal) }.toBodyB2(),
    )

// ---------- §2.8 Change requests authoring ----------

/** POST /api/app/pipeline-packets/change-requests — body
 *  {changeRequest} or flat; the mirror sends the wrapped
 *  shape. Lines price from the book server-side; a caller rate
 *  is never stored. */
suspend fun SentinelApi.pipelineChangeSave(changeRequest: JsonObject): JsonObject =
    callJson(
        "POST", "/api/app/pipeline-packets/change-requests",
        buildJsonObject { put("changeRequest", changeRequest) }.toBodyB2(),
    )

// ---------- §2.9 Engagement report generate + publish ------

/** POST /api/app/engagements/{id}/report-generate — generates
 *  the report (the web PDF payload rides the answer). */
suspend fun SentinelApi.engagementReportGenerate(id: Int): JsonObject =
    callJson("POST", "/api/app/engagements/$id/report-generate", "{}")

/** POST /api/app/engagements/{id}/report-publish — body
 *  {published}. Publishing before generating refuses in the
 *  server's own words. */
suspend fun SentinelApi.engagementReportPublish(id: Int, published: Boolean): JsonObject =
    callJson(
        "POST", "/api/app/engagements/$id/report-publish",
        buildJsonObject { put("published", published) }.toBodyB2(),
    )

// ---------- §2.10 Staff authorizations ----------

/** GET /api/app/authorizations — the staff list (optionally
 *  scoped to one client). */
suspend fun SentinelApi.staffAuthorizations(clientId: Int? = null): JsonObject =
    callJson(
        "GET",
        "/api/app/authorizations" +
            qsB2(linkedMapOf<String, String?>("clientId" to clientId?.toString())),
    )

/** POST /api/app/authorizations/mark-awaiting — body
 *  {sourceKind, sourceId}; sourceKind contract | proposal. */
suspend fun SentinelApi.authorizationMarkAwaiting(
    sourceKind: String,
    sourceId: Int,
): JsonObject = callJson(
    "POST", "/api/app/authorizations/mark-awaiting",
    buildJsonObject {
        put("sourceKind", sourceKind)
        put("sourceId", sourceId)
    }.toBodyB2(),
)

/** POST /api/app/authorizations/{id}/verify — re-verifies the
 *  stored snapshot against its presented hash. */
suspend fun SentinelApi.authorizationVerify(id: Int): JsonObject =
    callJson("POST", "/api/app/authorizations/$id/verify", "{}")

// ---------- §2.11 Client import: direct + rollback ----------

/** POST /api/app/client-import/direct — body {clients[]} in
 *  the web field shape. The answer carries the batch id the
 *  rollback leg needs. */
suspend fun SentinelApi.clientImportDirect(clients: JsonArray): JsonObject =
    callJson(
        "POST", "/api/app/client-import/direct",
        buildJsonObject { put("clients", clients) }.toBodyB2(),
    )

/** POST /api/app/client-import/{batchId}/rollback — removes
 *  exactly the batch's clients. The batch id rides the path
 *  verbatim (a hex id, not a number). */
suspend fun SentinelApi.clientImportRollback(batchId: String): JsonObject =
    callJson("POST", "/api/app/client-import/$batchId/rollback", "{}")
