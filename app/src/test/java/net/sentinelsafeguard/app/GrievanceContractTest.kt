package net.sentinelsafeguard.app

import kotlinx.coroutines.test.runTest
import net.sentinelsafeguard.app.config.ApiConfig
import net.sentinelsafeguard.app.data.api.ApiException
import net.sentinelsafeguard.app.data.api.HttpResponse
import net.sentinelsafeguard.app.data.api.SentinelApi
import net.sentinelsafeguard.app.data.api.fileGrievance
import net.sentinelsafeguard.app.data.api.grievance
import net.sentinelsafeguard.app.data.api.grievanceQueue
import net.sentinelsafeguard.app.data.api.myGrievances
import net.sentinelsafeguard.app.data.api.updateGrievance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * GRIEVANCE-2026-11-21 (Command App 1.7.27): the grievance
 * wire contract, pinned against fixtures in the production
 * shapes (GRIEVANCES-2026-11-21 RECORD §6). The filer shape
 * NEVER carries admin keys — absent, not nulled — and the
 * decode must keep the admin fields null on a filer payload;
 * refusals surface the server's message verbatim.
 *
 * No live calls: the endpoints email the owner per filing,
 * so the suite + fixtures are the whole proof, by design.
 */
class GrievanceContractTest {

    private val config = ApiConfig(
        baseUrl = "https://command.example.test",
        cfAccessClientId = "test-client-id",
        cfAccessClientSecret = "test-client-secret",
    )

    private fun api(transport: FakeTransport): SentinelApi =
        SentinelApi(config, transport).also { it.deviceToken = "tok-test" }

    /** The filer shape, byte-shaped like production's
     *  pub_grievance(filer=True): NO admin keys anywhere. */
    private val filerJson = """{"ok": true, "grievances": [
        {"id": 3, "reference": "GRV-3", "category": "Scheduling",
         "details": "Shift swapped without notice.",
         "incidentDate": "2026-11-18",
         "desiredOutcome": "Two weeks notice on swaps.",
         "contactOk": true, "status": "under_review",
         "createdAt": 1795060800000, "updatedAt": 1795147200000},
        {"id": 1, "reference": "GRV-1", "category": "Pay",
         "details": "Missing overtime hours.",
         "incidentDate": "", "desiredOutcome": "",
         "contactOk": false, "status": "open",
         "createdAt": 1794892800000, "updatedAt": 1794892800000}
    ]}"""

    /** The admin shape: filer shape + filerId/filerName/adminAction. */
    private val adminRowJson = """{"id": 3, "reference": "GRV-3",
        "category": "Scheduling", "details": "Shift swapped without notice.",
        "incidentDate": "2026-11-18",
        "desiredOutcome": "Two weeks notice on swaps.",
        "contactOk": true, "status": "under_review",
        "createdAt": 1795060800000, "updatedAt": 1795147200000,
        "filerId": 34, "filerName": "Test Employee",
        "adminAction": "Spoke with the supervisor."}"""

    @Test
    fun filerShapeDecodesWithAdminFieldsAbsent() = runTest {
        // The contract fixture itself carries no admin keys.
        assertFalse(filerJson.contains("adminAction"))
        assertFalse(filerJson.contains("filerId"))
        assertFalse(filerJson.contains("filerName"))
        val transport = FakeTransport { HttpResponse(200, filerJson) }
        val mine = api(transport).myGrievances()
        val sent = transport.requests.single()
        assertEquals("GET", sent.method)
        assertEquals("/api/app/grievances/mine", sent.path)
        assertEquals("Bearer tok-test", sent.headers["Authorization"])
        assertEquals(2, mine.size)
        val first = mine[0]
        assertEquals(3, first.id)
        assertEquals("GRV-3", first.reference)
        assertEquals("Scheduling", first.category)
        assertEquals("2026-11-18", first.incidentDate)
        assertEquals("under_review", first.status)
        assertTrue(first.contactOk)
        assertEquals(1795060800000L, first.createdAt)
        // Filer-privacy rail: a filer decode can never carry
        // admin data — the fields stay at their null defaults.
        assertNull(first.filerId)
        assertNull(first.filerName)
        assertNull(first.adminAction)
        assertNull(mine[1].adminAction)
        assertEquals("", mine[1].incidentDate)
    }

    @Test
    fun queueDecodesAdminShapeAndFullCounts() = runTest {
        val body = """{"ok": true,
            "counts": {"open": 2, "under_review": 1, "resolved": 4},
            "grievances": [$adminRowJson]}"""
        val transport = FakeTransport { HttpResponse(200, body) }
        val queue = api(transport).grievanceQueue(null)
        // All = NO query param at all.
        assertEquals("/api/app/grievances/queue", transport.requests.single().path)
        assertEquals(2, queue.counts.open)
        assertEquals(1, queue.counts.underReview)
        assertEquals(4, queue.counts.resolved)
        val row = queue.grievances.single()
        assertEquals(34, row.filerId)
        assertEquals("Test Employee", row.filerName)
        assertEquals("Spoke with the supervisor.", row.adminAction)
    }

    @Test
    fun queueFilterRidesTheStatusParam() = runTest {
        val transport = FakeTransport {
            HttpResponse(200, """{"ok": true, "counts": {"open": 0, "under_review": 0, "resolved": 0}, "grievances": []}""")
        }
        api(transport).grievanceQueue("under_review")
        assertEquals(
            "/api/app/grievances/queue?status=under_review",
            transport.requests.single().path,
        )
    }

    @Test
    fun detailDecodesTheAdminShape() = runTest {
        val transport = FakeTransport {
            HttpResponse(200, """{"ok": true, "grievance": $adminRowJson}""")
        }
        val g = api(transport).grievance(3)
        assertEquals("/api/app/grievances/queue/3", transport.requests.single().path)
        assertEquals("GRV-3", g.reference)
        assertEquals("Test Employee", g.filerName)
        assertEquals("Spoke with the supervisor.", g.adminAction)
    }

    @Test
    fun fileGrievancePostsTheContractBody() = runTest {
        val transport = FakeTransport {
            HttpResponse(
                201,
                """{"ok": true, "id": 5, "reference": "GRV-5",
                   "message": "Your grievance has been filed as GRV-5."}""",
            )
        }
        val filed = api(transport).fileGrievance(
            "Safety", "Guard rail missing on the dock.", "2026-11-18", "", true,
        )
        val sent = transport.requests.single()
        assertEquals("POST", sent.method)
        assertEquals("/api/app/grievances", sent.path)
        assertTrue(sent.body!!.contains("\"category\":\"Safety\""))
        assertTrue(sent.body.contains("\"details\":\"Guard rail missing on the dock.\""))
        assertTrue(sent.body.contains("\"incidentDate\":\"2026-11-18\""))
        assertTrue(sent.body.contains("\"contactOk\":true"))
        // An outcome the filer left blank does not ride.
        assertFalse(sent.body.contains("desiredOutcome"))
        assertEquals(5, filed.id)
        assertEquals("GRV-5", filed.reference)
        assertEquals("Your grievance has been filed as GRV-5.", filed.message)
    }

    @Test
    fun fileGrievanceOmitsBlankOptionals() = runTest {
        val transport = FakeTransport {
            HttpResponse(201, """{"ok": true, "id": 6, "reference": "GRV-6", "message": "Filed."}""")
        }
        api(transport).fileGrievance("Pay", "Short check.", "", "", false)
        val body = transport.requests.single().body!!
        assertFalse(body.contains("incidentDate"))
        assertFalse(body.contains("desiredOutcome"))
        assertTrue(body.contains("\"contactOk\":false"))
    }

    @Test
    fun refusalSurfacesTheServerMessageVerbatim() = runTest {
        val transport = FakeTransport {
            HttpResponse(403, """{"ok": false, "message": "Details are required."}""")
        }
        try {
            api(transport).fileGrievance("Pay", "", "", "", false)
            fail("the refusal must throw")
        } catch (e: ApiException) {
            assertEquals(403, e.status)
            assertEquals("Details are required.", e.message)
        }
    }

    @Test
    fun queueRefusalSurfacesVerbatimForTheScreen() = runTest {
        val words = "Grievance Tickets are for admins."
        val transport = FakeTransport {
            HttpResponse(403, """{"ok": false, "message": "$words"}""")
        }
        try {
            api(transport).grievanceQueue(null)
            fail("the refusal must throw")
        } catch (e: ApiException) {
            assertEquals(403, e.status)
            assertEquals(words, e.message)
        }
    }

    @Test
    fun updateGrievancePatchesOnlyTheGivenFields() = runTest {
        val transport = FakeTransport {
            HttpResponse(200, """{"ok": true, "grievance": $adminRowJson}""")
        }
        val saved = api(transport).updateGrievance(3, "resolved", null)
        val sent = transport.requests.single()
        assertEquals("PATCH", sent.method)
        assertEquals("/api/app/grievances/queue/3", sent.path)
        assertEquals("""{"status":"resolved"}""", sent.body)
        assertEquals("GRV-3", saved.reference)
    }

    @Test
    fun updateGrievanceSendsStatusAndActionTogether() = runTest {
        val transport = FakeTransport {
            HttpResponse(200, """{"ok": true, "grievance": $adminRowJson}""")
        }
        api(transport).updateGrievance(3, "under_review", "Called the filer.")
        val body = transport.requests.single().body!!
        assertTrue(body.contains("\"status\":\"under_review\""))
        assertTrue(body.contains("\"adminAction\":\"Called the filer.\""))
    }

    @Test
    fun missingGrievanceIsThe404Sentence() = runTest {
        val transport = FakeTransport {
            HttpResponse(404, """{"ok": false, "message": "Not found."}""")
        }
        try {
            api(transport).grievance(999)
            fail("a missing id must throw")
        } catch (e: ApiException) {
            assertEquals(404, e.status)
            assertEquals("Not found.", e.message)
        }
    }
}
