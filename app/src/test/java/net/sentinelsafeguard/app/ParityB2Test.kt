package net.sentinelsafeguard.app

import java.io.File
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import net.sentinelsafeguard.app.config.ApiConfig
import net.sentinelsafeguard.app.data.api.ApiException
import net.sentinelsafeguard.app.data.api.HttpRequest
import net.sentinelsafeguard.app.data.api.HttpResponse
import net.sentinelsafeguard.app.data.api.SentinelApi
import net.sentinelsafeguard.app.data.api.assetWarrantySave
import net.sentinelsafeguard.app.data.api.authorizationMarkAwaiting
import net.sentinelsafeguard.app.data.api.authorizationVerify
import net.sentinelsafeguard.app.data.api.clientImportDirect
import net.sentinelsafeguard.app.data.api.clientImportRollback
import net.sentinelsafeguard.app.data.api.clientLicenseDelete
import net.sentinelsafeguard.app.data.api.clientLicenseSave
import net.sentinelsafeguard.app.data.api.clientLocationDelete
import net.sentinelsafeguard.app.data.api.clientLocationRecords
import net.sentinelsafeguard.app.data.api.clientNetworkDelete
import net.sentinelsafeguard.app.data.api.clientNetworkSave
import net.sentinelsafeguard.app.data.api.clientNetworks
import net.sentinelsafeguard.app.data.api.clientRecordLocation
import net.sentinelsafeguard.app.data.api.clientUnifiedTimeline
import net.sentinelsafeguard.app.data.api.completeInvoicePayment
import net.sentinelsafeguard.app.data.api.engagementReportGenerate
import net.sentinelsafeguard.app.data.api.engagementReportPublish
import net.sentinelsafeguard.app.data.api.pipelineChangeSave
import net.sentinelsafeguard.app.data.api.pipelineProposal
import net.sentinelsafeguard.app.data.api.pipelineProposalSave
import net.sentinelsafeguard.app.data.api.servicePlanDelete
import net.sentinelsafeguard.app.data.api.servicePlanDraftTicket
import net.sentinelsafeguard.app.data.api.servicePlanLive
import net.sentinelsafeguard.app.data.api.servicePlanSave
import net.sentinelsafeguard.app.data.api.servicePlans
import net.sentinelsafeguard.app.data.api.servicePlansEvaluate
import net.sentinelsafeguard.app.data.api.staffAuthorizations
import net.sentinelsafeguard.app.data.api.ticketRollup
import net.sentinelsafeguard.app.data.api.ticketTemplateApply
import net.sentinelsafeguard.app.data.api.ticketTemplateDelete
import net.sentinelsafeguard.app.data.api.ticketTemplateSave
import net.sentinelsafeguard.app.data.api.ticketTemplates
import net.sentinelsafeguard.app.data.api.ticketsBulk
import net.sentinelsafeguard.app.data.api.warrantyDelete
import net.sentinelsafeguard.app.ui.MirrorCopy
import net.sentinelsafeguard.app.ui.MirrorNav
import net.sentinelsafeguard.app.ui.ParityB2Logic
import net.sentinelsafeguard.app.ui.Phase3Logic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * APP-PARITY-B2 (1.7.33): wire + logic pins for the Batch 2
 * mirrors (frozen contract APP-PARITY-CONTRACT-2026-11-30
 * §2.1–§2.12). Same discipline as ParityB1Test: exact request
 * paths IN ORDER, exact body key sets (the web forms' own
 * shapes), the device token on every call, server refusals
 * verbatim, and the gates reading server facts only (payload
 * fields, the /me role fact) — never a local id check.
 */
class ParityB2Test {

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

    // ---------- §2.1 Ticket templates ----------

    @Test
    fun ticketTemplatesRideTheirRoutes() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"templates":[],"variables":["client_name"]}""",
            200 to """{"ok":true,"message":"Ticket template saved.","id":4}""",
            200 to """{"ok":true,"message":"Ticket template saved.","id":4}""",
            200 to """{"ok":true,"message":"Ticket template deleted.","id":4}""",
            200 to """{"ok":true,"draft":{"title":"Hi {client_name}"},"message":"Draft rendered — nothing was saved or sent."}""",
            200 to """{"ok":true,"ticketId":31,"message":"Ticket created from template."}""",
        )
        a.ticketTemplates()
        a.ticketTemplateSave(
            ParityB2Logic.templateSaveBody(null, "Welcome", "Hi", "Body", "Normal", "Onboarding", "a,b"),
        )
        a.ticketTemplateSave(
            ParityB2Logic.templateSaveBody(4, "Welcome", "Hi", "Body", "High", "Onboarding", ""),
        )
        a.ticketTemplateDelete(4)
        a.ticketTemplateApply(4, ticketId = 9)
        a.ticketTemplateApply(4, clientId = 7)
        assertEquals(
            listOf(
                "GET /api/app/ticket-templates",
                "POST /api/app/ticket-templates",
                "POST /api/app/ticket-templates",
                "DELETE /api/app/ticket-templates/4",
                "POST /api/app/ticket-templates/4/apply",
                "POST /api/app/ticket-templates/4/apply",
            ),
            t.requests.map { "${it.method} ${it.path}" },
        )
        assertAllAuthed(t)
        // The save body IS the template object (the web form's
        // flat shape); id rides only on edit.
        assertEquals(
            setOf("name", "title", "body", "priority", "category", "tags"),
            bodyOf(t.requests[1]).keys,
        )
        assertEquals(
            setOf("id", "name", "title", "body", "priority", "category", "tags"),
            bodyOf(t.requests[2]).keys,
        )
        assertEquals(setOf("ticketId"), bodyOf(t.requests[4]).keys)
        assertEquals(setOf("clientId"), bodyOf(t.requests[5]).keys)
    }

    @Test
    fun templateRefusalsAreVerbatim() = runTest {
        val (a, _) = apiWith(
            422 to """{"ok":false,"message":"A ticket template with that name already exists."}""",
        )
        try {
            a.ticketTemplateSave(
                ParityB2Logic.templateSaveBody(null, "Dup", "", "", "Normal", "", ""),
            )
            fail("expected the refusal")
        } catch (e: ApiException) {
            assertEquals(
                "A ticket template with that name already exists.", e.message,
            )
        }
    }

    @Test
    fun templateApplyDraftShaping() {
        val payload = json(
            """{"ok":true,"draft":{"title":"Hi Acme","body":"Welcome","priority":"Normal",""" +
                """"category":"Onboarding","tags":"welcome"},""" +
                """"message":"Draft rendered — nothing was saved or sent."}""",
        )
        val draft = ParityB2Logic.applyDraft(payload)
        assertTrue(draft != null)
        val lines = ParityB2Logic.draftLines(draft!!).toMap()
        assertEquals("Hi Acme", lines["Title"])
        assertEquals("Welcome", lines["Body"])
        // The variables list renders from the payload's own list.
        val list = json("""{"templates":[],"variables":["client_name","ticket_id"]}""")
        assertEquals(
            listOf("client_name", "ticket_id"),
            ParityB2Logic.templateVariables(list),
        )
    }

    // ---------- §2.2 Bulk ticket actions ----------

    @Test
    fun bulkOperationBuildersCarryExactKeys() {
        val status = ParityB2Logic.bulkStatusOperation("Closed")
        assertEquals(setOf("kind", "status"), status.keys)
        assertEquals("status", Phase3Logic.str(status, "kind"))
        val assign = ParityB2Logic.bulkAssignOperation(12)
        assertEquals(setOf("kind", "userId"), assign.keys)
        assertEquals(12, Phase3Logic.int(assign, "userId"))
        // Unassign is a real operation: userId rides as null.
        val unassign = ParityB2Logic.bulkAssignOperation(null)
        assertEquals(setOf("kind", "userId"), unassign.keys)
        assertTrue(unassign["userId"] is JsonNull)
        val tag = ParityB2Logic.bulkTagOperation("vip", "remove")
        assertEquals(setOf("kind", "tag", "mode"), tag.keys)
        assertEquals("remove", Phase3Logic.str(tag, "mode"))
    }

    @Test
    fun bulkRidesOnePostAndOutcomesRenderPerRecord() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"message":"Bulk ticket status: 1 updated, 1 unchanged, 1 refused.",""" +
                """"updated":[3],"unchanged":[4],"refused":[5],""" +
                """"results":[{"id":3,"outcome":"updated"},""" +
                """{"id":4,"outcome":"unchanged"},""" +
                """{"id":5,"outcome":"refused","reason":"Ticket is archived."}]}""",
        )
        val out = a.ticketsBulk(
            listOf(3, 4, 5), ParityB2Logic.bulkStatusOperation("Closed"),
        )
        assertEquals(1, t.requests.size)
        assertEquals("POST", t.requests[0].method)
        assertEquals("/api/app/tickets/bulk", t.requests[0].path)
        assertAllAuthed(t)
        val body = bodyOf(t.requests[0])
        assertEquals(setOf("ids", "operation"), body.keys)
        assertEquals(
            listOf(3, 4, 5),
            (body["ids"] as JsonArray).map { (it as JsonPrimitive).content.toInt() },
        )
        // Outcomes render per record — the refused row carries
        // its reason; no blanket "done" exists in the shaping.
        assertEquals(
            listOf(
                "#3 — updated",
                "#4 — unchanged",
                "#5 — refused (Ticket is archived.)",
            ),
            ParityB2Logic.bulkOutcomeLines(out),
        )
    }

    @Test
    fun bulkRefusalIsVerbatim() = runTest {
        val (a, _) = apiWith(
            422 to """{"ok":false,"message":"Select at least one ticket."}""",
        )
        try {
            a.ticketsBulk(emptyList(), ParityB2Logic.bulkStatusOperation("Open"))
            fail("expected the refusal")
        } catch (e: ApiException) {
            assertEquals("Select at least one ticket.", e.message)
        }
    }

    // ---------- §2.3 Service plans + rollup ----------

    @Test
    fun servicePlansRideTheirRoutes() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"plans":[],"drafts":[],"cadences":["monthly"],"note":"n"}""",
            200 to """{"ok":true,"message":"Service plan saved.","id":2}""",
            200 to """{"ok":true,"message":"Service plan deleted."}""",
            200 to """{"ok":true,"created":0,"message":"0 period(s) evaluated; 0 live ticket(s) created (plans are live by default — census F-04)."}""",
            200 to """{"ok":true,"plan":{"id":2,"live":true}}""",
            200 to """{"ok":true,"ticketId":44,"message":"Ticket #44 created from the plan draft."}""",
        )
        a.servicePlans()
        a.servicePlanSave(
            ParityB2Logic.planSaveBody(
                null, 7, "Monthly check", "monthly", "", "", "", "Normal", "", "", true,
            ),
        )
        a.servicePlanDelete(2)
        a.servicePlansEvaluate()
        a.servicePlanLive(2, true)
        a.servicePlanDraftTicket(9)
        assertEquals(
            listOf(
                "GET /api/app/service-plans",
                "POST /api/app/service-plans",
                "DELETE /api/app/service-plans/2",
                "POST /api/app/service-plans/evaluate",
                "POST /api/app/service-plans/2/live",
                "POST /api/app/service-plans/drafts/9/create-ticket",
            ),
            t.requests.map { "${it.method} ${it.path}" },
        )
        assertAllAuthed(t)
        // Save rides under {plan}; blank optionals stay out so
        // the server defaults apply.
        val saveBody = bodyOf(t.requests[1])
        assertEquals(setOf("plan"), saveBody.keys)
        val plan = Phase3Logic.obj(saveBody, "plan")!!
        assertEquals(
            setOf("clientId", "name", "cadence", "ticketPriority", "active"),
            plan.keys,
        )
        assertEquals(setOf("live"), bodyOf(t.requests[4]).keys)
        assertEquals("{}", t.requests[3].body)
        assertEquals("{}", t.requests[5].body)
    }

    @Test
    fun servicePlanLiveGateAndRefusal() = runTest {
        // The switch renders on the /me role fact alone.
        assertTrue(ParityB2Logic.planLiveSwitchVisible("OWNER"))
        assertFalse(ParityB2Logic.planLiveSwitchVisible("STAFF"))
        assertFalse(ParityB2Logic.planLiveSwitchVisible(null))
        // And if the server ever answers, its words render.
        val (a, _) = apiWith(
            403 to """{"ok":false,"message":"Owner only."}""",
        )
        try {
            a.servicePlanLive(2, true)
            fail("expected the refusal")
        } catch (e: ApiException) {
            assertEquals("Owner only.", e.message)
        }
    }

    @Test
    fun planDraftGateReadsThePayload() {
        assertTrue(
            ParityB2Logic.draftCanCreateTicket(json("""{"id":1,"state":"draft"}""")),
        )
        assertFalse(
            ParityB2Logic.draftCanCreateTicket(
                json("""{"id":1,"state":"created","ticketId":44}"""),
            ),
        )
    }

    @Test
    fun rollupFamilyRefusalRendersNoMoneyLines() {
        val family = json(
            """{"ok":true,"ticketId":5,"familyLinked":true,"entries":[],""" +
                """"totalSeconds":3600,"billableSeconds":3600,""" +
                """"billableAmountCents":null,"unbilledBillableAmountCents":null,""" +
                """"rollupRefused":"Family accounts are never charged — billable time """ +
                """on a family-linked ticket is tracked but never rolled up or invoiced."}""",
        )
        val lines = ParityB2Logic.rollupLines(family)
        assertTrue(
            lines.any {
                it.second.startsWith("Family accounts are never charged")
            },
        )
        // NO money line is invented from the nulls.
        assertFalse(lines.any { it.first == "Billable amount" })
        assertFalse(lines.any { it.first == "Unbilled" })
        // A normal ticket's rollup carries its money lines.
        val normal = json(
            """{"ok":true,"ticketId":6,"entries":[],"totalSeconds":5400,""" +
                """"billableSeconds":5400,"billableAmountCents":15050,""" +
                """"unbilledBillableAmountCents":15050,"unratedBillableEntries":0,""" +
                """"rollupRefused":""}""",
        )
        val nLines = ParityB2Logic.rollupLines(normal).toMap()
        assertEquals("1h 30m", nLines["Total time"])
        assertEquals("\$150.50", nLines["Billable amount"])
        assertEquals("1h 30m", ParityB2Logic.formatDuration(5400))
        assertEquals("45s", ParityB2Logic.formatDuration(45))
    }

    @Test
    fun ticketRollupRidesItsRoute() = runTest {
        val (a, t) = apiWith(200 to """{"ok":true,"ticketId":5,"entries":[]}""")
        a.ticketRollup(5)
        assertEquals(
            "GET /api/app/tickets/5/rollup",
            "${t.requests[0].method} ${t.requests[0].path}",
        )
        assertAllAuthed(t)
    }

    // ---------- §2.4 Unified timeline ----------

    @Test
    fun unifiedTimelineRidesTheClientRoute() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"clientId":9,"events":[],"total":0,"page":1,"pages":1,""" +
                """"kinds":["ticket","invoice"],"activeKinds":[]}""",
            200 to """{"ok":true,"clientId":9,"events":[],"total":0,"page":2,"pages":3,""" +
                """"kinds":["ticket","invoice"],"activeKinds":["ticket"]}""",
        )
        val first = a.clientUnifiedTimeline(9)
        val second = a.clientUnifiedTimeline(9, kind = "ticket", page = 2)
        assertEquals(
            "GET /api/app/clients/9/unified-timeline?page=1",
            "${t.requests[0].method} ${t.requests[0].path}",
        )
        assertEquals(
            "GET /api/app/clients/9/unified-timeline?page=2&kind=ticket",
            "${t.requests[1].method} ${t.requests[1].path}",
        )
        assertEquals(
            listOf("All", "ticket", "invoice"),
            ParityB2Logic.timelineKindOptions(first),
        )
        assertFalse(ParityB2Logic.timelineHasMore(first))
        assertTrue(ParityB2Logic.timelineHasMore(second))
        val event = json(
            """{"kind":"invoice","at":"2026-11-30","title":"Invoice #7 sent","detail":"${'$'}50.00"}""",
        )
        assertEquals(
            "invoice · Invoice #7 sent · \$50.00 · 2026-11-30",
            ParityB2Logic.timelineLine(event),
        )
    }

    // ---------- §2.5 Registers ----------

    @Test
    fun registersRideTheirRoutes() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"networks":[]}""",
            200 to """{"ok":true,"message":"Network saved.","id":3}""",
            200 to """{"ok":true,"message":"Network entry removed."}""",
            200 to """{"ok":true,"message":"License saved.","id":5}""",
            200 to """{"ok":true,"message":"License removed."}""",
            200 to """{"ok":true,"message":"Warranty saved.","id":8}""",
            200 to """{"ok":true,"message":"Warranty removed."}""",
        )
        a.clientNetworks(9)
        a.clientNetworkSave(
            9,
            ParityB2Logic.networkSaveBody(
                null, 2, "192.168.1.0/24", "10", "gw", "", "",
            ),
        )
        a.clientNetworkDelete(9, 3)
        a.clientLicenseSave(
            9,
            ParityB2Logic.licenseSaveBody(
                null, null, "Sentinel AV", "Vendor", "10", "4", "2027-01-01", "12.50", "monthly", "",
            ),
        )
        a.clientLicenseDelete(9, 5)
        a.assetWarrantySave(
            21,
            ParityB2Logic.warrantySaveBody(null, "Dell", "", "2026-01-01", "2029-01-01", ""),
        )
        a.warrantyDelete(8)
        assertEquals(
            listOf(
                "GET /api/app/clients/9/networks",
                "POST /api/app/clients/9/networks",
                "DELETE /api/app/clients/9/networks/3",
                "POST /api/app/clients/9/licenses",
                "DELETE /api/app/clients/9/licenses/5",
                "POST /api/app/assets/21/warranties",
                "DELETE /api/app/warranties/8",
            ),
            t.requests.map { "${it.method} ${it.path}" },
        )
        assertAllAuthed(t)
        // Envelopes: {network} / {license} / {warranty}.
        assertEquals(setOf("network"), bodyOf(t.requests[1]).keys)
        assertEquals(setOf("license"), bodyOf(t.requests[3]).keys)
        assertEquals(setOf("warranty"), bodyOf(t.requests[5]).keys)
        val network = Phase3Logic.obj(bodyOf(t.requests[1]), "network")!!
        assertEquals(setOf("locationId", "subnet", "vlanId", "gatewayNote"), network.keys)
        val license = Phase3Logic.obj(bodyOf(t.requests[3]), "license")!!
        assertEquals(1250L, Phase3Logic.long(license, "costCents"))
    }

    @Test
    fun networkBodyHasNoCredentialShapedKey() {
        val body = ParityB2Logic.networkSaveBody(
            3, 2, "10.0.0.0/8", "", "", "", "notes",
        )
        val forbidden = listOf("password", "secret", "credential", "key", "token", "psk")
        assertTrue(
            body.keys.none { k -> forbidden.any { k.lowercase().contains(it) } },
        )
        assertEquals(setOf("id", "locationId", "subnet", "addressNotes"), body.keys)
    }

    @Test
    fun registerRefusalsAreVerbatim() = runTest {
        val (a, _) = apiWith(
            422 to """{"ok":false,"message":"Enter the subnet in CIDR form (e.g. 192.168.1.0/24)."}""",
            422 to """{"ok":false,"message":"Network entries never store credentials — the field 'password' is refused by design."}""",
            422 to """{"ok":false,"message":"Seats used cannot exceed the seats purchased."}""",
        )
        try {
            a.clientNetworkSave(9, ParityB2Logic.networkSaveBody(null, 2, "bogus", "", "", "", ""))
            fail("expected the CIDR refusal")
        } catch (e: ApiException) {
            assertEquals(
                "Enter the subnet in CIDR form (e.g. 192.168.1.0/24).", e.message,
            )
        }
        try {
            a.clientNetworkSave(9, json("""{"subnet":"10.0.0.0/8","password":"x"}"""))
            fail("expected the credential refusal")
        } catch (e: ApiException) {
            assertEquals(
                "Network entries never store credentials — the field 'password' is refused by design.",
                e.message,
            )
        }
        try {
            a.clientLicenseSave(
                9,
                ParityB2Logic.licenseSaveBody(null, null, "AV", "", "2", "9", "", "", "monthly", ""),
            )
            fail("expected the seats refusal")
        } catch (e: ApiException) {
            assertEquals("Seats used cannot exceed the seats purchased.", e.message)
        }
    }

    @Test
    fun dollarsToCentsParses() {
        assertEquals(1250L, ParityB2Logic.dollarsToCents("12.50"))
        assertEquals(120000L, ParityB2Logic.dollarsToCents("\$1,200"))
        assertNull(ParityB2Logic.dollarsToCents(""))
        assertNull(ParityB2Logic.dollarsToCents("abc"))
    }

    // ---------- §2.6 Locations completion ----------

    @Test
    fun locationCompletionRidesItsRoutes() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"message":"Location deleted."}""",
            200 to """{"ok":true,"clientId":9,"locations":[],"groups":{},"licenses":[],"networks":[],"warranties":[]}""",
            200 to """{"ok":true,"message":"Record location updated."}""",
            200 to """{"ok":true,"message":"Record location updated."}""",
        )
        a.clientLocationDelete(9, 4)
        a.clientLocationRecords(9)
        a.clientRecordLocation(9, "ticket", 31, 4)
        a.clientRecordLocation(9, "asset", 12, null)
        assertEquals(
            listOf(
                "DELETE /api/app/clients/9/locations/4",
                "GET /api/app/clients/9/location-records",
                "POST /api/app/clients/9/record-location",
                "POST /api/app/clients/9/record-location",
            ),
            t.requests.map { "${it.method} ${it.path}" },
        )
        val setBody = bodyOf(t.requests[2])
        assertEquals(setOf("recordType", "recordId", "locationId"), setBody.keys)
        assertEquals(4, Phase3Logic.int(setBody, "locationId"))
        // Clearing rides an explicit JSON null, never an omission.
        val clearBody = bodyOf(t.requests[3])
        assertEquals(setOf("recordType", "recordId", "locationId"), clearBody.keys)
        assertTrue(clearBody["locationId"] is JsonNull)
    }

    @Test
    fun locationDeleteRefusalIsVerbatim() = runTest {
        val (a, _) = apiWith(
            422 to """{"ok":false,"message":"This location still has 3 record(s) scoped to it — move or unassign them first."}""",
        )
        try {
            a.clientLocationDelete(9, 4)
            fail("expected the refusal")
        } catch (e: ApiException) {
            assertTrue(e.message!!.startsWith("This location still has 3 record(s)"))
        }
    }

    // ---------- §2.7 Proposals ----------

    @Test
    fun proposalsRideTheirRoutes() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"proposal":{"id":6,"status":"draft","clientId":9,"quoteId":3}}""",
            200 to """{"ok":true,"proposal":null}""",
            200 to """{"ok":true,"message":"Proposal saved.","id":6}""",
        )
        val one = a.pipelineProposal(6)
        val missing = a.pipelineProposal(999)
        a.pipelineProposalSave(
            ParityB2Logic.proposalSaveBody(null, 9, "Packet", "", 3, null),
        )
        assertEquals(
            listOf(
                "GET /api/app/pipeline-packets/proposals/6",
                "GET /api/app/pipeline-packets/proposals/999",
                "POST /api/app/pipeline-packets/proposals",
            ),
            t.requests.map { "${it.method} ${it.path}" },
        )
        assertTrue(Phase3Logic.obj(one, "proposal") != null)
        // The single read's missing shape is 200 + proposal:null
        // (the web handler's own shape) — handled, not an error.
        assertNull(Phase3Logic.obj(missing, "proposal"))
        val saveBody = bodyOf(t.requests[2])
        assertEquals(setOf("proposal"), saveBody.keys)
        val proposal = Phase3Logic.obj(saveBody, "proposal")!!
        assertEquals(setOf("clientId", "title", "quoteId"), proposal.keys)
    }

    @Test
    fun proposalGatesAndRefusals() = runTest {
        assertTrue(ParityB2Logic.proposalEditable(json("""{"status":"draft"}""")))
        assertFalse(ParityB2Logic.proposalEditable(json("""{"status":"issued"}""")))
        val (a, _) = apiWith(
            422 to """{"ok":false,"message":"A proposal packet needs a quote to reference."}""",
        )
        try {
            a.pipelineProposalSave(
                ParityB2Logic.proposalSaveBody(null, 9, "Packet", "", null, null),
            )
            fail("expected the refusal")
        } catch (e: ApiException) {
            assertEquals("A proposal packet needs a quote to reference.", e.message)
        }
    }

    // ---------- §2.8 Change requests ----------

    @Test
    fun changeLinesPriceFromTheBookOnly() {
        val priced = ParityB2Logic.changeLineBody(14, "Extra work", "2", false)
        assertEquals(setOf("priceItemId", "description", "quantity", "included"), priced.keys)
        assertEquals(2.0, Phase3Logic.dbl(priced, "quantity") ?: 0.0, 0.001)
        // No caller rate exists anywhere in the line shape.
        assertFalse(priced.keys.any { it.lowercase().contains("rate") })
        assertFalse(priced.keys.any { it.lowercase().contains("cents") })
        val included = ParityB2Logic.changeLineBody(null, "Goodwill", "1", true)
        assertEquals(setOf("included", "description"), included.keys)
        assertTrue(Phase3Logic.bool(included, "included") == true)
    }

    @Test
    fun changeRequestsRideTheirRoute() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"message":"Change request saved.","id":11}""",
        )
        val out = a.pipelineChangeSave(
            ParityB2Logic.changeRequestSaveBody(
                null, 9, "Add cameras", "", null, 31,
                listOf(ParityB2Logic.changeLineBody(14, "", "1", false)),
            ),
        )
        assertEquals(
            "POST /api/app/pipeline-packets/change-requests",
            "${t.requests[0].method} ${t.requests[0].path}",
        )
        val body = bodyOf(t.requests[0])
        assertEquals(setOf("changeRequest"), body.keys)
        val cr = Phase3Logic.obj(body, "changeRequest")!!
        assertEquals(setOf("clientId", "title", "ticketId", "lines"), cr.keys)
        assertEquals("Change request saved.", Phase3Logic.str(out, "message"))
        assertTrue(ParityB2Logic.changeEditable(json("""{"status":"draft"}""")))
        assertFalse(ParityB2Logic.changeEditable(json("""{"status":"sent"}""")))
    }

    @Test
    fun changeRequestRefusalsAreVerbatim() = runTest {
        val (a, _) = apiWith(
            422 to """{"ok":false,"message":"A change request scopes to a case or a ticket."}""",
            422 to """{"ok":false,"message":"Each change-request line must price from the price book (priceItemId) or be marked included — free-typed rates aren't accepted."}""",
        )
        try {
            a.pipelineChangeSave(
                ParityB2Logic.changeRequestSaveBody(
                    null, 9, "X", "", null, null,
                    listOf(ParityB2Logic.changeLineBody(1, "", "1", false)),
                ),
            )
            fail("expected the scope refusal")
        } catch (e: ApiException) {
            assertEquals("A change request scopes to a case or a ticket.", e.message)
        }
        try {
            a.pipelineChangeSave(
                ParityB2Logic.changeRequestSaveBody(
                    null, 9, "X", "", null, 31,
                    listOf(ParityB2Logic.changeLineBody(null, "", "1", false)),
                ),
            )
            fail("expected the line refusal")
        } catch (e: ApiException) {
            assertTrue(e.message!!.startsWith("Each change-request line must price"))
        }
    }

    // ---------- §2.9 Engagement report legs ----------

    @Test
    fun engagementReportLegsRideTheirRoutes() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"message":"Report generated.","findingCount":3,"reportPublished":false}""",
            200 to """{"ok":true,"message":"Report published."}""",
            422 to """{"ok":false,"message":"Generate the report before publishing it."}""",
        )
        a.engagementReportGenerate(17)
        a.engagementReportPublish(17, true)
        assertEquals(
            listOf(
                "POST /api/app/engagements/17/report-generate",
                "POST /api/app/engagements/17/report-publish",
            ),
            t.requests.map { "${it.method} ${it.path}" },
        )
        assertEquals("{}", t.requests[0].body)
        assertEquals(setOf("published"), bodyOf(t.requests[1]).keys)
        try {
            a.engagementReportPublish(17, true)
            fail("expected the refusal")
        } catch (e: ApiException) {
            assertEquals("Generate the report before publishing it.", e.message)
        }
    }

    // ---------- §2.10 Staff authorizations ----------

    @Test
    fun authorizationsRideTheirRoutes() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"authorizations":[]}""",
            200 to """{"ok":true,"authorizations":[]}""",
            200 to """{"ok":true,"message":"Document is awaiting the client's signature."}""",
            200 to """{"ok":true,"match":true,"signed":true,"message":"Snapshot and signature hashes verify."}""",
        )
        a.staffAuthorizations()
        a.staffAuthorizations(9)
        a.authorizationMarkAwaiting("contract", 4)
        a.authorizationVerify(2)
        assertEquals(
            listOf(
                "GET /api/app/authorizations",
                "GET /api/app/authorizations?clientId=9",
                "POST /api/app/authorizations/mark-awaiting",
                "POST /api/app/authorizations/2/verify",
            ),
            t.requests.map { "${it.method} ${it.path}" },
        )
        assertEquals(setOf("sourceKind", "sourceId"), bodyOf(t.requests[2]).keys)
        assertEquals("{}", t.requests[3].body)
    }

    @Test
    fun authorizationGatesReadPayloadFacts() {
        val signed = json(
            """{"id":2,"title":"MSA","sourceKind":"contract","status":"signed",""" +
                """"signature":{"signerName":"Sam","signedAt":"2026-11-30"}}""",
        )
        val awaiting = json(
            """{"id":3,"title":"MSA","sourceKind":"contract","status":"awaiting","signature":null}""",
        )
        assertTrue(ParityB2Logic.authorizationVerifiable(signed))
        assertFalse(ParityB2Logic.authorizationVerifiable(awaiting))
        assertTrue(
            ParityB2Logic.authorizationLine(signed).contains("signed by Sam"),
        )
        val verify = json(
            """{"ok":true,"match":true,"signed":true,"storedHash":"abc",""" +
                """"recomputedHash":"abc","message":"Snapshot and signature hashes verify."}""",
        )
        val lines = ParityB2Logic.verifyLines(verify).toMap()
        // POLISH-1735 (1.7.35) re-pin: the Match line speaks the
        // app's Yes/No DetailLine voice (was lowercase "yes").
        assertEquals("Yes", lines["Match"])
        assertEquals("Snapshot and signature hashes verify.", lines["Result"])
    }

    @Test
    fun authorizationRefusalsAreVerbatim() = runTest {
        val (a, _) = apiWith(
            422 to """{"ok":false,"message":"Send the contract first (drafts are not presented for signature)."}""",
        )
        try {
            a.authorizationMarkAwaiting("contract", 4)
            fail("expected the refusal")
        } catch (e: ApiException) {
            assertEquals(
                "Send the contract first (drafts are not presented for signature).",
                e.message,
            )
        }
    }

    // ---------- §2.11 Client import ----------

    @Test
    fun clientImportDirectAndRollbackRideTheirRoutes() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"message":"Imported 2 clients.","batchId":"9f2ab41c","count":2}""",
            200 to """{"ok":true,"message":"Rolled back 2 clients."}""",
            422 to """{"ok":false,"message":"Batch not found or already rolled back."}""",
        )
        val clients = ParityB2Logic.parseClientArray(
            """[{"legalName":"Acme"},{"legalName":"Beta"}]""",
        )!!
        val out = a.clientImportDirect(clients)
        a.clientImportRollback("9f2ab41c")
        assertEquals(
            listOf(
                "POST /api/app/client-import/direct",
                // The hex batch id rides the path verbatim.
                "POST /api/app/client-import/9f2ab41c/rollback",
            ),
            t.requests.map { "${it.method} ${it.path}" },
        )
        assertEquals(setOf("clients"), bodyOf(t.requests[0]).keys)
        assertEquals("9f2ab41c", Phase3Logic.str(out, "batchId"))
        try {
            a.clientImportRollback("9f2ab41c")
            fail("expected the refusal")
        } catch (e: ApiException) {
            assertEquals("Batch not found or already rolled back.", e.message)
        }
    }

    @Test
    fun parseClientArrayAcceptsOnlyObjectArrays() {
        assertTrue(ParityB2Logic.parseClientArray("""[{"legalName":"A"}]""") != null)
        assertTrue(ParityB2Logic.parseClientArray("""[]""") != null)
        assertNull(ParityB2Logic.parseClientArray("""{"legalName":"A"}"""))
        assertNull(ParityB2Logic.parseClientArray("""[1,2]"""))
        assertNull(ParityB2Logic.parseClientArray("""not json"""))
        assertNull(ParityB2Logic.parseClientArray(""))
    }

    // ---------- §2.12 Invoice completion ----------

    @Test
    fun invoiceCompletableReadsTheDetailPayload() {
        assertTrue(
            ParityB2Logic.invoiceCompletable(
                json("""{"status":"Sent","stripeSessionId":"cs_123"}"""),
            ),
        )
        // Already Paid: nothing to complete.
        assertFalse(
            ParityB2Logic.invoiceCompletable(
                json("""{"status":"Paid","stripeSessionId":"cs_123"}"""),
            ),
        )
        // No session id on the payload (the list shape, or an
        // actor the server didn't attach it for): no action.
        assertFalse(
            ParityB2Logic.invoiceCompletable(json("""{"status":"Sent"}""")),
        )
        assertFalse(
            ParityB2Logic.invoiceCompletable(
                json("""{"status":"Sent","stripeSessionId":null}"""),
            ),
        )
    }

    @Test
    fun completePaymentRidesTheExistingWrapper() = runTest {
        val (a, t) = apiWith(
            200 to """{"ok":true,"message":"Payment recorded."}""",
        )
        a.completeInvoicePayment("cs_123")
        assertEquals(
            "POST /api/app/invoices/complete-payment",
            "${t.requests[0].method} ${t.requests[0].path}",
        )
        assertEquals(setOf("sessionId"), bodyOf(t.requests[0]).keys)
        assertAllAuthed(t)
    }

    // ---------- Nav placement ----------

    @Test
    fun servicePlansSitInTheClientsGroup() {
        val clientsGroup = MirrorNav.GROUPS.first { it.label == "Clients" }
        assertEquals(
            listOf("clients", "partners", "onboarding", "svcplans", "cf2assurance"),
            clientsGroup.views.map { it.key },
        )
        assertFalse("svcplans" in MirrorNav.STAFF_KEYS)
        assertTrue(MirrorCopy.subtitle("svcplans") != null)
    }

    // ---------- Source hygiene ----------

    private fun src(path: String): String =
        File("app/src/main/java/net/sentinelsafeguard/app/$path").readText()

    @Test
    fun batch2CallPathsArePinnedInSource() {
        val api = src("data/api/ParityB2Api.kt")
        listOf(
            "/api/app/ticket-templates",
            "/api/app/tickets/bulk",
            "/api/app/service-plans",
            "/api/app/service-plans/evaluate",
            "/live",
            "/create-ticket",
            "/rollup",
            "unified-timeline",
            "/networks",
            "/licenses",
            "/warranties",
            "/locations/",
            "location-records",
            "record-location",
            "/api/app/pipeline-packets/proposals",
            "/api/app/pipeline-packets/change-requests",
            "report-generate",
            "report-publish",
            "/api/app/authorizations",
            "mark-awaiting",
            "/verify",
            "/api/app/client-import/direct",
            "/rollback",
        ).forEach { assertTrue("ParityB2Api route missing: $it", api.contains(it)) }

        val plans = src("ui/ServicePlansScreens.kt")
        assertTrue(plans.contains("planLiveSwitchVisible"))
        assertTrue(plans.contains("servicePlanLive"))
        assertTrue(plans.contains("servicePlanDraftTicket"))
        assertTrue(plans.contains("servicePlansEvaluate"))

        val tickets = src("ui/TicketsScreens.kt")
        assertTrue(tickets.contains("ticketsBulk"))
        assertTrue(tickets.contains("bulkOutcomeLines"))
        assertTrue(tickets.contains("TicketTemplatesCard"))
        assertTrue(tickets.contains("ticketTemplateApply"))
        assertTrue(tickets.contains("ticketRollup"))

        val registers = src("ui/ClientRegisters.kt")
        assertTrue(registers.contains("clientNetworkSave"))
        assertTrue(registers.contains("clientLicenseSave"))
        assertTrue(registers.contains("assetWarrantySave"))
        assertTrue(registers.contains("clientRecordLocation"))
        assertTrue(registers.contains("clientUnifiedTimeline"))

        val injected = src("ui/InjectedScreens.kt")
        assertTrue(injected.contains("pipelineProposalSave"))
        assertTrue(injected.contains("pipelineProposal("))
        assertTrue(injected.contains("pipelineChangeSave"))
        assertTrue(injected.contains("staffAuthorizations"))
        assertTrue(injected.contains("authorizationMarkAwaiting"))
        assertTrue(injected.contains("authorizationVerify"))
        assertTrue(injected.contains("clientImportDirect"))
        assertTrue(injected.contains("clientImportRollback"))
        assertTrue(injected.contains("import_rollback_body"))

        val engagements = src("ui/EngagementsDepth.kt")
        assertTrue(engagements.contains("engagementReportGenerate"))
        assertTrue(engagements.contains("engagementReportPublish"))

        val money = src("ui/MoneyScreens.kt")
        assertTrue(money.contains("invoiceCompletable"))
        assertTrue(money.contains("completeInvoicePayment"))

        val routes = src("ui/RoutePlanningScreens.kt")
        assertTrue(routes.contains("clientLocationDelete"))

        // The Batch 2 logic holds NO local owner/id comparison:
        // gates read payload facts and the /me role fact only.
        val logic = src("ui/ParityB2Logic.kt")
        assertFalse(logic.contains("id == 1"))
        assertFalse(logic.contains("== \"Skyler\""))
        assertTrue(logic.contains("TierLogic.isOwner"))

        // Every new surface's strings are externalized.
        val strings = File("app/src/main/res/values/strings.xml").readText()
        listOf(
            "svcplans_title", "ttpl_title", "bulk_selected", "rollup_title",
            "timeline_title", "networks_title", "licenses_title",
            "warranties_title", "locrecords_title", "proposal_save",
            "cr_save", "authz_title", "report_generate",
            "import_direct_title", "import_rollback_body",
            "invoice_complete_payment",
        ).forEach { assertTrue("string missing: $it", strings.contains("name=\"$it\"")) }
    }
}
