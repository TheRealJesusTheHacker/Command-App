package net.sentinelsafeguard.app

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import net.sentinelsafeguard.app.data.api.User
import net.sentinelsafeguard.app.ui.MirrorNav
import net.sentinelsafeguard.app.ui.StripeLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * STRIPE-APP-2026-11-25 logic pins: the public-state and
 * Finance payload parsing (shapes transcribed from the
 * production handlers _stripe_public_state /
 * a_getstripefinance), the owner gate for Admin → Stripe,
 * the Finance gate (no authorization flag → no data), the
 * per-section error isolation (one section's refusal never
 * voids the others), the web's money/date formats, and the
 * nav composition the release adds (Finance after Invoices;
 * the Admin Finance group after Law AI; STAFF and portal
 * shells carry neither Stripe surface).
 */
class StripeLogicTest {

    private fun obj(text: String) = Json.parseToJsonElement(text).jsonObject

    private fun user(role: String, ownerBadge: Boolean = false) = User(
        id = 1,
        displayName = "Test",
        role = role,
        ownerBadge = ownerBadge,
    )

    // ---- Owner gate ----

    @Test
    fun stripePanelIsOwnerOnly() {
        assertTrue(StripeLogic.ownerVisible(user("Client", ownerBadge = true)))
        assertTrue(StripeLogic.ownerVisible(user("OWNER")))
        assertFalse(StripeLogic.ownerVisible(user("Admin")))
        assertFalse(StripeLogic.ownerVisible(user("STAFF")))
        assertFalse(StripeLogic.ownerVisible(user("Client")))
        assertFalse(StripeLogic.ownerVisible(null))
    }

    // ---- Status parsing ----

    @Test
    fun statusParsesThePublicState() {
        val status = StripeLogic.parseStatus(
            obj(
                """{
                "authorized": true, "configured": true, "mode": "test",
                "publishableSet": true, "webhookSecretSet": false,
                "modeConsistent": true,
                "credsUpdatedAt": 1763000000000,
                "lastTestAt": 1763000100000, "lastTestOk": true,
                "lastTestDetail": "Stripe account read OK.",
                "accountId": "acct_123", "accountName": "Sentinel Safeguard",
                "accountEmail": "owner@example.test", "accountCountry": "US",
                "chargesEnabled": true, "payoutsEnabled": false
                }""",
            ),
        )
        assertTrue(status.configured)
        assertEquals("test", status.mode)
        assertEquals("TEST", StripeLogic.modeLabel(status.mode))
        assertTrue(status.publishableSet)
        assertFalse(status.webhookSecretSet)
        assertTrue(status.modeConsistent)
        assertEquals(1763000000000L, status.credsUpdatedAt)
        assertTrue(status.lastTestOk)
        assertTrue(StripeLogic.lastTestText(status).endsWith(" — OK"))
        assertTrue(StripeLogic.credentialsSetText(status).isNotBlank())
        assertTrue(status.hasAccount)
        assertEquals("Sentinel Safeguard · US", StripeLogic.accountText(status))
        assertEquals("charges on · payouts off", StripeLogic.chargesPayoutsText(status))
        assertEquals(
            "acct_123 · US · owner@example.test",
            StripeLogic.accountSubLine(status),
        )
    }

    @Test
    fun statusDefaultsAreTheNotConfiguredState() {
        val status = StripeLogic.parseStatus(obj("""{"configured": false}"""))
        assertFalse(status.configured)
        assertEquals("", status.mode)
        assertEquals("—", StripeLogic.modeLabel(status.mode))
        assertEquals("—", StripeLogic.credentialsSetText(status))
        assertEquals("—", StripeLogic.lastTestText(status))
        assertEquals("—", StripeLogic.accountText(status))
        assertEquals("—", StripeLogic.chargesPayoutsText(status))
        assertFalse(status.hasAccount)
        // A missing payload is the same not-configured state.
        assertEquals(status, StripeLogic.parseStatus(null))
    }

    @Test
    fun liveModeAndMismatchParseVerbatim() {
        val status = StripeLogic.parseStatus(
            obj(
                """{"configured": true, "mode": "live",
                "publishableSet": true, "webhookSecretSet": true,
                "modeConsistent": false}""",
            ),
        )
        assertEquals("LIVE", StripeLogic.modeLabel(status.mode))
        assertFalse(status.modeConsistent)
        assertTrue(status.webhookSecretSet)
    }

    @Test
    fun failedTestRendersTheFailedSuffix() {
        val status = StripeLogic.parseStatus(
            obj("""{"configured": true, "lastTestAt": 1763000100000, "lastTestOk": false}"""),
        )
        assertTrue(StripeLogic.lastTestText(status).endsWith(" — failed"))
    }

    // ---- Money + dates (the web view's formats) ----

    @Test
    fun moneyMatchesTheWebFormat() {
        assertEquals("$1,234.56", StripeLogic.money(123456))
        assertEquals("$1,000.00", StripeLogic.money(100000))
        assertEquals("$0.05", StripeLogic.money(5))
        assertEquals("-$25.50", StripeLogic.money(-2550))
        assertEquals("—", StripeLogic.money(null))
    }

    @Test
    fun dayTextRendersTheLocalDateOrTheDash() {
        assertEquals("—", StripeLogic.dayText(null))
        assertEquals("—", StripeLogic.dayText(0))
        val ms = 1763000000000L
        val expected = Instant.ofEpochMilli(ms)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .toString()
        assertEquals(expected, StripeLogic.dayText(ms))
    }

    // ---- Finance parsing + gate + error isolation ----

    private val financeBody = """{
        "authorized": true, "configured": true, "mode": "test",
        "publishableSet": true, "webhookSecretSet": true,
        "modeConsistent": true,
        "credsUpdatedAt": 1763000000000, "lastTestAt": 1763000100000,
        "lastTestOk": true, "lastTestDetail": "",
        "accountId": "acct_123", "accountName": "Sentinel Safeguard",
        "accountEmail": "", "accountCountry": "US",
        "chargesEnabled": true, "payoutsEnabled": true,
        "balance": {
            "available": [{"amountCents": 250000, "currency": "USD"}],
            "pending": [{"amountCents": 5000, "currency": "USD"}],
            "error": null},
        "payouts": {"items": [
            {"id": "po_1", "amountCents": 100000, "currency": "USD",
             "status": "paid", "arrivalMs": 1763000200000,
             "createdMs": 1762900000000, "method": "standard"}],
            "error": null},
        "charges": {"items": [
            {"id": "ch_1", "amountCents": 4200, "currency": "USD",
             "status": "succeeded", "paid": true, "refunded": false,
             "description": "Invoice payment", "customerId": "cus_1",
             "createdMs": 1763000300000}],
            "error": null},
        "customers": {"items": [
            {"id": "cus_1", "name": "Ada Client",
             "email": "ada@example.test", "balanceCents": 0,
             "currency": "USD", "createdMs": 1762000000000}],
            "error": null},
        "invoices": {"items": [
            {"id": "in_1", "number": "INV-001", "status": "open",
             "amountDueCents": 9900, "amountPaidCents": 0,
             "currency": "USD", "customerId": "cus_1",
             "createdMs": 1763000400000, "dueMs": 1763600000000}],
            "error": null}
    }"""

    @Test
    fun financeParsesAllFiveSections() {
        val fin = StripeLogic.parseFinance(obj(financeBody))
        assertTrue(fin.authorized)
        assertTrue(fin.state.configured)
        assertEquals("test", fin.state.mode)
        assertNull(fin.balance.error)
        assertEquals(1, fin.balance.available.size)
        assertEquals(250000L, fin.balance.available[0].amountCents)
        assertEquals("USD", fin.balance.available[0].currency)
        assertEquals("$2,500.00", StripeLogic.money(fin.balance.available[0].amountCents))
        assertEquals(5000L, fin.balance.pending[0].amountCents)
        assertEquals(1, fin.payouts.items.size)
        assertEquals("po_1", fin.payouts.items[0].id)
        assertEquals(1763000200000L, fin.payouts.items[0].arrivalMs)
        assertNull(fin.payouts.error)
        assertEquals(1, fin.charges.items.size)
        assertEquals("Invoice payment", fin.charges.items[0].displayTitle)
        assertTrue(fin.charges.items[0].paid)
        assertFalse(fin.charges.items[0].refunded)
        assertEquals(1, fin.customers.items.size)
        assertEquals("Ada Client", fin.customers.items[0].displayName)
        // Stripe reports a zero balance: the web hides it.
        assertFalse(fin.customers.items[0].showsBalance)
        assertEquals(1, fin.invoices.items.size)
        assertEquals("INV-001", fin.invoices.items[0].displayTitle)
        assertEquals(9900L, fin.invoices.items[0].amountDueCents)
        assertEquals(1763600000000L, fin.invoices.items[0].dueMs)
    }

    @Test
    fun oneSectionsErrorNeverVoidsTheOthers() {
        val body = financeBody.replace(
            """"charges": {"items": [
            {"id": "ch_1", "amountCents": 4200, "currency": "USD",
             "status": "succeeded", "paid": true, "refunded": false,
             "description": "Invoice payment", "customerId": "cus_1",
             "createdMs": 1763000300000}],
            "error": null}""",
            """"charges": {"items": [],
            "error": "Stripe refused: this key cannot read charges."}""",
        )
        assertFalse("fixture edit must land", body == financeBody)
        val fin = StripeLogic.parseFinance(obj(body))
        assertTrue(fin.authorized)
        assertEquals(
            "Stripe refused: this key cannot read charges.",
            fin.charges.error,
        )
        assertTrue(fin.charges.items.isEmpty())
        // Every other section parses whole.
        assertEquals(1, fin.balance.available.size)
        assertNull(fin.balance.error)
        assertEquals(1, fin.payouts.items.size)
        assertEquals(1, fin.customers.items.size)
        assertEquals(1, fin.invoices.items.size)
    }

    @Test
    fun unconfiguredFinanceCarriesEmptySectionsAndNoErrors() {
        // The server's not-configured answer: the public state
        // with configured=false and every section present but
        // empty, errors null — the view shows the connect card
        // and empty sections, never a refusal.
        val fin = StripeLogic.parseFinance(
            obj(
                """{
                "authorized": true, "configured": false, "mode": "",
                "balance": {"available": [], "pending": [], "error": null},
                "payouts": {"items": [], "error": null},
                "charges": {"items": [], "error": null},
                "customers": {"items": [], "error": null},
                "invoices": {"items": [], "error": null}
                }""",
            ),
        )
        assertTrue(fin.authorized)
        assertFalse(fin.state.configured)
        assertTrue(fin.balance.available.isEmpty())
        assertNull(fin.balance.error)
        assertNull(fin.charges.error)
        assertTrue(fin.invoices.items.isEmpty())
    }

    @Test
    fun financeWithoutTheAuthorizedFlagYieldsNoData() {
        assertFalse(StripeLogic.financeAuthorized(obj("""{"ok": false}""")))
        assertFalse(StripeLogic.financeAuthorized(null))
        val fin = StripeLogic.parseFinance(obj("""{"charges": {"items": []}}"""))
        assertFalse(fin.authorized)
        assertTrue(fin.charges.items.isEmpty())
    }

    // ---- Nav composition ----

    @Test
    fun financeSitsAfterInvoicesInTheMoneyGroup() {
        val money = MirrorNav.GROUPS.first { it.label == "Money" }
        val keys = money.views.map { it.key }
        assertEquals(
            listOf("invoices", "stripefin", "b3money", "b4etax"),
            keys,
        )
    }

    @Test
    fun adminStripeGroupSitsAfterLawAi() {
        val labels = MirrorNav.ADMIN_GROUPS.map { it.label }
        val lawAiAt = labels.indexOf("Law AI")
        assertTrue(lawAiAt >= 0)
        assertEquals("Finance", labels[lawAiAt + 1])
        val financeGroup = MirrorNav.ADMIN_GROUPS[lawAiAt + 1]
        assertEquals(listOf("stripe"), financeGroup.views.map { it.key })
        assertEquals("Stripe", financeGroup.views[0].label)
    }

    @Test
    fun staffAndPortalShellsCarryNoStripeSurfaces() {
        val staffKeys = MirrorNav.visibleGroups("STAFF", emptyMap(), taxOnly = false)
            .flatMap { it.views }.map { it.key }
        assertFalse("stripefin" in staffKeys)
        assertFalse("stripe" in MirrorNav.PORTAL_VIEWS.map { it.key })
        assertFalse("stripefin" in MirrorNav.PORTAL_VIEWS.map { it.key })
    }
}
