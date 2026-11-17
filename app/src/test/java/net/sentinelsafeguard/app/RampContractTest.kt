package net.sentinelsafeguard.app

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import net.sentinelsafeguard.app.config.ApiConfig
import net.sentinelsafeguard.app.data.api.ApiException
import net.sentinelsafeguard.app.data.api.HttpResponse
import net.sentinelsafeguard.app.data.api.SentinelApi
import net.sentinelsafeguard.app.data.api.rampFinance
import net.sentinelsafeguard.app.data.api.rampSaveCredentials
import net.sentinelsafeguard.app.data.api.rampStatus
import net.sentinelsafeguard.app.data.api.rampSyncNow
import net.sentinelsafeguard.app.data.api.rampTestConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * RAMP-180 wire-contract pins for the /api/app/ramp/… twins
 * (Ramp Phase 1, migration 0180_ramp): every method's verb and
 * path matches the twin spec; the credentials body carries
 * EXACTLY the web handler's arg names (rampClientId /
 * rampClientSecret / rampEnvironment — saverampcredentials
 * reads nothing else); refusals surface the server's exact
 * words through both error dialects; and the credential values
 * ride the one request body only — never the path, never a
 * header the app sets, never a log sink (source-pinned).
 */
class RampContractTest {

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
    fun rampEndpointsHitTheTwinPaths() = runTest {
        val (api, t) = apiWith()
        api.rampStatus()
        api.rampSaveCredentials("cid-x", "secret-y", "production")
        api.rampTestConnection()
        api.rampSyncNow()
        api.rampFinance()
        assertEquals(
            listOf(
                "GET /api/app/ramp/status",
                "POST /api/app/ramp/credentials",
                "POST /api/app/ramp/test",
                "POST /api/app/ramp/sync",
                "GET /api/app/ramp/finance",
            ),
            t.requests.map { "${it.method} ${it.path}" },
        )
    }

    @Test
    fun credentialsBodyCarriesExactlyTheWebArgNames() = runTest {
        val (api, t) = apiWith()
        api.rampSaveCredentials("cid-x", "secret-y", "sandbox")
        val body = Json.parseToJsonElement(t.requests[0].body ?: "{}").jsonObject
        assertEquals(
            setOf("rampClientId", "rampClientSecret", "rampEnvironment"),
            body.keys,
        )
        assertEquals("cid-x", body["rampClientId"]?.toString()?.trim('"'))
        assertEquals("secret-y", body["rampClientSecret"]?.toString()?.trim('"'))
        assertEquals("sandbox", body["rampEnvironment"]?.toString()?.trim('"'))
        // The secret rides the body ONLY: not the path, not a query.
        assertFalse(t.requests[0].path.contains("secret-y"))
        assertFalse(t.requests[0].path.contains("cid-x"))
    }

    @Test
    fun testAndSyncSendEmptyObjectBodies() = runTest {
        val (api, t) = apiWith()
        api.rampTestConnection()
        api.rampSyncNow()
        assertEquals("{}", t.requests[0].body)
        assertEquals("{}", t.requests[1].body)
    }

    @Test
    fun refusalsSurfaceTheServersWordsInBothDialects() = runTest {
        // The twin Denied shape: {"error": …}.
        val (apiA, _) = apiWith(
            403,
            """{"error":"Ramp is owner-only."}""",
        )
        try {
            apiA.rampStatus()
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals("Ramp is owner-only.", e.message)
        }
        // The house shape: {"message": …}.
        val (apiB, _) = apiWith(
            403,
            """{"message":"The Finance view is for the Sentinel team only."}""",
        )
        try {
            apiB.rampFinance()
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals(
                "The Finance view is for the Sentinel team only.",
                e.message,
            )
        }
    }

    @Test
    fun credentialSinksStayOutOfTheRampSources() {
        // Hygiene by construction, pinned: neither the API layer
        // nor the screens may pass the credential values to a
        // log / diagnostics / persistence sink.
        val mainRoot = listOf(
            File("app/src/main/java/net/sentinelsafeguard/app"),
            File("src/main/java/net/sentinelsafeguard/app"),
        ).firstOrNull { it.isDirectory }
            ?: throw AssertionError("main source root not found from ${File(".").absolutePath}")
        val api = File(mainRoot, "data/api/RampApi.kt").readText()
        val screens = File(mainRoot, "ui/RampScreens.kt").readText()
        listOf(api, screens).forEach { src ->
            assertFalse(src.contains("Diagnostics."))
            assertFalse(src.contains("Log."))
            assertFalse(src.contains("println("))
            assertFalse(src.contains("SharedPreferences"))
            assertFalse(src.contains("DataStore"))
        }
        // The fields clear on save: the clear assignments ride
        // the save handler, after the API call.
        val saveAt = screens.indexOf("rampSaveCredentials")
        val clearAt = screens.indexOf("clientSecret = \"\"", saveAt)
        assertTrue("secret field clears after the save call", clearAt > saveAt)
        // Both fields are password-masked.
        assertEquals(
            2,
            screens.split("PasswordVisualTransformation()").size - 1,
        )
    }
}
