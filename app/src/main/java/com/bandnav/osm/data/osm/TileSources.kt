package com.bandnav.osm.data.osm

import com.bandnav.osm.data.model.GeoCoordinate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.osmdroid.tileprovider.cachemanager.CacheManager
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

enum class OsmMapLayer(val id: String, val label: String, val desc: String) {
    VOYAGER("voyager", "Voyager", "Bersih & jelas siang hari"),
    DARK_AMOLED("dark", "Malam AMOLED", "Hemat baterai & anti silau"),
    OSM_STANDARD("osm", "OSM Standar", "Detail lengkap OpenStreetMap"),
    OPEN_TOPO("topo", "Topografi", "Kontur bukit untuk sepeda/hiking"),
}

object TileSources {
    val VOYAGER: OnlineTileSourceBase = object : XYTileSource(
        "CartoVoyager",
        0,
        19,
        256,
        ".png",
        arrayOf(
            "https://a.basemaps.cartocdn.com/rastertiles/voyager/",
            "https://b.basemaps.cartocdn.com/rastertiles/voyager/",
            "https://c.basemaps.cartocdn.com/rastertiles/voyager/",
        ),
        "© OpenStreetMap contributors © CARTO",
    ) {}

    val DARK_MATTER: OnlineTileSourceBase = object : XYTileSource(
        "CartoDarkMatter",
        0,
        19,
        256,
        ".png",
        arrayOf(
            "https://a.basemaps.cartocdn.com/rastertiles/dark_all/",
            "https://b.basemaps.cartocdn.com/rastertiles/dark_all/",
            "https://c.basemaps.cartocdn.com/rastertiles/dark_all/",
        ),
        "© OpenStreetMap contributors © CARTO",
    ) {}

    val OPEN_TOPO: OnlineTileSourceBase = object : XYTileSource(
        "OpenTopoMap",
        0,
        17,
        256,
        ".png",
        arrayOf(
            "https://a.tile.opentopomap.org/",
            "https://b.tile.opentopomap.org/",
            "https://c.tile.opentopomap.org/",
        ),
        "© OpenStreetMap contributors, SRTM | © OpenTopoMap",
    ) {}

    fun forLayer(layer: OsmMapLayer): OnlineTileSourceBase = when (layer) {
        OsmMapLayer.VOYAGER -> VOYAGER
        OsmMapLayer.DARK_AMOLED -> DARK_MATTER
        OsmMapLayer.OSM_STANDARD -> TileSourceFactory.MAPNIK
        OsmMapLayer.OPEN_TOPO -> OPEN_TOPO
    }

    /**
     * Estimates tile count for a bounding box across zoom levels so we don't accidentally hammer OSM servers.
     */
    fun estimateTileCount(box: BoundingBox, minZoom: Int, maxZoom: Int): Int {
        var total = 0
        for (z in minZoom..maxZoom) {
            val n = 1 shl z
            val xMin = floor((box.lonWest + 180.0) / 360.0 * n).toInt()
            val xMax = floor((box.lonEast + 180.0) / 360.0 * n).toInt()
            val yMin = latToTileY(box.latNorth, n)
            val yMax = latToTileY(box.latSouth, n)
            total += (xMax - xMin + 1).coerceAtLeast(1) * (yMax - yMin + 1).coerceAtLeast(1)
        }
        return total
    }

    private fun latToTileY(latDeg: Double, n: Int): Int {
        val latRad = Math.toRadians(latDeg.coerceIn(-85.0511, 85.0511))
        return floor((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / Math.PI) / 2.0 * n).toInt()
    }

    fun boundingBoxForRoute(coords: List<GeoCoordinate>, paddingDeg: Double = 0.008): BoundingBox? {
        if (coords.isEmpty()) return null
        val north = coords.maxOf { it.lat } + paddingDeg
        val south = coords.minOf { it.lat } - paddingDeg
        val east = coords.maxOf { it.lon } + paddingDeg
        val west = coords.minOf { it.lon } - paddingDeg
        return BoundingBox(north, east, south, west)
    }

    suspend fun cacheRouteTiles(
        mapView: MapView,
        box: BoundingBox,
        minZoom: Int = 12,
        maxZoom: Int = 16,
        onComplete: (Int, Int) -> Unit,
    ) = withContext(Dispatchers.Main) {
        val cacheManager = CacheManager(mapView)
        var effectiveMax = maxZoom
        while (effectiveMax > minZoom && estimateTileCount(box, minZoom, effectiveMax) > 350) {
            effectiveMax--
        }
        val estimated = estimateTileCount(box, minZoom, effectiveMax)
        cacheManager.downloadAreaAsync(
            mapView.context,
            box,
            minZoom,
            effectiveMax,
            object : CacheManager.CacheManagerCallback {
                override fun onTaskComplete() {
                    onComplete(estimated, 0)
                }

                override fun updateProgress(progress: Int, currentZoomLevel: Int, zoomMin: Int, zoomMax: Int) {}
                override fun downloadStarted() {}
                override fun setPossibleTilesInArea(total: Int) {}
                override fun onTaskFailed(errors: Int) {
                    onComplete(estimated, errors)
                }
            },
        )
    }
}
