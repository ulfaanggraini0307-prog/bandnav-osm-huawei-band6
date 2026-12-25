package com.bandnav.osm.nav

import com.bandnav.osm.data.model.GeoCoordinate
import java.util.Locale
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object GeoMath {
    private const val EARTH_RADIUS_M = 6_371_000.0

    fun distanceMeters(a: GeoCoordinate, b: GeoCoordinate): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val sinLat = sin(dLat / 2.0)
        val sinLon = sin(dLon / 2.0)
        val h = sinLat * sinLat + cos(lat1) * cos(lat2) * sinLon * sinLon
        return 2.0 * EARTH_RADIUS_M * asin(min(1.0, sqrt(h)))
    }

    fun bearingDegrees(from: GeoCoordinate, to: GeoCoordinate): Double {
        val lat1 = Math.toRadians(from.lat)
        val lat2 = Math.toRadians(to.lat)
        val dLon = Math.toRadians(to.lon - from.lon)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    fun cardinalDirectionId(bearingDeg: Double): String {
        val dirs = arrayOf("Utara", "Timur Laut", "Timur", "Tenggara", "Selatan", "Barat Daya", "Barat", "Barat Laut")
        val normalized = ((bearingDeg % 360.0) + 360.0) % 360.0
        val idx = ((normalized + 22.5) / 45.0).toInt() % 8
        return dirs[idx]
    }

    fun shortCardinal(bearingDeg: Double): String {
        val dirs = arrayOf("U", "TL", "T", "TG", "S", "BD", "B", "BL")
        val normalized = ((bearingDeg % 360.0) + 360.0) % 360.0
        val idx = ((normalized + 22.5) / 45.0).toInt() % 8
        return dirs[idx]
    }

    data class SnapResult(
        val segmentIndex: Int,
        val snappedPoint: GeoCoordinate,
        val distanceFromPolylineMeters: Double,
        val t: Double,
    )

    /**
     * Projects [point] onto a polyline using local equirectangular approximation.
     * Optionally limits search to [startIndex]..[endIndex] for speed and monotonic route tracking.
     */
    fun snapToPolyline(
        point: GeoCoordinate,
        polyline: List<GeoCoordinate>,
        startIndex: Int = 0,
        endIndex: Int = polyline.lastIndex - 1,
    ): SnapResult {
        if (polyline.isEmpty()) {
            return SnapResult(0, point, Double.MAX_VALUE, 0.0)
        }
        if (polyline.size == 1) {
            return SnapResult(0, polyline[0], distanceMeters(point, polyline[0]), 0.0)
        }
        val safeStart = startIndex.coerceIn(0, polyline.lastIndex - 1)
        val safeEnd = endIndex.coerceIn(safeStart, polyline.lastIndex - 1)

        val cosLat = cos(Math.toRadians(point.lat))
        val mPerDegLat = (PI / 180.0) * EARTH_RADIUS_M
        val mPerDegLon = mPerDegLat * cosLat

        var bestDist = Double.MAX_VALUE
        var bestSeg = safeStart
        var bestPoint = polyline[safeStart]
        var bestT = 0.0

        for (i in safeStart..safeEnd) {
            val a = polyline[i]
            val b = polyline[i + 1]
            val ax = (a.lon - point.lon) * mPerDegLon
            val ay = (a.lat - point.lat) * mPerDegLat
            val bx = (b.lon - point.lon) * mPerDegLon
            val by = (b.lat - point.lat) * mPerDegLat

            val dx = bx - ax
            val dy = by - ay
            val lenSq = dx * dx + dy * dy
            val t = if (lenSq < 1e-9) 0.0 else ((-ax * dx - ay * dy) / lenSq).coerceIn(0.0, 1.0)

            val px = ax + t * dx
            val py = ay + t * dy
            val dist = sqrt(px * px + py * py)
            if (dist < bestDist) {
                bestDist = dist
                bestSeg = i
                bestT = t
                bestPoint = GeoCoordinate(
                    lat = a.lat + t * (b.lat - a.lat),
                    lon = a.lon + t * (b.lon - a.lon),
                )
            }
        }
        return SnapResult(bestSeg, bestPoint, bestDist, bestT)
    }

    /**
     * Computes distance along [polyline] from ([fromSeg], [fromPoint]) to vertex index [toVertexIndex].
     */
    fun distanceAlongPolyline(
        polyline: List<GeoCoordinate>,
        fromSeg: Int,
        fromPoint: GeoCoordinate,
        toVertexIndex: Int,
    ): Double {
        if (polyline.size < 2) return 0.0
        val target = toVertexIndex.coerceIn(0, polyline.lastIndex)
        if (target <= fromSeg) {
            return distanceMeters(fromPoint, polyline[target])
        }
        var total = distanceMeters(fromPoint, polyline[fromSeg + 1])
        for (i in (fromSeg + 1) until target) {
            total += distanceMeters(polyline[i], polyline[i + 1])
        }
        return max(0.0, total)
    }

    fun cumulativeDistances(polyline: List<GeoCoordinate>): DoubleArray {
        val out = DoubleArray(polyline.size)
        for (i in 1 until polyline.size) {
            out[i] = out[i - 1] + distanceMeters(polyline[i - 1], polyline[i])
        }
        return out
    }

    fun interpolatePoint(a: GeoCoordinate, b: GeoCoordinate, fraction: Double): GeoCoordinate {
        val f = fraction.coerceIn(0.0, 1.0)
        return GeoCoordinate(
            lat = a.lat + (b.lat - a.lat) * f,
            lon = a.lon + (b.lon - a.lon) * f,
        )
    }

    fun formatDistance(meters: Double): String {
        val m = max(0.0, meters)
        return when {
            m < 10.0 -> "${m.roundToInt()}m"
            m < 100.0 -> "${((m / 5.0).roundToInt() * 5)}m"
            m < 1000.0 -> "${((m / 10.0).roundToInt() * 10)}m"
            m < 10_000.0 -> String.format(Locale.US, "%.1fkm", m / 1000.0)
            else -> "${(m / 1000.0).roundToInt()}km"
        }
    }

    fun formatDuration(seconds: Double): String {
        val totalMinutes = max(1, (seconds / 60.0).roundToInt())
        val hours = totalMinutes / 60
        val mins = totalMinutes % 60
        return when {
            seconds < 45 -> "<1 mnt"
            hours == 0 -> "$mins mnt"
            mins == 0 -> "$hours j"
            else -> "$hours j $mins mnt"
        }
    }

    fun formatClockHm(epochMillis: Long): String {
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = epochMillis
        val h = cal.get(java.util.Calendar.HOUR_OF_DAY)
        val m = cal.get(java.util.Calendar.MINUTE)
        return String.format(Locale.US, "%02d:%02d", h, m)
    }

    fun truncateSmart(text: String, maxChars: Int): String {
        val cleaned = text.trim().replace(Regex("\\s+"), " ")
        if (cleaned.length <= maxChars) return cleaned
        return cleaned.take(max(1, maxChars - 1)).trimEnd() + "…"
    }
}
