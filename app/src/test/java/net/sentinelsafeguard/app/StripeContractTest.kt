package net.sentinelsafeguard.app

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import net.sentinelsafeguard.app.config.ApiConfig
import net.sentinelsafeguard.app.data.api.ApiException
import net.sentinelsafeguard.app.data.api.HttpResponse
import net.sentinelsafeguard.app.data.api.SentinelApi
import net.sentinelsafeguard.app.data.api.stripeClearCredentials
import net.sentinelsafeguard.app.data.api.stripeFinance
import net.sentinelsafeguard.app.data.api.stripeSaveCredentials
import net.sentinelsafeguard.app.data.api.stripeStatus
import net.sentinelsafeguard.app.data.api.stripeTestConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * STRIPE-APP-2026-11-25 wire-contract pins for the
 * /api/app/stripe/… twins (Stripe integration, migration
 * 185): every method's verb and path matches the twin spec;
 * the credentials body carries EXACTLY the web handler's arg
 * names (stripePublishableKey / stripeSecretKey /
 * stripeWebhookSecret, and stripeClearCredentials alone for
 * removal — savestripecredentials reads nothing else);
 * refusals surface the server's exact words through both
 * error dialects; the credential values ride the one request
 * body only — never the path, never a header the app sets,
 * never a log sink (source-pinned); and the retired Ramp
 * surface leaves ZERO live references in the main sources
 * (the 1.7.26 Products-removal pin pattern).
 */
class StripeContractTest {

    private fun apiWith(
        status: Int = 200,
        responseBody: String = """{"ok":true}""",
    ): Pair<SentinelApi, FakeTransport> {
        val transport = FakeTransport { HttpResponse(status, responseBody) }
        val api = SentinelApi(ApiConfig("https://command.example.test", "", ""), transport)
            .also { it.deviceToken = "device-token" }
        return api to transport
    }

    @Test
    fun stripeEndpointsHitTheTwinPaths() = runTest {
        val (api, t) = apiWith()
        api.stripeStatus()
        api.stripeSaveCredentials("pk_test_x", "sk_test_y", "whsec_z")
        api.stripeTestConnection()
        api.stripeFinance()
        assertEquals(
            listOf(
                "GET /api/app/stripe/status",
                "POST /api/app/stripe/credentials",
                "POST /api/app/stripe/test",
                "GET /api/app/stripe/finance",
            ),
            t.requests.map { "${it.method} ${it.path}" },
        )
    }

    @Test
    fun credentialsBodyCarriesExactlyTheWebArgNames() = runTest {
        val (api, t) = apiWith()
        api.stripeSaveCredentials("pk_test_x", "sk_test_y", "whsec_z")
        val body = Json.parseToJsonElement(t.requests[0].body ?: "{}").jsonObject
        assertEquals(
            setOf("stripePublishableKey", "stripeSecretKey", "stripeWebhookSecret"),
            body.keys,
        )
        assertEquals("pk_test_x", body["stripePublishableKey"]?.toString()?.trim('"'))
        assertEquals("sk_test_y", body["stripeSecretKey"]?.toString()?.trim('"'))
        assertEquals("whsec_z", body["stripeWebhookSecret"]?.toString()?.trim('"'))
        // The values ride the body ONLY: not the path, not a query.
        assertFalse(t.requests[0].path.contains("sk_test_y"))
        assertFalse(t.requests[0].path.contains("pk_test_x"))
        assertFalse(t.requests[0].path.contains("whsec_z"))
    }

    @Test
    fun emptyFieldsRideAsEmptyStringsSoTheServerKeepsSavedValues() = runTest {
        // The handler's semantics: a non-empty field replaces,
        // an empty field keeps. The app therefore sends the
        // fields it has and empty strings for the rest — never
        // omits a name, never invents a stored value (there is
        // none client-side to send).
        val (api, t) = apiWith()
        api.stripeSaveCredentials("", "sk_live_new", "")
        val body = Json.parseToJsonElement(t.requests[0].body ?: "{}").jsonObject
        assertEquals(
            setOf("stripePublishableKey", "stripeSecretKey", "stripeWebhookSecret"),
            body.keys,
        )
        assertEquals("", body["stripePublishableKey"]?.toString()?.trim('"'))
        assertEquals("sk_live_new", body["stripeSecretKey"]?.toString()?.trim('"'))
        assertEquals("", body["stripeWebhookSecret"]?.toString()?.trim('"'))
    }

    @Test
    fun clearCredentialsBodyIsExactlyTheClearFlag() = runTest {
        val (api, t) = apiWith()
        api.stripeClearCredentials()
        assertEquals("POST /api/app/stripe/credentials", "${t.requests[0].method} ${t.requests[0].path}")
        val body = Json.parseToJsonElement(t.requests[0].body ?: "{}").jsonObject
        assertEquals(setOf("stripeClearCredentials"), body.keys)
        assertEquals("true", body["stripeClearCredentials"]?.toString())
    }

    @Test
    fun testSendsAnEmptyObjectBody() = runTest {
        val (api, t) = apiWith()
        api.stripeTestConnection()
        assertEquals("{}", t.requests[0].body)
    }

    @Test
    fun refusalsSurfaceTheServersWordsInBothDialects() = runTest {
        // The twin Denied shape: {"error": …}.
        val (apiA, _) = apiWith(
            403,
            """{"error":"Stripe is owner-only."}""",
        )
        try {
            apiA.stripeStatus()
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals("Stripe is owner-only.", e.message)
        }
        // The house shape: {"message": …}.
        val (apiB, _) = apiWith(
            403,
            """{"message":"The Finance view is for the Sentinel team only."}""",
        )
        try {
            apiB.stripeFinance()
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals(
                "The Finance view is for the Sentinel team only.",
                e.message,
            )
        }
    }

    @Test
    fun credentialSinksStayOutOfTheStripeSources() {
        // Hygiene by construction, pinned: neither the API layer
        // nor the screens may pass the credential values to a
        // log / diagnostics / persistence sink.
        val mainRoot = listOf(
            File("app/src/main/java/net/sentinelsafeguard/app"),
            File("src/main/java/net/sentinelsafeguard/app"),
        ).firstOrNull { it.isDirectory }
            ?: throw AssertionError("main source root not found from ${File(".").absolutePath}")
        val api = File(mainRoot, "data/api/StripeApi.kt").readText()
        val screens = File(mainRoot, "ui/StripeScreens.kt").readText()
        listOf(api, screens).forEach { src ->
            assertFalse(src.contains("Diagnostics."))
            assertFalse(src.contains("Log."))
            assertFalse(src.contains("println("))
            assertFalse(src.contains("SharedPreferences"))
            assertFalse(src.contains("DataStore"))
        }
        // The fields clear on save: the clear assignments ride
        // the save handler, after the API call.
        val saveAt = screens.indexOf("stripeSaveCredentials")
        val clearAt = screens.indexOf("secretKey = \"\"", saveAt)
        assertTrue("secret field clears after the save call", clearAt > saveAt)
        // All three fields are password-masked.
        assertEquals(
            3,
            screens.split("PasswordVisualTransformation()").size - 1,
        )
    }

    @Test
    fun noLiveRampReferencesRemainInMainSources() {
        // STRIPE-APP-2026-11-25 removed the retired Ramp panel:
        // its routes (the server answers them 404), API, logic,
        // screens, nav keys and string names may not survive in
        // any live main source. (This test file itself, and the
        // removal notes in StripeApi/StripeScreens prose, are
        // outside the scanned tree by construction — the scan
        // covers app/src/main only, and the needles are code
        // identifiers, never the prose word.)
        val mainRoot = listOf(
            File("app/src/main/java/net/sentinelsafeguard/app"),
            File("src/main/java/net/sentinelsafeguard/app"),
        ).firstOrNull { it.isDirectory }
            ?: throw AssertionError("main source root not found from ${File(".").absolutePath}")
        val needles = listOf(
            "/api/app/ramp",
            "RampApi", "RampLogic", "RampScreens", "RampFinanceScreen",
            "AdminRampPanel", "rampStatus", "rampSaveCredentials",
            "rampTestConnection", "rampSyncNow", "rampFinance",
            "\"ramp\"", "\"rampfin\"", "ic_nav_rampfin",
        )
        val offenders = mutableListOf<String>()
        mainRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { f ->
                val text = f.readText()
                needles.forEach { n ->
                    if (text.contains(n)) offenders += "${f.name}: $n"
                }
            }
        assertTrue("live Ramp references remain: $offenders", offenders.isEmpty())
        // The string table carries no ramp_* names either.
        val strings = listOf(
            File("app/src/main/res/values/strings.xml"),
            File("src/main/res/values/strings.xml"),
        ).firstOrNull { it.isFile }
            ?: throw AssertionError("strings.xml not found")
        assertFalse(strings.readText().contains("ramp_"))
    }
}
