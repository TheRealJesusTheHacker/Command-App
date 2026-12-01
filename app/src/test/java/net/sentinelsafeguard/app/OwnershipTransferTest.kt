package net.sentinelsafeguard.app

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.sentinelsafeguard.app.config.ApiConfig
import net.sentinelsafeguard.app.data.api.ApiException
import net.sentinelsafeguard.app.data.api.HttpResponse
import net.sentinelsafeguard.app.data.api.SentinelApi
import net.sentinelsafeguard.app.data.api.SignedOutException
import net.sentinelsafeguard.app.data.api.ownershipStatus
import net.sentinelsafeguard.app.data.api.ownershipTransfer
import net.sentinelsafeguard.app.ui.OwnershipLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * OWNERSHIP-TRANSFER-2026-11-30 wire + logic pins for the
 * /api/app/admin/ownership twins (Command App 1.7.30):
 * the GET is the form-data door and the POST carries
 * EXACTLY the web handler's arg names; the flow's
 * visibility keys off the GET payload alone (owner vs
 * non-owner fixtures transcribed from the contract record
 * — the non-owner shape withholds the recipient list);
 * the step gates hold (recipient + BOTH re-auth fields
 * before advancing; a blank confirmation name never
 * submits — the exact match is the server's comparison);
 * refusals surface the server's verbatim reason strings;
 * a 401 rides the standing session-expired path; and the
 * feature's sources carry no local identity check and no
 * secret sink (hygiene by construction, pinned).
 */
class OwnershipTransferTest {

    private fun apiWith(
        status: Int = 200,
        responseBody: String = """{"ok":true}""",
    ): Pair<SentinelApi, FakeTransport> {
        val transport = FakeTransport { HttpResponse(status, responseBody) }
        val api = SentinelApi(ApiConfig("https://command.example.test", "", ""), transport)
            .also { it.deviceToken = "device-token" }
        return api to transport
    }

    private val ownerStatusBody = """
        {"ok":true,"isOwner":true,"transferAvailable":true,
         "currentOwner":{"id":1,"displayName":"Skyler"},
         "recipients":[
           {"id":2,"displayName":"Omid","role":"Admin"},
           {"id":12,"displayName":"Rebecca White","role":"Client"}]}
    """.trimIndent()

    private val nonOwnerStatusBody = """
        {"ok":true,"isOwner":false,"transferAvailable":false}
    """.trimIndent()

    // ---- Wire shape ----

    @Test
    fun ownershipEndpointsHitTheContractPaths() = runTest {
        val (api, t) = apiWith()
        api.ownershipStatus()
        api.ownershipTransfer(2, "passphrase", "123456", "Omid")
        assertEquals(
            listOf(
                "GET /api/app/admin/ownership",
                "POST /api/app/admin/ownership/transfer",
            ),
            t.requests.map { "${it.method} ${it.path}" },
        )
    }

    @Test
    fun transferBodyCarriesExactlyTheContractFields() = runTest {
        val (api, t) = apiWith()
        api.ownershipTransfer(2, "passphrase", "123456", "Omid")
        val body = Json.parseToJsonElement(t.requests[0].body ?: "{}").jsonObject
        assertEquals(
            setOf("recipientId", "passphrase", "totpCode", "confirmName"),
            body.keys,
        )
        // recipientId rides as a JSON number, the rest verbatim.
        assertEquals(2, body["recipientId"]?.jsonPrimitive?.content?.toInt())
        assertEquals("passphrase", body["passphrase"]?.jsonPrimitive?.content)
        assertEquals("123456", body["totpCode"]?.jsonPrimitive?.content)
        assertEquals("Omid", body["confirmName"]?.jsonPrimitive?.content)
        // The secrets ride the body ONLY: never the path.
        assertFalse(t.requests[0].path.contains("passphrase"))
        assertFalse(t.requests[0].path.contains("123456"))
    }

    // ---- Visibility: the GET payload is the only gate ----

    @Test
    fun ownerFixtureIsVisibleWithTheRecipientList() {
        val status = OwnershipLogic.parseStatus(
            Json.parseToJsonElement(ownerStatusBody).jsonObject,
        )
        assertTrue(status.visible)
        assertTrue(status.isOwner)
        assertTrue(status.transferAvailable)
        assertEquals("Skyler", status.currentOwnerName)
        assertEquals(
            listOf(
                OwnershipLogic.Recipient(2, "Omid", "Admin"),
                OwnershipLogic.Recipient(12, "Rebecca White", "Client"),
            ),
            status.recipients,
        )
    }

    @Test
    fun nonOwnerFixtureIsHiddenAndCarriesNoRecipients() {
        val status = OwnershipLogic.parseStatus(
            Json.parseToJsonElement(nonOwnerStatusBody).jsonObject,
        )
        assertFalse(status.visible)
        assertFalse(status.isOwner)
        assertTrue(status.recipients.isEmpty())
        assertEquals("", status.currentOwnerName)
    }

    @Test
    fun missingOrPartialPayloadsNeverShowTheFlow() {
        assertFalse(OwnershipLogic.parseStatus(null).visible)
        assertFalse(
            OwnershipLogic.parseStatus(
                Json.parseToJsonElement("""{"ok":true}""").jsonObject,
            ).visible,
        )
        // isOwner without availability is not enough — both
        // server facts must hold.
        assertFalse(
            OwnershipLogic.parseStatus(
                Json.parseToJsonElement(
                    """{"ok":true,"isOwner":true,"transferAvailable":false}""",
                ).jsonObject,
            ).visible,
        )
    }

    // ---- Step gates ----

    @Test
    fun credentialsGateNeedsRecipientAndBothFields() {
        assertTrue(OwnershipLogic.credentialsReady(2, "passphrase", "123456"))
        assertFalse(OwnershipLogic.credentialsReady(null, "passphrase", "123456"))
        assertFalse(OwnershipLogic.credentialsReady(2, "", "123456"))
        assertFalse(OwnershipLogic.credentialsReady(2, "passphrase", ""))
        assertFalse(OwnershipLogic.credentialsReady(2, "passphrase", "   "))
        assertFalse(OwnershipLogic.credentialsReady(2, "", ""))
    }

    @Test
    fun confirmGateRejectsBlankNames() {
        assertFalse(OwnershipLogic.confirmReady(""))
        assertFalse(OwnershipLogic.confirmReady("   "))
        assertTrue(OwnershipLogic.confirmReady("Omid"))
    }

    // ---- Server answers, verbatim ----

    @Test
    fun refusalsSurfaceTheServersExactReasons() = runTest {
        val reasons = listOf(
            "Owner only — ownership moves only from the account holding the Owner badge.",
            "Your passphrase does not match.",
            "That two-factor code does not check out.",
            "Type the receiving account's exact sign-in name to confirm the transfer.",
        )
        for (reason in reasons) {
            val (api, _) = apiWith(
                403,
                """{"ok":false,"authorized":false,"message":"$reason"}""",
            )
            try {
                api.ownershipTransfer(2, "passphrase", "123456", "Omid")
                fail("expected ApiException for: $reason")
            } catch (e: ApiException) {
                assertEquals(403, e.status)
                assertEquals(reason, e.message)
            }
        }
    }

    @Test
    fun successMessageIsTheServersVerbatim() = runTest {
        // RE-PINNED in 1.7.38 (deliberate): the fixture
        // transcribes the server's CURRENT success message.
        // AUDIT-E1-H1 (2026-12-01) made the transfer move
        // control, and the handler's sentence grew the
        // Admin-role / signed-out clause — the 1.7.30
        // fixture ("Ownership transferred to Omid.") predates
        // the fix. The pinned property is unchanged: the app
        // renders the server's sentence verbatim, never a
        // paraphrase.
        val (api, _) = apiWith(
            200,
            """{"ok":true,"message":"Ownership transferred to Omid. You now hold the Admin role and have been signed out everywhere — sign in again to continue.",
               "id":2,"newOwnerId":2,"previousOwnerId":1}""",
        )
        val r = api.ownershipTransfer(2, "passphrase", "123456", "Omid")
        assertEquals(
            "Ownership transferred to Omid. You now hold the Admin role and have been signed out everywhere — sign in again to continue.",
            OwnershipLogic.successMessage(r),
        )
    }

    // ---- Static copy: the dialog states the real consequences ----

    @Test
    fun staticCopyStatesTheTransfersRealConsequences() {
        // 1.7.38 (AUDIT-E1-H1-2026-12-01): the server's
        // transfer moves control — the OWNER role moves
        // with the badge, the outgoing owner's role becomes
        // Admin, and they are signed out everywhere. The
        // app's static dialog copy must state the same
        // facts as the web dialog and the server's own
        // messages; the old badge-only framing (keeping
        // badges as the whole consequence) must not return.
        val strings = listOf(
            File("app/src/main/res/values/strings.xml"),
            File("src/main/res/values/strings.xml"),
        ).firstOrNull { it.isFile }?.readText()
            ?: throw AssertionError("strings.xml not found")
        // The aligned consequence facts are in the copy.
        assertTrue(strings.contains("the Owner badge and the OWNER role"))
        assertTrue(strings.contains("become an Admin"))
        assertTrue(strings.contains("signed out everywhere"))
        assertTrue(strings.contains("hold the Admin badge and the Admin role"))
        assertTrue(strings.contains("signed out on every device"))
        // The old badge-only fragments are gone.
        assertFalse(
            strings.contains("Ownership moves right away; you keep the Admin badge"),
        )
        assertFalse(
            strings.contains("receives the Owner badge. No new account is created."),
        )
        assertFalse(
            strings.contains("You hold the Owner badge. Ownership can be transferred"),
        )
    }

    @Test
    fun noToken401RidesTheSessionExpiredPath() = runTest {
        val transport = FakeTransport {
            HttpResponse(
                401,
                """{"ok":false,"authorized":false,"message":"Sign-in required."}""",
            )
        }
        val api = SentinelApi(
            ApiConfig("https://command.example.test", "", ""), transport,
        )
        var signedOutFired = false
        api.onSignedOut = { signedOutFired = true }
        try {
            api.ownershipStatus()
            fail("expected SignedOutException")
        } catch (e: SignedOutException) {
            assertTrue(signedOutFired)
        }
    }

    // ---- Hygiene: no local gate, no secret sink ----

    private fun mainRoot(): File = listOf(
        File("app/src/main/java/net/sentinelsafeguard/app"),
        File("src/main/java/net/sentinelsafeguard/app"),
    ).firstOrNull { it.isDirectory }
        ?: throw AssertionError("main source root not found from ${File(".").absolutePath}")

    @Test
    fun ownershipSourcesCarryNoLocalIdentityCheck() {
        // The gate is the server payload (and server-side,
        // the badge itself). The feature's own sources may
        // never grow a local user-id / name / badge check —
        // the 2026-11-30 app audit proved the tree has zero
        // id checks and this release keeps it that way.
        val files = listOf(
            "data/api/OwnershipApi.kt",
            "ui/OwnershipLogic.kt",
            "ui/OwnershipTransferCard.kt",
        )
        val needles = listOf(
            "ownerBadge", "adminBadge", "\"OWNER\"",
            "role == ", "user.id", "myUserId",
        )
        val offenders = mutableListOf<String>()
        files.forEach { rel ->
            val text = File(mainRoot(), rel).readText()
            needles.forEach { n ->
                if (text.contains(n)) offenders += "$rel: $n"
            }
        }
        assertTrue("local identity checks crept in: $offenders", offenders.isEmpty())
    }

    @Test
    fun ownershipSecretsReachNoSink() {
        val files = listOf(
            "data/api/OwnershipApi.kt",
            "ui/OwnershipTransferCard.kt",
        )
        files.forEach { rel ->
            val src = File(mainRoot(), rel).readText()
            assertFalse("$rel logs", src.contains("Diagnostics."))
            assertFalse("$rel logs", src.contains("Log."))
            assertFalse("$rel prints", src.contains("println("))
            assertFalse("$rel persists", src.contains("SharedPreferences"))
            assertFalse("$rel persists", src.contains("DataStore"))
        }
        // The passphrase field is password-masked, and the
        // dialog clears the secrets: the clear call rides
        // the submit path (after the API call) and dismiss.
        val card = File(mainRoot(), "ui/OwnershipTransferCard.kt").readText()
        assertTrue(card.contains("PasswordVisualTransformation()"))
        val callAt = card.indexOf("viewModel.api.ownershipTransfer(")
        val clearAt = card.indexOf("clearSecrets()", callAt)
        assertTrue("secrets clear after the transfer call", clearAt > callAt)
    }

    @Test
    fun bothShellsReloadStatusAndRefreshMeAfterSuccess() {
        // Settings (content form) and My Profile (card form)
        // both re-read the ownership status and re-fetch
        // /api/app/me once a transfer lands, so the surface
        // leaves itself in the new truth.
        val card = File(mainRoot(), "ui/OwnershipTransferCard.kt").readText()
        assertEquals(
            2,
            card.split("OwnershipLogic.parseStatus(viewModel.api.ownershipStatus())").size - 1,
        )
        assertEquals(2, card.split("viewModel.refreshMe()").size - 1)
    }
}
