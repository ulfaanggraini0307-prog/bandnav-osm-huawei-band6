package com.bandnav.osm.data.osm

import com.bandnav.osm.data.model.GeoCoordinate
import com.bandnav.osm.data.model.ManeuverType
import com.bandnav.osm.data.model.NamedPlace
import com.bandnav.osm.data.model.NavRoute
import com.bandnav.osm.data.model.RouteOptions
import com.bandnav.osm.data.model.RouteStep
import com.bandnav.osm.data.model.TravelProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

class ValhallaClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .build(),
    private val endpoint: String = "https://valhalla1.openstreetmap.de/route",
) {
    suspend fun calculateRoutes(
        waypoints: List<NamedPlace>,
        profile: TravelProfile,
        options: RouteOptions,
    ): List<NavRoute> = withContext(Dispatchers.IO) {
        if (waypoints.size < 2) return@withContext emptyList()

        val locationsJson = JSONArray()
        waypoints.forEach { wp ->
            locationsJson.put(
                JSONObject().apply {
                    put("lat", wp.lat)
                    put("lon", wp.lon)
                    put("type", "break")
                },
            )
        }

        val costingOpts = JSONObject().apply {
            put("use_tolls", if (options.avoidTolls) 0.0 else 1.0)
            if (options.avoidHighways) {
                put("use_highways", 0.0)
            }
            if (options.avoidFerries) {
                put("use_ferry", 0.0)
            }
        }

        val bodyJson = JSONObject().apply {
            put("locations", locationsJson)
            put("costing", profile.valhallaCosting)
            put("costing_options", JSONObject().put(profile.valhallaCosting, costingOpts))
            if (options.requestAlternatives && waypoints.size == 2) {
                put("alternates", 2)
            }
            put(
                "directions_options",
                JSONObject().apply {
                    put("units", "kilometers")
                    put("language", "id-ID")
                },
            )
        }

        val request = Request.Builder()
            .url(endpoint)
            .header("User-Agent", "BandNavOSM/1.0 (Android; Huawei Band 6 OpenStreetMap Companion)")
            .header("X-Client-Id", "com.bandnav.osm")
            .header("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("Valhalla HTTP ${response.code}")
            }
            val raw = response.body?.string() ?: error("Valhalla empty body")
            val root = JSONObject(raw)
            val routes = mutableListOf<NavRoute>()

            val mainTrip = root.optJSONObject("trip")
            if (mainTrip != null) {
                parseTrip(mainTrip, "Rute Utama", profile, waypoints)?.let { routes.add(it) }
            }

            val alternates = root.optJSONArray("alternates")
            if (alternates != null) {
                for (i in 0 until alternates.length()) {
                    val altObj = alternates.optJSONObject(i) ?: continue
                    val altTrip = altObj.optJSONObject("trip") ?: continue
                    parseTrip(altTrip, "Alternatif ${i + 1}", profile, waypoints)?.let { routes.add(it) }
                }
            }
            routes
        }
    }

    internal fun parseTrip(
        trip: JSONObject,
        label: String,
        profile: TravelProfile,
        waypoints: List<NamedPlace>,
    ): NavRoute? {
        val legs = trip.optJSONArray("legs") ?: return null
        val summary = trip.optJSONObject("summary") ?: return null

        val allCoords = mutableListOf<GeoCoordinate>()
        val allSteps = mutableListOf<RouteStep>()
        var hasToll = summary.optBoolean("has_toll", false)
        var hasHighway = summary.optBoolean("has_highway", false)
        var hasFerry = summary.optBoolean("has_ferry", false)
        var stepCounter = 0

        for (legIdx in 0 until legs.length()) {
            val leg = legs.optJSONObject(legIdx) ?: continue
            val legSummary = leg.optJSONObject("summary")
            if (legSummary != null) {
                hasToll = hasToll || legSummary.optBoolean("has_toll", false)
                hasHighway = hasHighway || legSummary.optBoolean("has_highway", false)
                hasFerry = hasFerry || legSummary.optBoolean("has_ferry", false)
            }

            val shape = leg.optString("shape", "")
            val legCoords = PolylineDecoder.decode(shape, precision = 6)
            if (legCoords.isEmpty()) continue

            val offset = if (allCoords.isEmpty()) 0 else allCoords.size - 1
            if (allCoords.isEmpty()) {
                allCoords.addAll(legCoords)
            } else {
                allCoords.addAll(legCoords.drop(1))
            }

            val maneuvers = leg.optJSONArray("maneuvers") ?: continue
            for (mIdx in 0 until maneuvers.length()) {
                val m = maneuvers.optJSONObject(mIdx) ?: continue
                val typeCode = m.optInt("type", 8)
                // Skip redundant intermediate destination markers except last leg end
                val isLastLeg = legIdx == legs.length() - 1
                val isIntermediateArrive = typeCode in 4..6 && !isLastLeg

                val beginIdx = (offset + m.optInt("begin_shape_index", 0)).coerceIn(0, allCoords.lastIndex)
                val endIdx = (offset + m.optInt("end_shape_index", beginIdx)).coerceIn(beginIdx, allCoords.lastIndex)

                val streetNames = m.optJSONArray("street_names")
                val street = buildString {
                    if (streetNames != null && streetNames.length() > 0) {
                        append(streetNames.optString(0))
                    }
                    val beginNames = m.optJSONArray("begin_street_names")
                    if (isEmpty() && beginNames != null && beginNames.length() > 0) {
                        append(beginNames.optString(0))
                    }
                }.ifBlank {
                    m.optString("instruction", "").trim().removeSuffix(".")
                }

                val instruction = m.optString("instruction", "Lanjutkan perjalanan")
                val verbal = m.optString("verbal_pre_transition_instruction", instruction)
                    .ifBlank { instruction }
                val lengthMeters = m.optDouble("length", 0.0) * 1000.0
                val durationSec = m.optDouble("time", 0.0)
                val exitCount = if (m.has("roundabout_exit_count")) m.optInt("roundabout_exit_count") else null
                val bearingAfter = if (m.has("bearing_after")) m.optDouble("bearing_after") else null

                val maneuverType = if (isIntermediateArrive) {
                    ManeuverType.WAYPOINT
                } else {
                    mapValhallaManeuver(typeCode)
                }

                allSteps.add(
                    RouteStep(
                        index = stepCounter++,
                        maneuver = maneuverType,
                        instruction = instruction,
                        verbalInstruction = verbal,
                        streetName = street,
                        distanceMeters = lengthMeters,
                        durationSeconds = durationSec,
                        startPoint = allCoords[beginIdx],
                        beginShapeIndex = beginIdx,
                        endShapeIndex = endIdx,
                        roundaboutExit = exitCount,
                        bearingAfter = bearingAfter,
                    ),
                )
            }
        }

        if (allCoords.size < 2 || allSteps.isEmpty()) return null

        val totalDistM = summary.optDouble("length", 0.0) * 1000.0
        val totalDurS = summary.optDouble("time", 0.0)
        return NavRoute(
            id = UUID.randomUUID().toString(),
            summaryLabel = label,
            provider = "Valhalla OSM",
            profile = profile,
            totalDistanceMeters = totalDistM,
            totalDurationSeconds = totalDurS,
            hasToll = hasToll,
            hasHighway = hasHighway,
            hasFerry = hasFerry,
            geometry = allCoords,
            steps = allSteps,
            waypoints = waypoints,
        )
    }

    internal fun mapValhallaManeuver(code: Int): ManeuverType = when (code) {
        1, 2, 3 -> ManeuverType.DEPART
        4, 5, 6 -> ManeuverType.ARRIVE
        7, 8, 25 -> ManeuverType.STRAIGHT
        9 -> ManeuverType.SLIGHT_RIGHT
        10 -> ManeuverType.RIGHT
        11 -> ManeuverType.SHARP_RIGHT
        12 -> ManeuverType.UTURN_RIGHT
        13 -> ManeuverType.UTURN_LEFT
        14 -> ManeuverType.SHARP_LEFT
        15 -> ManeuverType.LEFT
        16 -> ManeuverType.SLIGHT_LEFT
        17 -> ManeuverType.STRAIGHT
        18, 20 -> ManeuverType.RAMP_RIGHT
        19, 21 -> ManeuverType.RAMP_LEFT
        22 -> ManeuverType.KEEP_LEFT
        23 -> ManeuverType.KEEP_RIGHT
        24 -> ManeuverType.MERGE
        26, 27 -> ManeuverType.ROUNDABOUT
        28 -> ManeuverType.FERRY
        29 -> ManeuverType.STRAIGHT
        else -> ManeuverType.STRAIGHT
    }
}
