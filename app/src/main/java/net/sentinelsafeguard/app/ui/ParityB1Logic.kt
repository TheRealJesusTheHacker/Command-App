package net.sentinelsafeguard.app.ui

import kotlinx.serialization.json.JsonObject
import net.sentinelsafeguard.app.data.api.User

/**
 * APP-PARITY-B1-2026-11-30 (Command App 1.7.32): pure
 * presentation logic for the Batch 1 mirrors (Partners,
 * badges, the onboarding queue, account self-service, the
 * forced flows, the pre-auth legs) — kept free of Compose so
 * the unit suite can pin the row shaping, the gates, and the
 * confinement routing. Everything here reads SERVER facts:
 * payload fields the handlers themselves send, and the /me
 * user the server issued. No local user-id check exists
 * anywhere in this feature (the standing audit rule).
 */
object ParityB1Logic {

    // ---- Partners ----

    /** One partner row for the list: the pub_client shape the
     *  Clients list already renders (the handler's own wire). */
    data class PartnerRow(
        val id: Int,
        val name: String,
        val subtitle: String,
        val stage: String,
        val archived: Boolean,
    )

    fun partnerRows(payload: JsonObject?): List<PartnerRow> =
        Phase3Logic.arr(payload, "partners").mapNotNull { row ->
            val id = Phase3Logic.int(row, "id") ?: return@mapNotNull null
            PartnerRow(
                id = id,
                name = Phase3Logic.str(row, "legalName")
                    .ifBlank { Phase3Logic.str(row, "dba") },
                subtitle = listOfNotNull(
                    Phase3Logic.str(row, "dba")
                        .takeIf { it.isNotBlank() && it != Phase3Logic.str(row, "legalName") },
                    Phase3Logic.str(row, "contactName").takeIf { it.isNotBlank() },
                    Phase3Logic.str(row, "type").takeIf { it.isNotBlank() },
                    Phase3Logic.str(row, "industry").takeIf { it.isNotBlank() },
                ).joinToString(" · "),
                stage = Phase3Logic.str(row, "stage"),
                archived = Phase3Logic.long(row, "archivedAt") != null,
            )
        }

    /** The profile payload's partner record, or null when the
     *  handler answered its honest partner: null shape (a
     *  client-kind or unknown id) — the screen renders that
     *  truth, never a fabricated profile. */
    fun partnerRecord(payload: JsonObject?): JsonObject? =
        Phase3Logic.obj(payload, "partner")

    // ---- Badges ----

    /** One badge row: [key] is the handler's fixed badge key,
     *  [field] the pub_user boolean that carries its state.
     *  The Owner badge is listed for STATE only — it is never
     *  in [WRITABLE_BADGES]: it moves solely through the
     *  ownership-transfer flow (1.7.30). */
    data class BadgeSpec(val key: String, val label: String, val field: String)

    val OWNER_BADGE = BadgeSpec("owner", "Owner", "ownerBadge")

    val WRITABLE_BADGES: List<BadgeSpec> = listOf(
        BadgeSpec("admin", "Admin", "adminBadge"),
        BadgeSpec("verified", "Sentinel Verified", "verifiedBadge"),
        BadgeSpec("dev", "Sentinel Verified Dev", "devBadge"),
    )

    val ALL_BADGES: List<BadgeSpec> = listOf(OWNER_BADGE) + WRITABLE_BADGES

    fun badgeHeld(user: JsonObject?, spec: BadgeSpec): Boolean =
        Phase3Logic.bool(user, spec.field) == true

    /** The render gate for the badge WRITE controls: the
     *  viewer's own role as the server reported it on /me —
     *  the same server fact TierLogic.isOwner and the
     *  Employees owner controls already key off. The server
     *  enforces the real lock in-handler (admin:write plus
     *  the OWNER lock); this gate is presentation, and any
     *  refusal still arrives in the handler's own words. */
    fun canManageBadges(viewerRole: String?): Boolean = viewerRole == "OWNER"

    // ---- Onboarding queue ----

    /** A pending submission's display name: the wizard
     *  payload's business name first (pending rows carry the
     *  full payload), then the linked client's name. */
    fun submissionTitle(row: JsonObject): String {
        val business = Phase3Logic.obj(Phase3Logic.obj(row, "payload"), "business")
        return Phase3Logic.str(business, "legalName")
            .ifBlank { Phase3Logic.str(row, "clientName") }
            .ifBlank { Phase3Logic.str(row, "businessName") }
            .ifBlank { "Submission" }
    }

    /** The pending row's payload summary lines (business facts
     *  the reviewer decides on), shaped from the stored wizard
     *  payload the queue payload carries in full. */
    fun submissionSummaryLines(row: JsonObject): List<String> {
        val payload = Phase3Logic.obj(row, "payload") ?: return emptyList()
        val business = Phase3Logic.obj(payload, "business")
        val lines = mutableListOf<String>()
        if (business != null) {
            listOf(
                "Contact" to Phase3Logic.str(business, "contactName"),
                "Email" to Phase3Logic.str(business, "email"),
                "Phone" to Phase3Logic.str(business, "phone"),
                "Industry" to Phase3Logic.str(business, "industry"),
                "City" to Phase3Logic.str(business, "city"),
            ).forEach { (label, value) ->
                if (value.isNotBlank()) lines += "$label: $value"
            }
        }
        val contacts = Phase3Logic.arr(payload, "contacts").size
        if (contacts > 0) lines += "Contacts: $contacts"
        val assets = Phase3Logic.arr(payload, "assets").size
        if (assets > 0) lines += "Assets: $assets"
        Phase3Logic.strOrNull(payload, "concerns")?.takeIf { it.isNotBlank() }
            ?.let { lines += "Concerns: $it" }
        Phase3Logic.strOrNull(payload, "goals")?.takeIf { it.isNotBlank() }
            ?.let { lines += "Goals: $it" }
        return lines
    }

    /** A decided row's one-line truth: the outcome, the
     *  business, and (for a rejection) the note the client
     *  was given. */
    fun decidedLine(row: JsonObject): String {
        val status = Phase3Logic.str(row, "status")
        val name = Phase3Logic.str(row, "businessName")
            .ifBlank { Phase3Logic.str(row, "clientName") }
            .ifBlank { "Submission" }
        val note = Phase3Logic.str(row, "reviewNote")
        return when {
            status == "rejected" && note.isNotBlank() ->
                "Rejected — $name — $note"
            status == "approved" -> "Approved — $name"
            else -> "$status — $name"
        }
    }

    /** Reject stays disabled until the note holds something —
     *  the handler requires it (the client sees why), so a
     *  blank note never becomes a call. */
    fun rejectReady(note: String): Boolean = note.isNotBlank()

    // ---- Account self-service gates ----

    /** The change-passphrase submit gate: every field filled
     *  and the two new-passphrase entries alike. The strength
     *  rule itself is the server's — its refusal ("Passphrase
     *  must be 12+ chars with lower, upper, and a digit.")
     *  renders verbatim, never a local paraphrase. */
    fun passphraseChangeReady(
        current: String,
        new: String,
        confirm: String,
    ): Boolean =
        current.isNotEmpty() && new.isNotEmpty() && confirm.isNotEmpty() &&
            new == confirm

    /** The TOTP confirm gate: exactly the 6-digit code shape
     *  the authenticator shows (the sign-in leg's own rule). */
    fun totpCodeReady(code: String): Boolean =
        code.length == 6 && code.all { it.isDigit() }

    /** The enrollment response's once-only secret facts. The
     *  manual key is the same secret the otpauth URI encodes;
     *  the app has no QR renderer, so the key is the surface
     *  (with the URI copyable for desktop authenticators). */
    data class EnrollStart(
        val message: String,
        val manualKey: String,
        val otpauthUri: String,
        val pendingConfirmation: Boolean,
    )

    fun parseEnrollStart(obj: JsonObject?): EnrollStart = EnrollStart(
        message = Phase3Logic.str(obj, "message"),
        manualKey = Phase3Logic.str(obj, "manualKey"),
        otpauthUri = Phase3Logic.str(obj, "otpauthUri"),
        pendingConfirmation =
            Phase3Logic.bool(obj, "pendingConfirmation") ?: false,
    )

    // ---- Forced-flow confinement ----

    /** Which forced flow (if any) confines this session, in
     *  the order the flows resolve: a passphrase change first
     *  (its success revokes this device, so the enrollment —
     *  if still required — confines the NEXT sign-in). Both
     *  flags ride the /me user the server issued; the server
     *  confines the token to exactly the routes that resolve
     *  the flag(s), and this routing is the app's half of
     *  that mirror. */
    enum class ForcedStep { NONE, PASSPHRASE, TOTP }

    fun forcedStep(user: User?): ForcedStep = when {
        user == null -> ForcedStep.NONE
        user.mustReset -> ForcedStep.PASSPHRASE
        user.totpEnrollmentRequired -> ForcedStep.TOTP
        else -> ForcedStep.NONE
    }

    // ---- Pre-auth leg gates ----

    /** Redeem invite: the code, the new account's sign-in
     *  name, and its passphrase — all three, or no call. The
     *  code's validity is the server's unified answer. */
    fun redeemReady(code: String, displayName: String, passphrase: String): Boolean =
        code.isNotBlank() && displayName.isNotBlank() && passphrase.isNotEmpty()

    /** Activate / recovery reset share one gate: the secret
     *  (setup token or recovery code) plus the new passphrase
     *  typed twice alike. A weak passphrase is refused by the
     *  server BEFORE the secret burns — its words render
     *  verbatim. */
    fun newPassphraseReady(secret: String, newPassphrase: String, confirm: String): Boolean =
        secret.isNotBlank() && newPassphrase.isNotEmpty() &&
            confirm.isNotEmpty() && newPassphrase == confirm
}
