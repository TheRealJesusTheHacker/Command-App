package net.sentinelsafeguard.app.ui

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

/**
 * GRIEVANCE-2026-11-21 (Command App 1.7.27): the grievance
 * vocabulary and rules, mirroring the web shell's grievance
 * block and the server contract (GRIEVANCES-2026-11-21
 * RECORD §6) — the closed category select, the status words,
 * the admin gate, and the form limits, all in one pure place
 * the unit suite pins.
 */
object GrievanceLogic {

    /** The closed category select, verbatim and in web's
     *  order — the server stores the value exactly as sent. */
    val CATEGORIES: List<String> = listOf(
        "Scheduling",
        "Pay",
        "Coworker conduct",
        "Supervisor conduct",
        "Safety",
        "Equipment",
        "Other",
    )

    const val STATUS_OPEN = "open"
    const val STATUS_UNDER_REVIEW = "under_review"
    const val STATUS_RESOLVED = "resolved"

    /** The status vocabulary, in the queue filter's order. */
    val STATUSES: List<String> = listOf(STATUS_OPEN, STATUS_UNDER_REVIEW, STATUS_RESOLVED)

    const val DETAILS_MAX = 5000
    const val OUTCOME_MAX = 2000
    const val ADMIN_ACTION_MAX = 4000

    /** The plain-language status chip — web's GRV_STATUS_LABEL
     *  map; an unknown value renders as itself, never blank. */
    fun statusLabel(status: String): String = when (status) {
        STATUS_OPEN -> "Open"
        STATUS_UNDER_REVIEW -> "Under review"
        STATUS_RESOLVED -> "Resolved"
        else -> status
    }

    /** The status behind a picker label, or null. */
    fun statusForLabel(label: String): String? =
        STATUSES.firstOrNull { statusLabel(it) == label }

    /** The queue filter's labels, All first (web's select). */
    val FILTER_LABELS: List<String> = listOf("All", "Open", "Under review", "Resolved")

    /** The filter value behind a label — null for All, which
     *  sends NO query param (an invalid value is never sent:
     *  the server would ignore it, the app doesn't emit it). */
    fun filterValue(label: String): String? = when (label) {
        "All" -> null
        else -> statusForLabel(label)
    }

    /** The label for a filter value (null = All). */
    fun filterLabel(value: String?): String =
        value?.let { statusLabel(it) } ?: "All"

    /**
     * Whether the signed-in session may see Grievance
     * Tickets. The signal is the /api/app/me payload's
     * `user.role`: the OWNER or Admin role — the web shell's
     * own gate (its queue additionally admits an admin:write
     * permission the app payload does not carry; the server
     * stays the real gate and the queue screen renders its
     * refusal plainly). The predicate matches
     * [SocialLogic.isAdminRole], the app's standing
     * admin-role reading.
     */
    fun queueVisible(role: String?): Boolean =
        role != null &&
            (role.equals("OWNER", ignoreCase = true) || role.equals("Admin", ignoreCase = true))

    /** Empty when [value] is empty, else a REAL YYYY-MM-DD
     *  calendar date — "2026-02-30" is not a date, and
     *  "18/11/2026" is not the wire shape. */
    fun isRealDateOrEmpty(value: String): Boolean {
        val v = value.trim()
        if (v.isEmpty()) return true
        if (!DATE_SHAPE.matches(v)) return false
        return try {
            LocalDate.parse(v, STRICT_ISO)
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * The filing form's rules, mirroring the server contract:
     * a category from the closed select, details present and
     * within the limit, the outcome within its limit, and the
     * incident date a real date or empty. Returns the first
     * problem in plain words, or null when the form may file.
     * (The server re-checks every one of these and its 403
     * words win if they ever disagree.)
     */
    fun formError(
        category: String,
        details: String,
        incidentDate: String,
        desiredOutcome: String,
    ): String? = when {
        category !in CATEGORIES -> "Pick what the grievance is about."
        details.isBlank() -> "Describe what happened — the details can't be empty."
        details.length > DETAILS_MAX -> "Details are limited to 5,000 characters."
        desiredOutcome.length > OUTCOME_MAX ->
            "The outcome you're asking for is limited to 2,000 characters."
        !isRealDateOrEmpty(incidentDate) -> "The incident date must be a real date."
        else -> null
    }

    /** The handle form's rules: a known status, and the
     *  action taken within its limit. */
    fun handleError(status: String, adminAction: String): String? = when {
        status !in STATUSES -> "Pick a status."
        adminAction.length > ADMIN_ACTION_MAX ->
            "The action taken is limited to 4,000 characters."
        else -> null
    }

    private val DATE_SHAPE = Regex("""\d{4}-\d{2}-\d{2}""")
    private val STRICT_ISO: DateTimeFormatter =
        DateTimeFormatter.ISO_LOCAL_DATE.withResolverStyle(ResolverStyle.STRICT)
}
