package net.sentinelsafeguard.app.ui

import kotlinx.serialization.json.JsonObject
import net.sentinelsafeguard.app.data.api.User
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * STRIPE-APP-2026-11-25 (Command App 1.7.29): pure
 * presentation logic for the Stripe mirror — the Admin →
 * Stripe panel and the Finance view. Everything here is a
 * direct transcription of the web shell's admStripe /
 * stripeFinView semantics over the /api/app/stripe/… twin
 * payloads, which are byte-identical to the web actions'
 * payloads:
 *
 *  - the public state (_stripe_public_state: configured /
 *    mode derived from the saved SECRET key's prefix —
 *    "test" | "live" | "" — / modeConsistent /
 *    publishableSet / webhookSecretSet / credential and test
 *    stamps / the account snapshot from the last successful
 *    connection test) — credential VALUES are never in any
 *    payload, by design;
 *  - the Finance payload (balance / payouts / charges /
 *    customers / invoices read LIVE from Stripe; each section
 *    carries its own error string, and one section's refusal
 *    never voids the others; amounts in CENTS with the
 *    payload's currency, as the server sends).
 */
object StripeLogic {

    // ---- Owner gate (Admin → Stripe) ----

    /** The panel renders only for the owner account. The app's
     *  signal is pub_user's ownerBadge (production carries the
     *  four badge booleans on both surfaces since head 179);
     *  the OWNER role string is the same fact in its older
     *  spelling, so either one shows the section. A non-owner
     *  session has neither — and the server refuses the twins
     *  regardless, so this gate is presentation, not the wall. */
    fun ownerVisible(user: User?): Boolean =
        user != null && (user.ownerBadge || user.role == "OWNER")

    // ---- Mode (the web panel's exact spellings) ----

    const val MODE_TEST = "test"
    const val MODE_LIVE = "live"

    /** The web detail grid's Mode cell: TEST / LIVE / —. */
    fun modeLabel(mode: String): String = when (mode) {
        MODE_TEST -> "TEST"
        MODE_LIVE -> "LIVE"
        else -> "—"
    }

    // ---- Public state ----

    data class Status(
        val configured: Boolean = false,
        val mode: String = "",
        val publishableSet: Boolean = false,
        val webhookSecretSet: Boolean = false,
        val modeConsistent: Boolean = true,
        val credsUpdatedAt: Long = 0,
        val lastTestAt: Long = 0,
        val lastTestOk: Boolean = false,
        val lastTestDetail: String = "",
        val accountId: String = "",
        val accountName: String = "",
        val accountEmail: String = "",
        val accountCountry: String = "",
        val chargesEnabled: Boolean = false,
        val payoutsEnabled: Boolean = false,
    ) {
        /** The account snapshot exists only after a successful
         *  connection test stored one. */
        val hasAccount: Boolean get() = accountId.isNotBlank()
    }

    /** The server's public Stripe state, parsed tolerantly —
     *  an absent field is the not-configured default, exactly
     *  as the web panel treats it. The Finance payload carries
     *  the same state at its top level, so one parser serves
     *  both surfaces. */
    fun parseStatus(obj: JsonObject?): Status {
        if (obj == null) return Status()
        return Status(
            configured = Phase3Logic.bool(obj, "configured") ?: false,
            mode = Phase3Logic.str(obj, "mode"),
            publishableSet = Phase3Logic.bool(obj, "publishableSet") ?: false,
            webhookSecretSet = Phase3Logic.bool(obj, "webhookSecretSet") ?: false,
            modeConsistent = Phase3Logic.bool(obj, "modeConsistent") ?: true,
            credsUpdatedAt = Phase3Logic.long(obj, "credsUpdatedAt") ?: 0,
            lastTestAt = Phase3Logic.long(obj, "lastTestAt") ?: 0,
            lastTestOk = Phase3Logic.bool(obj, "lastTestOk") ?: false,
            lastTestDetail = Phase3Logic.str(obj, "lastTestDetail"),
            accountId = Phase3Logic.str(obj, "accountId"),
            accountName = Phase3Logic.str(obj, "accountName"),
            accountEmail = Phase3Logic.str(obj, "accountEmail"),
            accountCountry = Phase3Logic.str(obj, "accountCountry"),
            chargesEnabled = Phase3Logic.bool(obj, "chargesEnabled") ?: false,
            payoutsEnabled = Phase3Logic.bool(obj, "payoutsEnabled") ?: false,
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

    /** Web's panel "Account" cell: name (or the account id)
     *  plus country when present; the dash with no snapshot. */
    fun accountText(status: Status): String =
        if (status.hasAccount) {
            status.accountName.ifBlank { status.accountId } +
                if (status.accountCountry.isNotBlank()) {
                    " · " + status.accountCountry
                } else {
                    ""
                }
        } else {
            "—"
        }

    /** Web's panel "Charges / payouts" cell; the dash until a
     *  snapshot exists. */
    fun chargesPayoutsText(status: Status): String =
        if (status.hasAccount) {
            (if (status.chargesEnabled) "charges on" else "charges off") +
                " · " +
                (if (status.payoutsEnabled) "payouts on" else "payouts off")
        } else {
            "—"
        }

    /** The Finance Account card's muted line: id · country ·
     *  email, each part only when present (web's order). */
    fun accountSubLine(status: Status): String =
        listOf(status.accountId, status.accountCountry, status.accountEmail)
            .filter { it.isNotBlank() }
            .joinToString(" · ")

    // ---- Money + dates (the web view's own formats) ----

    /** Web stripeMoney -> moneyC: USD, always two fraction
     *  digits; a null amount renders the dash (a row Stripe
     *  sent without an amount). The payload's currency code
     *  rides alongside where the web shows it (the Balance
     *  rows); the amount itself is formatted exactly as web. */
    fun money(cents: Long?): String {
        if (cents == null) return "—"
        val sign = if (cents < 0) "-" else ""
        val abs = Math.abs(cents)
        val dollars = NumberFormat.getNumberInstance(Locale.US).format(abs / 100)
        val rem = (abs % 100).toString().padStart(2, '0')
        return "$sign\$$dollars.$rem"
    }

    /** Web stripeDay: the locale date of an epoch-ms stamp,
     *  or the dash for a missing stamp. The app writes dates
     *  yyyy-MM-dd (the formatEpochMs discipline, date half). */
    fun dayText(ms: Long?): String =
        if (ms == null || ms <= 0) {
            "—"
        } else {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))
        }

    // ---- Finance payload ----

    data class BalanceAmount(
        val amountCents: Long?,
        val currency: String,
    )

    data class Balance(
        val available: List<BalanceAmount> = emptyList(),
        val pending: List<BalanceAmount> = emptyList(),
        val error: String? = null,
    )

    data class Payout(
        val id: String,
        val amountCents: Long?,
        val currency: String,
        val status: String,
        val arrivalMs: Long?,
        val createdMs: Long?,
        val method: String,
    )

    data class Charge(
        val id: String,
        val amountCents: Long?,
        val currency: String,
        val status: String,
        val paid: Boolean,
        val refunded: Boolean,
        val description: String,
        val customerId: String,
        val createdMs: Long?,
    ) {
        /** Web's description cell: the description, else the
         *  charge id, else the plain word. */
        val displayTitle: String
            get() = description.ifBlank { id.ifBlank { "Charge" } }
    }

    data class Customer(
        val id: String,
        val name: String,
        val email: String,
        val balanceCents: Long?,
        val currency: String,
        val createdMs: Long?,
    ) {
        /** Web's customer title fallback chain. */
        val displayName: String
            get() = name.ifBlank { email.ifBlank { id.ifBlank { "Customer" } } }

        /** Web shows a customer's balance only when Stripe
         *  reports a non-zero one (its truthiness check). */
        val showsBalance: Boolean
            get() = balanceCents != null && balanceCents != 0L
    }

    data class Invoice(
        val id: String,
        val number: String,
        val status: String,
        val amountDueCents: Long?,
        val amountPaidCents: Long?,
        val currency: String,
        val customerId: String,
        val createdMs: Long?,
        val dueMs: Long?,
    ) {
        /** Web's invoice title fallback chain. */
        val displayTitle: String
            get() = number.ifBlank { id.ifBlank { "Invoice" } }
    }

    data class Section<T>(
        val items: List<T> = emptyList(),
        val error: String? = null,
    )

    data class Finance(
        val authorized: Boolean = false,
        val state: Status = Status(),
        val balance: Balance = Balance(),
        val payouts: Section<Payout> = Section(),
        val charges: Section<Charge> = Section(),
        val customers: Section<Customer> = Section(),
        val invoices: Section<Invoice> = Section(),
    )

    /** The Finance gate, as the payload states it: the twin
     *  answers `authorized: true` only inside the invoices:read
     *  + employee gate. Anything else — a client-structure
     *  refusal body, a payload without the flag — renders NO
     *  money data, only the refusal line. */
    fun financeAuthorized(obj: JsonObject?): Boolean =
        obj != null && Phase3Logic.bool(obj, "authorized") == true

    /** A section's error rides as a string or JSON null; the
     *  blank/absent form is "no error". */
    private fun sectionError(obj: JsonObject?): String? =
        obj?.let { Phase3Logic.strOrNull(it, "error") }?.ifBlank { null }

    fun parseFinance(obj: JsonObject?): Finance {
        if (obj == null) return Finance()
        val balanceObj = Phase3Logic.obj(obj, "balance")
        fun amounts(key: String): List<BalanceAmount> =
            Phase3Logic.arr(balanceObj, key).map { r ->
                BalanceAmount(
                    amountCents = Phase3Logic.long(r, "amountCents"),
                    currency = Phase3Logic.str(r, "currency"),
                )
            }
        // Each list section is its own object {items, error}:
        // the items parse from inside it and the error stays
        // attached to that section alone.
        val payoutsObj = Phase3Logic.obj(obj, "payouts")
        val chargesObj = Phase3Logic.obj(obj, "charges")
        val customersObj = Phase3Logic.obj(obj, "customers")
        val invoicesObj = Phase3Logic.obj(obj, "invoices")
        return Finance(
            authorized = financeAuthorized(obj),
            state = parseStatus(obj),
            balance = Balance(
                available = amounts("available"),
                pending = amounts("pending"),
                error = sectionError(balanceObj),
            ),
            payouts = Section(
                items = Phase3Logic.arr(payoutsObj, "items").map { r ->
                    Payout(
                        id = Phase3Logic.str(r, "id"),
                        amountCents = Phase3Logic.long(r, "amountCents"),
                        currency = Phase3Logic.str(r, "currency"),
                        status = Phase3Logic.str(r, "status"),
                        arrivalMs = Phase3Logic.long(r, "arrivalMs"),
                        createdMs = Phase3Logic.long(r, "createdMs"),
                        method = Phase3Logic.str(r, "method"),
                    )
                },
                error = sectionError(payoutsObj),
            ),
            charges = Section(
                items = Phase3Logic.arr(chargesObj, "items").map { r ->
                    Charge(
                        id = Phase3Logic.str(r, "id"),
                        amountCents = Phase3Logic.long(r, "amountCents"),
                        currency = Phase3Logic.str(r, "currency"),
                        status = Phase3Logic.str(r, "status"),
                        paid = Phase3Logic.bool(r, "paid") ?: false,
                        refunded = Phase3Logic.bool(r, "refunded") ?: false,
                        description = Phase3Logic.str(r, "description"),
                        customerId = Phase3Logic.str(r, "customerId"),
                        createdMs = Phase3Logic.long(r, "createdMs"),
                    )
                },
                error = sectionError(chargesObj),
            ),
            customers = Section(
                items = Phase3Logic.arr(customersObj, "items").map { r ->
                    Customer(
                        id = Phase3Logic.str(r, "id"),
                        name = Phase3Logic.str(r, "name"),
                        email = Phase3Logic.str(r, "email"),
                        balanceCents = Phase3Logic.long(r, "balanceCents"),
                        currency = Phase3Logic.str(r, "currency"),
                        createdMs = Phase3Logic.long(r, "createdMs"),
                    )
                },
                error = sectionError(customersObj),
            ),
            invoices = Section(
                items = Phase3Logic.arr(invoicesObj, "items").map { r ->
                    Invoice(
                        id = Phase3Logic.str(r, "id"),
                        number = Phase3Logic.str(r, "number"),
                        status = Phase3Logic.str(r, "status"),
                        amountDueCents = Phase3Logic.long(r, "amountDueCents"),
                        amountPaidCents = Phase3Logic.long(r, "amountPaidCents"),
                        currency = Phase3Logic.str(r, "currency"),
                        customerId = Phase3Logic.str(r, "customerId"),
                        createdMs = Phase3Logic.long(r, "createdMs"),
                        dueMs = Phase3Logic.long(r, "dueMs"),
                    )
                },
                error = sectionError(invoicesObj),
            ),
        )
    }
}
