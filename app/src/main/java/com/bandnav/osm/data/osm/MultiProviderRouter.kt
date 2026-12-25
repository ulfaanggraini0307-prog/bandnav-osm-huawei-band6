package com.bandnav.osm.data.osm

import com.bandnav.osm.data.model.ManeuverType
import com.bandnav.osm.data.model.NamedPlace
import com.bandnav.osm.data.model.NavRoute
import com.bandnav.osm.data.model.RouteOptions
import com.bandnav.osm.data.model.RouteStep
import com.bandnav.osm.data.model.TravelProfile
import com.bandnav.osm.nav.GeoMath
import java.util.UUID

/**
 * Tries Valhalla (best motorcycle + toll-avoidance + Indonesian instructions),
 * falls back to OSRM, and finally offers an offline compass-bearing route if requested.
 */
class MultiProviderRouter(
    private val valhalla: ValhallaClient = ValhallaClient(),
    private val osrm: OsrmClient = OsrmClient(),
) {
    data class RoutingResult(
        val routes: List<NavRoute>,
        val usedFallback: Boolean,
        val warning: String? = null,
    )

    suspend fun findRoutes(
        waypoints: List<NamedPlace>,
        profile: TravelProfile,
        options: RouteOptions,
        allowOfflineCompassFallback: Boolean = true,
    ): RoutingResult {
        var valhallaError: String? = null
        try {
            val routes = valhalla.calculateRoutes(waypoints, profile, options)
            if (routes.isNotEmpty()) {
                return RoutingResult(routes = routes, usedFallback = false)
            }
        } catch (e: Exception) {
            valhallaError = e.message ?: "Valhalla tidak tersedia"
        }

        var osrmError: String? = null
        try {
            val routes = osrm.calculateRoutes(waypoints, profile, options)
            if (routes.isNotEmpty()) {
                return RoutingResult(
                    routes = routes,
                    usedFallback = true,
                    warning = "Memakai cadangan OSRM ($valhallaError)",
                )
            }
        } catch (e: Exception) {
            osrmError = e.message ?: "OSRM tidak tersedia"
        }

        if (allowOfflineCompassFallback && waypoints.size >= 2) {
            return RoutingResult(
                routes = listOf(buildOfflineCompassRoute(waypoints, profile)),
                usedFallback = true,
                warning = "Offline: mode kompas lurus aktif ($osrmError)",
            )
        }

        error("Gagal menghitung rute: $valhallaError / $osrmError")
    }

    fun buildOfflineCompassRoute(waypoints: List<NamedPlace>, profile: TravelProfile): NavRoute {
        val coords = waypoints.map { it.toCoord() }
        val steps = mutableListOf<RouteStep>()
        var totalDist = 0.0
        for (i in 0 until coords.lastIndex) {
            val d = GeoMath.distanceMeters(coords[i], coords[i + 1])
            val bearing = GeoMath.bearingDegrees(coords[i], coords[i + 1])
            val dir = GeoMath.cardinalDirectionId(bearing)
            totalDist += d
            val targetName = waypoints[i + 1].name
            steps.add(
                RouteStep(
                    index = i,
                    maneuver = if (i == 0) ManeuverType.DEPART else ManeuverType.WAYPOINT,
                    instruction = "Menuju $targetName (arah $dir)",
                    verbalInstruction = "Lurus ke arah $dir menuju $targetName",
                    streetName = "$targetName ($dir)",
                    distanceMeters = d,
                    durationSeconds = (d / 1000.0) / profile.avgSpeedKmh * 3600.0,
                    startPoint = coords[i],
                    beginShapeIndex = i,
                    endShapeIndex = i + 1,
                    bearingAfter = bearing,
                ),
            )
        }
        steps.add(
            RouteStep(
                index = steps.size,
                maneuver = ManeuverType.ARRIVE,
                instruction = "Tiba di ${waypoints.last().name}",
                verbalInstruction = "Anda telah tiba di ${waypoints.last().name}",
                streetName = waypoints.last().name,
                distanceMeters = 0.0,
                durationSeconds = 0.0,
                startPoint = coords.last(),
                beginShapeIndex = coords.lastIndex,
                endShapeIndex = coords.lastIndex,
            ),
        )
        val totalDur = (totalDist / 1000.0) / profile.avgSpeedKmh * 3600.0
        return NavRoute(
            id = UUID.randomUUID().toString(),
            summaryLabel = "Kompas Offline",
            provider = "Offline Kompas",
            profile = profile,
            totalDistanceMeters = totalDist,
            totalDurationSeconds = totalDur,
            hasToll = false,
            hasHighway = false,
            hasFerry = false,
            geometry = coords,
            steps = steps,
            waypoints = waypoints,
        )
    }
}
