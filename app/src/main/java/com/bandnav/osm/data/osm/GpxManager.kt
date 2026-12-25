package com.bandnav.osm.data.osm

import com.bandnav.osm.data.model.GeoCoordinate
import com.bandnav.osm.data.model.ManeuverType
import com.bandnav.osm.data.model.NamedPlace
import com.bandnav.osm.data.model.NavRoute
import com.bandnav.osm.data.model.RouteStep
import com.bandnav.osm.data.model.TravelProfile
import com.bandnav.osm.nav.GeoMath
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.math.abs

/**
 * Pure-Kotlin GPX importer/exporter so users can import touring/cycling tracks
 * and export recorded trips without extra XML library dependencies.
 */
object GpxManager {
    fun importGpx(gpxText: String, routeName: String = "Rute GPX", profile: TravelProfile = TravelProfile.MOTORBIKE): NavRoute? {
        val pointRegex = Regex("""<(?:trkpt|rtept|wpt)[^>]*lat=["'](-?\d+(?:\.\d+)?)["'][^>]*lon=["'](-?\d+(?:\.\d+)?)["']""", RegexOption.IGNORE_CASE)
        val reversedRegex = Regex("""<(?:trkpt|rtept|wpt)[^>]*lon=["'](-?\d+(?:\.\d+)?)["'][^>]*lat=["'](-?\d+(?:\.\d+)?)["']""", RegexOption.IGNORE_CASE)

        val coords = mutableListOf<GeoCoordinate>()
        for (m in pointRegex.findAll(gpxText)) {
            val lat = m.groupValues[1].toDoubleOrNull() ?: continue
            val lon = m.groupValues[2].toDoubleOrNull() ?: continue
            coords.add(GeoCoordinate(lat, lon))
        }
        if (coords.isEmpty()) {
            for (m in reversedRegex.findAll(gpxText)) {
                val lon = m.groupValues[1].toDoubleOrNull() ?: continue
                val lat = m.groupValues[2].toDoubleOrNull() ?: continue
                coords.add(GeoCoordinate(lat, lon))
            }
        }
        if (coords.size < 2) return null

        val extractedName = Regex("""<name[^>]*>(.*?)</name>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(gpxText)?.groupValues?.get(1)?.trim()
            ?.replace(Regex("""<!\[CDATA\[(.*?)]]>"""), "$1")
            ?.ifBlank { null } ?: routeName

        // Downsample very dense tracks (> 800 pts) slightly while keeping endpoints
        val simplified = if (coords.size > 800) {
            val stride = (coords.size / 600).coerceAtLeast(2)
            coords.filterIndexed { index, _ -> index == 0 || index == coords.lastIndex || index % stride == 0 }
        } else {
            coords
        }

        val steps = generateTurnStepsFromTrack(simplified, profile)
        val cumDist = GeoMath.cumulativeDistances(simplified)
        val totalDist = cumDist.lastOrNull() ?: 0.0
        val totalDur = (totalDist / 1000.0) / profile.avgSpeedKmh * 3600.0

        val startWp = NamedPlace("gpx_start", "Mulai GPX", extractedName, simplified.first().lat, simplified.first().lon)
        val endWp = NamedPlace("gpx_end", "Akhir GPX", extractedName, simplified.last().lat, simplified.last().lon)

        return NavRoute(
            id = UUID.randomUUID().toString(),
            summaryLabel = extractedName,
            provider = "GPX Track",
            profile = profile,
            totalDistanceMeters = totalDist,
            totalDurationSeconds = totalDur,
            hasToll = false,
            hasHighway = false,
            hasFerry = false,
            geometry = simplified,
            steps = steps,
            waypoints = listOf(startWp, endWp),
        )
    }

    private fun generateTurnStepsFromTrack(coords: List<GeoCoordinate>, profile: TravelProfile): List<RouteStep> {
        val steps = mutableListOf<RouteStep>()
        val cum = GeoMath.cumulativeDistances(coords)
        val keyIndices = mutableListOf(0)

        var lastBearing = GeoMath.bearingDegrees(coords[0], coords[1])
        var lastAddedIdx = 0

        for (i in 1 until coords.lastIndex) {
            val distSinceLast = cum[i] - cum[lastAddedIdx]
            if (distSinceLast < 60.0) continue
            val nextBearing = GeoMath.bearingDegrees(coords[i], coords[i + 1])
            val turnAngle = normalizeAngle(nextBearing - lastBearing)
            if (abs(turnAngle) >= 32.0) {
                keyIndices.add(i)
                lastAddedIdx = i
                lastBearing = nextBearing
            }
        }
        keyIndices.add(coords.lastIndex)

        for (k in keyIndices.indices) {
            val idx = keyIndices[k]
            val nextIdx = if (k < keyIndices.lastIndex) keyIndices[k + 1] else coords.lastIndex
            val segDist = (cum[nextIdx] - cum[idx]).coerceAtLeast(0.0)
            val maneuver = when (k) {
                0 -> ManeuverType.DEPART
                keyIndices.lastIndex -> ManeuverType.ARRIVE
                else -> {
                    val prevIdx = keyIndices[k - 1]
                    val bIn = GeoMath.bearingDegrees(coords[prevIdx], coords[idx])
                    val bOut = GeoMath.bearingDegrees(coords[idx], coords[nextIdx])
                    classifyTurnAngle(normalizeAngle(bOut - bIn))
                }
            }
            steps.add(
                RouteStep(
                    index = k,
                    maneuver = maneuver,
                    instruction = if (maneuver == ManeuverType.ARRIVE) "Tiba di akhir GPX" else "${maneuver.actionId} (GPX)",
                    verbalInstruction = if (maneuver == ManeuverType.ARRIVE) "Anda tiba di akhir jalur GPX" else maneuver.actionId,
                    streetName = if (maneuver == ManeuverType.ARRIVE) "Akhir Rute" else "Jalur GPX",
                    distanceMeters = segDist,
                    durationSeconds = (segDist / 1000.0) / profile.avgSpeedKmh * 3600.0,
                    startPoint = coords[idx],
                    beginShapeIndex = idx,
                    endShapeIndex = nextIdx,
                ),
            )
        }
        return steps
    }

    private fun normalizeAngle(angle: Double): Double {
        var a = angle % 360.0
        if (a > 180.0) a -= 360.0
        if (a < -180.0) a += 360.0
        return a
    }

    private fun classifyTurnAngle(deltaDeg: Double): ManeuverType = when {
        deltaDeg < -135.0 -> ManeuverType.UTURN_LEFT
        deltaDeg > 135.0 -> ManeuverType.UTURN_RIGHT
        deltaDeg < -95.0 -> ManeuverType.SHARP_LEFT
        deltaDeg > 95.0 -> ManeuverType.SHARP_RIGHT
        deltaDeg < -45.0 -> ManeuverType.LEFT
        deltaDeg > 45.0 -> ManeuverType.RIGHT
        deltaDeg < -20.0 -> ManeuverType.SLIGHT_LEFT
        deltaDeg > 20.0 -> ManeuverType.SLIGHT_RIGHT
        else -> ManeuverType.STRAIGHT
    }

    fun exportGpx(name: String, track: List<GeoCoordinate>, startedAtMs: Long = System.currentTimeMillis()): String {
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val safeName = name.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        return buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
            appendLine("""<gpx version="1.1" creator="BandNav OSM" xmlns="http://www.topografix.com/GPX/1/1">""")
            appendLine("""  <metadata><name>$safeName</name><time>${iso.format(Date(startedAtMs))}</time></metadata>""")
            appendLine("""  <trk>""")
            appendLine("""    <name>$safeName</name>""")
            appendLine("""    <trkseg>""")
            track.forEachIndexed { idx, pt ->
                val t = iso.format(Date(startedAtMs + idx * 1000L))
                appendLine("""      <trkpt lat="${pt.lat}" lon="${pt.lon}"><time>$t</time></trkpt>""")
            }
            appendLine("""    </trkseg>""")
            appendLine("""  </trk>""")
            appendLine("""</gpx>""")
        }
    }
}
