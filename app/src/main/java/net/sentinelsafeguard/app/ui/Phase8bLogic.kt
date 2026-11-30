package net.sentinelsafeguard.app.ui

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

/**
 * Pure helpers for the Phase 8B (hunt13) surfaces — the Admin
 * console and the 12 nav-injected entries — kept free of Compose
 * so the unit suite can pin them against the real captured
 * payloads (ContractPhase8BTest). Vocabularies are web Command's
 * own where the payloads carry them (DMARC windows, claim
 * statuses, workflow states ride the payloads); the rest are
 * web's sets from the production views (mirror inventory
 * §1.2/§2.3–§2.5).
 */
object Phase8bLogic {

    /** DMARC window chips, web's exact set (b21 section). */
    val DMARC_WINDOWS: List<Pair<Int, String>> = listOf(
        7 to "7 days",
        30 to "30 days",
        90 to "90 days",
        365 to "365 days",
    )

    /** The backup bundle states the status handler reports; the
     *  app renders the handler's own state word, this only maps
     *  the empty/none case to web's plain wording. */
    fun backupStateLabel(state: String): String = when (state) {
        "", "none" -> "No backup bundle"
        else -> state.replaceFirstChar { it.uppercase() }
    }

    /** A generic row's headline from the keys web's own tables
     *  lead with, in priority order. */
    private val TITLE_KEYS = listOf(
        "title", "displayName", "name", "business", "legalName",
        "clientName", "label", "invoiceNumber", "action",
    )

    fun rowTitle(row: JsonObject): String {
        for (key in TITLE_KEYS) {
            val v = Phase3Logic.str(row, key)
            if (v.isNotBlank()) return v
        }
        val id = Phase3Logic.int(row, "id")
        return if (id != null) "#$id" else "—"
    }

    /** A generic row's meta line: state-ish fields web's tables
     *  show beside the headline. */
    fun rowMeta(row: JsonObject): String {
        val parts = mutableListOf<String>()
        for (key in listOf("role", "status", "state", "verdict", "period", "bucket", "kind")) {
            val v = Phase3Logic.str(row, key)
            if (v.isNotBlank()) parts += v
        }
        val created = Phase3Logic.long(row, "createdAt")
        if (created != null && created > 0) parts += formatEpochMs(created)
        return parts.joinToString(" · ")
    }

    /** 1.5.5 — the threat-brief delivery note for staff rows.
     *  Since the DRAFTSTORE window (2026-11-09) the brief
     *  engine delivers briefs to the client portal itself at
     *  generation: those rows arrive state "sent" with
     *  sentBy NULL — no staff member sent them. A sent brief
     *  whose payload CARRIES sentBy as an explicit null gets
     *  the honest automation label; a sent brief with a real
     *  sentBy keeps the existing rendering (null here — no
     *  note); drafts and every other state get no note. A
     *  payload with NO sentBy key at all (a pre-window server)
     *  also gets no note: the app labels only what the payload
     *  states, never what it merely omits, so no sender —
     *  human or machine — is ever fabricated either way. */
    fun briefDeliveryNote(brief: JsonObject): String? {
        val state = Phase3Logic.str(brief, "state")
            .ifBlank { Phase3Logic.str(brief, "status") }
        if (state != "sent") return null
        if (!brief.containsKey("sentBy")) return null
        return if (brief["sentBy"] is JsonNull) "Delivered automatically" else null
    }

    /** The shown-once value in a create response, when the
     *  handler returns it as a plain string field (API key /
     *  survey token). Shape-redacted object forms (fixtures)
     *  return null — there is no value to show. The caller keeps
     *  the result in memory only, exactly as web's one-time
     *  display does. */
    fun shownOnceValue(response: JsonObject, vararg keys: String): String? {
        for (key in keys) {
            val v = Phase3Logic.strOrNull(response, key)
            if (!v.isNullOrBlank()) return v
        }
        return null
    }

    /** Recovery-code display lines from a regeneration response:
     *  a plain list of codes when the handler returns one; the
     *  shape-only form (count + lengths) renders as a count line
     *  and never as invented codes. */
    fun recoveryCodeLines(response: JsonObject): List<String> {
        val codes = Phase3Logic.obj(response, "recoveryCodes")
        if (codes != null) {
            val count = Phase3Logic.int(codes, "count")
            return if (count != null) listOf("$count recovery codes regenerated.")
            else emptyList()
        }
        return Phase3Logic.arrRaw(response, "recoveryCodes")
            .mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
            .filter { it.isNotBlank() }
    }

    // ---- PARITY-1731 (1.7.31): the dead-write wirings. Every
    // helper below backs a control that previously did nothing
    // (the claims attach field) or an API write no screen called
    // (training completion, mileage link/unlink, per-count scan,
    // photo overlays) — the parity audit's Part 3 list. Bodies
    // follow the production handlers' own argument names.

    /** The warranty-claims attach target: the card's field is
     *  labeled "attach to first claim above" — the first claim
     *  in the payload, or null when the card lists none. */
    fun claimAttachTargetId(claimsData: JsonObject): Int? =
        Phase3Logic.arr(claimsData, "claims").firstOrNull()
            ?.let { Phase3Logic.int(it, "id") }

    /** The attach body from the card's vault-file field: the
     *  handler reads formFileId (a form document-vault id).
     *  Blank or non-numeric input is null — the caller prompts
     *  instead of calling. */
    fun claimAttachBody(vaultIdText: String): JsonObject? {
        val id = vaultIdText.trim().toIntOrNull() ?: return null
        return buildJsonObject { put("formFileId", id) }
    }

    /** Attached-document lines for one claim row (the payload's
     *  documents list: the vault file's display name when it has
     *  one, else its vault id). */
    fun claimDocumentLines(claim: JsonObject): List<String> =
        Phase3Logic.arr(claim, "documents").map { doc ->
            val name = Phase3Logic.str(doc, "fileName")
            val fid = Phase3Logic.int(doc, "formFileId")
            when {
                name.isNotBlank() -> "Attached: $name"
                fid != null -> "Attached: vault file #$fid"
                else -> "Attached document"
            }
        }

    /** A training completes only from in_progress — the handler
     *  refuses abandoned rows and no-ops completed ones, so the
     *  Complete action exists exactly where the state allows. */
    fun trainingCompletable(training: JsonObject): Boolean =
        Phase3Logic.str(training, "state") == "in_progress"

    /** The training-complete body: mintCert rides only when the
     *  person confirmed the completion mints a certification
     *  (the handler mints solely on that flag). */
    fun trainingCompleteBody(mintCert: Boolean): JsonObject =
        buildJsonObject { if (mintCert) put("mintCert", true) }

    /** The mileage-link body from the card's expense field: the
     *  handler reads expenseId (the vehicle rides the path).
     *  Blank or non-numeric input is null — prompt, don't call. */
    fun mileageLinkBody(expenseIdText: String): JsonObject? {
        val id = expenseIdText.trim().toIntOrNull() ?: return null
        return buildJsonObject { put("expenseId", id) }
    }

    /** The mileage-unlink body: the handler finds the link by
     *  linkId, which the equipment payload's mileage rows carry.
     *  (The path segment is the equipment id; the handler does
     *  not look links up by it.) */
    fun mileageUnlinkBody(link: JsonObject): JsonObject? {
        val id = Phase3Logic.int(link, "linkId") ?: return null
        return buildJsonObject { put("linkId", id) }
    }

    /** One linked-mileage line for an equipment row. */
    fun mileageLine(link: JsonObject): String {
        val parts = mutableListOf<String>()
        val miles = Phase3Logic.str(link, "miles")
        if (miles.isNotBlank()) parts += "$miles mi"
        val spentOn = Phase3Logic.str(link, "spentOn")
        if (spentOn.isNotBlank()) parts += spentOn
        val desc = Phase3Logic.str(link, "description")
        if (desc.isNotBlank()) parts += desc
        if (parts.isEmpty()) {
            val expenseId = Phase3Logic.int(link, "expenseId")
            if (expenseId != null) parts += "Expense #$expenseId"
        }
        return parts.joinToString(" · ")
    }

    /** The per-count scan body (the counts handler reads code;
     *  one tap counts one item, the handler's qty default). */
    fun countScanBody(code: String): JsonObject =
        buildJsonObject { put("code", code.trim()) }

    /** A count session accepts scans only while it is open (the
     *  handler refuses the rest; the button follows the state). */
    fun countScannable(session: JsonObject): Boolean =
        Phase3Logic.str(session, "status") == "open"

    /** The audit-export payload's csv field IS the full export:
     *  the handler builds the complete CSV text server-side
     *  (10,000-row cap) and returns it as one string beside
     *  count/firstId/lastId. Returned verbatim — the phone
     *  shares these exact bytes as the export file. Null when
     *  the payload carries no export. */
    fun auditExportCsv(data: JsonObject): String? =
        Phase3Logic.strOrNull(data, "csv")?.takeIf { it.isNotBlank() }

    /** The CSV's header row, for the card's one-line preview. */
    fun auditExportHeader(csv: String): String =
        csv.lineSequence().firstOrNull() ?: ""

    // ---- Photo overlays (b4g_photo_overlays): annotation is
    // data over the pristine photo — shapes with normalized
    // (0..1) coordinates, saved as whole overlay versions.

    /** The shape types the server validates, in editor order. */
    val OVERLAY_TYPES: List<String> =
        listOf("text", "circle", "rect", "arrow", "line", "path")

    /** The editor's annotation color: the Sentinel emerald. */
    const val OVERLAY_COLOR: String = "#00E676"

    /** One parsed shape for rendering. Points ride only on
     *  path shapes; the raw object is what saving round-trips,
     *  so a shape the editor cannot draw still survives a save. */
    data class OverlayShape(
        val type: String,
        val x: Double = 0.0,
        val y: Double = 0.0,
        val x2: Double = 0.0,
        val y2: Double = 0.0,
        val w: Double = 0.0,
        val h: Double = 0.0,
        val r: Double = 0.0,
        val text: String = "",
        val color: String = OVERLAY_COLOR,
        val points: List<Pair<Double, Double>> = emptyList(),
    )

    private fun shapeDouble(shape: JsonObject, key: String): Double =
        (shape[key] as? JsonPrimitive)?.doubleOrNull ?: 0.0

    /** Parse one raw shape object; unknown types return null
     *  for RENDERING only (the raw list is preserved as-is). */
    fun overlayShape(raw: JsonObject): OverlayShape? {
        val type = Phase3Logic.str(raw, "type").lowercase()
        if (type !in OVERLAY_TYPES) return null
        val points = Phase3Logic.arrRaw(raw, "points").mapNotNull { el ->
            val pair = el as? JsonArray ?: return@mapNotNull null
            val px = (pair.getOrNull(0) as? JsonPrimitive)?.doubleOrNull
            val py = (pair.getOrNull(1) as? JsonPrimitive)?.doubleOrNull
            if (px == null || py == null) null else px to py
        }
        return OverlayShape(
            type = type,
            x = shapeDouble(raw, "x"), y = shapeDouble(raw, "y"),
            x2 = shapeDouble(raw, "x2"), y2 = shapeDouble(raw, "y2"),
            w = shapeDouble(raw, "w"), h = shapeDouble(raw, "h"),
            r = shapeDouble(raw, "r"),
            text = Phase3Logic.str(raw, "text"),
            color = Phase3Logic.str(raw, "color").ifBlank { OVERLAY_COLOR },
            points = points,
        )
    }

    /** The raw shape objects of an overlay payload value (the
     *  GET answer's overlay field); empty when none. */
    fun overlayShapeObjects(overlay: JsonObject?): List<JsonObject> =
        if (overlay == null) emptyList() else Phase3Logic.arr(overlay, "shapes")

    private fun clamp01(v: Double): Double = v.coerceIn(0.0, 1.0)

    /** A new shape at a tapped point (normalized 0..1): a text
     *  label anchored at the tap, a circle marker centered on
     *  it, or a rectangle cornered a quarter-photo up-left of
     *  it. Coordinates clamp to the photo, inside the server's
     *  validation window. */
    fun overlayNewShape(
        type: String,
        tapX: Double,
        tapY: Double,
        text: String = "",
    ): JsonObject {
        val x = clamp01(tapX)
        val y = clamp01(tapY)
        return buildJsonObject {
            put("type", type)
            put("color", OVERLAY_COLOR)
            when (type) {
                "text" -> {
                    put("x", x); put("y", y); put("text", text.trim())
                }
                "circle" -> {
                    put("x", x); put("y", y); put("r", 0.10)
                }
                "rect" -> {
                    put("x", clamp01(x - 0.125)); put("y", clamp01(y - 0.125))
                    put("w", 0.25); put("h", 0.25)
                }
                else -> {
                    put("x", x); put("y", y)
                }
            }
        }
    }

    /** The save body: the whole overlay object, shapes as-is. */
    fun overlaySaveBody(shapes: List<JsonObject>): JsonObject =
        buildJsonObject {
            put("overlay", buildJsonObject {
                put("shapes", JsonArray(shapes))
            })
        }

    /** A shape's plain-language name for the editor's list. */
    fun overlayShapeLabel(raw: JsonObject): String {
        val shape = overlayShape(raw)
            ?: return Phase3Logic.str(raw, "type").ifBlank { "Shape" }
        return when (shape.type) {
            "text" -> "Label: ${shape.text}"
            "circle" -> "Circle marker"
            "rect" -> "Rectangle"
            "arrow" -> "Arrow"
            "line" -> "Line"
            "path" -> "Freehand path"
            else -> shape.type
        }
    }

    /** Law AI masked-state lines: provider / models / caps only.
     *  The payload carries no key value by construction (the
     *  handler masks it); this helper reads only the public
     *  fields web itself renders. */
    fun lawAiSummary(config: JsonObject): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        Phase3Logic.str(config, "provider").takeIf { it.isNotBlank() }
            ?.let { out += "Provider" to it }
        val configured = Phase3Logic.bool(config, "configured")
        if (configured != null) out += "Configured" to if (configured) "Yes" else "No"
        val cap = Phase3Logic.int(config, "dailyCap")
        if (cap != null) out += "Daily cap" to cap.toString()
        Phase3Logic.str(config, "freeNotice").takeIf { it.isNotBlank() }
            ?.let { out += "Tier" to it }
        return out
    }
}
