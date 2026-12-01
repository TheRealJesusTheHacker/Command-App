package net.sentinelsafeguard.app.data.api

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * OWNERSHIP-TRANSFER-2026-11-30 (Command App 1.7.30): the
 * /api/app/admin/ownership twins — the app doors onto the
 * ONE server handler (a_transferownership) that also serves
 * the web's transferownership action, so the rules cannot
 * diverge between surfaces:
 *
 *   GET  /api/app/admin/ownership          -> the form data:
 *        the holder alone gets {isOwner: true,
 *        transferAvailable: true, currentOwner, recipients};
 *        every other signed-in account gets {isOwner: false,
 *        transferAvailable: false} and NO recipient list.
 *   POST /api/app/admin/ownership/transfer -> the transfer
 *        itself, gated server-side by the Owner BADGE (not a
 *        role): the outgoing badge holder re-authenticates
 *        with their own passphrase AND a live TOTP code
 *        (always both; the code is consumed on use) and
 *        confirms by typing the recipient's exact sign-in
 *        name. The move is atomic with exactly-one-owner
 *        post-checks (the Owner badge AND the OWNER role)
 *        and full rollback. AUDIT-E1-H1-2026-12-01: the
 *        transfer moves CONTROL, not just the badge — the
 *        recipient takes the OWNER role in the same
 *        transaction, the outgoing owner's role becomes
 *        Admin, their web sessions are deleted and their
 *        app devices revoked (they sign back in as Admin);
 *        the outgoing owner keeps the Admin badge and
 *        every other badge they hold.
 *
 * The POST body carries EXACTLY the web handler's arg names
 * (recipientId / passphrase / totpCode / confirmName) — the
 * passphrase and code ride this one request body and nowhere
 * else: never logged, never persisted, never read back.
 * Refusals answer 403 with the server's own reason string in
 * `message`, which callJson surfaces verbatim; no token
 * answers 401, which the transport's standing path turns
 * into the session-expired sign-out.
 */
suspend fun SentinelApi.ownershipStatus(): JsonObject =
    callJson("GET", "/api/app/admin/ownership")

suspend fun SentinelApi.ownershipTransfer(
    recipientId: Int,
    passphrase: String,
    totpCode: String,
    confirmName: String,
): JsonObject = callJson(
    "POST",
    "/api/app/admin/ownership/transfer",
    buildJsonObject {
        put("recipientId", recipientId)
        put("passphrase", passphrase)
        put("totpCode", totpCode)
        put("confirmName", confirmName)
    }.toString(),
)
