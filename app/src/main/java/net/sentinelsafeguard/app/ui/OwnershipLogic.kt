package net.sentinelsafeguard.app.ui

import kotlinx.serialization.json.JsonObject

/**
 * OWNERSHIP-TRANSFER-2026-11-30 (Command App 1.7.30): pure
 * presentation logic for the ownership-transfer mirror —
 * the flow the web stages in Admin → Members → Moderate
 * (own account) → the Owner badge row, carried here onto
 * the app's own account surfaces (Settings in the Command
 * shell, My Profile in the portal shell).
 *
 * The visibility rule is the contract's own: the flow
 * exists ONLY when GET /api/app/admin/ownership answers
 * isOwner && transferAvailable — server facts, read from
 * the payload. Nothing here (or anywhere in this feature)
 * keys off a local user id, a display name, or the /me
 * badge booleans: the server withholds the recipient list
 * from everyone but the holder, and the POST gate is the
 * badge itself server-side; this layer only decides what
 * to render from what the server sent.
 */
object OwnershipLogic {

    data class Recipient(
        val id: Int,
        val displayName: String,
        val role: String,
    )

    data class Status(
        val isOwner: Boolean = false,
        val transferAvailable: Boolean = false,
        val currentOwnerName: String = "",
        val recipients: List<Recipient> = emptyList(),
    ) {
        /** The one render gate for the whole feature. */
        val visible: Boolean get() = isOwner && transferAvailable
    }

    /** The status payload, parsed tolerantly — a payload
     *  without the holder's keys (the non-owner shape) is
     *  simply not visible, never an error. */
    fun parseStatus(obj: JsonObject?): Status {
        if (obj == null) return Status()
        return Status(
            isOwner = Phase3Logic.bool(obj, "isOwner") ?: false,
            transferAvailable =
                Phase3Logic.bool(obj, "transferAvailable") ?: false,
            currentOwnerName =
                Phase3Logic.str(Phase3Logic.obj(obj, "currentOwner"), "displayName"),
            recipients = Phase3Logic.arr(obj, "recipients").mapNotNull { row ->
                val id = Phase3Logic.int(row, "id") ?: return@mapNotNull null
                Recipient(
                    id = id,
                    displayName = Phase3Logic.str(row, "displayName"),
                    role = Phase3Logic.str(row, "role"),
                )
            },
        )
    }

    /** Step 2 may advance only with a recipient chosen and
     *  BOTH re-authentication fields filled — the handler
     *  always requires the caller's passphrase AND a live
     *  TOTP code, so the form never offers a one-field
     *  submit. */
    fun credentialsReady(
        recipientId: Int?,
        passphrase: String,
        totpCode: String,
    ): Boolean =
        recipientId != null && passphrase.isNotEmpty() && totpCode.isNotBlank()

    /** The final confirm stays disabled until the name
     *  field holds something — blank never submits. The
     *  exact match itself is the SERVER's comparison
     *  (against the recipient's display_name); a mismatch
     *  comes back as the server's refusal in its own words,
     *  never as a local guess. */
    fun confirmReady(confirmName: String): Boolean = confirmName.isNotBlank()

    /** The success payload's message, verbatim — the web
     *  payload is the app payload ("Ownership transferred
     *  to <name>. You now hold the Admin role and have
     *  been signed out everywhere — sign in again to
     *  continue."), and the mirror shows the server's
     *  sentence, not a paraphrase. */
    fun successMessage(obj: JsonObject?): String =
        Phase3Logic.str(obj, "message")
}
