package net.sentinelsafeguard.app.data.api

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * ROUTE-PLANNING-2026-11-20 (Command App 1.7.25): the client
 * Locations twins, riding the deployed handlers via _app_call3
 * (spec ROUTE-PLANNING-FOUNDATION-2026-11-20 §4; production
 * server.py 764f1940…, migration head 181). Payloads are the
 * web handlers' own (a_cf2getlocations / a_cf2savelocation /
 * a_cf2geocodelocation), so these ride the open-JSON verbs on
 * [SentinelApi] exactly like Phases 3–9. The route-planner twin
 * itself (GET /api/app/packets-routes/route) already rides
 * Phase8bApi.packetsRoute — its payload is enriched server-side
 * (latitude/longitude/coordsSource per stop, truthful
 * mapNote/method/driveNote, mappedCount/unmappedCount) and
 * needs no new method.
 */

private fun JsonObject.toBodyRoute(): String = toString()

/** The client's location records, each carrying latitude /
 *  longitude (null when unset), coordsSource ('' | 'auto' |
 *  'manual') and coordsAddress. */
suspend fun SentinelApi.clientLocations(clientId: Int): JsonObject =
    callJson("GET", "/api/app/clients/$clientId/locations")

/** Save one location (create when the payload carries no id).
 *  Coordinate semantics are the server's (§4): coordinate keys
 *  ABSENT ride + the auto pass may act; both empty clears; both
 *  set stores (coordsSource 'auto' only for geocode-filled
 *  values). The response adds geocode.status — a failed lookup
 *  still returns ok:true and never blocks the save. */
suspend fun SentinelApi.saveClientLocation(clientId: Int, location: JsonObject): JsonObject =
    callJson(
        "POST", "/api/app/clients/$clientId/locations",
        buildJsonObject { put("location", location) }.toBodyRoute(),
    )

/** The explicit Fill-from-address lookup: answers
 *  {found:true, latitude, longitude, source:'auto', address}
 *  or {found:false, message} and persists NOTHING — the
 *  editor fills its fields, the user confirms, the save
 *  stores them. Body: {locationId} or address fields or one
 *  {address} string (the caller builds it). */
suspend fun SentinelApi.geocodeClientLocation(clientId: Int, body: JsonObject): JsonObject =
    callJson("POST", "/api/app/clients/$clientId/locations/geocode", body.toBodyRoute())
