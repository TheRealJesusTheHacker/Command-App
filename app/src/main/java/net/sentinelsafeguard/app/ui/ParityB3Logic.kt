package net.sentinelsafeguard.app.ui

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * APP-PARITY-B3 (1.7.34): pure shaping for the Batch 3 mirrors
 * (frozen contract APP-PARITY-CONTRACT-2026-11-30.md §3). Every
 * function reads server facts only — payload fields and the
 * /me role/badge facts; nothing here derives an identity or a
 * permission locally. The ParityB3Test pins hold these shapes.
 */
object ParityB3Logic {

    // ---------- §3.11 DEFCON band ----------

    data class DefconSide(
        val level: Int?,
        val name: String,
        val computedAt: String,
        val stale: Boolean,
        val pending: Boolean,
    )

    /** One side of the band; a null side (or a side whose level
     *  the feed did not carry) hides — nothing is fabricated. */
    fun defconSide(payload: JsonObject?, key: String): DefconSide? {
        val side = payload?.let { Phase3Logic.obj(it, key) } ?: return null
        val level = Phase3Logic.int(side, "defcon") ?: return null
        return DefconSide(
            level = level,
            name = Phase3Logic.str(side, "name"),
            computedAt = Phase3Logic.str(side, "computedAt"),
            stale = Phase3Logic.bool(side, "stale") == true,
            pending = Phase3Logic.bool(side, "pending") == true,
        )
    }

    /** The band renders only when at least one side is real. */
    fun defconBandVisible(payload: JsonObject?): Boolean =
        defconSide(payload, "cyber") != null || defconSide(payload, "geo") != null

    /**
     * POLISH-1735 (1.7.35): the band's computed-at line in the
     * app's ONE date format ("yyyy-MM-dd HH:mm", the
     * formatEpochMs pattern) — the feed's raw ISO stamp
     * ("2026-11-30T00:00:00Z") never renders verbatim on
     * Today. A stamp that does not parse passes through
     * untouched: the feed's own text, never an invented one.
     */
    fun defconComputedLabel(iso: String): String {
        if (iso.isBlank()) return iso
        val instant = try {
            java.time.Instant.parse(iso)
        } catch (e: Exception) {
            try {
                java.time.OffsetDateTime.parse(iso).toInstant()
            } catch (e2: Exception) {
                null
            }
        } ?: return iso
        return java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
            .format(java.util.Date(instant.toEpochMilli()))
    }

    // ---------- §3.8 Automations ----------

    /** The dismiss kind for a draft-queue array key, in the
     *  handler's own vocabulary — lead packets have NO dismiss
     *  kind server-side (no _B3E_DISMISS entry), so they render
     *  without one. */
    fun automationDismissKind(arrayKey: String): String? = when (arrayKey) {
        "ticketDrafts" -> "ticket_draft"
        "ticketNotes" -> "note"
        "ownerAlerts" -> "alert"
        "kbReview" -> "kb"
        "postmortems" -> "postmortem"
        "reviewDrafts" -> "review_draft"
        else -> null
    }

    /** The draft-queue arrays of the automations payload, in
     *  display order: (array key, section label). */
    val AUTOMATION_DRAFT_SECTIONS: List<Pair<String, String>> = listOf(
        "ticketDrafts" to "Ticket drafts",
        "reviewDrafts" to "Review drafts",
        "postmortems" to "Postmortems",
        "leadPackets" to "Lead packets",
        "ticketNotes" to "Ticket notes",
        "ownerAlerts" to "Owner alerts",
        "kbReview" to "KB review",
    )

    /** Whether a draft row is still live (dismissible): the
     *  counts count drafts at status 'draft' and KB rows at
     *  'open'; a row in any other state is history. */
    fun automationRowLive(arrayKey: String, row: JsonObject): Boolean =
        when (arrayKey) {
            "kbReview" -> Phase3Logic.str(row, "status") == "open"
            else -> Phase3Logic.str(row, "status") == "draft"
        }

    /** A draft row's display title: the first human field the
     *  row itself carries (the rows are the tables' own rows). */
    fun automationRowTitle(row: JsonObject): String {
        for (key in listOf(
            "title", "subject", "headline", "name", "detail",
            "summary", "note", "text", "reason",
        )) {
            val value = Phase3Logic.str(row, key)
            if (value.isNotBlank()) return value
        }
        val id = Phase3Logic.int(row, "id")
        return if (id != null) "Item #$id" else "Item"
    }

    /** The config the automations payload carries, read with
     *  the handler's snake_case keys. */
    fun automationConfigValue(config: JsonObject?, key: String): Int? =
        config?.let { Phase3Logic.int(it, key) }

    /**
     * The config save body — the web handler's own camelCase
     * argument names; only fields the person actually filled
     * ride (blank = untouched, exactly as the handler treats
     * absent keys). A non-numeric entry makes the whole body
     * null: nothing is sent on a typo.
     */
    fun automationConfigBody(
        expiryLeadDays: String,
        staleDays: String,
        timerHours: String,
        kbMonths: String,
        renewalHorizonDays: String,
        enabled: Boolean?,
    ): JsonObject? {
        val fields = listOf(
            "expiryLeadDays" to expiryLeadDays,
            "staleDays" to staleDays,
            "timerHours" to timerHours,
            "kbMonths" to kbMonths,
            "renewalHorizonDays" to renewalHorizonDays,
        )
        val body = buildJsonObject {
            for ((key, raw) in fields) {
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) continue
                val value = trimmed.toIntOrNull() ?: return null
                put(key, value)
            }
            if (enabled != null) put("enabled", enabled)
        }
        return body
    }

    // ---------- §3.2 Booking + wizard ----------

    /** A booking slot's label from the slot row itself. */
    fun bookingSlotLabel(slot: JsonObject): String {
        val parts = listOf(
            Phase3Logic.str(slot, "workDate"),
            Phase3Logic.str(slot, "startTime"),
            Phase3Logic.str(slot, "endTime"),
        ).filter { it.isNotBlank() }
        return parts.joinToString(" · ").ifBlank { "Slot" }
    }

    /** The wizard's current step index from its payload. */
    fun wizardCurrentStep(wizard: JsonObject): Int {
        val submission = Phase3Logic.obj(wizard, "submission")
        return submission?.let { Phase3Logic.int(it, "currentStep") } ?: 0
    }

    // ---------- §3.3 Secrets ----------

    /** A secret row's label — metadata only; the list never
     *  carries a value and this never looks for one. */
    fun secretRowTitle(row: JsonObject): String {
        for (key in listOf("label", "name", "title")) {
            val value = Phase3Logic.str(row, key)
            if (value.isNotBlank()) return value
        }
        val id = Phase3Logic.int(row, "id")
        return if (id != null) "Secret #$id" else "Secret"
    }

    // ---------- §3.4 Developer section ----------

    /** The Developer nav gate: the server's own rule (OWNER
     *  always; any other account only with the Verified Dev
     *  badge) read off the /me payload's badge facts — the
     *  same facts the server checks in _dev_access. */
    fun devNavVisible(ownerBadge: Boolean, devBadge: Boolean): Boolean =
        ownerBadge || devBadge

    // ---------- §3.10 Field sync ----------

    /** A queued field action's one-line description. */
    fun fieldSyncEntryLabel(kind: String, payload: JsonObject): String {
        val ticketId = Phase3Logic.int(payload, "ticketId")
        val onTicket = ticketId?.let { " on ticket #$it" } ?: ""
        return when (kind) {
            "note" -> "Note$onTicket"
            "checklist" -> "Checklist item" +
                (Phase3Logic.int(payload, "runId")?.let { " · run #$it" } ?: "")
            "timer_start" -> "Timer start$onTicket"
            "timer_stop" -> "Timer stop" +
                (Phase3Logic.int(payload, "entryId")?.let { " · entry #$it" }
                    ?: onTicket)
            "photo" -> "Photo claim$onTicket"
            else -> kind
        }
    }

    /** SHA-256 of the photo bytes, lowercase hex — the content
     *  hash the sync-push photo claim matches on. */
    fun sha256Hex(bytes: ByteArray): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
