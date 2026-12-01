package net.sentinelsafeguard.app.data.api

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * APP-PARITY-B1-2026-11-30 (Command App 1.7.32): the Batch 1
 * twins — People & access. Every route below is frozen in
 * ~/workspace/sentinel-live-deploy/APP-PARITY-CONTRACT-2026-11-30.md
 * §1 and rides the SAME web handler server-side (the device-token
 * actor is threaded in), so gates, refusals and payload shapes are
 * the web's own by construction. Refusals answer 403 with the
 * handler's message, which [SentinelApi.callJson] surfaces
 * verbatim; no token answers 401, which the transport's standing
 * path turns into the session-expired sign-out.
 *
 * The three pre-auth legs (redeem invite / activate account /
 * recovery-code reset) are NOT here: they ride no token, so they
 * live as member functions on [SentinelApi] beside forgotPassword,
 * whose unauthenticated shape they share.
 */

// ---- 1.1 Partners ----

/** GET /api/app/partners — web getpartners. Partner-kind records
 *  only, in the pub_client wire shape the Clients list uses;
 *  client-kind records never ride this payload (the separation
 *  is the handler's, and the app keeps its surfaces separate to
 *  match). Gate: employee structure + clients:read, in-handler. */
suspend fun SentinelApi.partners(): JsonObject =
    callJson("GET", "/api/app/partners")

/** GET /api/app/partners/{id} — web getpartnerprofile. The full
 *  staff profile built by the SAME builder the client profile
 *  uses (partner + cases / tickets / assets / invoices / forms /
 *  verifications / the CF sections / contacts / siteProfiles).
 *  A client-kind id answers 200 with partner: null — the
 *  handler's honest shape, never a second client-profile door. */
suspend fun SentinelApi.partnerProfile(id: Int): JsonObject =
    callJson("GET", "/api/app/partners/$id")

// ---- 1.2 Badge management ----

/** POST /api/app/admin/members/{id}/badge — web setuserbadge,
 *  the ONLY write path to the badge columns. Body is exactly
 *  {badge, value}: badge is one of the handler's fixed keys
 *  (owner|admin|verified|dev) and value a real boolean. The
 *  double gate is the web's unchanged — admin:write plus the
 *  in-handler OWNER lock — and every refusal (the owner lock,
 *  "The Owner badge sits on the owner account only.", the
 *  exactly-one-account rule) reaches the screen verbatim. The
 *  app offers grant/revoke for admin|verified|dev only; the
 *  Owner badge moves solely through the 1.7.30 transfer flow. */
suspend fun SentinelApi.setMemberBadge(
    id: Int,
    badge: String,
    value: Boolean,
): JsonObject = callJson(
    "POST",
    "/api/app/admin/members/$id/badge",
    buildJsonObject {
        put("badge", badge)
        put("value", value)
    }.toString(),
)

// ---- 1.3 Staff onboarding queue ----

/** GET /api/app/onboarding-queue — web cfgetonboardingqueue
 *  (clients:read). {pending[] (full payloads), decided[]
 *  (latest 50), draftCount}. */
suspend fun SentinelApi.onboardingQueue(): JsonObject =
    callJson("GET", "/api/app/onboarding-queue")

/** POST /api/app/onboarding-queue/{id}/approve — web
 *  cfapproveonboarding (clients:write). Approves AND applies
 *  the submission's stored payload in one transaction (the
 *  web's own "Approve + apply" sends no edited payload), so
 *  the body is empty; any failure rolls the whole apply back
 *  server-side and the submission stays pending. Response:
 *  {ok, id, clientId, message}. */
suspend fun SentinelApi.approveOnboarding(id: Int): JsonObject =
    callJson("POST", "/api/app/onboarding-queue/$id/approve", "{}")

/** POST /api/app/onboarding-queue/{id}/reject — web
 *  cfrejectonboarding (clients:write). The note is REQUIRED
 *  (the client sees that something was declined and why); a
 *  blank note is refused in the handler's own words. */
suspend fun SentinelApi.rejectOnboarding(id: Int, note: String): JsonObject =
    callJson(
        "POST",
        "/api/app/onboarding-queue/$id/reject",
        buildJsonObject { put("note", note) }.toString(),
    )

// ---- 1.4 User-account admin (G-07 completions) ----

/** POST /api/app/employees/{id}/send-reset-link — web
 *  sendresetlink (admin:write). Emails a reset link to the
 *  address on the account; targeting your OWN account refuses
 *  verbatim ("Use Change passphrase or a recovery code for
 *  your own account."). Response: {ok, message, userId,
 *  linkExpiresAt}. */
suspend fun SentinelApi.sendResetLink(id: Int): JsonObject =
    callJson("POST", "/api/app/employees/$id/send-reset-link", "{}")

/** POST /api/app/employees/{id}/reissue-setup — web
 *  reissuesetup (admin:write). Re-invites a PENDING account:
 *  the previous setup link dies the moment this runs.
 *  Response: {ok, message, userId, linkExpiresAt}. */
suspend fun SentinelApi.reissueSetup(id: Int): JsonObject =
    callJson("POST", "/api/app/employees/$id/reissue-setup", "{}")

/** POST /api/app/employees/{id}/reset-totp — web resettotp
 *  (admin:write). Clears the target's two-factor enrollment;
 *  the handler's designed side effects ride along exactly as
 *  on web (the target's app devices are revoked, a credential
 *  event fires). Response: {ok, message, id}. */
suspend fun SentinelApi.resetMemberTotp(id: Int): JsonObject =
    callJson("POST", "/api/app/employees/$id/reset-totp", "{}")

// ---- 1.5 Account self-service (own account only) ----

/** POST /api/app/account/passphrase — web changepassphrase.
 *  Body exactly {currentPassphrase, newPassphrase}. On success
 *  the handler revokes ALL of the account's app devices
 *  INCLUDING the caller's, so this device must sign in fresh
 *  with the new passphrase afterwards — the surfaces that call
 *  this treat success as the end of the session. Response:
 *  {ok, message ("Passphrase changed."), mustReset: false}.
 *  The passphrases ride this one body only: never logged,
 *  never persisted, never read back. */
suspend fun SentinelApi.changePassphrase(
    currentPassphrase: String,
    newPassphrase: String,
): JsonObject = callJson(
    "POST",
    "/api/app/account/passphrase",
    buildJsonObject {
        put("currentPassphrase", currentPassphrase)
        put("newPassphrase", newPassphrase)
    }.toString(),
)

/** POST /api/app/account/totp/enroll — web enrolltotp. Starts
 *  (or restarts) enrollment: the response carries the secret
 *  exactly once ({otpauthUri, secret, manualKey,
 *  totpEnrolled, pendingConfirmation}); an already-active
 *  factor keeps working untouched until the new secret is
 *  confirmed, so an abandoned re-enrollment never locks the
 *  account out. The secret is shown, never persisted. */
suspend fun SentinelApi.totpEnroll(): JsonObject =
    callJson("POST", "/api/app/account/totp/enroll", "{}")

/** POST /api/app/account/totp/confirm — web confirmtotp.
 *  Body exactly {code}: a live code against the PENDING
 *  secret activates the factor. Response: {ok, message,
 *  totpEnrolled, totpEnrollmentRequired}. */
suspend fun SentinelApi.totpConfirm(code: String): JsonObject =
    callJson(
        "POST",
        "/api/app/account/totp/confirm",
        buildJsonObject { put("code", code) }.toString(),
    )
