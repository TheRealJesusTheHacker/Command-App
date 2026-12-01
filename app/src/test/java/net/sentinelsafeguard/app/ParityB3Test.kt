package net.sentinelsafeguard.app

import java.io.File
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import net.sentinelsafeguard.app.config.ApiConfig
import net.sentinelsafeguard.app.data.FieldSyncEntry
import net.sentinelsafeguard.app.data.FieldSyncLogic
import net.sentinelsafeguard.app.data.FieldSyncStatus
import net.sentinelsafeguard.app.data.api.ApiException
import net.sentinelsafeguard.app.data.api.HttpRequest
import net.sentinelsafeguard.app.data.api.HttpResponse
import net.sentinelsafeguard.app.data.api.HttpTransport
import net.sentinelsafeguard.app.data.api.SentinelApi
import net.sentinelsafeguard.app.data.api.adminTabMatrix
import net.sentinelsafeguard.app.data.api.automationsConfig
import net.sentinelsafeguard.app.data.api.automationsDismiss
import net.sentinelsafeguard.app.data.api.backupBundleDownload
import net.sentinelsafeguard.app.data.api.calendarSyncRun
import net.sentinelsafeguard.app.data.api.cfAccessReconcile
import net.sentinelsafeguard.app.data.api.cfAccessSetToken
import net.sentinelsafeguard.app.data.api.cfAccessStatus
import net.sentinelsafeguard.app.data.api.contractSignatureDelete
import net.sentinelsafeguard.app.data.api.contractSignatureUpdate
import net.sentinelsafeguard.app.data.api.ctosSetGate
import net.sentinelsafeguard.app.data.api.ctosSetKey
import net.sentinelsafeguard.app.data.api.ctosSetProxy
import net.sentinelsafeguard.app.data.api.devProjectDownload
import net.sentinelsafeguard.app.data.api.devProjects
import net.sentinelsafeguard.app.data.api.fieldAssetImport
import net.sentinelsafeguard.app.data.api.fieldSyncPush
import net.sentinelsafeguard.app.data.api.fieldSyncStatus
import net.sentinelsafeguard.app.data.api.leadIngest
import net.sentinelsafeguard.app.data.api.opsContractAudit
import net.sentinelsafeguard.app.data.api.portalBook
import net.sentinelsafeguard.app.data.api.portalBookingCancel
import net.sentinelsafeguard.app.data.api.portalBookingSlots
import net.sentinelsafeguard.app.data.api.portalEmergencyContacts
import net.sentinelsafeguard.app.data.api.portalMaintenanceWindows
import net.sentinelsafeguard.app.data.api.portalMyBookings
import net.sentinelsafeguard.app.data.api.portalMyChecklists
import net.sentinelsafeguard.app.data.api.portalMyLocations
import net.sentinelsafeguard.app.data.api.portalMySiteProfiles
import net.sentinelsafeguard.app.data.api.portalRetainer
import net.sentinelsafeguard.app.data.api.portalSecretView
import net.sentinelsafeguard.app.data.api.portalSecrets
import net.sentinelsafeguard.app.data.api.portalWizard
import net.sentinelsafeguard.app.data.api.portalWizardStep
import net.sentinelsafeguard.app.data.api.portalWizardSubmit
import net.sentinelsafeguard.app.data.api.savedViewRename
import net.sentinelsafeguard.app.data.api.searchHealth
import net.sentinelsafeguard.app.data.api.staffPacketDocument
import net.sentinelsafeguard.app.data.api.subcontractorJobs
import net.sentinelsafeguard.app.data.api.subcontractorUpload
import net.sentinelsafeguard.app.data.api.ticketSignoffDelete
import net.sentinelsafeguard.app.data.api.ticketSignoffUpdate
import net.sentinelsafeguard.app.data.api.todayDefcon
import net.sentinelsafeguard.app.data.api.websiteTicketsSync
import net.sentinelsafeguard.app.ui.MirrorCopy
import net.sentinelsafeguard.app.ui.MirrorNav
import net.sentinelsafeguard.app.ui.ParityB3Logic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * APP-PARITY-B3 (1.7.34): wire + logic pins for the Batch 3
 * mirrors (frozen contract APP-PARITY-CONTRACT-2026-11-30
 * §3.1–§3.13). Same discipline as ParityB1/B2Test: exact
 * request paths IN ORDER, exact body key sets (the web
 * handlers' own shapes, verified first-hand against the
 * deployed server.py), the device token on every call,
 * server refusals verbatim, and gates reading server facts
 * only — never a local id check. Secret-shaped values ride
 * exactly one scripted request in memory; no real secret
 * value appears in any fixture.
 */
class ParityB3Test {

    /** An api scripted with the given (status, body) answers,
     *  consumed in order (the last one repeats). */
    private fun apiWith(
        vararg responses: Pair<Int, String>,
    ): Pair<SentinelApi, FakeTransport> {
        var index = 0
        val transport = FakeTransport {
            val r = responses[minOf(index, responses.size - 1)]
            index++
            HttpResponse(r.first, r.second)
        }
        val api = SentinelApi(
            ApiConfig("https://command.example.test", "", ""), transport,
        ).also { it.deviceToken = "device-token" }
        return api to transport
    }

    private fun json(text: String): JsonObject =
        Json.parseToJsonElement(text).jsonObject

    private fun bodyOf(call: HttpRequest): JsonObject =
        Json.parseToJsonElement(call.body!!).jsonObject

    private fun assertAllAuthed(t: FakeTransport) {
        t.requests.forEach { req ->
            assertEquals("Bearer device-token", req.headers["Authorization"])
        }
    }

    private fun paths(t: FakeTransport): List<String> =
        t.requests.map { "${it.method} ${it.path}" }

    // ---------- §3.1 Portal "my" sections ----------

    @Test
    fun portalMySectionsRideTheirRoutes() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"retainers":[]}""",
            200 to """{"ok":true,"windows":[]}""",
            200 to """{"ok":true,"contacts":[]}""",
            200 to """{"ok":true,"linked":true,"locations":[]}""",
            200 to """{"ok":true,"linked":true,"siteProfiles":[]}""",
            200 to """{"ok":true,"runs":[]}""",
        )
        a.portalRetainer()
        a.portalMaintenanceWindows()
        a.portalEmergencyContacts()
        a.portalMyLocations()
        a.portalMySiteProfiles()
        a.portalMyChecklists()
        assertEquals(
            listOf(
                "GET /api/app/portal/retainer",
                "GET /api/app/portal/maintenance-windows",
                "GET /api/app/portal/emergency-contacts",
                "GET /api/app/portal/locations",
                "GET /api/app/portal/site-profiles",
                "GET /api/app/portal/checklists",
            ),
            paths(t),
        )
        assertAllAuthed(t)
        // No portal call ever names a client id — the client
        // is derived from the token server-side.
        t.requests.forEach { req ->
            assertFalse(req.path.contains("clientId"))
            assertNull(req.body)
        }
    }

    // ---------- §3.2 Booking + wizard ----------

    @Test
    fun bookingFlowRidesItsRoutes() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"slots":[]}""",
            200 to """{"ok":true,"bookingId":9,"jobId":31,"ticketId":77,"message":"Booked."}""",
            200 to """{"ok":true,"bookings":[]}""",
            200 to """{"ok":true,"message":"Cancelled."}""",
            200 to """{"ok":true,"message":"Cancelled."}""",
        )
        a.portalBookingSlots("Checkup", "2026-12-05", 7)
        val booked = a.portalBook("Checkup", "2026-12-05", "09:00")
        a.portalMyBookings()
        a.portalBookingCancel(9, "Running late")
        a.portalBookingCancel(9, null)
        assertEquals(
            listOf(
                "GET /api/app/portal/bookings/slots?serviceName=Checkup&fromDate=2026-12-05&days=7",
                "POST /api/app/portal/bookings",
                "GET /api/app/portal/bookings",
                "POST /api/app/portal/bookings/9/cancel",
                "POST /api/app/portal/bookings/9/cancel",
            ),
            paths(t),
        )
        // The book body is exactly the handler's three fields —
        // a clientId is never sent (the handler overrides it).
        assertEquals(
            setOf("serviceName", "workDate", "startTime"),
            bodyOf(t.requests[1]).keys,
        )
        assertEquals(setOf("note"), bodyOf(t.requests[3]).keys)
        // A blank note rides as an empty body, not a blank key.
        assertEquals(emptySet<String>(), bodyOf(t.requests[4]).keys)
        assertEquals(77, json(booked.toString()).let {
            (it["ticketId"] as kotlinx.serialization.json.JsonPrimitive)
                .content.toInt()
        })
        assertAllAuthed(t)
    }

    @Test
    fun bookingOverlapRefusalIsVerbatim() = runTest {
        val (a, _) = apiWith(
            403 to """{"ok":false,"message":"That time was just taken — pick another slot."}""",
        )
        try {
            a.portalBook("Checkup", "2026-12-05", "09:00")
            fail("expected the overlap refusal")
        } catch (e: ApiException) {
            assertEquals(403, e.status)
            assertEquals(
                "That time was just taken — pick another slot.", e.message,
            )
        }
    }

    @Test
    fun wizardStepAndSubmitBodies() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"linked":true,"steps":[],"submission":null}""",
            200 to """{"ok":true,"submissionId":5,"currentStep":1,"message":"Progress saved."}""",
            200 to """{"ok":true,"submissionId":5,"message":"Submitted."}""",
            200 to """{"ok":true,"submissionId":5,"message":"Submitted."}""",
        )
        a.portalWizard()
        a.portalWizardStep(
            0, buildJsonObject { put("business", buildJsonObject { }) },
        )
        a.portalWizardSubmit(3, null)
        a.portalWizardSubmit(
            3, buildJsonObject { put("concerns", "none") },
        )
        assertEquals(
            listOf(
                "GET /api/app/portal/wizard",
                "POST /api/app/portal/wizard/step",
                "POST /api/app/portal/wizard/submit",
                "POST /api/app/portal/wizard/submit",
            ),
            paths(t),
        )
        assertEquals(setOf("step", "payload"), bodyOf(t.requests[1]).keys)
        // Submit without a payload sends the step alone.
        assertEquals(setOf("step"), bodyOf(t.requests[2]).keys)
        assertEquals(setOf("step", "payload"), bodyOf(t.requests[3]).keys)
        assertAllAuthed(t)
    }

    // ---------- §3.3 Subcontractor + secrets ----------

    @Test
    fun subcontractorJobsAndUploadRideTheirRoutes() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"jobs":[]}""",
            200 to """{"ok":true,"uploadId":3,"message":"Uploaded."}""",
        )
        a.subcontractorJobs()
        val bytes = "work-product".toByteArray()
        a.subcontractorUpload(12, bytes, "photo.jpg", "image/jpeg")
        assertEquals(
            listOf(
                "GET /api/app/subcontractor/jobs",
                "POST /api/app/subcontractor/upload",
            ),
            paths(t),
        )
        val up = t.requests[1]
        assertEquals("12", up.headers["X-Job-Id"])
        assertEquals("photo.jpg", up.headers["X-File-Name"])
        assertEquals("image/jpeg", up.headers["Content-Type"])
        assertTrue(bytes.contentEquals(up.bodyBytes!!))
        assertNull(up.body)
        assertAllAuthed(t)
    }

    @Test
    fun subcontractorUploadToUnassignedJobRefusesVerbatim() = runTest {
        val (a, _) = apiWith(
            400 to """{"ok":false,"message":"Job not found."}""",
        )
        try {
            a.subcontractorUpload(99, "x".toByteArray(), "f.bin", "application/octet-stream")
            fail("expected the job refusal")
        } catch (e: ApiException) {
            assertEquals(400, e.status)
            assertEquals("Job not found.", e.message)
        }
    }

    @Test
    fun secretsListCarriesNoValueAndViewBurnsOnce() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"secrets":[{"id":7,"label":"Gate code"}]}""",
            200 to """{"ok":true,"value":"fixture-value","label":"Gate code"}""",
            403 to """{"ok":false,"message":"That secret is no longer available."}""",
        )
        val list = a.portalSecrets()
        // The list payload is metadata only — the shaping
        // never looks for a value on a row.
        assertEquals(
            "Gate code",
            ParityB3Logic.secretRowTitle(
                (list["secrets"] as kotlinx.serialization.json.JsonArray)[0]
                    .jsonObject,
            ),
        )
        val viewed = a.portalSecretView(7)
        assertEquals(
            "fixture-value",
            (viewed["value"] as kotlinx.serialization.json.JsonPrimitive).content,
        )
        try {
            a.portalSecretView(7)
            fail("expected the burned-secret refusal")
        } catch (e: ApiException) {
            assertEquals(
                "That secret is no longer available.", e.message,
            )
        }
        assertEquals(
            listOf(
                "GET /api/app/portal/secrets",
                "POST /api/app/portal/secrets/7/view",
                "POST /api/app/portal/secrets/7/view",
            ),
            paths(t),
        )
        assertEquals("{}", t.requests[1].body)
        assertAllAuthed(t)
    }

    // ---------- §3.4 Developer section ----------

    /** A transport whose downloads answer a refusal status
     *  WITHOUT sinking any bytes — the server's non-holder
     *  shape (403 JSON, no bundle). */
    private class RefusingTransport(private val status: Int) : HttpTransport {
        val requests = mutableListOf<HttpRequest>()
        var sunkBytes = 0
        override suspend fun execute(request: HttpRequest): HttpResponse {
            requests += request
            return HttpResponse(status, """{"ok":false,"message":"Forbidden."}""")
        }
        override suspend fun download(
            request: HttpRequest,
            sink: (ByteArray) -> Unit,
        ): HttpResponse {
            requests += request
            return HttpResponse(status, "")
        }
    }

    @Test
    fun devProjectsRideTheirRoute() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"devBadge":true,"projects":[]}""",
        )
        a.devProjects()
        assertEquals(listOf("GET /api/app/dev/projects"), paths(t))
        assertAllAuthed(t)
    }

    @Test
    fun devDownloadDeliversBytesOnSuccess() = runTest {
        val (a, t) = apiWith(200 to "")
        val chunks = mutableListOf<ByteArray>()
        val status = a.devProjectDownload("bundle.zip") { chunks += it }
        assertEquals(200, status)
        assertEquals(
            listOf("GET /api/app/dev/download?file=bundle.zip"), paths(t),
        )
        assertEquals(
            "fake-apk-bytes",
            chunks.flatMap { it.toList() }.toByteArray().decodeToString(),
        )
        assertAllAuthed(t)
    }

    @Test
    fun devDownloadRefusalDeliversNoBytes() = runTest {
        val transport = RefusingTransport(403)
        val api = SentinelApi(
            ApiConfig("https://command.example.test", "", ""), transport,
        ).also { it.deviceToken = "device-token" }
        var sunk = 0
        try {
            api.devProjectDownload("bundle.zip") { sunk += it.size }
            fail("expected the non-holder refusal")
        } catch (e: ApiException) {
            assertEquals(403, e.status)
        }
        assertEquals(0, sunk)
        assertEquals(0, transport.sunkBytes)
    }

    // ---------- §3.5 Cloudflare Access admin ----------

    @Test
    fun cfAccessRidesItsRoutesAndTheTokenBodyIsExact() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"configured":false}""",
            200 to """{"ok":true,"configured":true}""",
            200 to """{"ok":true,"message":"Reconciled."}""",
        )
        a.cfAccessStatus()
        a.cfAccessSetToken("fixture-token-value")
        a.cfAccessReconcile()
        assertEquals(
            listOf(
                "GET /api/app/admin/cf-access",
                "POST /api/app/admin/cf-access/token",
                "POST /api/app/admin/cf-access/reconcile",
            ),
            paths(t),
        )
        // The token body is exactly one write-only key.
        assertEquals(setOf("cfToken"), bodyOf(t.requests[1]).keys)
        assertEquals("{}", t.requests[2].body)
        assertAllAuthed(t)
    }

    @Test
    fun cfReconcileFailureIsAStatusNotAnException() = runTest {
        // The twin rides _app_wrap: an upstream API failure
        // answers 200 {ok:false, error} — data, not a throw.
        val (a, _) = apiWith(
            200 to """{"ok":false,"error":"Cloudflare did not answer."}""",
        )
        val r = a.cfAccessReconcile()
        assertEquals(
            "Cloudflare did not answer.",
            (r["error"] as kotlinx.serialization.json.JsonPrimitive).content,
        )
    }

    @Test
    fun cfAccessNonOwnerRefusalIsVerbatim() = runTest {
        val (a, _) = apiWith(
            403 to """{"ok":false,"message":"Owner only."}""",
        )
        try {
            a.cfAccessStatus()
            fail("expected the owner refusal")
        } catch (e: ApiException) {
            assertEquals("Owner only.", e.message)
        }
    }

    // ---------- §3.6 + §3.7 Platform ----------

    @Test
    fun websiteSyncFailureIsAStatusPayload() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":false,"imported":0,"lastError":"feed down"}""",
        )
        val r = a.websiteTicketsSync()
        assertEquals(
            listOf("POST /api/app/admin/website-tickets/sync"), paths(t),
        )
        assertEquals("{}", t.requests[0].body)
        assertEquals(
            0,
            (r["imported"] as kotlinx.serialization.json.JsonPrimitive)
                .content.toInt(),
        )
        assertAllAuthed(t)
    }

    @Test
    fun searchHealthRidesItsRoute() = runTest {
        val (a, t) = apiWith(200 to """{"ok":true,"live":{},"stored":{}}""")
        a.searchHealth()
        assertEquals(listOf("GET /api/app/search/health"), paths(t))
        assertAllAuthed(t)
    }

    // ---------- §3.8 Automations + calendar sync ----------

    @Test
    fun automationsConfigAndDismissBodies() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"config":{},"message":"Automation configuration saved."}""",
            200 to """{"ok":true,"kind":"ticket_draft","id":4,"message":"Automation item dismissed."}""",
        )
        val body = ParityB3Logic.automationConfigBody(
            "30", "14", "", "", "", null,
        )!!
        a.automationsConfig(body)
        a.automationsDismiss("ticket_draft", 4)
        assertEquals(
            listOf(
                "POST /api/app/today/automations/config",
                "POST /api/app/today/automations/dismiss",
            ),
            paths(t),
        )
        assertEquals(
            setOf("expiryLeadDays", "staleDays"),
            bodyOf(t.requests[0]).keys,
        )
        assertEquals(setOf("kind", "id"), bodyOf(t.requests[1]).keys)
        assertAllAuthed(t)
    }

    @Test
    fun calendarSyncRunRidesItsRoute() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"summary":"ok","message":"Calendar sync run."}""",
        )
        a.calendarSyncRun()
        assertEquals(
            listOf("POST /api/app/today/calendar-sync/run"), paths(t),
        )
        assertEquals("{}", t.requests[0].body)
        assertAllAuthed(t)
    }

    // ---------- §3.9 Sign-offs, signatures, views, ops ----------

    @Test
    fun signoffAndSignatureCallsReachTheImmutabilityRefusals() = runTest {
        val refusal = 403 to """{"ok":false,"message":"Sign-offs are immutable once written and cannot be updated."}"""
        val (a, t) = apiWith(refusal, refusal, refusal, refusal)
        val messages = mutableListOf<String>()
        try { a.ticketSignoffUpdate(9, "Sam") } catch (e: ApiException) {
            messages += e.message
        }
        try { a.ticketSignoffDelete(9) } catch (e: ApiException) {
            messages += e.message
        }
        try { a.contractSignatureUpdate(3, "Sam") } catch (e: ApiException) {
            messages += e.message
        }
        try { a.contractSignatureDelete(3) } catch (e: ApiException) {
            messages += e.message
        }
        assertEquals(
            listOf(
                "PATCH /api/app/tickets/9/signoff",
                "DELETE /api/app/tickets/9/signoff",
                "POST /api/app/contracts/signatures/3/update",
                "DELETE /api/app/contracts/signatures/3",
            ),
            paths(t),
        )
        assertEquals(setOf("signerName"), bodyOf(t.requests[0]).keys)
        assertEquals(setOf("signerName"), bodyOf(t.requests[2]).keys)
        assertEquals(4, messages.size)
        assertAllAuthed(t)
    }

    @Test
    fun contractAuditTabMatrixAndSavedViewRename() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"contractId":8,"export":{}}""",
            200 to """{"ok":true,"tabs":[],"roles":[],"canManage":true}""",
            200 to """{"ok":true,"id":6,"name":"Mine","message":"View renamed."}""",
            403 to """{"ok":false,"message":"View not found."}""",
        )
        a.opsContractAudit(8)
        a.adminTabMatrix()
        a.savedViewRename(6, "Mine")
        try {
            a.savedViewRename(7, "Theirs")
            fail("expected the not-found refusal")
        } catch (e: ApiException) {
            assertEquals("View not found.", e.message)
        }
        assertEquals(
            listOf(
                "GET /api/app/ops-views/contract-audit?contractId=8",
                "GET /api/app/admin/tab-matrix",
                "POST /api/app/saved-views/6/rename",
                "POST /api/app/saved-views/7/rename",
            ),
            paths(t),
        )
        assertEquals(setOf("name"), bodyOf(t.requests[2]).keys)
        assertAllAuthed(t)
    }

    // ---------- §3.10 Field & platform completions ----------

    @Test
    fun fieldCompletionsRideTheirRoutes() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"batch":{"id":4,"state":"staged"}}""",
            200 to """{"ok":true,"receipts":[],"totals":{},"lastSyncAt":null}""",
            200 to """{"ok":true,"packet":{},"pdfBase64":"","pdfSha256":"","pdfSizeBytes":0}""",
            200 to """{"ok":true,"id":21,"created":true,"lead":{}}""",
        )
        a.fieldAssetImport(4)
        a.fieldSyncStatus()
        a.staffPacketDocument(11)
        a.leadIngest(
            buildJsonObject {
                put("business", "Fixture Co")
                put("email", "a@example.test")
            },
        )
        assertEquals(
            listOf(
                "GET /api/app/pipeline-field/asset-import/4",
                "GET /api/app/pipeline-field/sync-status",
                "GET /api/app/assurance/packets/11/document",
                "POST /api/app/pipeline-packets/leads/ingest",
            ),
            paths(t),
        )
        // The ingest body wraps the lead under its own key —
        // the website bridge's shape.
        assertEquals(setOf("lead"), bodyOf(t.requests[3]).keys)
        assertEquals(
            setOf("business", "email"),
            (bodyOf(t.requests[3])["lead"] as JsonObject).keys,
        )
        assertAllAuthed(t)
    }

    @Test
    fun backupDownloadRidesTheAppTwinWithTheToken() = runTest {
        val (a, t) = apiWith(200 to "")
        val chunks = mutableListOf<ByteArray>()
        val status = a.backupBundleDownload("single-use-fixture") {
            chunks += it
        }
        assertEquals(200, status)
        assertEquals(
            listOf("GET /api/app/admin/backups/download?t=single-use-fixture"),
            paths(t),
        )
        assertTrue(chunks.isNotEmpty())
        assertAllAuthed(t)
    }

    @Test
    fun ctosSettingsBodiesAreExact() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"configured":true,"last4":"wxyz"}""",
            200 to """{"ok":true,"proxy":{"scheme":"http","host":"127.0.0.1"}}""",
            200 to """{"ok":true,"proxy":null}""",
            200 to """{"ok":true,"id":3}""",
            200 to """{"ok":true,"revoked":true}""",
        )
        val keyAnswer = a.ctosSetKey("fixture-source", "fixture-key-value")
        a.ctosSetProxy(
            buildJsonObject { put("proxyUrl", "http://127.0.0.1:8080") },
        )
        a.ctosSetProxy(buildJsonObject { })
        a.ctosSetGate(
            buildJsonObject {
                put("target", "example.test")
                put("basisKind", "fixture")
            },
        )
        a.ctosSetGate(
            buildJsonObject {
                put("op", "revoke")
                put("id", 3)
            },
        )
        assertEquals(
            listOf(
                "POST /api/app/osint/ctos/settings/key",
                "POST /api/app/osint/ctos/settings/proxy",
                "POST /api/app/osint/ctos/settings/proxy",
                "POST /api/app/osint/ctos/settings/gate",
                "POST /api/app/osint/ctos/settings/gate",
            ),
            paths(t),
        )
        assertEquals(setOf("source", "key"), bodyOf(t.requests[0]).keys)
        // An empty proxy body is the clear — it sends as {}.
        assertEquals(emptySet<String>(), bodyOf(t.requests[2]).keys)
        assertEquals(setOf("op", "id"), bodyOf(t.requests[4]).keys)
        // The key answer carries only the masked tail.
        assertEquals(
            "wxyz",
            (keyAnswer["last4"] as kotlinx.serialization.json.JsonPrimitive)
                .content,
        )
        assertFalse(keyAnswer.toString().contains("fixture-key-value"))
        assertAllAuthed(t)
    }

    // ---------- §3.11 DEFCON ----------

    @Test
    fun defconRidesItsRoute() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"cyber":null,"geo":null}""",
        )
        a.todayDefcon()
        assertEquals(listOf("GET /api/app/today/defcon"), paths(t))
        assertAllAuthed(t)
    }

    @Test
    fun defconSidesParseAndHideHonestly() {
        val both = json(
            """{"ok":true,"cyber":{"defcon":3,"name":"Guarded",""" +
                """"computedAt":"2026-11-30T00:00:00Z","stale":true,"pending":false},""" +
                """"geo":{"defcon":4,"name":"Blue","computedAt":"","stale":false,"pending":true}}""",
        )
        assertTrue(ParityB3Logic.defconBandVisible(both))
        val cyber = ParityB3Logic.defconSide(both, "cyber")!!
        assertEquals(3, cyber.level)
        assertEquals("Guarded", cyber.name)
        assertTrue(cyber.stale)
        assertFalse(cyber.pending)
        val geo = ParityB3Logic.defconSide(both, "geo")!!
        assertEquals(4, geo.level)
        assertTrue(geo.pending)
        // A null side hides; both null hides the band.
        val oneNull = json("""{"ok":true,"cyber":null,"geo":{"defcon":5}}""")
        assertNull(ParityB3Logic.defconSide(oneNull, "cyber"))
        assertTrue(ParityB3Logic.defconBandVisible(oneNull))
        val bothNull = json("""{"ok":true,"cyber":null,"geo":null}""")
        assertFalse(ParityB3Logic.defconBandVisible(bothNull))
        assertFalse(ParityB3Logic.defconBandVisible(null))
        // A side whose level the feed did not carry hides too —
        // no level is ever invented.
        val noLevel = json("""{"ok":true,"cyber":{"name":"?"},"geo":null}""")
        assertNull(ParityB3Logic.defconSide(noLevel, "cyber"))
        assertFalse(ParityB3Logic.defconBandVisible(noLevel))
    }

    // ---------- §3.8 Automations logic ----------

    @Test
    fun automationDismissKindsMatchTheHandlerVocabulary() {
        assertEquals("ticket_draft", ParityB3Logic.automationDismissKind("ticketDrafts"))
        assertEquals("note", ParityB3Logic.automationDismissKind("ticketNotes"))
        assertEquals("alert", ParityB3Logic.automationDismissKind("ownerAlerts"))
        assertEquals("kb", ParityB3Logic.automationDismissKind("kbReview"))
        assertEquals("postmortem", ParityB3Logic.automationDismissKind("postmortems"))
        assertEquals("review_draft", ParityB3Logic.automationDismissKind("reviewDrafts"))
        // Lead packets have NO dismiss kind server-side.
        assertNull(ParityB3Logic.automationDismissKind("leadPackets"))
        assertNull(ParityB3Logic.automationDismissKind("anythingElse"))
        // The section order is the display order.
        assertEquals(
            listOf(
                "ticketDrafts", "reviewDrafts", "postmortems",
                "leadPackets", "ticketNotes", "ownerAlerts", "kbReview",
            ),
            ParityB3Logic.AUTOMATION_DRAFT_SECTIONS.map { it.first },
        )
    }

    @Test
    fun automationRowLiveFollowsTheCountsRule() {
        val draft = json("""{"id":1,"status":"draft"}""")
        val dismissed = json("""{"id":2,"status":"dismissed"}""")
        val open = json("""{"id":3,"status":"open"}""")
        assertTrue(ParityB3Logic.automationRowLive("ticketDrafts", draft))
        assertFalse(ParityB3Logic.automationRowLive("ticketDrafts", dismissed))
        assertTrue(ParityB3Logic.automationRowLive("kbReview", open))
        assertFalse(ParityB3Logic.automationRowLive("kbReview", draft))
    }

    @Test
    fun automationConfigBodyCarriesTheHandlersOwnKeys() {
        // The deployed handler's camelCase argument names —
        // the contract's §3.8 summary line lists keys the
        // handler never reads (see the discrepancy note in
        // ParityB3Logic); the body follows the handler.
        val body = ParityB3Logic.automationConfigBody(
            "30", "14", "72", "6", "90", true,
        )!!
        assertEquals(
            setOf(
                "expiryLeadDays", "staleDays", "timerHours",
                "kbMonths", "renewalHorizonDays", "enabled",
            ),
            body.keys,
        )
        // Blanks are untouched fields — they do not ride.
        val partial = ParityB3Logic.automationConfigBody(
            "", "14", "", "", "", null,
        )!!
        assertEquals(setOf("staleDays"), partial.keys)
        // A non-numeric entry builds NO body: nothing is sent
        // on a typo.
        assertNull(
            ParityB3Logic.automationConfigBody(
                "soon", "", "", "", "", null,
            ),
        )
        // The saved config reads back with the handler's
        // snake_case keys.
        val config = json("""{"expiry_lead_days":30,"stale_days":14}""")
        assertEquals(
            30, ParityB3Logic.automationConfigValue(config, "expiry_lead_days"),
        )
        assertEquals(
            14, ParityB3Logic.automationConfigValue(config, "stale_days"),
        )
        assertNull(ParityB3Logic.automationConfigValue(config, "timer_hours"))
        assertNull(ParityB3Logic.automationConfigValue(null, "stale_days"))
    }

    @Test
    fun automationRowTitleFallsBackHonestly() {
        assertEquals(
            "Fix the thing",
            ParityB3Logic.automationRowTitle(json("""{"title":"Fix the thing"}""")),
        )
        assertEquals(
            "Item #12",
            ParityB3Logic.automationRowTitle(json("""{"id":12}""")),
        )
        assertEquals(
            "Item",
            ParityB3Logic.automationRowTitle(json("""{}""")),
        )
    }

    // ---------- §3.2/§3.3/§3.4 small logic ----------

    @Test
    fun bookingSlotLabelAndWizardStepAndSecretTitle() {
        val slot = json(
            """{"workDate":"2026-12-05","startTime":"09:00","endTime":"10:00"}""",
        )
        assertEquals(
            "2026-12-05 · 09:00 · 10:00",
            ParityB3Logic.bookingSlotLabel(slot),
        )
        assertEquals(
            "Slot", ParityB3Logic.bookingSlotLabel(json("""{}""")),
        )
        val wizard = json("""{"submission":{"currentStep":2}}""")
        assertEquals(2, ParityB3Logic.wizardCurrentStep(wizard))
        assertEquals(
            0, ParityB3Logic.wizardCurrentStep(json("""{"submission":null}""")),
        )
        assertEquals(
            "Gate code",
            ParityB3Logic.secretRowTitle(json("""{"label":"Gate code"}""")),
        )
        assertEquals(
            "Secret #7",
            ParityB3Logic.secretRowTitle(json("""{"id":7}""")),
        )
    }

    @Test
    fun devNavGateIsTheServersOwnRule() {
        // OWNER always; any other account only with the
        // Verified Dev badge — both /me badge facts.
        assertTrue(ParityB3Logic.devNavVisible(ownerBadge = true, devBadge = false))
        assertTrue(ParityB3Logic.devNavVisible(ownerBadge = false, devBadge = true))
        assertTrue(ParityB3Logic.devNavVisible(ownerBadge = true, devBadge = true))
        assertFalse(ParityB3Logic.devNavVisible(ownerBadge = false, devBadge = false))
    }

    // ---------- §3.12 Sync-push producer ----------

    private fun entry(
        key: String,
        kind: String = "note",
        status: FieldSyncStatus = FieldSyncStatus.PENDING,
    ): FieldSyncEntry = FieldSyncEntry(
        key = key,
        kind = kind,
        payload = buildJsonObject {
            put("ticketId", 5)
            put("text", "fixture")
        },
        clientTs = 1_700_000_000_000L,
        status = status,
    )

    @Test
    fun syncPushBodyShapeIsExact() {
        val body = FieldSyncLogic.buildPushBody(
            listOf(entry("k1"), entry("k2", kind = "photo")),
        )
        assertEquals(setOf("actions"), body.keys)
        val actions = body["actions"] as kotlinx.serialization.json.JsonArray
        assertEquals(2, actions.size)
        val first = actions[0].jsonObject
        assertEquals(
            setOf("key", "kind", "payload", "clientTs"), first.keys,
        )
        assertEquals(
            "k1",
            (first["key"] as kotlinx.serialization.json.JsonPrimitive).content,
        )
        // The handler's vocabulary + batch cap.
        assertEquals(
            setOf("note", "checklist", "timer_start", "timer_stop", "photo"),
            FieldSyncLogic.KINDS,
        )
        assertEquals(100, FieldSyncLogic.MAX_BATCH)
        // Idempotency keys are fresh and unique.
        assertTrue(FieldSyncLogic.newKey() != FieldSyncLogic.newKey())
    }

    @Test
    fun syncPushWireCallRidesItsRoute() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"receipts":[]}""",
        )
        a.fieldSyncPush(
            FieldSyncLogic.buildPushBody(listOf(entry("k1"))),
        )
        assertEquals(
            listOf("POST /api/app/pipeline-field/sync-push"), paths(t),
        )
        assertAllAuthed(t)
    }

    @Test
    fun enqueueDedupesByKeyAndNextBatchIsPendingOnly() {
        var entries = FieldSyncLogic.enqueue(emptyList(), entry("k1"))
        entries = FieldSyncLogic.enqueue(entries, entry("k2"))
        // Re-enqueueing a key replaces it in place and returns
        // it to PENDING (a kept verdict does not stick).
        val kept = entries[0].copy(
            status = FieldSyncStatus.REJECTED, detail = "no",
        )
        entries = FieldSyncLogic.enqueue(listOf(kept, entries[1]), entry("k1"))
        assertEquals(2, entries.size)
        assertEquals(FieldSyncStatus.PENDING, entries[0].status)
        assertNull(entries[0].detail)
        // nextBatch: pending only, in order, capped.
        val mixed = listOf(
            entry("a"),
            entry("b", status = FieldSyncStatus.SUPERSEDED),
            entry("c"),
        )
        assertEquals(
            listOf("a", "c"),
            FieldSyncLogic.nextBatch(mixed).map { it.key },
        )
        assertEquals(
            listOf("a"),
            FieldSyncLogic.nextBatch(mixed, limit = 1).map { it.key },
        )
    }

    @Test
    fun receiptsApplyExactlyOnceSemantics() {
        val entries = listOf(
            entry("applied1"), entry("sup1"), entry("rej1"),
            entry("wait1", kind = "photo"), entry("untouched"),
        )
        val receipts = FieldSyncLogic.parseReceipts(
            json(
                """{"receipts":[
                  {"key":"applied1","kind":"note","status":"applied","serverRefId":10},
                  {"key":"sup1","kind":"note","status":"superseded","detail":"Server state won."},
                  {"key":"rej1","kind":"note","status":"rejected","detail":"Ticket is closed."},
                  {"key":"wait1","kind":"photo","status":"awaiting_upload","detail":"Bytes not landed."}
                ]}""",
            ),
        )
        assertEquals(4, receipts.size)
        val out = FieldSyncLogic.applyReceipts(entries, receipts)
        // applied is gone; the rest remain, in order.
        assertEquals(
            listOf("sup1", "rej1", "wait1", "untouched"),
            out.map { it.key },
        )
        assertEquals(FieldSyncStatus.SUPERSEDED, out[0].status)
        assertEquals("Server state won.", out[0].detail)
        assertEquals(FieldSyncStatus.REJECTED, out[1].status)
        assertEquals("Ticket is closed.", out[1].detail)
        // awaiting_upload stays PENDING with the reason noted —
        // nothing was recorded server-side for it.
        assertEquals(FieldSyncStatus.PENDING, out[2].status)
        assertEquals("Bytes not landed.", out[2].detail)
        assertEquals(FieldSyncStatus.PENDING, out[3].status)
        // A replayed receipt parses as such.
        val replay = FieldSyncLogic.parseReceipts(
            json("""{"receipts":[{"key":"x","status":"applied","replayed":true}]}"""),
        )
        assertTrue(replay[0].replayed)
        // No receipts changes nothing.
        assertEquals(entries, FieldSyncLogic.applyReceipts(entries, emptyList()))
    }

    @Test
    fun queueSerializationRoundTrips() {
        val entries = listOf(
            entry("k1"),
            entry("k2", kind = "photo").copy(
                status = FieldSyncStatus.SUPERSEDED,
                detail = "kept",
                serverRefId = 44,
            ),
        )
        val back = FieldSyncLogic.deserializeEntries(
            FieldSyncLogic.serializeEntries(entries),
        )
        assertEquals(entries, back)
        assertEquals(
            emptyList<FieldSyncEntry>(),
            FieldSyncLogic.deserializeEntries(null),
        )
        assertEquals(
            emptyList<FieldSyncEntry>(),
            FieldSyncLogic.deserializeEntries("not json"),
        )
    }

    @Test
    fun fieldSyncEntryLabelsReadPlainly() {
        val note = buildJsonObject { put("ticketId", 5) }
        assertEquals(
            "Note on ticket #5",
            ParityB3Logic.fieldSyncEntryLabel("note", note),
        )
        val stop = buildJsonObject { put("entryId", 9) }
        assertEquals(
            "Timer stop · entry #9",
            ParityB3Logic.fieldSyncEntryLabel("timer_stop", stop),
        )
        // The photo claim hash is a real SHA-256 of the bytes.
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            ParityB3Logic.sha256Hex(ByteArray(0)),
        )
    }

    // ---------- Nav placement ----------

    @Test
    fun batch3NavSeats() {
        // Portal: the Batch 3 sections append after the
        // shipped order, like the B1/B2 additions.
        assertEquals(
            listOf("portal_my", "portal_bookings", "portal_secrets"),
            MirrorNav.PORTAL_VIEWS.takeLast(3).map { it.key },
        )
        // Admin: the Platform group carries CF Access +
        // Platform, after Finance.
        val adminLabels = MirrorNav.ADMIN_GROUPS.map { it.label }
        assertTrue("Platform" in adminLabels)
        val platform = MirrorNav.ADMIN_GROUPS.first { it.label == "Platform" }
        assertEquals(
            listOf("cfaccess", "platform"),
            platform.views.map { it.key },
        )
        // Intel carries Developer behind the devAccess flag.
        val intel = MirrorNav.GROUPS.first { it.label == "Intel" }
        val dev = intel.views.first { it.key == "dev" }
        assertEquals("devAccess", dev.flag)
        // Every new seat has its plain-words subtitle.
        listOf("portal_my", "portal_bookings", "portal_secrets", "subjobs", "dev")
            .forEach { key ->
                assertTrue(
                    "subtitle missing: $key",
                    MirrorCopy.subtitle(key) != null,
                )
            }
    }

    @Test
    fun subjobsIsTheSubcontractorRolesOwnSurfaceOnly() {
        val sub = MirrorNav.visibleGroups("Subcontractor", emptyMap(), taxOnly = false)
        assertTrue(sub.flatMap { it.views }.any { it.key == "subjobs" })
        val owner = MirrorNav.visibleGroups("OWNER", emptyMap(), taxOnly = false)
        assertFalse(owner.flatMap { it.views }.any { it.key == "subjobs" })
        val staff = MirrorNav.visibleGroups("STAFF", emptyMap(), taxOnly = false)
        assertFalse(staff.flatMap { it.views }.any { it.key == "subjobs" })
        // Developer follows the devAccess flag, not the role.
        val noFlag = MirrorNav.visibleGroups("OWNER", emptyMap(), taxOnly = false)
        assertFalse(noFlag.flatMap { it.views }.any { it.key == "dev" })
        val flagged = MirrorNav.visibleGroups(
            "OWNER", mapOf("devAccess" to true), taxOnly = false,
        )
        assertTrue(flagged.flatMap { it.views }.any { it.key == "dev" })
    }

    // ---------- Source hygiene ----------

    private fun src(path: String): String =
        File("app/src/main/java/net/sentinelsafeguard/app/$path").readText()

    @Test
    fun batch3CallPathsArePinnedInSource() {
        val api = src("data/api/ParityB3Api.kt")
        listOf(
            "/api/app/portal/retainer",
            "/api/app/portal/maintenance-windows",
            "/api/app/portal/emergency-contacts",
            "/api/app/portal/locations",
            "/api/app/portal/site-profiles",
            "/api/app/portal/checklists",
            "/api/app/portal/bookings/slots",
            "/api/app/portal/bookings",
            "/cancel",
            "/api/app/portal/wizard",
            "/api/app/portal/wizard/step",
            "/api/app/portal/wizard/submit",
            "/api/app/subcontractor/jobs",
            "/api/app/subcontractor/upload",
            "/api/app/portal/secrets",
            "/view",
            "/api/app/dev/projects",
            "/api/app/dev/download",
            "/api/app/admin/cf-access",
            "/api/app/admin/cf-access/token",
            "/api/app/admin/cf-access/reconcile",
            "/api/app/admin/website-tickets/sync",
            "/api/app/search/health",
            "/api/app/today/automations/config",
            "/api/app/today/automations/dismiss",
            "/api/app/today/calendar-sync/run",
            "/signoff",
            "/api/app/contracts/signatures/",
            "/api/app/ops-views/contract-audit",
            "/rename",
            "/api/app/admin/tab-matrix",
            "/api/app/pipeline-field/asset-import/",
            "/api/app/pipeline-field/sync-status",
            "/api/app/assurance/packets/",
            "/document",
            "/api/app/pipeline-packets/leads/ingest",
            "/api/app/admin/backups/download",
            "/api/app/osint/ctos/settings/key",
            "/api/app/osint/ctos/settings/proxy",
            "/api/app/osint/ctos/settings/gate",
            "/api/app/today/defcon",
        ).forEach { assertTrue("ParityB3Api route missing: $it", api.contains(it)) }

        val screens = src("ui/ParityB3Screens.kt")
        assertTrue(screens.contains("portalSecretView"))
        assertTrue(screens.contains("portalWizardSubmit"))
        assertTrue(screens.contains("subcontractorUpload"))
        assertTrue(screens.contains("devProjectDownload"))
        assertTrue(screens.contains("DefconBand"))
        assertTrue(screens.contains("AutomationConfigForm"))

        val today = src("ui/TodayPanels.kt")
        assertTrue(today.contains("DefconBand"))
        assertTrue(today.contains("automationsDismiss"))
        assertTrue(today.contains("calendarSyncRun"))
        assertTrue(today.contains("AUTOMATION_DRAFT_SECTIONS"))

        val injected = src("ui/InjectedScreens.kt")
        assertTrue(injected.contains("FieldSyncQueue"))
        assertTrue(injected.contains("fieldSyncStatus"))
        assertTrue(injected.contains("leadIngest"))
        assertTrue(injected.contains("opsContractAudit"))
        assertTrue(injected.contains("contractSignatureUpdate"))
        assertTrue(injected.contains("fieldAssetImport"))

        val ticketOps = src("ui/TicketOps.kt")
        assertTrue(ticketOps.contains("FieldSyncQueue"))
        assertTrue(ticketOps.contains("\"timer_start\""))
        assertTrue(ticketOps.contains("\"timer_stop\""))
        assertTrue(ticketOps.contains("\"checklist\""))
        assertTrue(ticketOps.contains("\"photo\""))
        assertTrue(ticketOps.contains("OfflineLogic.shouldQueue"))

        val admin = src("ui/AdminScreens.kt")
        assertTrue(admin.contains("cfAccessSetToken"))
        assertTrue(admin.contains("cfAccessReconcile"))
        assertTrue(admin.contains("websiteTicketsSync"))
        assertTrue(admin.contains("searchHealth"))
        assertTrue(admin.contains("adminTabMatrix"))
        assertTrue(admin.contains("backupBundleDownload"))

        val ctos = src("ui/CtosScreens.kt")
        assertTrue(ctos.contains("ctosSetKey"))
        assertTrue(ctos.contains("ctosSetProxy"))
        assertTrue(ctos.contains("ctosSetGate"))
        assertTrue(ctos.contains("CtosSettingsCard"))

        val queue = src("data/FieldSyncQueue.kt")
        assertTrue(queue.contains("fieldSyncPush"))
        assertTrue(queue.contains("MAX_BATCH"))

        // The Batch 3 logic + API + queue hold NO local
        // identity check: gates read payload facts and the
        // /me badge facts only.
        listOf(
            "ui/ParityB3Logic.kt", "data/api/ParityB3Api.kt",
            "data/FieldSyncQueue.kt",
        ).forEach { path ->
            val text = src(path)
            assertFalse("$path holds an id check", text.contains("id == 1"))
            assertFalse(
                "$path names the owner",
                text.contains("== \"Skyler\""),
            )
        }

        // No per-draft automation SEND exists anywhere in the
        // Batch 3 sources — drafts dismiss, they never send.
        assertFalse(api.contains("automationsSend"))
        assertFalse(today.contains("automationsSend"))

        // Every new surface's strings are externalized.
        val strings = File("app/src/main/res/values/strings.xml").readText()
        listOf(
            "b3_portal_my_title", "b3_bookings_title", "b3_secrets_title",
            "b3_secrets_burn_body", "b3_subjobs_title", "b3_dev_title",
            "b3_cf_title", "b3_cf_token_label", "b3_platform_sync_title",
            "b3_defcon_title", "b3_auto_config_title", "b3_calsync_run",
            "b3_signoff_edit", "b3_ops_audit_title", "b3_view_rename",
            "b3_tab_matrix", "b3_field_batch_fetch", "b3_fieldsync_title",
            "b3_packet_document", "b3_lead_ingest_title",
            "b3_ctos_settings_title", "b3_timer_queued",
        ).forEach {
            assertTrue("string missing: $it", strings.contains("name=\"$it\""))
        }
    }
}
