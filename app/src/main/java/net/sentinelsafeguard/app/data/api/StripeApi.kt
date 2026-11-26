package net.sentinelsafeguard.app.data.api

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * STRIPE-APP-2026-11-25 (Command App 1.7.29): the
 * /api/app/stripe/… twins — the app routes for the Stripe
 * finance integration (production migration 185). The twins
 * ARE the web Admin → Stripe handlers behind device-token
 * auth, so payloads are the web payloads verbatim:
 *
 *   GET  /api/app/stripe/status      -> getstripestatus (owner)
 *   POST /api/app/stripe/credentials -> savestripecredentials (owner)
 *   POST /api/app/stripe/test        -> teststripeconnection (owner)
 *   GET  /api/app/stripe/finance     -> getstripefinance
 *                                       (invoices:read + employee)
 *
 * This panel replaces the retired RAMP-180 Ramp panel in the
 * same seat: the server retired Ramp (migration 185 dropped
 * its tables and removed its app twins, which now answer
 * 404), so the Ramp API, logic and screens are removed with
 * this release — no code path to them remains.
 *
 * The credential body carries EXACTLY the web handler's arg
 * names (stripePublishableKey / stripeSecretKey /
 * stripeWebhookSecret / stripeClearCredentials) — the values
 * ride this one request body and nowhere else: they are never
 * logged, never persisted, and never read back (the status
 * payload carries the public state only — whether each key is
 * installed, its derived mode, and the account snapshot from
 * the last successful test; never a value). Each field is
 * independent server-side: a non-empty value replaces the
 * saved one, an empty field leaves the saved value untouched,
 * and stripeClearCredentials removes all three at once.
 */
suspend fun SentinelApi.stripeStatus(): JsonObject =
    callJson("GET", "/api/app/stripe/status")

suspend fun SentinelApi.stripeSaveCredentials(
    publishableKey: String,
    secretKey: String,
    webhookSecret: String,
): JsonObject = callJson(
    "POST",
    "/api/app/stripe/credentials",
    buildJsonObject {
        put("stripePublishableKey", publishableKey)
        put("stripeSecretKey", secretKey)
        put("stripeWebhookSecret", webhookSecret)
    }.toString(),
)

suspend fun SentinelApi.stripeClearCredentials(): JsonObject = callJson(
    "POST",
    "/api/app/stripe/credentials",
    buildJsonObject {
        put("stripeClearCredentials", true)
    }.toString(),
)

suspend fun SentinelApi.stripeTestConnection(): JsonObject =
    callJson("POST", "/api/app/stripe/test", "{}")

suspend fun SentinelApi.stripeFinance(): JsonObject =
    callJson("GET", "/api/app/stripe/finance")
