package net.sentinelsafeguard.app.data.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put

/**
 * GRIEVANCE-2026-11-21 (Command App 1.7.27): the grievance
 * twins of the web's Grievance and Grievance Tickets views —
 * employee grievances live in their OWN store and queue,
 * never in service tickets (production server.py 96851fa4…,
 * migration 0182_grievances; contract of record:
 * GRIEVANCES-2026-11-21 RECORD §6).
 *
 *   POST  /api/app/grievances             file (201)
 *   GET   /api/app/grievances/mine        the filer's own rows
 *   GET   /api/app/grievances/queue       admin queue + counts
 *   GET   /api/app/grievances/queue/{id}  one grievance (admin)
 *   PATCH /api/app/grievances/queue/{id}  handle it (admin)
 *
 * Refusals and validation failures answer 403 with the app
 * error shape {ok:false, message}; callJson surfaces the
 * server's message verbatim as an ApiException, and a missing
 * id answers 404 "Not found." the same way — the screens
 * render those words, never a paraphrase.
 */
private val grievanceJson = Json { ignoreUnknownKeys = true }

/** File a grievance as the signed-in account. The optional
 *  fields ride only when given, exactly as web's form sends
 *  them; the server stores "" for an absent date/outcome. */
suspend fun SentinelApi.fileGrievance(
    category: String,
    details: String,
    incidentDate: String,
    desiredOutcome: String,
    contactOk: Boolean,
): GrievanceFiledResponse {
    val body = buildJsonObject {
        put("category", category)
        put("details", details)
        if (incidentDate.isNotBlank()) put("incidentDate", incidentDate)
        if (desiredOutcome.isNotBlank()) put("desiredOutcome", desiredOutcome)
        put("contactOk", contactOk)
    }
    return grievanceJson.decodeFromJsonElement(
        callJson("POST", "/api/app/grievances", body.toString()),
    )
}

/** The signed-in filer's own grievances, newest first
 *  (filer shape — admin fields are absent by contract). */
suspend fun SentinelApi.myGrievances(): List<Grievance> =
    grievanceJson.decodeFromJsonElement<GrievanceListResponse>(
        callJson("GET", "/api/app/grievances/mine"),
    ).grievances

/** The admin queue. [status] null sends NO query param (the
 *  All view); a filter value rides verbatim. Counts in the
 *  answer are always the full standing counts. */
suspend fun SentinelApi.grievanceQueue(status: String?): GrievanceQueueResponse {
    val path = if (status.isNullOrBlank()) {
        "/api/app/grievances/queue"
    } else {
        "/api/app/grievances/queue?status=$status"
    }
    return grievanceJson.decodeFromJsonElement(callJson("GET", path))
}

/** One grievance in full, admin shape. */
suspend fun SentinelApi.grievance(id: Int): Grievance =
    grievanceJson.decodeFromJsonElement<GrievanceDetailResponse>(
        callJson("GET", "/api/app/grievances/queue/$id"),
    ).grievance

/** Handle a grievance: only the fields given ride the PATCH
 *  (an omitted field keeps its stored value server-side). */
suspend fun SentinelApi.updateGrievance(
    id: Int,
    status: String?,
    adminAction: String?,
): Grievance {
    val body = buildJsonObject {
        if (status != null) put("status", status)
        if (adminAction != null) put("adminAction", adminAction)
    }
    return grievanceJson.decodeFromJsonElement<GrievanceDetailResponse>(
        patchJson("/api/app/grievances/queue/$id", body.toString()),
    ).grievance
}
