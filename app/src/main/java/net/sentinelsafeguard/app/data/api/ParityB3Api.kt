package net.sentinelsafeguard.app.data.api

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * APP-PARITY-B3 (1.7.34): the app twins of the parity Batch 3
 * server routes — portal & platform (frozen contract
 * APP-PARITY-CONTRACT-2026-11-30.md §3.1–§3.13). Every route
 * rides the SAME web handler code path server-side; bodies
 * carry EXACTLY the keys the web forms send (the ParityB3Test
 * wire pins hold this file to them). Server refusals surface
 * verbatim through ApiException — the mirror never paraphrases
 * a gate. Secret-shaped values (the CF token, CToS keys, proxy
 * passwords, viewed secret values) ride exactly one request or
 * response in memory only: never logged, never persisted,
 * never echoed back by this layer.
 */

private fun JsonObject.toBodyB3(): String = toString()

private fun SentinelApi.qsB3(params: Map<String, String?>): String {
    val parts = params.entries.filter { !it.value.isNullOrBlank() }
        .map { "${it.key}=${encodeQuery(it.value!!)}" }
    return if (parts.isEmpty()) "" else "?" + parts.joinToString("&")
}

// ---------- §3.1 Portal "my" sections (client from token) ----

/** GET /api/app/portal/retainer — {retainers[]}. */
suspend fun SentinelApi.portalRetainer(): JsonObject =
    callJson("GET", "/api/app/portal/retainer")

/** GET /api/app/portal/maintenance-windows — {windows[]}. */
suspend fun SentinelApi.portalMaintenanceWindows(): JsonObject =
    callJson("GET", "/api/app/portal/maintenance-windows")

/** GET /api/app/portal/emergency-contacts — {contacts[]}. */
suspend fun SentinelApi.portalEmergencyContacts(): JsonObject =
    callJson("GET", "/api/app/portal/emergency-contacts")

/** GET /api/app/portal/locations — {linked, locations[],
 *  groups[], licenses[], networks[], warranties[]}. */
suspend fun SentinelApi.portalMyLocations(): JsonObject =
    callJson("GET", "/api/app/portal/locations")

/** GET /api/app/portal/site-profiles — {linked, siteProfiles[]}. */
suspend fun SentinelApi.portalMySiteProfiles(): JsonObject =
    callJson("GET", "/api/app/portal/site-profiles")

/** GET /api/app/portal/checklists — {runs[]}. */
suspend fun SentinelApi.portalMyChecklists(): JsonObject =
    callJson("GET", "/api/app/portal/checklists")

// ---------- §3.2 Booking + onboarding wizard (portal) --------

/** GET /api/app/portal/bookings/slots?serviceName&fromDate&days
 *  — {slots[]}. */
suspend fun SentinelApi.portalBookingSlots(
    serviceName: String?,
    fromDate: String?,
    days: Int?,
): JsonObject = callJson(
    "GET",
    "/api/app/portal/bookings/slots" + qsB3(
        mapOf(
            "serviceName" to serviceName,
            "fromDate" to fromDate,
            "days" to days?.toString(),
        ),
    ),
)

/** GET /api/app/portal/bookings — {bookings[]} (own only). */
suspend fun SentinelApi.portalMyBookings(): JsonObject =
    callJson("GET", "/api/app/portal/bookings")

/** POST /api/app/portal/bookings — creates the real job +
 *  ticket stub; overlap refuses in-transaction. */
suspend fun SentinelApi.portalBook(
    serviceName: String,
    workDate: String,
    startTime: String,
): JsonObject = callJson(
    "POST", "/api/app/portal/bookings",
    buildJsonObject {
        put("serviceName", serviceName)
        put("workDate", workDate)
        put("startTime", startTime)
    }.toBodyB3(),
)

/** POST /api/app/portal/bookings/{id}/cancel — {note?}. */
suspend fun SentinelApi.portalBookingCancel(id: Int, note: String?): JsonObject =
    callJson(
        "POST", "/api/app/portal/bookings/$id/cancel",
        buildJsonObject {
            if (!note.isNullOrBlank()) put("note", note)
        }.toBodyB3(),
    )

/** GET /api/app/portal/wizard — {linked, steps[4],
 *  submission|null, clients[]}. */
suspend fun SentinelApi.portalWizard(): JsonObject =
    callJson("GET", "/api/app/portal/wizard")

/** POST /api/app/portal/wizard/step — {step, payload}. */
suspend fun SentinelApi.portalWizardStep(step: Int, payload: JsonObject): JsonObject =
    callJson(
        "POST", "/api/app/portal/wizard/step",
        buildJsonObject {
            put("step", step)
            put("payload", payload)
        }.toBodyB3(),
    )

/** POST /api/app/portal/wizard/submit — {step, payload?}. */
suspend fun SentinelApi.portalWizardSubmit(step: Int, payload: JsonObject?): JsonObject =
    callJson(
        "POST", "/api/app/portal/wizard/submit",
        buildJsonObject {
            put("step", step)
            if (payload != null) put("payload", payload)
        }.toBodyB3(),
    )

// ---------- §3.3 Subcontractor surface + client secrets ------

/** GET /api/app/subcontractor/jobs — {jobs[]} (assigned only). */
suspend fun SentinelApi.subcontractorJobs(): JsonObject =
    callJson("GET", "/api/app/subcontractor/jobs")

/** POST /api/app/subcontractor/upload (binary) — raw bytes ride
 *  the body; the job rides the X-Job-Id header, exactly as the
 *  web handler reads them. 5 MB cap is the handler's own. */
suspend fun SentinelApi.subcontractorUpload(
    jobId: Int,
    bytes: ByteArray,
    fileName: String,
    contentType: String,
): JsonObject = uploadBytesJson(
    "/api/app/subcontractor/upload", bytes,
    mapOf(
        "Content-Type" to contentType,
        "X-Job-Id" to jobId.toString(),
        "X-File-Name" to fileName,
    ),
)

/** GET /api/app/portal/secrets — {secrets[]} metadata only; a
 *  value NEVER rides the list. */
suspend fun SentinelApi.portalSecrets(): JsonObject =
    callJson("GET", "/api/app/portal/secrets")

/** POST /api/app/portal/secrets/{id}/view — {value, label}.
 *  Viewing BURNS the secret server-side before the value
 *  returns; the caller must treat the value as display-once
 *  and never store it. */
suspend fun SentinelApi.portalSecretView(id: Int): JsonObject =
    callJson("POST", "/api/app/portal/secrets/$id/view", "{}")

// ---------- §3.4 Developer section ---------------------------

/** GET /api/app/dev/projects — {devBadge, projects[]}.
 *  Non-holders get the handler's 403 with no projects. */
suspend fun SentinelApi.devProjects(): JsonObject =
    callJson("GET", "/api/app/dev/projects")

/** GET /api/app/dev/download?file= (binary) — the bundle bytes
 *  stream to [sink]; a refusal arrives as an ApiException with
 *  NO bytes delivered, exactly as the server sends it. */
suspend fun SentinelApi.devProjectDownload(
    file: String,
    sink: (ByteArray) -> Unit,
): Int = downloadBytes(
    "/api/app/dev/download" + qsB3(mapOf("file" to file)),
    sink,
)

// ---------- §3.5 Cloudflare Access admin (OWNER) -------------

/** GET /api/app/admin/cf-access — status; the token NEVER
 *  rides any response. */
suspend fun SentinelApi.cfAccessStatus(): JsonObject =
    callJson("GET", "/api/app/admin/cf-access")

/** POST /api/app/admin/cf-access/token — {cfToken} write-only:
 *  sealed at rest by the handler, never echoed, never logged. */
suspend fun SentinelApi.cfAccessSetToken(cfToken: String): JsonObject =
    callJson(
        "POST", "/api/app/admin/cf-access/token",
        buildJsonObject { put("cfToken", cfToken) }.toBodyB3(),
    )

/** POST /api/app/admin/cf-access/reconcile — an API failure
 *  answers {ok:false, error} as a STATUS, as on web. */
suspend fun SentinelApi.cfAccessReconcile(): JsonObject =
    callJson("POST", "/api/app/admin/cf-access/reconcile", "{}")

// ---------- §3.6 Website-ticket sync -------------------------

/** POST /api/app/admin/website-tickets/sync — a failed feed is
 *  a status payload ({ok:false, imported:0, ...}), never an
 *  error response. */
suspend fun SentinelApi.websiteTicketsSync(): JsonObject =
    callJson("POST", "/api/app/admin/website-tickets/sync", "{}")

// ---------- §3.7 Search health -------------------------------

/** GET /api/app/search/health — {live, stored}. */
suspend fun SentinelApi.searchHealth(): JsonObject =
    callJson("GET", "/api/app/search/health")

// ---------- §3.8 Automations ---------------------------------

/** POST /api/app/today/automations/config (OWNER) — the body
 *  carries the web handler's own argument names (camelCase);
 *  only the fields present are saved. Response {config,
 *  message} with the config in the handler's snake_case keys. */
suspend fun SentinelApi.automationsConfig(body: JsonObject): JsonObject =
    callJson("POST", "/api/app/today/automations/config", body.toBodyB3())

/** POST /api/app/today/automations/dismiss — {kind, id}; kind
 *  is the handler's own vocabulary (ticket_draft | note |
 *  alert | kb | postmortem | review_draft). */
suspend fun SentinelApi.automationsDismiss(kind: String, id: Int): JsonObject =
    callJson(
        "POST", "/api/app/today/automations/dismiss",
        buildJsonObject {
            put("kind", kind)
            put("id", id)
        }.toBodyB3(),
    )

/** POST /api/app/today/calendar-sync/run (OWNER) — trigger
 *  only; no mail or calendar content rides any app route. */
suspend fun SentinelApi.calendarSyncRun(): JsonObject =
    callJson("POST", "/api/app/today/calendar-sync/run", "{}")

// ---------- §3.9 Sign-offs, signatures, views, ops -----------

/** PATCH /api/app/tickets/{id}/signoff — reaches the handler's
 *  standing immutability refusal behind the real gate. */
suspend fun SentinelApi.ticketSignoffUpdate(id: Int, signerName: String): JsonObject =
    callJson(
        "PATCH", "/api/app/tickets/$id/signoff",
        buildJsonObject { put("signerName", signerName) }.toBodyB3(),
    )

/** DELETE /api/app/tickets/{id}/signoff — same refusal. */
suspend fun SentinelApi.ticketSignoffDelete(id: Int): JsonObject =
    callJson("DELETE", "/api/app/tickets/$id/signoff")

/** POST /api/app/contracts/signatures/{id}/update — reaches
 *  the handler's standing immutability refusal. */
suspend fun SentinelApi.contractSignatureUpdate(id: Int, signerName: String): JsonObject =
    callJson(
        "POST", "/api/app/contracts/signatures/$id/update",
        buildJsonObject { put("signerName", signerName) }.toBodyB3(),
    )

/** DELETE /api/app/contracts/signatures/{id} — same refusal. */
suspend fun SentinelApi.contractSignatureDelete(id: Int): JsonObject =
    callJson("DELETE", "/api/app/contracts/signatures/$id")

/** GET /api/app/ops-views/contract-audit?contractId= —
 *  {contractId, export{contract, signatures, events,
 *  generatedAt}}; signature images never ride. */
suspend fun SentinelApi.opsContractAudit(contractId: Int): JsonObject =
    callJson(
        "GET",
        "/api/app/ops-views/contract-audit" + qsB3(
            mapOf("contractId" to contractId.toString()),
        ),
    )

/** POST /api/app/saved-views/{id}/rename — {name}; the view
 *  must be the caller's own. */
suspend fun SentinelApi.savedViewRename(id: Int, name: String): JsonObject =
    callJson(
        "POST", "/api/app/saved-views/$id/rename",
        buildJsonObject { put("name", name) }.toBodyB3(),
    )

/** GET /api/app/admin/tab-matrix — {tabs[], roles[], canManage}. */
suspend fun SentinelApi.adminTabMatrix(): JsonObject =
    callJson("GET", "/api/app/admin/tab-matrix")

// ---------- §3.10 Field & platform completions ---------------

/** GET /api/app/pipeline-field/asset-import/{id} — {batch}. */
suspend fun SentinelApi.fieldAssetImport(id: Int): JsonObject =
    callJson("GET", "/api/app/pipeline-field/asset-import/$id")

/** GET /api/app/pipeline-field/sync-status — the CALLER's own
 *  {receipts[], totals, lastSyncAt} (latest 50 receipts). */
suspend fun SentinelApi.fieldSyncStatus(): JsonObject =
    callJson("GET", "/api/app/pipeline-field/sync-status")

/** GET /api/app/assurance/packets/{id}/document (staff) —
 *  {packet, pdfBase64, pdfSha256, pdfSizeBytes}; ANY packet
 *  state incl. draft (distinct from /exports/packet). */
suspend fun SentinelApi.staffPacketDocument(id: Int): JsonObject =
    callJson("GET", "/api/app/assurance/packets/$id/document")

/** POST /api/app/pipeline-packets/leads/ingest — {lead{...}};
 *  a duplicate email answers deduped:true with the existing
 *  lead. Shares the website bridge's store + dedupe. */
suspend fun SentinelApi.leadIngest(lead: JsonObject): JsonObject =
    callJson(
        "POST", "/api/app/pipeline-packets/leads/ingest",
        buildJsonObject { put("lead", lead) }.toBodyB3(),
    )

/** GET /api/app/admin/backups/download?t= (binary) — the
 *  device-token twin of the web bundle route. [token] is the
 *  single-use downloadToken the backup-status twin issued for
 *  this bundle; it is burned server-side BEFORE the bytes
 *  move. (The status payload's downloadUrl names the WEB
 *  route — the app rides this twin instead.) */
suspend fun SentinelApi.backupBundleDownload(
    token: String,
    sink: (ByteArray) -> Unit,
): Int = downloadBytes(
    "/api/app/admin/backups/download" + qsB3(mapOf("t" to token)),
    sink,
)

// ---------- §3.10 CToS settings (OWNER, in-handler) ----------

/** POST /api/app/osint/ctos/settings/key — {source, key}; the
 *  key is write-only (sealed by the handler); the answer
 *  carries only {ok, configured, last4}. */
suspend fun SentinelApi.ctosSetKey(source: String, key: String): JsonObject =
    callJson(
        "POST", "/api/app/osint/ctos/settings/key",
        buildJsonObject {
            put("source", source)
            put("key", key)
        }.toBodyB3(),
    )

/** POST /api/app/osint/ctos/settings/proxy — the proxy shape
 *  (proxyUrl, or scheme/host/port/username/password with the
 *  password write-only); an empty object CLEARS the proxy.
 *  The answer's proxy shape carries no password material. */
suspend fun SentinelApi.ctosSetProxy(body: JsonObject): JsonObject =
    callJson("POST", "/api/app/osint/ctos/settings/proxy", body.toBodyB3())

/** POST /api/app/osint/ctos/settings/gate — add {target,
 *  basisKind, basisRef?, note?} or revoke {op:"revoke", id}. */
suspend fun SentinelApi.ctosSetGate(body: JsonObject): JsonObject =
    callJson("POST", "/api/app/osint/ctos/settings/gate", body.toBodyB3())

// ---------- §3.11 DEFCON band --------------------------------

/** GET /api/app/today/defcon — {ok, cyber{...}|null,
 *  geo{...}|null}; a null side hides — nothing is fabricated. */
suspend fun SentinelApi.todayDefcon(): JsonObject =
    callJson("GET", "/api/app/today/defcon")
