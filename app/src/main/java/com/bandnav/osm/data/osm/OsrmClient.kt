package com.bandnav.osm.data.osm

import com.bandnav.osm.data.model.GeoCoordinate
import com.bandnav.osm.data.model.ManeuverType
import com.bandnav.osm.data.model.NamedPlace
import com.bandnav.osm.data.model.NavRoute
import com.bandnav.osm.data.model.RouteOptions
import com.bandnav.osm.data.model.RouteStep
import com.bandnav.osm.data.model.TravelProfile
import com.bandnav.osm.nav.GeoMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

class OsrmClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .build(),
) {
    suspend fun calculateRoutes(
        waypoints: List<NamedPlace>,
        profile: TravelProfile,
        options: RouteOptions,
    ): List<NavRoute> = withContext(Dispatchers.IO) {
        if (waypoints.size < 2) return@withContext emptyList()

        val coordsParam = waypoints.joinToString(";") { "${it.lon},${it.lat}" }
        val baseUrl = when (profile) {
            TravelProfile.BICYCLE -> "https://routing.openstreetmap.de/routed-bike/route/v1/driving/$coordsParam"
            TravelProfile.FOOT -> "https://routing.openstreetmap.de/routed-foot/route/v1/driving/$coordsParam"
            TravelProfile.MOTORBIKE, TravelProfile.CAR ->
                "https://router.project-osrm.org/route/v1/driving/$coordsParam"
        }

        val alts = if (options.requestAlternatives && waypoints.size == 2) "true" else "false"
        val excludeParam = if (options.avoidTolls && profile == TravelProfile.MOTORBIKE) "&exclude=motorway" else ""
        val url = "$baseUrl?overview=full&geometries=polyline&steps=true&alternatives=$alts$excludeParam"

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "BandNavOSM/1.0 (Android; Huawei Band 6 OpenStreetMap Companion)")
            .get()
            .build()

        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("OSRM HTTP ${response.code}")
            }
            val raw = response.body?.string() ?: error("OSRM empty body")
            val json = JSONObject(raw)
            if (json.optString("code") != "Ok") {
                error("OSRM error: ${json.optString("message", json.optString("code"))}")
            }
            val routesArray = json.optJSONArray("routes") ?: return@withContext emptyList()
            val out = mutableListOf<NavRoute>()
            for (i in 0 until routesArray.length()) {
                val r = routesArray.optJSONObject(i) ?: continue
                val label = if (i == 0) "Rute Utama" else "Alternatif $i"
                parseRoute(r, label, profile, waypoints)?.let { out.add(it) }
            }
            out
        }
    }

    internal fun parseRoute(
        routeObj: JSONObject,
        label: String,
        profile: TravelProfile,
        waypoints: List<NamedPlace>,
    ): NavRoute? {
        val overviewPolyline = routeObj.optString("geometry", "")
        val fullCoords = PolylineDecoder.decode(overviewPolyline, precision = 5)
        if (fullCoords.size < 2) return null

        val legs = routeObj.optJSONArray("legs") ?: return null
        val steps = mutableListOf<RouteStep>()
        var stepCounter = 0
        var searchFromIdx = 0

        for (legIdx in 0 until legs.length()) {
            val leg = legs.optJSONObject(legIdx) ?: continue
            val legSteps = leg.optJSONArray("steps") ?: continue
            for (sIdx in 0 until legSteps.length()) {
                val s = legSteps.optJSONObject(sIdx) ?: continue
                val maneuverObj = s.optJSONObject("maneuver") ?: continue
                val type = maneuverObj.optString("type", "continue")
                val modifier = maneuverObj.optString("modifier", "")
                val exit = if (maneuverObj.has("exit")) maneuverObj.optInt("exit") else null
                val bearingAfter = if (maneuverObj.has("bearing_after")) maneuverObj.optDouble("bearing_after") else null
                val loc = maneuverObj.optJSONArray("location")
                val stepCoord = if (loc != null && loc.length() >= 2) {
                    GeoCoordinate(loc.optDouble(1), loc.optDouble(0))
                } else {
                    fullCoords[searchFromIdx.coerceIn(0, fullCoords.lastIndex)]
                }

                val snap = GeoMath.snapToPolyline(stepCoord, fullCoords, searchFromIdx, fullCoords.lastIndex - 1)
                val beginIdx = snap.segmentIndex.coerceIn(0, fullCoords.lastIndex)
                searchFromIdx = beginIdx

                val name = s.optString("name", "").ifBlank { s.optString("ref", "") }
                val mType = mapOsrmManeuver(type, modifier)
                val instruction = buildIndonesianInstruction(mType, name, exit)

                steps.add(
                    RouteStep(
                        index = stepCounter++,
                        maneuver = mType,
                        instruction = instruction,
                        verbalInstruction = instruction,
                        streetName = name.ifBlank { mType.actionId },
                        distanceMeters = s.optDouble("distance", 0.0),
                        durationSeconds = s.optDouble("duration", 0.0),
                        startPoint = stepCoord,
                        beginShapeIndex = beginIdx,
                        endShapeIndex = fullCoords.lastIndex,
                        roundaboutExit = exit,
                        bearingAfter = bearingAfter,
                    ),
                )
            }
        }

        // Fix each step's endShapeIndex to the next step's beginShapeIndex
        val fixedSteps = steps.mapIndexed { idx, step ->
            val end = if (idx < steps.lastIndex) steps[idx + 1].beginShapeIndex.coerceAtLeast(step.beginShapeIndex) else fullCoords.lastIndex
            step.copy(endShapeIndex = end)
        }

        return NavRoute(
            id = UUID.randomUUID().toString(),
            summaryLabel = label,
            provider = "OSRM OSM",
            profile = profile,
            totalDistanceMeters = routeObj.optDouble("distance", 0.0),
            totalDurationSeconds = routeObj.optDouble("duration", 0.0),
            hasToll = false,
            hasHighway = false,
            hasFerry = false,
            geometry = fullCoords,
            steps = fixedSteps,
            waypoints = waypoints,
        )
    }

    internal fun mapOsrmManeuver(type: String, modifier: String): ManeuverType = when (type) {
        "depart" -> ManeuverType.DEPART
        "arrive" -> ManeuverType.ARRIVE
        "roundabout", "rotary", "roundabout turn" -> ManeuverType.ROUNDABOUT
        "merge" -> ManeuverType.MERGE
        "on ramp", "off ramp" -> if (modifier.contains("left")) ManeuverType.RAMP_LEFT else ManeuverType.RAMP_RIGHT
        "fork" -> if (modifier.contains("left")) ManeuverType.KEEP_LEFT else ManeuverType.KEEP_RIGHT
        else -> when (modifier) {
            "uturn" -> ManeuverType.UTURN_RIGHT
            "sharp left" -> ManeuverType.SHARP_LEFT
            "left" -> ManeuverType.LEFT
            "slight left" -> ManeuverType.SLIGHT_LEFT
            "sharp right" -> ManeuverType.SHARP_RIGHT
            "right" -> ManeuverType.RIGHT
            "slight right" -> ManeuverType.SLIGHT_RIGHT
            else -> ManeuverType.STRAIGHT
        }
    }

    private fun buildIndonesianInstruction(type: ManeuverType, streetName: String, exit: Int?): String {
        val base = if (type == ManeuverType.ROUNDABOUT && exit != null && exit > 0) {
            "Di bundaran ambil jalan keluar ke-$exit"
        } else {
            type.actionId
        }
        return if (streetName.isNotBlank() && type != ManeuverType.ARRIVE) {
            "$base ke $streetName"
        } else {
            base
        }
    }
}
