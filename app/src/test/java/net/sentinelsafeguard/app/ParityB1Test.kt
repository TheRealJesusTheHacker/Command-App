package net.sentinelsafeguard.app

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.sentinelsafeguard.app.config.ApiConfig
import net.sentinelsafeguard.app.data.api.ApiException
import net.sentinelsafeguard.app.data.api.HttpResponse
import net.sentinelsafeguard.app.data.api.SentinelApi
import net.sentinelsafeguard.app.data.api.User
import net.sentinelsafeguard.app.data.api.approveOnboarding
import net.sentinelsafeguard.app.data.api.changePassphrase
import net.sentinelsafeguard.app.data.api.onboardingQueue
import net.sentinelsafeguard.app.data.api.partnerProfile
import net.sentinelsafeguard.app.data.api.partners
import net.sentinelsafeguard.app.data.api.reissueSetup
import net.sentinelsafeguard.app.data.api.rejectOnboarding
import net.sentinelsafeguard.app.data.api.resetMemberTotp
import net.sentinelsafeguard.app.data.api.sendResetLink
import net.sentinelsafeguard.app.data.api.setMemberBadge
import net.sentinelsafeguard.app.data.api.totpConfirm
import net.sentinelsafeguard.app.data.api.totpEnroll
import net.sentinelsafeguard.app.ui.MirrorCopy
import net.sentinelsafeguard.app.ui.MirrorNav
import net.sentinelsafeguard.app.ui.ParityB1Logic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * APP-PARITY-B1-2026-11-30 wire + logic pins for Command App
 * 1.7.32 (parity Batch 1 — people & access), against the
 * FROZEN contract (APP-PARITY-CONTRACT-2026-11-30 §1):
 * every new route's path + exact body keys; the pre-auth
 * legs ride NO token; the handlers' refusals surface
 * verbatim (the badge owner lock, the reject-note rule, the
 * unified pre-auth refusals, the shared 429); the shaping
 * logic reads server facts only (partner rows, badge specs
 * keyed to the server's _BADGES table, the onboarding
 * lines); the forced-flow routing mirrors the contract's
 * confinement order; and the sources carry the standing
 * hygiene (no owner-badge write control, no web-deferral
 * copy left in AppRoot, no secret sink).
 */
class ParityB1Test {

    private fun apiWith(
        status: Int = 200,
        responseBody: String = """{"ok":true}""",
    ): Pair<SentinelApi, FakeTransport> {
        val transport = FakeTransport { HttpResponse(status, responseBody) }
        val api = SentinelApi(ApiConfig("https://command.example.test", "", ""), transport)
            .also { it.deviceToken = "device-token" }
        return api to transport
    }

    private fun bodyKeys(body: String?): Set<String> =
        Json.parseToJsonElement(body ?: "{}").jsonObject.keys

    // ---- Wire shape ----

    @Test
    fun batch1EndpointsHitTheContractPaths() = runTest {
        val (api, t) = apiWith(
            responseBody = """{"ok":true,"message":"Done."}""",
        )
        api.partners()
        api.partnerProfile(5)
        api.setMemberBadge(7, "admin", true)
        api.onboardingQueue()
        api.approveOnboarding(3)
        api.rejectOnboarding(3, "Not a fit.")
        api.sendResetLink(7)
        api.reissueSetup(7)
        api.resetMemberTotp(7)
        api.changePassphrase("old-passphrase", "New-passphrase1")
        api.totpEnroll()
        api.totpConfirm("123456")
        api.redeemInvite("CODE-1", "New Person", "New-passphrase1")
        api.activateAccount("setup-token", "New-passphrase1")
        api.recoveryReset("REC-CODE-1", "New-passphrase1")
        assertEquals(
            listOf(
                "GET /api/app/partners",
                "GET /api/app/partners/5",
                "POST /api/app/admin/members/7/badge",
                "GET /api/app/onboarding-queue",
                "POST /api/app/onboarding-queue/3/approve",
                "POST /api/app/onboarding-queue/3/reject",
                "POST /api/app/employees/7/send-reset-link",
                "POST /api/app/employees/7/reissue-setup",
                "POST /api/app/employees/7/reset-totp",
                "POST /api/app/account/passphrase",
                "POST /api/app/account/totp/enroll",
                "POST /api/app/account/totp/confirm",
                "POST /api/app/auth/redeeminvite",
                "POST /api/app/auth/activateaccount",
                "POST /api/app/auth/recoveryreset",
            ),
            t.requests.map { "${it.method} ${it.path}" },
        )
    }

    @Test
    fun badgeBodyCarriesExactlyBadgeAndBooleanValue() = runTest {
        val (api, t) = apiWith()
        api.setMemberBadge(7, "dev", false)
        val body = Json.parseToJsonElement(t.requests.single().body!!).jsonObject
        assertEquals(setOf("badge", "value"), body.keys)
        assertEquals("dev", body["badge"]!!.jsonPrimitive.content)
        assertEquals("false", body["value"]!!.jsonPrimitive.content)
    }

    @Test
    fun onboardingBodiesMatchTheHandlers() = runTest {
        val (api, t) = apiWith()
        api.approveOnboarding(3)
        api.rejectOnboarding(3, "Missing details.")
        // Approve sends no edited payload — the handler
        // applies the stored one in one transaction.
        assertEquals("{}", t.requests[0].body)
        assertEquals(setOf("note"), bodyKeys(t.requests[1].body))
        assertEquals(
            "Missing details.",
            Json.parseToJsonElement(t.requests[1].body!!)
                .jsonObject["note"]!!.jsonPrimitive.content,
        )
    }

    @Test
    fun accountBodiesCarryExactlyTheContractFields() = runTest {
        val (api, t) = apiWith()
        api.changePassphrase("old", "new")
        api.totpConfirm("123456")
        assertEquals(
            setOf("currentPassphrase", "newPassphrase"),
            bodyKeys(t.requests[0].body),
        )
        assertEquals(setOf("code"), bodyKeys(t.requests[1].body))
    }

    @Test
    fun preAuthBodiesCarryExactlyTheContractFields() = runTest {
        val (api, t) = apiWith(
            responseBody = """{"ok":true,"message":"Done."}""",
        )
        api.redeemInvite("CODE-1", "New Person", "New-passphrase1")
        api.activateAccount("setup-token", "New-passphrase1")
        api.recoveryReset("REC-CODE-1", "New-passphrase1")
        assertEquals(
            setOf("code", "displayName", "passphrase"),
            bodyKeys(t.requests[0].body),
        )
        assertEquals(setOf("token", "newPassphrase"), bodyKeys(t.requests[1].body))
        assertEquals(
            setOf("recoveryCode", "newPassphrase"),
            bodyKeys(t.requests[2].body),
        )
    }

    @Test
    fun preAuthLegsRideNoToken() = runTest {
        val (api, t) = apiWith(
            responseBody = """{"ok":true,"message":"Done."}""",
        )
        api.redeemInvite("CODE-1", "New Person", "New-passphrase1")
        api.activateAccount("setup-token", "New-passphrase1")
        api.recoveryReset("REC-CODE-1", "New-passphrase1")
        // The client HOLDS a device token (apiWith sets one);
        // the pre-auth legs must not send it — the handlers
        // are unauthenticated by contract.
        t.requests.forEach { req ->
            assertFalse(
                "pre-auth request carried an Authorization header",
                req.headers.containsKey("Authorization"),
            )
        }
    }

    @Test
    fun authenticatedLegsRideTheToken() = runTest {
        val (api, t) = apiWith()
        api.partners()
        api.setMemberBadge(7, "admin", true)
        t.requests.forEach { req ->
            assertEquals(
                "Bearer device-token",
                req.headers["Authorization"],
            )
        }
    }

    // ---- Verbatim refusals ----

    private suspend fun refusalMessage(status: Int, body: String, call: suspend (SentinelApi) -> Unit): String {
        val (api, _) = apiWith(status, body)
        try {
            call(api)
            fail("expected ApiException")
        } catch (e: ApiException) {
            return e.message ?: ""
        }
        error("unreachable")
    }

    @Test
    fun badgeOwnerLockRefusalIsVerbatim() = runTest {
        val msg = refusalMessage(
            403,
            """{"ok":false,"authorized":false,"message":"Owner only — badges are granted by the owner personally."}""",
        ) { it.setMemberBadge(7, "admin", true) }
        assertEquals(
            "Owner only — badges are granted by the owner personally.",
            msg,
        )
    }

    @Test
    fun badgeOwnerSeatRefusalsAreVerbatim() = runTest {
        val msg = refusalMessage(
            403,
            """{"ok":false,"authorized":false,"message":"The Owner badge sits on the owner account only."}""",
        ) { it.setMemberBadge(7, "owner", true) }
        assertEquals("The Owner badge sits on the owner account only.", msg)
    }

    @Test
    fun rejectNoteRefusalIsVerbatim() = runTest {
        val msg = refusalMessage(
            403,
            """{"ok":false,"authorized":false,"message":"A rejection needs a note — the client sees that something was declined and why."}""",
        ) { it.rejectOnboarding(3, "") }
        assertEquals(
            "A rejection needs a note — the client sees that something was declined and why.",
            msg,
        )
    }

    @Test
    fun resetLinkSelfRefusalIsVerbatim() = runTest {
        val msg = refusalMessage(
            403,
            """{"ok":false,"authorized":false,"message":"Use Change passphrase or a recovery code for your own account."}""",
        ) { it.sendResetLink(1) }
        assertEquals(
            "Use Change passphrase or a recovery code for your own account.",
            msg,
        )
    }

    @Test
    fun passphraseRefusalsAreVerbatim() = runTest {
        val wrong = refusalMessage(
            403,
            """{"ok":false,"authorized":false,"message":"Current passphrase does not match."}""",
        ) { it.changePassphrase("wrong", "New-passphrase1") }
        assertEquals("Current passphrase does not match.", wrong)
        val weak = refusalMessage(
            403,
            """{"ok":false,"authorized":false,"message":"Passphrase must be 12+ chars with lower, upper, and a digit."}""",
        ) { it.changePassphrase("old", "weak") }
        assertEquals(
            "Passphrase must be 12+ chars with lower, upper, and a digit.",
            weak,
        )
    }

    @Test
    fun totpConfirmRefusalsAreVerbatim() = runTest {
        val msg = refusalMessage(
            403,
            """{"ok":false,"authorized":false,"message":"No two-factor enrollment is in progress — start enrollment first."}""",
        ) { it.totpConfirm("123456") }
        assertEquals(
            "No two-factor enrollment is in progress — start enrollment first.",
            msg,
        )
    }

    @Test
    fun preAuthUnifiedRefusalsAreVerbatim() = runTest {
        val invite = refusalMessage(
            403,
            """{"ok":false,"message":"Invalid or used invite code."}""",
        ) { it.redeemInvite("BAD", "Name", "New-passphrase1") }
        assertEquals("Invalid or used invite code.", invite)
        val activation = refusalMessage(
            403,
            """{"ok":false,"message":"That setup link is invalid or has expired. Ask the admin to resend it."}""",
        ) { it.activateAccount("BAD", "New-passphrase1") }
        assertEquals(
            "That setup link is invalid or has expired. Ask the admin to resend it.",
            activation,
        )
        val recovery = refusalMessage(
            403,
            """{"ok":false,"message":"Invalid or used recovery code."}""",
        ) { it.recoveryReset("BAD", "New-passphrase1") }
        assertEquals("Invalid or used recovery code.", recovery)
    }

    @Test
    fun preAuthThrottleIsVerbatim() = runTest {
        val msg = refusalMessage(
            429,
            """{"ok":false,"message":"Too many attempts — please try again later."}""",
        ) { it.redeemInvite("CODE-1", "Name", "New-passphrase1") }
        assertEquals("Too many attempts — please try again later.", msg)
    }

    @Test
    fun preAuthSuccessParsesTheHandlersAnswer() = runTest {
        val (api, _) = apiWith(
            200,
            """{"ok":true,"message":"Account created.","id":42}""",
        )
        val r = api.redeemInvite("CODE-1", "New Person", "New-passphrase1")
        assertTrue(r.ok)
        assertEquals("Account created.", r.message)
        assertEquals(42, r.id)
    }

    // ---- Partners logic ----

    private val partnersBody = """
        {"ok":true,"partners":[
          {"id":5,"legalName":"Central Systems IT","dba":"","contactName":"John Vasquez",
           "type":"Corporate","industry":"IT services","stage":"Active partner","archivedAt":null},
          {"id":272,"legalName":"Tallo","dba":"Tallo LLC","contactName":"",
           "type":"Corporate","industry":"","stage":"Lead","archivedAt":1730000000000},
          {"legalName":"No id row"}]}
    """.trimIndent()

    @Test
    fun partnerRowsShapeFromThePayload() {
        val payload = Json.parseToJsonElement(partnersBody).jsonObject
        val rows = ParityB1Logic.partnerRows(payload)
        // The id-less row drops; the other two shape fully.
        assertEquals(2, rows.size)
        assertEquals("Central Systems IT", rows[0].name)
        assertEquals(
            "John Vasquez · Corporate · IT services",
            rows[0].subtitle,
        )
        assertFalse(rows[0].archived)
        assertEquals("Tallo", rows[1].name)
        assertTrue(rows[1].archived)
    }

    @Test
    fun partnerRecordReadsTheHonestNullShape() {
        val withPartner = Json.parseToJsonElement(
            """{"ok":true,"partner":{"id":5,"legalName":"Central Systems IT"}}""",
        ).jsonObject
        assertEquals(
            "Central Systems IT",
            ParityB1Logic.partnerRecord(withPartner)?.get("legalName")
                ?.jsonPrimitive?.content,
        )
        val nullPartner = Json.parseToJsonElement(
            """{"ok":true,"partner":null}""",
        ).jsonObject
        assertNull(ParityB1Logic.partnerRecord(nullPartner))
    }

    // ---- Badge logic ----

    @Test
    fun badgeSpecsMatchTheServersTable() {
        // The server's _BADGES table: keys owner|admin|
        // verified|dev, labels Owner / Admin / Sentinel
        // Verified / Sentinel Verified Dev, state on the
        // pub_user booleans.
        assertEquals(
            listOf("owner", "admin", "verified", "dev"),
            ParityB1Logic.ALL_BADGES.map { it.key },
        )
        assertEquals(
            listOf("Owner", "Admin", "Sentinel Verified", "Sentinel Verified Dev"),
            ParityB1Logic.ALL_BADGES.map { it.label },
        )
        assertEquals(
            listOf("ownerBadge", "adminBadge", "verifiedBadge", "devBadge"),
            ParityB1Logic.ALL_BADGES.map { it.field },
        )
    }

    @Test
    fun ownerBadgeIsNeverWritableInTheApp() {
        assertFalse(
            ParityB1Logic.WRITABLE_BADGES.any { it.key == "owner" },
        )
        assertEquals(
            listOf("admin", "verified", "dev"),
            ParityB1Logic.WRITABLE_BADGES.map { it.key },
        )
    }

    @Test
    fun badgeHeldReadsThePayloadBooleans() {
        val user = Json.parseToJsonElement(
            """{"id":7,"adminBadge":true,"verifiedBadge":false}""",
        ).jsonObject
        assertTrue(ParityB1Logic.badgeHeld(user, ParityB1Logic.WRITABLE_BADGES[0]))
        assertFalse(ParityB1Logic.badgeHeld(user, ParityB1Logic.WRITABLE_BADGES[1]))
        assertFalse(ParityB1Logic.badgeHeld(user, ParityB1Logic.OWNER_BADGE))
        assertFalse(ParityB1Logic.badgeHeld(null, ParityB1Logic.OWNER_BADGE))
    }

    @Test
    fun badgeWriteGateIsTheOwnerRoleFact() {
        assertTrue(ParityB1Logic.canManageBadges("OWNER"))
        assertFalse(ParityB1Logic.canManageBadges("Admin"))
        assertFalse(ParityB1Logic.canManageBadges("STAFF"))
        assertFalse(ParityB1Logic.canManageBadges(null))
    }

    // ---- Onboarding logic ----

    private val pendingRow = """
        {"id":3,"clientName":"Fallback Name","status":"pending",
         "submittedAt":1731000000000,
         "payload":{"business":{"legalName":"Acme Fencing LLC","contactName":"Evan",
                    "email":"evan@example.test","industry":"Fencing","city":"Kansas City"},
                    "contacts":[{},{}],"assets":[{}],
                    "concerns":"Response time","goals":""}}
    """.trimIndent()

    @Test
    fun submissionTitlePrefersThePayloadBusinessName() {
        val row = Json.parseToJsonElement(pendingRow).jsonObject
        assertEquals("Acme Fencing LLC", ParityB1Logic.submissionTitle(row))
        val bare = Json.parseToJsonElement(
            """{"id":4,"clientName":"Fallback Name"}""",
        ).jsonObject
        assertEquals("Fallback Name", ParityB1Logic.submissionTitle(bare))
    }

    @Test
    fun submissionSummaryLinesShapeThePayload() {
        val row = Json.parseToJsonElement(pendingRow).jsonObject
        assertEquals(
            listOf(
                "Contact: Evan",
                "Email: evan@example.test",
                "Industry: Fencing",
                "City: Kansas City",
                "Contacts: 2",
                "Assets: 1",
                "Concerns: Response time",
            ),
            ParityB1Logic.submissionSummaryLines(row),
        )
    }

    @Test
    fun decidedLineStatesTheOutcome() {
        val approved = Json.parseToJsonElement(
            """{"status":"approved","businessName":"Acme Fencing LLC"}""",
        ).jsonObject
        assertEquals(
            "Approved — Acme Fencing LLC",
            ParityB1Logic.decidedLine(approved),
        )
        val rejected = Json.parseToJsonElement(
            """{"status":"rejected","businessName":"Acme Fencing LLC","reviewNote":"Not a fit."}""",
        ).jsonObject
        assertEquals(
            "Rejected — Acme Fencing LLC — Not a fit.",
            ParityB1Logic.decidedLine(rejected),
        )
    }

    @Test
    fun rejectNeedsANote() {
        assertFalse(ParityB1Logic.rejectReady(""))
        assertFalse(ParityB1Logic.rejectReady("   "))
        assertTrue(ParityB1Logic.rejectReady("Not a fit."))
    }

    // ---- Account + pre-auth gates ----

    @Test
    fun passphraseChangeGateNeedsAllFieldsAndAMatch() {
        assertTrue(ParityB1Logic.passphraseChangeReady("a", "b", "b"))
        assertFalse(ParityB1Logic.passphraseChangeReady("", "b", "b"))
        assertFalse(ParityB1Logic.passphraseChangeReady("a", "b", "c"))
        assertFalse(ParityB1Logic.passphraseChangeReady("a", "", ""))
    }

    @Test
    fun totpCodeGateIsExactlySixDigits() {
        assertTrue(ParityB1Logic.totpCodeReady("123456"))
        assertFalse(ParityB1Logic.totpCodeReady("12345"))
        assertFalse(ParityB1Logic.totpCodeReady("1234567"))
        assertFalse(ParityB1Logic.totpCodeReady("12345a"))
    }

    @Test
    fun preAuthGatesHold() {
        assertTrue(ParityB1Logic.redeemReady("C", "Name", "pass"))
        assertFalse(ParityB1Logic.redeemReady(" ", "Name", "pass"))
        assertFalse(ParityB1Logic.redeemReady("C", "", "pass"))
        assertFalse(ParityB1Logic.redeemReady("C", "Name", ""))
        assertTrue(ParityB1Logic.newPassphraseReady("S", "pass", "pass"))
        assertFalse(ParityB1Logic.newPassphraseReady("", "pass", "pass"))
        assertFalse(ParityB1Logic.newPassphraseReady("S", "pass", "pass2"))
    }

    @Test
    fun enrollStartParsesTheOnceOnlySecret() {
        val start = ParityB1Logic.parseEnrollStart(
            Json.parseToJsonElement(
                """{"ok":true,"message":"Two-factor enrollment started.",
                    "manualKey":"JBSWY3DPEHPK3PXP",
                    "otpauthUri":"otpauth://totp/x?secret=JBSWY3DPEHPK3PXP",
                    "pendingConfirmation":true}""",
            ).jsonObject,
        )
        assertEquals("JBSWY3DPEHPK3PXP", start.manualKey)
        assertTrue(start.otpauthUri.startsWith("otpauth://"))
        assertTrue(start.pendingConfirmation)
    }

    // ---- Forced-flow confinement ----

    private fun user(mustReset: Boolean, totpRequired: Boolean) = User(
        id = 7, displayName = "Member", role = "STAFF",
        mustReset = mustReset, totpEnrollmentRequired = totpRequired,
    )

    @Test
    fun forcedStepMirrorsTheConfinementOrder() {
        assertEquals(
            ParityB1Logic.ForcedStep.NONE,
            ParityB1Logic.forcedStep(null),
        )
        assertEquals(
            ParityB1Logic.ForcedStep.NONE,
            ParityB1Logic.forcedStep(user(mustReset = false, totpRequired = false)),
        )
        assertEquals(
            ParityB1Logic.ForcedStep.PASSPHRASE,
            ParityB1Logic.forcedStep(user(mustReset = true, totpRequired = false)),
        )
        assertEquals(
            ParityB1Logic.ForcedStep.TOTP,
            ParityB1Logic.forcedStep(user(mustReset = false, totpRequired = true)),
        )
        // Both flags: the passphrase step resolves first —
        // its success revokes this device, so enrollment
        // confines the next sign-in (the contract's order).
        assertEquals(
            ParityB1Logic.ForcedStep.PASSPHRASE,
            ParityB1Logic.forcedStep(user(mustReset = true, totpRequired = true)),
        )
    }

    // ---- Nav placement ----

    @Test
    fun partnersAndQueueSitInTheClientsGroupOnly() {
        val clientsGroup = MirrorNav.GROUPS.first { it.label == "Clients" }
        assertEquals(
            // APP-PARITY-B2 (1.7.33): "svcplans" joined the
            // group between onboarding and cf2assurance — the
            // Batch 2 seat, recorded in ParityB2Test.
            listOf("clients", "partners", "onboarding", "svcplans", "cf2assurance"),
            clientsGroup.views.map { it.key },
        )
        // The STAFF drawer subset is exact by standing rule:
        // neither new view joins it (Clients itself is not a
        // STAFF key; the queue is staff-panel work, and the
        // server gates both surfaces regardless).
        assertFalse("partners" in MirrorNav.STAFF_KEYS)
        assertFalse("onboarding" in MirrorNav.STAFF_KEYS)
        // Both views carry a subtitle in the section's voice.
        assertTrue(MirrorCopy.subtitle("partners") != null)
        assertTrue(MirrorCopy.subtitle("onboarding") != null)
    }

    // ---- Source hygiene ----

    private fun mainRoot(): File = listOf(
        File("app/src/main/java/net/sentinelsafeguard/app"),
        File("src/main/java/net/sentinelsafeguard/app"),
    ).firstOrNull { it.isDirectory }
        ?: throw AssertionError("main source root not found from ${File(".").absolutePath}")

    @Test
    fun appRootRoutesTheForcedFlowsInApp() {
        val root = File(mainRoot(), "ui/AppRoot.kt").readText()
        // The web-deferral dead end is gone.
        assertFalse(root.contains("ForcedFlowNotice"))
        assertFalse(root.contains("sign in there"))
        // The confinement routing + both screens are wired.
        assertTrue(root.contains("ParityB1Logic.forcedStep(user)"))
        assertTrue(root.contains("ForcedPassphraseScreen(viewModel)"))
        assertTrue(root.contains("ForcedTotpScreen(viewModel)"))
        // The new routes are registered.
        assertTrue(root.contains("composable(\"partners\")"))
        assertTrue(root.contains("composable(\"onboarding\")"))
        assertTrue(root.contains("\"partner/{id}\""))
    }

    @Test
    fun badgeUiOffersNoOwnerWriteControl() {
        val employees = File(mainRoot(), "ui/EmployeesScreens.kt").readText()
        // The Owner row renders the transfer-only note, and
        // no call site writes the owner badge key.
        assertTrue(employees.contains("member_badges_transfer_only"))
        assertFalse(employees.contains("setMemberBadge(uid, \"owner\""))
        assertFalse(employees.contains("spec.key == \"owner\""))
        // Writes ride the spec's key from the writable set.
        assertTrue(employees.contains("setMemberBadge(uid, spec.key, value)"))
    }

    @Test
    fun batch1SourcesCarryNoLocalIdentityCheckOrSecretSink() {
        val files = listOf(
            "data/api/ParityB1Api.kt",
            "ui/ParityB1Logic.kt",
            "ui/AccountSecurityCards.kt",
            "ui/PartnersScreens.kt",
            "ui/OnboardingScreens.kt",
        )
        files.forEach { rel ->
            val src = File(mainRoot(), rel).readText()
            assertFalse("$rel logs", src.contains("Diagnostics."))
            assertFalse("$rel logs", src.contains("Log."))
            assertFalse("$rel prints", src.contains("println("))
            assertFalse("$rel persists", src.contains("SharedPreferences"))
            assertFalse("$rel persists", src.contains("DataStore"))
            assertFalse("$rel id-checks", src.contains("myUserId"))
            assertFalse("$rel id-checks", src.contains("id == 1"))
        }
        // The secret fields are password-masked on both
        // secret-bearing surfaces.
        val account = File(mainRoot(), "ui/AccountSecurityCards.kt").readText()
        assertTrue(account.contains("PasswordVisualTransformation()"))
        val signIn = File(mainRoot(), "ui/SignInScreens.kt").readText()
        assertTrue(signIn.contains("PreAuthLegs("))
        assertTrue(signIn.contains("viewModel.api.redeemInvite("))
        assertTrue(signIn.contains("viewModel.api.activateAccount("))
        assertTrue(signIn.contains("viewModel.api.recoveryReset("))
    }
}
