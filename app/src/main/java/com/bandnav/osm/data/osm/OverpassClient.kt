package com.bandnav.osm.data.osm

import com.bandnav.osm.data.model.GeoCoordinate
import com.bandnav.osm.data.model.PoiCategory
import com.bandnav.osm.data.model.PoiItem
import com.bandnav.osm.data.model.RoadSpeedLimit
import com.bandnav.osm.data.model.SpeedCamera
import com.bandnav.osm.nav.GeoMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class OverpassClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
    private val endpoints: List<String> = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
    ),
) {
    suspend fun fetchNearbyPois(
        center: GeoCoordinate,
        category: PoiCategory,
        radiusMeters: Int = 2500,
    ): List<PoiItem> = withContext(Dispatchers.IO) {
        val clause = category.overpassClause
        val query = """
            [out:json][timeout:12];
            (
              node$clause(around:$radiusMeters,${center.lat},${center.lon});
              way$clause(around:$radiusMeters,${center.lat},${center.lon});
            );
            out center 25;
        """.trimIndent()

        val json = runQuery(query) ?: return@withContext emptyList()
        val elements = json.optJSONArray("elements") ?: return@withContext emptyList()
        val items = mutableListOf<PoiItem>()

        for (i in 0 until elements.length()) {
            val el = elements.optJSONObject(i) ?: continue
            val lat = when {
                el.has("lat") -> el.optDouble("lat")
                el.has("center") -> el.optJSONObject("center")?.optDouble("lat") ?: continue
                else -> continue
            }
            val lon = when {
                el.has("lon") -> el.optDouble("lon")
                el.has("center") -> el.optJSONObject("center")?.optDouble("lon") ?: continue
                else -> continue
            }
            val tags = el.optJSONObject("tags") ?: JSONObject()
            val name = tags.optString("name", "")
                .ifBlank { tags.optString("brand", "") }
                .ifBlank { category.label }
            val address = listOf(
                tags.optString("addr:street"),
                tags.optString("addr:suburb"),
                tags.optString("operator"),
            ).filter { it.isNotBlank() }.joinToString(", ")

            val coord = GeoCoordinate(lat, lon)
            items.add(
                PoiItem(
                    id = "${el.optString("type")}_${el.optLong("id")}",
                    name = name,
                    category = category,
                    coord = coord,
                    distanceMeters = GeoMath.distanceMeters(center, coord),
                    address = address,
                ),
            )
        }
        items.sortedBy { it.distanceMeters }
    }

    data class RouteSafetyData(
        val cameras: List<SpeedCamera>,
        val speedLimits: List<RoadSpeedLimit>,
    )

    /**
     * Fetches speed cameras & maxspeed road segments inside the route bounding box.
     */
    suspend fun fetchRouteSafetyData(geometry: List<GeoCoordinate>): RouteSafetyData = withContext(Dispatchers.IO) {
        if (geometry.size < 2) return@withContext RouteSafetyData(emptyList(), emptyList())
        val minLat = geometry.minOf { it.lat } - 0.005
        val maxLat = geometry.maxOf { it.lat } + 0.005
        val minLon = geometry.minOf { it.lon } - 0.005
        val maxLon = geometry.maxOf { it.lon } + 0.005

        // Guard against huge cross-country bboxes hitting Overpass limits
        if ((maxLat - minLat) > 1.5 || (maxLon - minLon) > 1.5) {
            return@withContext RouteSafetyData(emptyList(), emptyList())
        }

        val query = """
            [out:json][timeout:12];
            (
              node["highway"="speed_camera"]($minLat,$minLon,$maxLat,$maxLon);
              node["enforcement"="maxspeed"]($minLat,$minLon,$maxLat,$maxLon);
              way["highway"]["maxspeed"]($minLat,$minLon,$maxLat,$maxLon);
            );
            out center 120;
        """.trimIndent()

        val json = runQuery(query) ?: return@withContext RouteSafetyData(emptyList(), emptyList())
        val elements = json.optJSONArray("elements") ?: return@withContext RouteSafetyData(emptyList(), emptyList())
        val cameras = mutableListOf<SpeedCamera>()
        val limits = mutableListOf<RoadSpeedLimit>()

        for (i in 0 until elements.length()) {
            val el = elements.optJSONObject(i) ?: continue
            val tags = el.optJSONObject("tags") ?: continue
            val type = el.optString("type")
            val lat = if (type == "node") el.optDouble("lat") else el.optJSONObject("center")?.optDouble("lat") ?: continue
            val lon = if (type == "node") el.optDouble("lon") else el.optJSONObject("center")?.optDouble("lon") ?: continue
            val coord = GeoCoordinate(lat, lon)
            val parsedSpeed = parseMaxSpeedKmh(tags.optString("maxspeed", ""))

            if (tags.optString("highway") == "speed_camera" || tags.optString("enforcement") == "maxspeed") {
                cameras.add(
                    SpeedCamera(
                        id = "${type}_${el.optLong("id")}",
                        coord = coord,
                        maxSpeedKmh = parsedSpeed,
                        label = tags.optString("name", "Kamera Kecepatan"),
                    ),
                )
            } else if (parsedSpeed != null) {
                limits.add(
                    RoadSpeedLimit(
                        coord = coord,
                        maxSpeedKmh = parsedSpeed,
                        roadName = tags.optString("name", ""),
                    ),
                )
            }
        }
        RouteSafetyData(cameras, limits)
    }

    private fun parseMaxSpeedKmh(raw: String): Int? {
        if (raw.isBlank()) return null
        val cleaned = raw.trim().lowercase()
        val num = Regex("""(\d+)""").find(cleaned)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return if (cleaned.contains("mph")) (num * 1.60934).toInt() else num
    }

    private fun runQuery(query: String): JSONObject? {
        for (url in endpoints) {
            try {
                val form = FormBody.Builder().add("data", query).build()
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "BandNavOSM/1.0 (Android OpenStreetMap Navigator)")
                    .post(form)
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        return JSONObject(resp.body?.string().orEmpty())
                    }
                }
            } catch (_: Exception) {
                // try next mirror
            }
        }
        return null
    }
}
