package net.sentinelsafeguard.app.ui

import kotlinx.serialization.json.JsonObject
import net.sentinelsafeguard.app.data.api.User
import java.text.NumberFormat
import java.util.Locale

/**
 * RAMP-180 (Command App 1.7.10): pure presentation logic for
 * the Ramp mirror — the Admin → Ramp panel and the Finance
 * view. Everything here is a direct transcription of the web
 * shell's admRamp / rampfin semantics (Ramp Phase 1, migration
 * 0180_ramp) over the /api/app/ramp/… twin payloads, which are
 * byte-identical to the web actions' payloads:
 *
 *  - the public state (configured / environment / credential
 *    and test / sync stamps / synced-record counts) — the
 *    credential VALUES are never in any payload, by design;
 *  - the Finance payload (accounts with their latest daily
 *    available balance, recent banking + card activity,
 *    transfers, bills — amounts in CENTS, as the server sends).
 */
object RampLogic {

    // ---- Owner gate (Admin → Ramp) ----

    /** The panel renders only for the owner account. The app's
     *  signal is pub_user's ownerBadge (production carries the
     *  four badge booleans on both surfaces since head 179);
     *  the OWNER role string is the same fact in its older
     *  spelling, so either one shows the section. A non-owner
     *  session has neither — and the server refuses the twins
     *  regardless, so this gate is presentation, not the wall. */
    fun ownerVisible(user: User?): Boolean =
        user != null && (user.ownerBadge || user.role == "OWNER")

    // ---- Environment (the web's exact values) ----

    const val ENV_PRODUCTION = "production"
    const val ENV_SANDBOX = "sandbox"
    val ENVIRONMENTS: List<String> = listOf(ENV_PRODUCTION, ENV_SANDBOX)

    fun environmentLabel(environment: String): String =
        if (environment == ENV_SANDBOX) "Sandbox" else "Production"

    // ---- Public state ----

    data class Counts(
        val accounts: Int = 0,
        val transactions: Int = 0,
        val transfers: Int = 0,
        val bills: Int = 0,
    )

    data class Status(
        val configured: Boolean = false,
        val environment: String = ENV_PRODUCTION,
        val credsUpdatedAt: Long = 0,
        val lastTestAt: Long = 0,
        val lastTestOk: Boolean = false,
        val lastTestDetail: String = "",
        val lastSyncAt: Long = 0,
        val lastSyncDetail: String = "",
        val counts: Counts = Counts(),
    )

    /** The server's public Ramp state, parsed tolerantly — an
     *  absent field is the not-configured default, exactly as
     *  the web panel treats it. */
    fun parseStatus(obj: JsonObject?): Status {
        if (obj == null) return Status()
        val countsObj = Phase3Logic.obj(obj, "counts")
        return Status(
            configured = Phase3Logic.bool(obj, "configured") ?: false,
            environment = Phase3Logic.str(obj, "environment")
                .ifBlank { ENV_PRODUCTION },
            credsUpdatedAt = Phase3Logic.long(obj, "credsUpdatedAt") ?: 0,
            lastTestAt = Phase3Logic.long(obj, "lastTestAt") ?: 0,
            lastTestOk = Phase3Logic.bool(obj, "lastTestOk") ?: false,
            lastTestDetail = Phase3Logic.str(obj, "lastTestDetail"),
            lastSyncAt = Phase3Logic.long(obj, "lastSyncAt") ?: 0,
            lastSyncDetail = Phase3Logic.str(obj, "lastSyncDetail"),
            counts = Counts(
                accounts = countsObj?.let { Phase3Logic.int(it, "accounts") } ?: 0,
                transactions = countsObj?.let { Phase3Logic.int(it, "transactions") } ?: 0,
                transfers = countsObj?.let { Phase3Logic.int(it, "transfers") } ?: 0,
                bills = countsObj?.let { Phase3Logic.int(it, "bills") } ?: 0,
            ),
        )
    }

    /** Web's "Credentials set" cell: the stamp, or the dash. */
    fun credentialsSetText(status: Status): String =
        if (status.credsUpdatedAt > 0) formatEpochMs(status.credsUpdatedAt) else "—"

    /** Web's "Last connection test" cell: stamp + verdict. */
    fun lastTestText(status: Status): String =
        if (status.lastTestAt > 0) {
            formatEpochMs(status.lastTestAt) +
                if (status.lastTestOk) " — OK" else " — failed"
        } else {
            "—"
        }

    /** Web's "Last sync" cell. */
    fun lastSyncText(status: Status): String =
        if (status.lastSyncAt > 0) formatEpochMs(status.lastSyncAt) else "—"

    // ---- Money + dates (the web view's own formats) ----

    /** Web rampMoney: USD, always two fraction digits; a null
     *  amount renders the dash (an account with no balance
     *  synced yet). */
    fun money(cents: Long?): String {
        if (cents == null) return "—"
        val sign = if (cents < 0) "-" else ""
        val abs = Math.abs(cents)
        val dollars = NumberFormat.getNumberInstance(Locale.US).format(abs / 100)
        val rem = (abs % 100).toString().padStart(2, '0')
        return "$sign\$$dollars.$rem"
    }

    /** Web's date cells take the ISO string's first 10 chars. */
    fun dateSlice(raw: String): String =
        if (raw.length >= 10) raw.substring(0, 10) else raw.ifBlank { "—" }

    // ---- Finance payload ----

    data class Account(
        val id: String,
        val type: String,
        val name: String,
        val status: String,
        val balanceCents: Long?,
        val balanceDate: String,
    ) {
        /** Web's account title fallback chain. */
        val displayName: String
            get() = name.ifBlank { type.ifBlank { "" } }

        /** Web's muted line under the name: "{type}{ · status}". */
        val subLine: String
            get() = type + if (status.isNotBlank()) " · $status" else ""
    }

    data class Activity(
        val source: String,
        val merchant: String,
        val category: String,
        val state: String,
        val amountCents: Long?,
        val occurredAt: String,
    ) {
        /** Web labels banking rows "Bank", everything else "Card". */
        val isBank: Boolean get() = source == "banking"
    }

    data class Transfer(
        val amountCents: Long?,
        val state: String,
        val createdAt: String,
    )

    data class Bill(
        val vendor: String,
        val amountCents: Long?,
        val status: String,
        val dueDate: String,
    )

    data class Finance(
        val authorized: Boolean = false,
        val state: Status = Status(),
        val accounts: List<Account> = emptyList(),
        val transactions: List<Activity> = emptyList(),
        val transfers: List<Transfer> = emptyList(),
        val bills: List<Bill> = emptyList(),
    )

    /** The Finance gate, as the payload states it: the twin
     *  answers `authorized: true` only inside the invoices:read
     *  gate. Anything else — a client-structure refusal body, a
     *  payload without the flag — renders NO bank data, only
     *  the refusal line. */
    fun financeAuthorized(obj: JsonObject?): Boolean =
        obj != null && Phase3Logic.bool(obj, "authorized") == true

    fun parseFinance(obj: JsonObject?): Finance {
        if (obj == null) return Finance()
        return Finance(
            authorized = financeAuthorized(obj),
            state = parseStatus(obj),
            accounts = Phase3Logic.arr(obj, "accounts").map { a ->
                Account(
                    id = Phase3Logic.str(a, "id"),
                    type = Phase3Logic.str(a, "type"),
                    name = Phase3Logic.str(a, "name"),
                    status = Phase3Logic.str(a, "status"),
                    balanceCents = Phase3Logic.long(a, "balanceCents"),
                    balanceDate = Phase3Logic.str(a, "balanceDate"),
                )
            },
            transactions = Phase3Logic.arr(obj, "transactions").map { t ->
                Activity(
                    source = Phase3Logic.str(t, "source"),
                    merchant = Phase3Logic.str(t, "merchant"),
                    category = Phase3Logic.str(t, "category"),
                    state = Phase3Logic.str(t, "state"),
                    amountCents = Phase3Logic.long(t, "amountCents"),
                    occurredAt = Phase3Logic.str(t, "occurredAt"),
                )
            },
            transfers = Phase3Logic.arr(obj, "transfers").map { t ->
                Transfer(
                    amountCents = Phase3Logic.long(t, "amountCents"),
                    state = Phase3Logic.str(t, "state"),
                    createdAt = Phase3Logic.str(t, "createdAt"),
                )
            },
            bills = Phase3Logic.arr(obj, "bills").map { b ->
                Bill(
                    vendor = Phase3Logic.str(b, "vendor"),
                    amountCents = Phase3Logic.long(b, "amountCents"),
                    status = Phase3Logic.str(b, "status"),
                    dueDate = Phase3Logic.str(b, "dueDate"),
                )
            },
        )
    }

    /** The accounts-card footer's stamp half ("Last sync: …"
     *  is the screen's resource): the formatted stamp plus the
     *  sync detail when the payload carries one; null when no
     *  sync has ever run (the screen renders "never"). */
    fun lastSyncStamp(state: Status): String? =
        if (state.lastSyncAt > 0) {
            formatEpochMs(state.lastSyncAt) +
                if (state.lastSyncDetail.isNotBlank()) " — " + state.lastSyncDetail else ""
        } else {
            null
        }
}
