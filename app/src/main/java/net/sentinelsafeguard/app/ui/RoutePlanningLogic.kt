package net.sentinelsafeguard.app.ui

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * ROUTE-PLANNING-2026-11-20 (Command App 1.7.25): pure helpers
 * for the route-planning surfaces — the client Locations editor
 * (with stored coordinates + provenance) and the Day route
 * planner — kept free of Compose so the unit suite can pin the
 * contract against the deployed /api/app twins (spec:
 * ROUTE-PLANNING-FOUNDATION-2026-11-20 §4/§5).
 *
 * Provenance contract (both surfaces, server-enforced and
 * mirrored here): 'manual' coordinates are never overwritten
 * by an automatic pass; 'auto' coordinates refresh only when
 * the address text changes; the stored pair is the cache — no
 * surface calls the geocode endpoint per view.
 */
object RoutePlanningLogic {

    // ---- Client location parsing ----

    data class ClientLocation(
        val id: Int?,
        val name: String,
        val street: String,
        val city: String,
        val state: String,
        val zip: String,
        val notes: String,
        val isPrimary: Boolean,
        val active: Boolean,
        val latitude: Double?,
        val longitude: Double?,
        val coordsSource: String,
        val coordsAddress: String,
    )

    fun parseLocation(row: JsonObject): ClientLocation = ClientLocation(
        id = Phase3Logic.int(row, "id"),
        name = Phase3Logic.str(row, "name"),
        street = Phase3Logic.str(row, "street"),
        city = Phase3Logic.str(row, "city"),
        state = Phase3Logic.str(row, "state"),
        zip = Phase3Logic.str(row, "zip"),
        notes = Phase3Logic.str(row, "notes"),
        isPrimary = Phase3Logic.bool(row, "isPrimary") ?: false,
        active = Phase3Logic.bool(row, "active") ?: true,
        latitude = Phase3Logic.dbl(row, "latitude"),
        longitude = Phase3Logic.dbl(row, "longitude"),
        coordsSource = Phase3Logic.str(row, "coordsSource"),
        coordsAddress = Phase3Logic.str(row, "coordsAddress"),
    )

    fun parseLocations(payload: JsonObject): List<ClientLocation> =
        Phase3Logic.arr(payload, "locations").map { parseLocation(it) }

    /** Coordinate display format: up to 6 decimal places,
     *  trailing zeros trimmed (the web editor's plain form). */
    fun formatCoord(value: Double): String {
        var s = String.format(java.util.Locale.US, "%.6f", value)
        if (s.contains('.')) s = s.trimEnd('0').trimEnd('.')
        return s
    }

    /** The coordinate status line on a location record, in the
     *  web editor's plain language (§5). */
    fun coordStatusLine(loc: ClientLocation): String {
        val lat = loc.latitude
        val lng = loc.longitude
        if (lat == null || lng == null) {
            return "No coordinates stored — the route planner lists " +
                "this client's stops as unmapped"
        }
        val pair = "Coordinates ${formatCoord(lat)}, ${formatCoord(lng)}"
        return when (loc.coordsSource) {
            "auto" -> if (loc.coordsAddress.isNotBlank()) {
                "$pair — filled from the address (\"${loc.coordsAddress}\")"
            } else {
                "$pair — filled from the address"
            }
            "manual" -> "$pair — entered by hand"
            else -> pair
        }
    }

    // ---- Coordinate edit state + provenance send-rules ----

    /**
     * The editor's coordinate state. [touched] is the pivot of
     * the send-rules: an UNTOUCHED pair is omitted from the save
     * payload entirely (stored coordinates ride server-side and
     * a name-only save still gets the server's automatic fill);
     * a pair asserted by the Fill-from-address action carries
     * [fromGeocode] so the save sends coordsSource 'auto'; any
     * hand edit after a fill flips provenance to manual (the
     * pair is sent WITHOUT coordsSource, and the server records
     * 'manual'); emptying both fields after touching them is a
     * deliberate clear, sent as the clear.
     */
    data class CoordState(
        val latText: String = "",
        val lngText: String = "",
        val fromGeocode: Boolean = false,
        val touched: Boolean = false,
    ) {
        /** A hand edit to either coordinate field: provenance
         *  flips to manual, the pair counts as asserted. */
        fun edited(newLat: String, newLng: String): CoordState =
            CoordState(newLat, newLng, fromGeocode = false, touched = true)

        /** The Fill-from-address result landing in the fields:
         *  asserted, and marked as from-geocode. */
        fun filled(lat: Double, lng: Double): CoordState =
            CoordState(formatCoord(lat), formatCoord(lng), fromGeocode = true, touched = true)
    }

    fun initialCoordState(loc: ClientLocation): CoordState = CoordState(
        latText = loc.latitude?.let { formatCoord(it) } ?: "",
        lngText = loc.longitude?.let { formatCoord(it) } ?: "",
        fromGeocode = false,
        touched = false,
    )

    /** The local refusal for an invalid coordinate pair, or
     *  null when the pair may be sent (or omitted). Mirrors the
     *  server: pair together or both empty; latitude −90..90,
     *  longitude −180..180. */
    fun coordValidationError(state: CoordState): String? {
        if (!state.touched) return null
        val latBlank = state.latText.isBlank()
        val lngBlank = state.lngText.isBlank()
        if (latBlank && lngBlank) return null // deliberate clear
        if (latBlank || lngBlank) {
            return "Latitude and longitude must be set together — " +
                "clear both to remove the coordinates."
        }
        val lat = state.latText.trim().toDoubleOrNull()
            ?: return "Latitude must be a number."
        val lng = state.lngText.trim().toDoubleOrNull()
            ?: return "Longitude must be a number."
        if (lat < -90.0 || lat > 90.0) return "Latitude must be between -90 and 90."
        if (lng < -180.0 || lng > 180.0) return "Longitude must be between -180 and 180."
        return null
    }

    /**
     * Builds the location save payload (§4 semantics):
     *  - untouched coordinate pair → latitude/longitude keys
     *    ABSENT (stored coords ride; the server's auto pass
     *    may act);
     *  - touched + both empty → both keys sent empty (the
     *    deliberate clear);
     *  - touched + both set + fromGeocode → the pair plus
     *    coordsSource 'auto';
     *  - touched + both set + hand-entered/edited → the pair
     *    with NO coordsSource key (the server records
     *    'manual').
     * Returns null when [coordValidationError] refuses the
     * pair — the caller shows that message and sends nothing.
     */
    fun buildLocationSave(
        id: Int?,
        name: String,
        street: String,
        city: String,
        state: String,
        zip: String,
        notes: String,
        coords: CoordState,
    ): JsonObject? {
        if (coordValidationError(coords) != null) return null
        return buildJsonObject {
            if (id != null) put("id", id)
            put("name", name)
            put("street", street)
            put("city", city)
            put("state", state)
            put("zip", zip)
            put("notes", notes)
            if (coords.touched) {
                if (coords.latText.isBlank() && coords.lngText.isBlank()) {
                    put("latitude", JsonNull)
                    put("longitude", JsonNull)
                } else {
                    put("latitude", coords.latText.trim().toDouble())
                    put("longitude", coords.lngText.trim().toDouble())
                    if (coords.fromGeocode) put("coordsSource", "auto")
                }
            }
        }
    }

    /** The save response's geocode.status in plain language.
     *  'failed' still saved — the wording says so. */
    fun geocodeStatusLine(status: String): String = when (status) {
        "filled" -> "Coordinates filled from the address."
        "unchanged" -> "Coordinates already current for this address."
        "skipped-manual" -> "Kept your hand-entered coordinates."
        "no-address" -> "No address to fill coordinates from."
        "failed" -> "The coordinate lookup failed — the location was saved anyway."
        "asserted" -> "Your coordinates were saved."
        "cleared" -> "Coordinates cleared."
        else -> "Location saved."
    }

    fun geocodeStatusOf(response: JsonObject): String =
        Phase3Logic.obj(response, "geocode")?.let { Phase3Logic.str(it, "status") } ?: ""

    // ---- Day route planner ----

    data class RouteStop(
        val order: Int,
        val kind: String,
        val time: String,
        val clientName: String,
        val title: String,
        val address: String,
        val mapped: Boolean,
        val latitude: Double?,
        val longitude: Double?,
        val coordsSource: String,
        val mapNote: String,
    )

    data class RouteView(
        val date: String,
        val method: String,
        val driveNote: String,
        val driveMiles: Double?,
        val mappedCount: Int,
        val unmappedCount: Int,
        val stops: List<RouteStop>,
    )

    /** Parses the route payload WITHOUT re-sorting: the
     *  payload's stop order is the route order (geography may
     *  override times, owner's ruling) — the app renders it
     *  exactly as it arrives. */
    fun parseRoute(payload: JsonObject): RouteView {
        val stops = Phase3Logic.arr(payload, "stops").map { row ->
            RouteStop(
                order = Phase3Logic.int(row, "order") ?: 0,
                kind = Phase3Logic.str(row, "kind"),
                time = Phase3Logic.str(row, "time"),
                clientName = Phase3Logic.str(row, "clientName"),
                title = Phase3Logic.str(row, "title"),
                address = Phase3Logic.str(row, "address"),
                mapped = Phase3Logic.bool(row, "mapped") ?: false,
                latitude = Phase3Logic.dbl(row, "latitude"),
                longitude = Phase3Logic.dbl(row, "longitude"),
                coordsSource = Phase3Logic.str(row, "coordsSource"),
                mapNote = Phase3Logic.str(row, "mapNote"),
            )
        }
        return RouteView(
            date = Phase3Logic.str(payload, "date"),
            method = Phase3Logic.str(payload, "method"),
            driveNote = Phase3Logic.str(payload, "driveNote"),
            driveMiles = Phase3Logic.dbl(payload, "driveMiles"),
            mappedCount = Phase3Logic.int(payload, "mappedCount") ?: stops.count { it.mapped },
            unmappedCount = Phase3Logic.int(payload, "unmappedCount") ?: stops.count { !it.mapped },
            stops = stops,
        )
    }

    /** The planner header's counts line (web §5 form). */
    fun countsLine(route: RouteView): String =
        "${route.mappedCount} mapped · ${route.unmappedCount} unmapped"

    /** A stop's headline: its route position + title (client
     *  name when the stop carries no title). */
    fun stopHeadline(stop: RouteStop): String {
        val lead = stop.title.ifBlank { stop.clientName }.ifBlank { "Stop" }
        return if (stop.order > 0) "${stop.order}. $lead" else lead
    }

    /** A stop's meta line: time · client · address, with the
     *  mapped marker for mapped stops (web §5: "· mapped"). */
    fun stopMeta(stop: RouteStop): String {
        val parts = mutableListOf<String>()
        if (stop.time.isNotBlank()) parts += stop.time
        if (stop.clientName.isNotBlank() && stop.clientName != stop.title) parts += stop.clientName
        if (stop.address.isNotBlank()) parts += stop.address
        if (stop.mapped) parts += "mapped"
        return parts.joinToString(" · ")
    }
}
