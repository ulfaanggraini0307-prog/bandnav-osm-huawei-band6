package com.bandnav.osm.data.osm

import com.bandnav.osm.data.model.GeoCoordinate
import kotlin.math.pow

/**
 * Decodes Google/OSRM polyline5 and Valhalla polyline6 encoded strings into coordinates.
 */
object PolylineDecoder {
    fun decode(encoded: String, precision: Int = 5): List<GeoCoordinate> {
        if (encoded.isEmpty()) return emptyList()
        val factor = 10.0.pow(precision.toDouble())
        val coordinates = ArrayList<GeoCoordinate>(encoded.length / 4)
        var index = 0
        val len = encoded.length
        var lat = 0
        var lon = 0

        while (index < len) {
            var b: Int
            var shift = 0
            var result = 0
            do {
                if (index >= len) return coordinates
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            val dLat = if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
            lat += dLat

            shift = 0
            result = 0
            do {
                if (index >= len) return coordinates
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            val dLon = if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
            lon += dLon

            coordinates.add(GeoCoordinate(lat / factor, lon / factor))
        }
        return coordinates
    }
}
