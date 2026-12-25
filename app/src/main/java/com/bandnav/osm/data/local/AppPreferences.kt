package com.bandnav.osm.data.local

import android.content.Context
import android.content.SharedPreferences
import com.bandnav.osm.data.model.BandDeliveryMode
import com.bandnav.osm.data.model.BandSettings
import com.bandnav.osm.data.model.BandTemplateMode
import com.bandnav.osm.data.model.NamedPlace
import com.bandnav.osm.data.model.TravelProfile
import com.bandnav.osm.data.model.TripRecord
import com.bandnav.osm.data.osm.OsmMapLayer
import org.json.JSONArray
import org.json.JSONObject

class AppPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("bandnav_osm_prefs", Context.MODE_PRIVATE)

    fun loadBandSettings(): BandSettings {
        val raw = prefs.getString(KEY_BAND_SETTINGS, null) ?: return BandSettings()
        return try {
            val o = JSONObject(raw)
            BandSettings(
                templateMode = BandTemplateMode.entries.find { it.id == o.optString("templateMode") }
                    ?: BandTemplateMode.ASCII_BOLD,
                deliveryMode = BandDeliveryMode.entries.find { it.id == o.optString("deliveryMode") }
                    ?: BandDeliveryMode.SMART_CHECKPOINTS,
                customTitleTemplate = o.optString("customTitleTemplate", "{icon} {dist} | {speed} km/j"),
                customBodyTemplate = o.optString("customBodyTemplate", "{street}\nBrkt: {next}\nSisa {rem} • ETA {eta}"),
                checkpoint500m = o.optBoolean("checkpoint500m", true),
                checkpoint200m = o.optBoolean("checkpoint200m", true),
                checkpoint100m = o.optBoolean("checkpoint100m", true),
                checkpoint50m = o.optBoolean("checkpoint50m", true),
                checkpointNow = o.optBoolean("checkpointNow", true),
                repostCancelDelayMs = o.optInt("repostCancelDelayMs", 220),
                liveIntervalMeters = o.optInt("liveIntervalMeters", 150),
                offRouteThresholdMeters = o.optInt("offRouteThresholdMeters", 38),
                autoReroute = o.optBoolean("autoReroute", true),
                speedAlertEnabled = o.optBoolean("speedAlertEnabled", true),
                defaultMaxSpeedKmh = o.optInt("defaultMaxSpeedKmh", 60),
                overspeedMarginKmh = o.optInt("overspeedMarginKmh", 5),
                cameraAlertEnabled = o.optBoolean("cameraAlertEnabled", true),
                cameraAlertRadiusMeters = o.optInt("cameraAlertRadiusMeters", 300),
                voiceGuidanceEnabled = o.optBoolean("voiceGuidanceEnabled", true),
                useIndonesianVoice = o.optBoolean("useIndonesianVoice", true),
                bridgeExternalNav = o.optBoolean("bridgeExternalNav", false),
                bridgeIncomingCalls = o.optBoolean("bridgeIncomingCalls", false),
                keepScreenOnHud = o.optBoolean("keepScreenOnHud", true),
            )
        } catch (_: Exception) {
            BandSettings()
        }
    }

    fun saveBandSettings(s: BandSettings) {
        val o = JSONObject().apply {
            put("templateMode", s.templateMode.id)
            put("deliveryMode", s.deliveryMode.id)
            put("customTitleTemplate", s.customTitleTemplate)
            put("customBodyTemplate", s.customBodyTemplate)
            put("checkpoint500m", s.checkpoint500m)
            put("checkpoint200m", s.checkpoint200m)
            put("checkpoint100m", s.checkpoint100m)
            put("checkpoint50m", s.checkpoint50m)
            put("checkpointNow", s.checkpointNow)
            put("repostCancelDelayMs", s.repostCancelDelayMs)
            put("liveIntervalMeters", s.liveIntervalMeters)
            put("offRouteThresholdMeters", s.offRouteThresholdMeters)
            put("autoReroute", s.autoReroute)
            put("speedAlertEnabled", s.speedAlertEnabled)
            put("defaultMaxSpeedKmh", s.defaultMaxSpeedKmh)
            put("overspeedMarginKmh", s.overspeedMarginKmh)
            put("cameraAlertEnabled", s.cameraAlertEnabled)
            put("cameraAlertRadiusMeters", s.cameraAlertRadiusMeters)
            put("voiceGuidanceEnabled", s.voiceGuidanceEnabled)
            put("useIndonesianVoice", s.useIndonesianVoice)
            put("bridgeExternalNav", s.bridgeExternalNav)
            put("bridgeIncomingCalls", s.bridgeIncomingCalls)
            put("keepScreenOnHud", s.keepScreenOnHud)
        }
        prefs.edit().putString(KEY_BAND_SETTINGS, o.toString()).apply()
    }

    fun loadMapLayer(): OsmMapLayer {
        val id = prefs.getString(KEY_MAP_LAYER, OsmMapLayer.VOYAGER.id)
        return OsmMapLayer.entries.find { it.id == id } ?: OsmMapLayer.VOYAGER
    }

    fun saveMapLayer(layer: OsmMapLayer) {
        prefs.edit().putString(KEY_MAP_LAYER, layer.id).apply()
    }

    fun loadSavedPlaces(): List<NamedPlace> = loadPlaces(KEY_SAVED_PLACES)

    fun savePlace(place: NamedPlace) {
        val current = loadSavedPlaces().filterNot { it.id == place.id || (it.name == place.name && it.category == place.category) }
        savePlaces(KEY_SAVED_PLACES, listOf(place.copy(savedAtMs = System.currentTimeMillis())) + current)
    }

    fun deleteSavedPlace(id: String) {
        savePlaces(KEY_SAVED_PLACES, loadSavedPlaces().filterNot { it.id == id })
    }

    fun loadRecentSearches(): List<NamedPlace> = loadPlaces(KEY_RECENT_SEARCHES)

    fun addRecentSearch(place: NamedPlace) {
        val current = loadRecentSearches().filterNot {
            kotlin.math.abs(it.lat - place.lat) < 0.0002 && kotlin.math.abs(it.lon - place.lon) < 0.0002
        }
        savePlaces(KEY_RECENT_SEARCHES, (listOf(place.copy(savedAtMs = System.currentTimeMillis())) + current).take(15))
    }

    fun loadTrips(): List<TripRecord> {
        val raw = prefs.getString(KEY_TRIPS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                TripRecord(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    profile = TravelProfile.entries.find { it.id == o.optString("profile") } ?: TravelProfile.MOTORBIKE,
                    distanceMeters = o.optDouble("distanceMeters"),
                    durationSeconds = o.optLong("durationSeconds"),
                    startedAtMs = o.optLong("startedAtMs"),
                    gpxFilePath = o.optString("gpxFilePath").ifBlank { null },
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addTrip(trip: TripRecord) {
        val list = (listOf(trip) + loadTrips()).take(30)
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("title", t.title)
                    put("profile", t.profile.id)
                    put("distanceMeters", t.distanceMeters)
                    put("durationSeconds", t.durationSeconds)
                    put("startedAtMs", t.startedAtMs)
                    put("gpxFilePath", t.gpxFilePath.orEmpty())
                },
            )
        }
        prefs.edit().putString(KEY_TRIPS, arr.toString()).apply()
    }

    private fun loadPlaces(key: String): List<NamedPlace> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                NamedPlace(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    subtitle = o.optString("subtitle"),
                    lat = o.optDouble("lat"),
                    lon = o.optDouble("lon"),
                    category = o.optString("category"),
                    savedAtMs = o.optLong("savedAtMs"),
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun savePlaces(key: String, places: List<NamedPlace>) {
        val arr = JSONArray()
        places.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("subtitle", p.subtitle)
                    put("lat", p.lat)
                    put("lon", p.lon)
                    put("category", p.category)
                    put("savedAtMs", p.savedAtMs)
                },
            )
        }
        prefs.edit().putString(key, arr.toString()).apply()
    }

    companion object {
        private const val KEY_BAND_SETTINGS = "band_settings"
        private const val KEY_MAP_LAYER = "map_layer"
        private const val KEY_SAVED_PLACES = "saved_places"
        private const val KEY_RECENT_SEARCHES = "recent_searches"
        private const val KEY_TRIPS = "trip_history"
    }
}
