package com.bandnav.osm.data.osm

import com.bandnav.osm.data.model.GeoCoordinate
import com.bandnav.osm.data.model.NamedPlace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

class GeocoderClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build(),
) {
    /**
     * Fast OpenStreetMap autocomplete via Komoot Photon with optional location bias.
     * Falls back to Nominatim if Photon returns an error.
     */
    suspend fun search(
        query: String,
        biasLocation: GeoCoordinate? = null,
        limit: Int = 8,
    ): List<NamedPlace> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext emptyList()

        // Allow direct "lat, lon" coordinate paste!
        parseDirectCoordinates(trimmed)?.let { coord ->
            return@withContext listOf(
                NamedPlace(
                    id = UUID.randomUUID().toString(),
                    name = "Koordinat (${"%.5f".format(coord.lat)}, ${"%.5f".format(coord.lon)})",
                    subtitle = "Input koordinat langsung",
                    lat = coord.lat,
                    lon = coord.lon,
                    category = "Koordinat",
                ),
            )
        }

        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        try {
            val biasParams = if (biasLocation != null) {
                "&lat=${biasLocation.lat}&lon=${biasLocation.lon}&location_bias_scale=0.6"
            } else {
                ""
            }
            val url = "https://photon.komoot.io/api/?q=$encoded&limit=$limit$biasParams"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "BandNavOSM/1.0 (Android OpenStreetMap Navigator)")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val parsed = parsePhoton(body)
                    if (parsed.isNotEmpty()) return@withContext parsed
                }
            }
        } catch (_: Exception) {
            // Fall through to Nominatim
        }

        searchNominatim(encoded, limit)
    }

    private fun searchNominatim(encodedQuery: String, limit: Int): List<NamedPlace> {
        return try {
            val url = "https://nominatim.openstreetmap.org/search?format=jsonv2&q=$encodedQuery&limit=$limit&addressdetails=1"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "BandNavOSM/1.0 (Android OpenStreetMap Navigator)")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val arr = JSONArray(resp.body?.string().orEmpty())
                val out = mutableListOf<NamedPlace>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val display = o.optString("display_name", "")
                    val name = o.optString("name", "").ifBlank { display.substringBefore(",").trim() }
                    val subtitle = display.substringAfter(",", "").trim()
                    out.add(
                        NamedPlace(
                            id = o.optString("place_id", UUID.randomUUID().toString()),
                            name = name.ifBlank { "Lokasi" },
                            subtitle = subtitle,
                            lat = o.optDouble("lat"),
                            lon = o.optDouble("lon"),
                            category = o.optString("type", ""),
                        ),
                    )
                }
                out
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun reverseGeocode(coord: GeoCoordinate): NamedPlace = withContext(Dispatchers.IO) {
        try {
            val url = "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=${coord.lat}&lon=${coord.lon}&zoom=18"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "BandNavOSM/1.0 (Android OpenStreetMap Navigator)")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val o = JSONObject(resp.body?.string().orEmpty())
                    val display = o.optString("display_name", "")
                    val name = o.optString("name", "").ifBlank { display.substringBefore(",").trim() }
                    return@withContext NamedPlace(
                        id = UUID.randomUUID().toString(),
                        name = name.ifBlank { "Pin Peta" },
                        subtitle = display.substringAfter(",", "").trim().ifBlank {
                            "%.5f, %.5f".format(coord.lat, coord.lon)
                        },
                        lat = coord.lat,
                        lon = coord.lon,
                    )
                }
            }
        } catch (_: Exception) {
            // fallback
        }
        NamedPlace(
            id = UUID.randomUUID().toString(),
            name = "Pin Peta",
            subtitle = "%.5f, %.5f".format(coord.lat, coord.lon),
            lat = coord.lat,
            lon = coord.lon,
        )
    }

    private fun parsePhoton(raw: String): List<NamedPlace> {
        val root = JSONObject(raw)
        val features = root.optJSONArray("features") ?: return emptyList()
        val out = mutableListOf<NamedPlace>()
        for (i in 0 until features.length()) {
            val f = features.optJSONObject(i) ?: continue
            val geom = f.optJSONObject("geometry") ?: continue
            val coords = geom.optJSONArray("coordinates") ?: continue
            if (coords.length() < 2) continue
            val lon = coords.optDouble(0)
            val lat = coords.optDouble(1)
            val p = f.optJSONObject("properties") ?: JSONObject()
            val name = listOf(
                p.optString("name"),
                p.optString("street"),
                p.optString("district"),
                p.optString("city"),
            ).firstOrNull { it.isNotBlank() } ?: "Lokasi"
            val subtitle = listOf(
                p.optString("street"),
                p.optString("district"),
                p.optString("city"),
                p.optString("state"),
            ).filter { it.isNotBlank() && it != name }.distinct().joinToString(", ")

            out.add(
                NamedPlace(
                    id = "${p.optString("osm_type")}_${p.optLong("osm_id", i.toLong())}",
                    name = name,
                    subtitle = subtitle,
                    lat = lat,
                    lon = lon,
                    category = p.optString("osm_value", ""),
                ),
            )
        }
        return out
    }

    /**
     * Parses raw "lat, lon" OR extracts coordinates from Google Maps / geo: shared links!
     */
    fun parseDirectCoordinates(input: String): GeoCoordinate? {
        val patterns = listOf(
            Regex("""@(-?\d{1,2}\.\d+),(-?\d{1,3}\.\d+)"""),
            Regex("""geo:(-?\d{1,2}\.\d+),(-?\d{1,3}\.\d+)"""),
            Regex("""[?&](?:q|ll|destination)=(-?\d{1,2}\.\d+),(-?\d{1,3}\.\d+)"""),
            Regex("""^\s*(-?\d{1,2}\.\d+)\s*,\s*(-?\d{1,3}\.\d+)\s*$"""),
        )
        for (regex in patterns) {
            val match = regex.find(input) ?: continue
            val lat = match.groupValues[1].toDoubleOrNull() ?: continue
            val lon = match.groupValues[2].toDoubleOrNull() ?: continue
            if (lat in -90.0..90.0 && lon in -180.0..180.0) {
                return GeoCoordinate(lat, lon)
            }
        }
        return null
    }
}
