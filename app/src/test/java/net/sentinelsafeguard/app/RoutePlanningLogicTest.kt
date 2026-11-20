package net.sentinelsafeguard.app

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.sentinelsafeguard.app.ui.RoutePlanningLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ROUTE-PLANNING-2026-11-20 pins (Command App 1.7.25): the
 * provenance send-rules for the Locations editor, the
 * locations payload parsing, the geocode.status presentation
 * mapping, and the route planner's rendering rules — against
 * the deployed /api/app twin contract (spec
 * ROUTE-PLANNING-FOUNDATION-2026-11-20 §4/§5).
 */
class RoutePlanningLogicTest {

    private fun obj(text: String) = Json.parseToJsonElement(text).jsonObject

    private fun saveWith(coords: RoutePlanningLogic.CoordState) =
        RoutePlanningLogic.buildLocationSave(
            id = 7, name = "Main office", street = "100 Main St",
            city = "Liberty", state = "MO", zip = "64068",
            notes = "", coords = coords,
        )

    // ---- Provenance send-rules ----

    @Test
    fun fillSendsAutoProvenance() {
        val state = RoutePlanningLogic.CoordState().filled(39.246479, -94.419079)
        val payload = saveWith(state)!!
        assertEquals(39.246479, payload["latitude"]!!.jsonPrimitive.content.toDouble(), 0.0)
        assertEquals(-94.419079, payload["longitude"]!!.jsonPrimitive.content.toDouble(), 0.0)
        assertEquals("auto", payload["coordsSource"]!!.jsonPrimitive.content)
    }

    @Test
    fun handEditAfterFillSendsPairWithoutCoordsSource() {
        val filled = RoutePlanningLogic.CoordState().filled(39.246479, -94.419079)
        val edited = filled.edited("39.25", filled.lngText)
        val payload = saveWith(edited)!!
        assertEquals(39.25, payload["latitude"]!!.jsonPrimitive.content.toDouble(), 0.0)
        assertFalse(
            "a hand edit after a fill must not assert 'auto'",
            payload.containsKey("coordsSource"),
        )
    }

    @Test
    fun handEnteredPairSendsWithoutCoordsSource() {
        val state = RoutePlanningLogic.CoordState().edited("39.1", "-94.2")
        val payload = saveWith(state)!!
        assertTrue(payload.containsKey("latitude"))
        assertTrue(payload.containsKey("longitude"))
        assertFalse(payload.containsKey("coordsSource"))
    }

    @Test
    fun untouchedPairOmitsCoordinateKeys() {
        val loc = RoutePlanningLogic.parseLocation(
            obj(
                """{"id": 7, "name": "Main office", "latitude": 39.246479,
                    "longitude": -94.419079, "coordsSource": "auto",
                    "coordsAddress": "100 Main St, Liberty, MO, 64068"}""",
            ),
        )
        val state = RoutePlanningLogic.initialCoordState(loc)
        val payload = saveWith(state)!!
        assertFalse(payload.containsKey("latitude"))
        assertFalse(payload.containsKey("longitude"))
        assertFalse(payload.containsKey("coordsSource"))
    }

    @Test
    fun deliberateClearSendsBothEmpty() {
        val loc = RoutePlanningLogic.parseLocation(
            obj(
                """{"id": 7, "name": "Main office", "latitude": 39.246479,
                    "longitude": -94.419079, "coordsSource": "manual",
                    "coordsAddress": ""}""",
            ),
        )
        val cleared = RoutePlanningLogic.initialCoordState(loc).edited("", "")
        val payload = saveWith(cleared)!!
        assertTrue(payload["latitude"] is JsonNull)
        assertTrue(payload["longitude"] is JsonNull)
        assertFalse(payload.containsKey("coordsSource"))
    }

    @Test
    fun oneLeggedPairRefusedLocally() {
        val state = RoutePlanningLogic.CoordState().edited("39.1", "")
        assertTrue(RoutePlanningLogic.coordValidationError(state)!!.contains("together"))
        assertNull(saveWith(state))
        val mirror = RoutePlanningLogic.CoordState().edited("", "-94.2")
        assertTrue(RoutePlanningLogic.coordValidationError(mirror)!!.contains("together"))
        assertNull(saveWith(mirror))
    }

    @Test
    fun outOfRangePairRefusedLocally() {
        val badLat = RoutePlanningLogic.CoordState().edited("91.0", "-94.2")
        assertTrue(RoutePlanningLogic.coordValidationError(badLat)!!.contains("between -90 and 90"))
        assertNull(saveWith(badLat))
        val badLng = RoutePlanningLogic.CoordState().edited("39.1", "-181.0")
        assertTrue(RoutePlanningLogic.coordValidationError(badLng)!!.contains("between -180 and 180"))
        assertNull(saveWith(badLng))
    }

    // ---- Locations payload parsing ----

    @Test
    fun locationParsingNullCoords() {
        val loc = RoutePlanningLogic.parseLocation(
            obj(
                """{"id": 3, "name": "Depot", "street": "", "city": "",
                    "state": "", "zip": "", "notes": "",
                    "isPrimary": false, "active": true,
                    "latitude": null, "longitude": null,
                    "coordsSource": "", "coordsAddress": ""}""",
            ),
        )
        assertNull(loc.latitude)
        assertNull(loc.longitude)
        assertEquals("", loc.coordsSource)
        assertTrue(
            RoutePlanningLogic.coordStatusLine(loc).startsWith("No coordinates stored"),
        )
    }

    @Test
    fun locationParsingEachCoordsSource() {
        fun statusFor(source: String, address: String): String {
            val loc = RoutePlanningLogic.parseLocation(
                obj(
                    """{"id": 1, "name": "HQ", "latitude": 39.246479,
                        "longitude": -94.419079, "coordsSource": "$source",
                        "coordsAddress": "$address"}""",
                ),
            )
            assertEquals(source, loc.coordsSource)
            assertEquals(39.246479, loc.latitude!!, 0.0)
            assertEquals(-94.419079, loc.longitude!!, 0.0)
            return RoutePlanningLogic.coordStatusLine(loc)
        }
        assertTrue(statusFor("", "").startsWith("Coordinates 39.246479, -94.419079"))
        assertTrue(
            statusFor("auto", "100 Main St, Liberty, MO, 64068")
                .contains("filled from the address (\"100 Main St, Liberty, MO, 64068\")"),
        )
        assertTrue(statusFor("manual", "").contains("entered by hand"))
    }

    @Test
    fun locationsListParsing() {
        val payload = obj(
            """{"ok": true, "clientId": 5, "locations": [
                {"id": 1, "name": "A", "latitude": null, "longitude": null,
                 "coordsSource": "", "coordsAddress": ""},
                {"id": 2, "name": "B", "latitude": 1.5, "longitude": 2.5,
                 "coordsSource": "manual", "coordsAddress": ""}
            ]}""",
        )
        val locations = RoutePlanningLogic.parseLocations(payload)
        assertEquals(2, locations.size)
        assertEquals("A", locations[0].name)
        assertEquals("manual", locations[1].coordsSource)
    }

    // ---- geocode.status presentation ----

    @Test
    fun geocodeStatusPresentationMapping() {
        assertEquals(
            "Coordinates filled from the address.",
            RoutePlanningLogic.geocodeStatusLine("filled"),
        )
        assertEquals(
            "Coordinates already current for this address.",
            RoutePlanningLogic.geocodeStatusLine("unchanged"),
        )
        assertEquals(
            "Kept your hand-entered coordinates.",
            RoutePlanningLogic.geocodeStatusLine("skipped-manual"),
        )
        assertEquals(
            "No address to fill coordinates from.",
            RoutePlanningLogic.geocodeStatusLine("no-address"),
        )
        // 'failed' still saved — the wording must say so.
        val failed = RoutePlanningLogic.geocodeStatusLine("failed")
        assertTrue(failed.contains("failed"))
        assertTrue(failed.contains("saved anyway"))
        assertEquals(
            "Your coordinates were saved.",
            RoutePlanningLogic.geocodeStatusLine("asserted"),
        )
        assertEquals(
            "Coordinates cleared.",
            RoutePlanningLogic.geocodeStatusLine("cleared"),
        )
        // The status rides the save response's geocode object.
        val response = obj("""{"ok": true, "geocode": {"status": "failed"}}""")
        assertEquals("failed", RoutePlanningLogic.geocodeStatusOf(response))
    }

    // ---- Route planner rendering ----

    private fun routePayload() = obj(
        """{"ok": true, "date": "2026-11-20",
            "method": "Stops with stored coordinates are ordered nearest-neighbor.",
            "driveNote": "No drive estimate: fewer than two stops.",
            "driveMiles": null, "mappedCount": 2, "unmappedCount": 1,
            "stops": [
              {"order": 1, "kind": "job", "time": "08:00", "clientId": 11,
               "clientName": "Alpha Co", "title": "Install",
               "address": "100 Main St", "mapped": true,
               "latitude": 39.24, "longitude": -94.41,
               "coordsSource": "auto", "mapNote": ""},
              {"order": 2, "kind": "job", "time": "10:00", "clientId": 12,
               "clientName": "Beta LLC", "title": "Audit",
               "address": "200 Oak St", "mapped": true,
               "latitude": 39.25, "longitude": -94.42,
               "coordsSource": "manual", "mapNote": ""},
              {"order": 3, "kind": "job", "time": "09:00", "clientId": 13,
               "clientName": "Gamma Inc", "title": "Repair",
               "address": "", "mapped": false,
               "latitude": null, "longitude": null,
               "coordsSource": "",
               "mapNote": "unmapped -- no stored coordinates for this client; listed after the mapped stops, in scheduled-time order among the unmapped stops"}
            ]}""",
    )

    @Test
    fun plannerPreservesPayloadOrder() {
        // The payload order here is geography order (10:00
        // before 09:00): the app must render it as it arrives,
        // never re-sorted by time.
        val route = RoutePlanningLogic.parseRoute(routePayload())
        assertEquals(listOf("Install", "Audit", "Repair"), route.stops.map { it.title })
        assertEquals(listOf(1, 2, 3), route.stops.map { it.order })
        assertEquals("1. Install", RoutePlanningLogic.stopHeadline(route.stops[0]))
        assertEquals("3. Repair", RoutePlanningLogic.stopHeadline(route.stops[2]))
    }

    @Test
    fun plannerCountsLineAndStopNotes() {
        val route = RoutePlanningLogic.parseRoute(routePayload())
        assertEquals("2 mapped · 1 unmapped", RoutePlanningLogic.countsLine(route))
        // Mapped stops are marked in their meta line.
        assertTrue(RoutePlanningLogic.stopMeta(route.stops[0]).contains("mapped"))
        assertTrue(RoutePlanningLogic.stopMeta(route.stops[0]).contains("Alpha Co"))
        // The unmapped stop exposes the payload's mapNote
        // verbatim for the surface to render.
        val unmapped = route.stops[2]
        assertFalse(unmapped.mapped)
        assertNull(unmapped.latitude)
        assertTrue(unmapped.mapNote.startsWith("unmapped -- no stored coordinates"))
        assertFalse(RoutePlanningLogic.stopMeta(unmapped).contains("· mapped"))
    }
}
