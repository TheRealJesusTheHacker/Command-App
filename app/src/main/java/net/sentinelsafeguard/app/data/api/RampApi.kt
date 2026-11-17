package net.sentinelsafeguard.app.data.api

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * RAMP-180 (Command App 1.7.10): the /api/app/ramp/… twins —
 * the app routes for Ramp Phase 1 (production migration
 * 0180_ramp). The twins mirror the web actions one-for-one
 * (device-token auth, payloads identical to web):
 *
 *   GET  /api/app/ramp/status      -> getrampstatus (owner)
 *   POST /api/app/ramp/credentials -> saverampcredentials (owner)
 *   POST /api/app/ramp/test        -> testrampconnection (owner)
 *   POST /api/app/ramp/sync        -> syncrampnow (owner)
 *   GET  /api/app/ramp/finance     -> getrampfinance (invoices:read)
 *
 * The credential body carries EXACTLY the web handler's arg
 * names (rampClientId / rampClientSecret / rampEnvironment) —
 * the values ride this one request body and nowhere else: they
 * are never logged, never persisted, and never read back (the
 * status payload carries the public state only — whether the
 * credentials are installed, never the values).
 */
suspend fun SentinelApi.rampStatus(): JsonObject =
    callJson("GET", "/api/app/ramp/status")

suspend fun SentinelApi.rampSaveCredentials(
    clientId: String,
    clientSecret: String,
    environment: String,
): JsonObject = callJson(
    "POST",
    "/api/app/ramp/credentials",
    buildJsonObject {
        put("rampClientId", clientId)
        put("rampClientSecret", clientSecret)
        put("rampEnvironment", environment)
    }.toString(),
)

suspend fun SentinelApi.rampTestConnection(): JsonObject =
    callJson("POST", "/api/app/ramp/test", "{}")

suspend fun SentinelApi.rampSyncNow(): JsonObject =
    callJson("POST", "/api/app/ramp/sync", "{}")

suspend fun SentinelApi.rampFinance(): JsonObject =
    callJson("GET", "/api/app/ramp/finance")
