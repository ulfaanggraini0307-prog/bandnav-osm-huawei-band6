package com.bandnav.osm

import android.app.Application
import com.bandnav.osm.data.local.AppPreferences
import com.bandnav.osm.data.model.BandSettings
import com.bandnav.osm.data.osm.GeocoderClient
import com.bandnav.osm.data.osm.MultiProviderRouter
import com.bandnav.osm.data.osm.OsmMapLayer
import com.bandnav.osm.data.osm.OverpassClient
import com.bandnav.osm.nav.Band6NotificationSender
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.osmdroid.config.Configuration
import java.io.File

class BandNavApp : Application() {
    lateinit var preferences: AppPreferences
        private set

    val router = MultiProviderRouter()
    val geocoder = GeocoderClient()
    val overpassClient = OverpassClient()

    private val _bandSettings = MutableStateFlow(BandSettings())
    val bandSettings: StateFlow<BandSettings> = _bandSettings.asStateFlow()

    private val _mapLayer = MutableStateFlow(OsmMapLayer.VOYAGER)
    val mapLayer: StateFlow<OsmMapLayer> = _mapLayer.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        preferences = AppPreferences(this)
        _bandSettings.value = preferences.loadBandSettings()
        _mapLayer.value = preferences.loadMapLayer()

        // Configure osmdroid tile cache and fair-use User-Agent
        val osmCfg = Configuration.getInstance()
        osmCfg.userAgentValue = "BandNavOSM/1.0 (Android; OpenStreetMap)"
        val baseDir = File(cacheDir, "osmdroid").apply { mkdirs() }
        osmCfg.osmdroidBasePath = baseDir
        osmCfg.osmdroidTileCache = File(baseDir, "tiles").apply { mkdirs() }
        osmCfg.tileFileSystemCacheMaxBytes = 250L * 1024L * 1024L // 250 MB offline cache
        osmCfg.tileFileSystemCacheTrimBytes = 200L * 1024L * 1024L

        // Pre-create notification channels so users immediately see them in Android & Huawei Health
        Band6NotificationSender(this).ensureChannels()
    }

    fun updateBandSettings(update: (BandSettings) -> BandSettings) {
        val next = update(_bandSettings.value)
        _bandSettings.value = next
        preferences.saveBandSettings(next)
    }

    fun updateMapLayer(layer: OsmMapLayer) {
        _mapLayer.value = layer
        preferences.saveMapLayer(layer)
    }
}
