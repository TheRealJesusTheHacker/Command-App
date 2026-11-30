package net.sentinelsafeguard.app

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import net.sentinelsafeguard.app.config.ApiConfig
import net.sentinelsafeguard.app.data.api.DeviceInfo
import net.sentinelsafeguard.app.data.api.HttpResponse
import net.sentinelsafeguard.app.data.api.SentinelApi
import net.sentinelsafeguard.app.data.api.fieldCountScan
import net.sentinelsafeguard.app.data.api.fieldPhotoOverlay
import net.sentinelsafeguard.app.data.api.fieldPhotoOverlayDelete
import net.sentinelsafeguard.app.data.api.fieldPhotoOverlaySave
import net.sentinelsafeguard.app.data.api.packetsClaimAttach
import net.sentinelsafeguard.app.data.api.staffGearEquipmentLinkMileage
import net.sentinelsafeguard.app.data.api.staffGearEquipmentUnlinkMileage
import net.sentinelsafeguard.app.data.api.staffGearTrainingComplete
import net.sentinelsafeguard.app.ui.DevicesLogic
import net.sentinelsafeguard.app.ui.Phase8bLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PARITY-1731 (1.7.31): pins for the dead-write wirings — every
 * helper below backs a live control, and every wire pin proves
 * the control's confirm path invokes its endpoint with the
 * entered values. Fixtures are transcribed from the production
 * handlers' own payload builders (server.py: _b4j_pub_claim,
 * pub_cf2_training, pub_cf2_equipment/_cf2_mileage_for,
 * a_b4gcountscan, a_b4ggetphotooverlay, a_cf2exportauditlog).
 */
class Parity1731Test {

    private fun apiWith(
        body: String = "{}",
    ): Pair<SentinelApi, FakeTransport> {
        val transport = FakeTransport { HttpResponse(200, body) }
        return SentinelApi(ApiConfig("https://command.example.test", "", ""), transport) to transport
    }

    private fun bodyOf(transport: FakeTransport): JsonObject =
        Json.parseToJsonElement(transport.requests.single().body!!).jsonObject

    // ---- Item 1: warranty-claims attach (the dead field) ----

    @Test
    fun claimAttachTargetsFirstClaimAndBuildsFormFileBody() {
        val data = buildJsonObject {
            put("claims", buildJsonArray {
                add(buildJsonObject { put("id", 7); put("status", "filed") })
                add(buildJsonObject { put("id", 9); put("status", "filed") })
            })
        }
        assertEquals(7, Phase8bLogic.claimAttachTargetId(data))
        assertNull(Phase8bLogic.claimAttachTargetId(buildJsonObject { }))
        val body = Phase8bLogic.claimAttachBody(" 42 ")!!
        assertEquals(42, body["formFileId"]!!.jsonPrimitive.int)
        assertNull(Phase8bLogic.claimAttachBody(""))
        assertNull(Phase8bLogic.claimAttachBody("not-a-number"))
    }

    @Test
    fun claimAttachConfirmInvokesAttachEndpointWithEnteredId() = runBlocking {
        val (api, transport) = apiWith()
        api.packetsClaimAttach(7, Phase8bLogic.claimAttachBody("42")!!)
        val request = transport.requests.single()
        assertEquals("POST", request.method)
        assertEquals("/api/app/packets-routes/claims/7/attach", request.path)
        assertEquals(42, bodyOf(transport)["formFileId"]!!.jsonPrimitive.int)
    }

    @Test
    fun claimDocumentLinesNameAttachedFiles() {
        val claim = buildJsonObject {
            put("documents", buildJsonArray {
                add(buildJsonObject { put("formFileId", 42); put("fileName", "receipt.pdf") })
                add(buildJsonObject { put("formFileId", 43); put("fileName", "") })
            })
        }
        assertEquals(
            listOf("Attached: receipt.pdf", "Attached: vault file #43"),
            Phase8bLogic.claimDocumentLines(claim),
        )
    }

    // ---- Item 2: My Devices ----

    @Test
    fun deviceRowsMarkCurrentAndGateRevoke() {
        val rows = DevicesLogic.rows(
            listOf(
                DeviceInfo(id = 1, deviceName = "This phone", createdAt = 1000, lastSeenAt = 2000, current = true),
                DeviceInfo(id = 2, deviceName = "Old phone", createdAt = 500, lastSeenAt = 900),
                DeviceInfo(id = 3, deviceName = "Lost phone", createdAt = 100, lastSeenAt = 200, revoked = true),
            ),
        )
        assertEquals(3, rows.size)
        assertTrue(rows[0].current)
        assertFalse(rows[0].canRevoke) // current: sign-out is its revoke path
        assertTrue(rows[1].canRevoke)
        assertFalse(rows[2].canRevoke) // already revoked: nothing to do
        assertTrue(rows[2].meta.contains("Revoked"))
        assertTrue(rows[0].meta.contains("Added:"))
        assertTrue(rows[0].meta.contains("Last used:"))
    }

    @Test
    fun revokeDeviceIssuesDeleteForTheRow() = runBlocking {
        val (api, transport) = apiWith()
        api.revokeDevice(2)
        val request = transport.requests.single()
        assertEquals("DELETE", request.method)
        assertEquals("/api/app/devices/2", request.path)
    }

    // ---- Item 3a: training completion ----

    @Test
    fun trainingCompletableOnlyFromInProgress() {
        fun row(state: String) = buildJsonObject { put("state", state) }
        assertTrue(Phase8bLogic.trainingCompletable(row("in_progress")))
        assertFalse(Phase8bLogic.trainingCompletable(row("completed")))
        assertFalse(Phase8bLogic.trainingCompletable(row("abandoned")))
        assertEquals(
            true,
            Phase8bLogic.trainingCompleteBody(true)["mintCert"]!!.jsonPrimitive.content.toBoolean(),
        )
        assertTrue(Phase8bLogic.trainingCompleteBody(false).isEmpty())
    }

    @Test
    fun trainingCompleteConfirmInvokesCompleteEndpoint() = runBlocking {
        val (api, transport) = apiWith()
        api.staffGearTrainingComplete(5, Phase8bLogic.trainingCompleteBody(true))
        val request = transport.requests.single()
        assertEquals("POST", request.method)
        assertEquals("/api/app/staff-gear/training/5/complete", request.path)
        assertEquals("true", bodyOf(transport)["mintCert"]!!.jsonPrimitive.content)
    }

    // ---- Item 3b: equipment mileage link / unlink ----

    @Test
    fun mileageBodiesCarryTheHandlersKeys() {
        assertEquals(12, Phase8bLogic.mileageLinkBody("12")!!["expenseId"]!!.jsonPrimitive.int)
        assertNull(Phase8bLogic.mileageLinkBody(""))
        assertNull(Phase8bLogic.mileageLinkBody("x"))
        val link = buildJsonObject {
            put("linkId", 11); put("expenseId", 5); put("miles", 12.5)
            put("spentOn", "2026-11-02"); put("description", "Site run")
        }
        assertEquals(11, Phase8bLogic.mileageUnlinkBody(link)!!["linkId"]!!.jsonPrimitive.int)
        assertEquals("12.5 mi · 2026-11-02 · Site run", Phase8bLogic.mileageLine(link))
    }

    @Test
    fun mileageConfirmPathsInvokeLinkAndUnlinkEndpoints() = runBlocking {
        val (api, transport) = apiWith()
        api.staffGearEquipmentLinkMileage(3, Phase8bLogic.mileageLinkBody("12")!!)
        api.staffGearEquipmentUnlinkMileage(
            3,
            Phase8bLogic.mileageUnlinkBody(buildJsonObject { put("linkId", 11) })!!,
        )
        assertEquals(2, transport.requests.size)
        assertEquals("/api/app/staff-gear/equipment/3/link-mileage", transport.requests[0].path)
        assertEquals("/api/app/staff-gear/equipment/3/unlink-mileage", transport.requests[1].path)
        val unlinkBody = Json.parseToJsonElement(transport.requests[1].body!!).jsonObject
        assertEquals(11, unlinkBody["linkId"]!!.jsonPrimitive.int)
    }

    // ---- Item 3c: per-count scan ----

    @Test
    fun countScanBodyTrimsCodeAndSessionGateFollowsStatus() {
        assertEquals("SCA-1", Phase8bLogic.countScanBody(" SCA-1 ")["code"]!!.jsonPrimitive.content)
        assertTrue(Phase8bLogic.countScannable(buildJsonObject { put("status", "open") }))
        assertFalse(Phase8bLogic.countScannable(buildJsonObject { put("status", "closed") }))
    }

    @Test
    fun countScanInvokesPerCountEndpoint() = runBlocking {
        val (api, transport) = apiWith()
        api.fieldCountScan(2, Phase8bLogic.countScanBody("SCA-1"))
        val request = transport.requests.single()
        assertEquals("POST", request.method)
        assertEquals("/api/app/pipeline-field/counts/2/scan", request.path)
        assertEquals("SCA-1", bodyOf(transport)["code"]!!.jsonPrimitive.content)
    }

    // ---- Item 3e: photo overlays ----

    private val overlayFixture = """
        {"authorized": true, "ok": true, "found": true, "hasOverlay": true,
         "version": 2, "versions": 2,
         "overlay": {"shapes": [
           {"type": "circle", "x": 0.5, "y": 0.4, "r": 0.1, "color": "#00E676"},
           {"type": "text", "x": 0.2, "y": 0.8, "text": "Check this valve", "color": "#00E676"},
           {"type": "path", "points": [[0.1, 0.1], [0.2, 0.2]], "color": "#00E676"}
         ]},
         "originalSha256": "abc123"}
    """.trimIndent()

    @Test
    fun overlayParseKeepsEveryShapeKind() {
        val payload = Json.parseToJsonElement(overlayFixture).jsonObject
        val overlay = payload["overlay"]!!.jsonObject
        val raws = Phase8bLogic.overlayShapeObjects(overlay)
        assertEquals(3, raws.size)
        val circle = Phase8bLogic.overlayShape(raws[0])!!
        assertEquals("circle", circle.type)
        assertEquals(0.5, circle.x, 0.001)
        assertEquals(0.1, circle.r, 0.001)
        val label = Phase8bLogic.overlayShape(raws[1])!!
        assertEquals("Check this valve", label.text)
        val path = Phase8bLogic.overlayShape(raws[2])!!
        assertEquals(2, path.points.size)
        assertEquals("Label: Check this valve", Phase8bLogic.overlayShapeLabel(raws[1]))
        assertEquals("Freehand path", Phase8bLogic.overlayShapeLabel(raws[2]))
    }

    @Test
    fun overlaySaveBodyRoundTripsRawShapesIncludingPaths() {
        val payload = Json.parseToJsonElement(overlayFixture).jsonObject
        val raws = Phase8bLogic.overlayShapeObjects(payload["overlay"]!!.jsonObject)
        val body = Phase8bLogic.overlaySaveBody(raws)
        val shapes = body["overlay"]!!.jsonObject["shapes"]!!.jsonArray
        assertEquals(3, shapes.size)
        assertEquals("path", shapes[2].jsonObject["type"]!!.jsonPrimitive.content)
    }

    @Test
    fun overlayNewShapesClampToThePhoto() {
        val circle = Phase8bLogic.overlayNewShape("circle", 1.4, -0.2)
        assertEquals(1.0, circle["x"]!!.jsonPrimitive.content.toDouble(), 0.001)
        assertEquals(0.0, circle["y"]!!.jsonPrimitive.content.toDouble(), 0.001)
        val rect = Phase8bLogic.overlayNewShape("rect", 0.05, 0.05)
        assertEquals(0.0, rect["x"]!!.jsonPrimitive.content.toDouble(), 0.001)
        assertEquals(0.25, rect["w"]!!.jsonPrimitive.content.toDouble(), 0.001)
        val label = Phase8bLogic.overlayNewShape("text", 0.3, 0.3, "  Note  ")
        assertEquals("Note", label["text"]!!.jsonPrimitive.content)
    }

    @Test
    fun overlayEndpointsWireGetSaveDelete() = runBlocking {
        val (api, transport) = apiWith(overlayFixture)
        api.fieldPhotoOverlay(9)
        api.fieldPhotoOverlaySave(9, Phase8bLogic.overlaySaveBody(emptyList()))
        api.fieldPhotoOverlayDelete(9)
        assertEquals(3, transport.requests.size)
        assertEquals("GET", transport.requests[0].method)
        assertEquals("/api/app/pipeline-field/photos/9/overlay", transport.requests[0].path)
        assertEquals("POST", transport.requests[1].method)
        assertEquals("/api/app/pipeline-field/photos/9/overlay", transport.requests[1].path)
        assertEquals("DELETE", transport.requests[2].method)
        assertEquals("/api/app/pipeline-field/photos/9/overlay", transport.requests[2].path)
    }

    // ---- Item 4: audit export is the full CSV ----

    @Test
    fun auditExportCsvIsThePayloadsFullText() {
        val csv = "id,created_at,actor_id,actor_name,action,entity_type,entity_id,detail,ip,anomaly\n" +
            "1,1795259000000,3,Jane,LOGIN,user,3,Signed in,,0\n"
        val payload = buildJsonObject {
            put("authorized", true); put("ok", true); put("csv", csv)
            put("count", 1); put("firstId", 1); put("lastId", 1)
        }
        assertEquals(csv, Phase8bLogic.auditExportCsv(payload))
        assertEquals(
            "id,created_at,actor_id,actor_name,action,entity_type,entity_id,detail,ip,anomaly",
            Phase8bLogic.auditExportHeader(csv),
        )
        assertNull(Phase8bLogic.auditExportCsv(buildJsonObject { put("ok", true) }))
    }
}
