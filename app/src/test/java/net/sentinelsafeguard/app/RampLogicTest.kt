package net.sentinelsafeguard.app

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import net.sentinelsafeguard.app.data.api.User
import net.sentinelsafeguard.app.ui.MirrorNav
import net.sentinelsafeguard.app.ui.RampLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * RAMP-180 logic pins: the public-state and Finance payload
 * parsing (shapes transcribed from the web handlers in the
 * Phase 1 candidate tree), the owner gate for Admin → Ramp,
 * the Finance gate (no authorization flag → no data), the
 * web's money/date formats, and the nav composition the
 * release adds (Finance after Invoices; the Admin Finance
 * group after Law AI; STAFF and portal shells untouched).
 */
class RampLogicTest {

    private fun obj(text: String) = Json.parseToJsonElement(text).jsonObject

    private fun user(role: String, ownerBadge: Boolean = false) = User(
        id = 1,
        displayName = "Test",
        role = role,
        ownerBadge = ownerBadge,
    )

    // ---- Owner gate ----

    @Test
    fun rampPanelIsOwnerOnly() {
        assertTrue(RampLogic.ownerVisible(user("Client", ownerBadge = true)))
        assertTrue(RampLogic.ownerVisible(user("OWNER")))
        assertFalse(RampLogic.ownerVisible(user("Admin")))
        assertFalse(RampLogic.ownerVisible(user("STAFF")))
        assertFalse(RampLogic.ownerVisible(user("Client")))
        assertFalse(RampLogic.ownerVisible(null))
    }

    // ---- Status parsing ----

    @Test
    fun statusParsesThePublicState() {
        val status = RampLogic.parseStatus(
            obj(
                """{
                "authorized": true, "configured": true,
                "environment": "sandbox", "credsUpdatedAt": 1763000000000,
                "lastTestAt": 1763000100000, "lastTestOk": true,
                "lastTestDetail": "Token exchange and banking read OK.",
                "lastSyncAt": 1763000200000, "lastSyncDetail": "Sync complete.",
                "counts": {"accounts": 2, "transactions": 41,
                           "transfers": 3, "bills": 5}
                }""",
            ),
        )
        assertTrue(status.configured)
        assertEquals("sandbox", status.environment)
        assertEquals("Sandbox", RampLogic.environmentLabel(status.environment))
        assertEquals(1763000000000L, status.credsUpdatedAt)
        assertTrue(status.lastTestOk)
        assertTrue(RampLogic.lastTestText(status).endsWith(" — OK"))
        assertEquals(2, status.counts.accounts)
        assertEquals(41, status.counts.transactions)
        assertEquals(3, status.counts.transfers)
        assertEquals(5, status.counts.bills)
        assertTrue(RampLogic.credentialsSetText(status).isNotBlank())
        assertTrue(RampLogic.lastSyncText(status).isNotBlank())
    }

    @Test
    fun statusDefaultsAreTheNotConfiguredState() {
        val status = RampLogic.parseStatus(obj("""{"configured": false}"""))
        assertFalse(status.configured)
        assertEquals("production", status.environment)
        assertEquals("Production", RampLogic.environmentLabel(status.environment))
        assertEquals("—", RampLogic.credentialsSetText(status))
        assertEquals("—", RampLogic.lastTestText(status))
        assertEquals("—", RampLogic.lastSyncText(status))
        assertEquals(0, status.counts.accounts)
        // A missing payload is the same not-configured state.
        assertEquals(status, RampLogic.parseStatus(null))
        assertNull(RampLogic.lastSyncStamp(status))
    }

    @Test
    fun failedTestRendersTheFailedSuffix() {
        val status = RampLogic.parseStatus(
            obj("""{"configured": true, "lastTestAt": 1763000100000, "lastTestOk": false}"""),
        )
        assertTrue(RampLogic.lastTestText(status).endsWith(" — failed"))
    }

    // ---- Money + dates (the web view's formats) ----

    @Test
    fun moneyMatchesTheWebFormat() {
        assertEquals("$1,234.56", RampLogic.money(123456))
        assertEquals("$1,000.00", RampLogic.money(100000))
        assertEquals("$0.05", RampLogic.money(5))
        assertEquals("-$25.50", RampLogic.money(-2550))
        assertEquals("—", RampLogic.money(null))
    }

    @Test
    fun dateSliceTakesTheIsoDay() {
        assertEquals("2026-11-17", RampLogic.dateSlice("2026-11-17T08:30:00Z"))
        assertEquals("2026-11-17", RampLogic.dateSlice("2026-11-17"))
        assertEquals("—", RampLogic.dateSlice(""))
    }

    // ---- Finance parsing + gate ----

    private val financeBody = """{
        "authorized": true, "configured": true, "environment": "production",
        "lastSyncAt": 1763000200000, "lastSyncDetail": "",
        "counts": {"accounts": 1, "transactions": 2, "transfers": 1, "bills": 1},
        "accounts": [
            {"id": "a1", "type": "BUSINESS_CHECKING", "name": "Operating",
             "currency": "USD", "status": "ACTIVE",
             "balanceCents": 250000, "balanceDate": "2026-11-16",
             "balanceCurrency": "USD"},
            {"id": "a2", "type": "BUSINESS_SAVINGS", "name": "",
             "currency": "USD", "status": "",
             "balanceCents": null, "balanceDate": "", "balanceCurrency": "USD"}
        ],
        "transactions": [
            {"source": "banking", "id": "t1", "merchant": "Client Deposit",
             "category": "", "state": "COMPLETED", "amountCents": 50000,
             "currency": "USD", "occurredAt": "2026-11-16T10:00:00Z"},
            {"source": "card", "id": "t2", "merchant": "Office Store",
             "category": "Supplies", "state": "PENDING", "amountCents": 2599,
             "currency": "USD", "occurredAt": "2026-11-17T09:00:00Z"}
        ],
        "transfers": [
            {"id": "x1", "amountCents": 10000, "currency": "USD",
             "state": "COMPLETED", "createdAt": "2026-11-15T12:00:00Z"}
        ],
        "bills": [
            {"id": "b1", "vendor": "Utility Co", "amountCents": 7500,
             "currency": "USD", "status": "DUE", "dueDate": "2026-11-20",
             "issuedDate": "2026-11-01"}
        ]
    }"""

    @Test
    fun financeParsesAccountsActivityTransfersAndBills() {
        val fin = RampLogic.parseFinance(obj(financeBody))
        assertTrue(fin.authorized)
        assertTrue(fin.state.configured)
        assertEquals(2, fin.accounts.size)
        assertEquals("Operating", fin.accounts[0].displayName)
        assertEquals("BUSINESS_CHECKING · ACTIVE", fin.accounts[0].subLine)
        assertEquals(250000L, fin.accounts[0].balanceCents)
        assertEquals("$2,500.00", RampLogic.money(fin.accounts[0].balanceCents))
        // The unsynced account: null balance, name falls back to type.
        assertNull(fin.accounts[1].balanceCents)
        assertEquals("—", RampLogic.money(fin.accounts[1].balanceCents))
        assertEquals("BUSINESS_SAVINGS", fin.accounts[1].displayName)
        assertEquals(2, fin.transactions.size)
        assertTrue(fin.transactions[0].isBank)
        assertFalse(fin.transactions[1].isBank)
        assertEquals(1, fin.transfers.size)
        assertEquals(1, fin.bills.size)
        assertEquals("Utility Co", fin.bills[0].vendor)
        assertTrue(RampLogic.lastSyncStamp(fin.state) != null)
    }

    @Test
    fun financeWithoutTheAuthorizedFlagYieldsNoData() {
        // A refusal-shaped payload (or any body missing the
        // gate flag) parses to the closed state: the screen
        // renders the refusal line and nothing else.
        assertFalse(RampLogic.financeAuthorized(obj("""{"ok": false}""")))
        assertFalse(RampLogic.financeAuthorized(null))
        val fin = RampLogic.parseFinance(obj("""{"accounts": []}"""))
        assertFalse(fin.authorized)
        assertTrue(fin.accounts.isEmpty())
    }

    // ---- Nav composition ----

    @Test
    fun financeSitsAfterInvoicesInTheMoneyGroup() {
        val money = MirrorNav.GROUPS.first { it.label == "Money" }
        val keys = money.views.map { it.key }
        assertEquals(
            listOf("invoices", "rampfin", "b3money", "b4etax"),
            keys,
        )
    }

    @Test
    fun adminRampGroupSitsAfterLawAi() {
        val labels = MirrorNav.ADMIN_GROUPS.map { it.label }
        val lawAiAt = labels.indexOf("Law AI")
        assertTrue(lawAiAt >= 0)
        assertEquals("Finance", labels[lawAiAt + 1])
        val financeGroup = MirrorNav.ADMIN_GROUPS[lawAiAt + 1]
        assertEquals(listOf("ramp"), financeGroup.views.map { it.key })
        assertEquals("Ramp", financeGroup.views[0].label)
    }

    @Test
    fun staffAndPortalShellsCarryNoRampSurfaces() {
        val staffKeys = MirrorNav.visibleGroups("STAFF", emptyMap(), taxOnly = false)
            .flatMap { it.views }.map { it.key }
        assertFalse("rampfin" in staffKeys)
        assertFalse("ramp" in MirrorNav.PORTAL_VIEWS.map { it.key })
        assertFalse("rampfin" in MirrorNav.PORTAL_VIEWS.map { it.key })
    }
}
