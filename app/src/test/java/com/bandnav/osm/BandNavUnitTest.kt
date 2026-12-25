package com.bandnav.osm

import com.bandnav.osm.data.model.AlertKind
import com.bandnav.osm.data.model.BandDeliveryMode
import com.bandnav.osm.data.model.BandSettings
import com.bandnav.osm.data.model.BandTemplateMode
import com.bandnav.osm.data.model.GeoCoordinate
import com.bandnav.osm.data.model.ManeuverType
import com.bandnav.osm.data.model.NamedPlace
import com.bandnav.osm.data.model.NavRoute
import com.bandnav.osm.data.model.NavUiState
import com.bandnav.osm.data.model.RouteStep
import com.bandnav.osm.data.model.SpeedCamera
import com.bandnav.osm.data.model.TravelProfile
import com.bandnav.osm.data.osm.GeocoderClient
import com.bandnav.osm.data.osm.GpxManager
import com.bandnav.osm.data.osm.PolylineDecoder
import com.bandnav.osm.nav.Band6Formatter
import com.bandnav.osm.nav.GeoMath
import com.bandnav.osm.nav.NavigationEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BandNavUnitTest {

    @Test
    fun polyline5_decodesStandardExample() {
        val coords = PolylineDecoder.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@", precision = 5)
        assertEquals(3, coords.size)
        assertEquals(38.5, coords[0].lat, 1e-4)
        assertEquals(-120.2, coords[0].lon, 1e-4)
        assertEquals(43.252, coords[2].lat, 1e-4)
        assertEquals(-126.453, coords[2].lon, 1e-4)
    }

    @Test
    fun geoMath_distanceBearingAndSnapWork() {
        val monas = GeoCoordinate(-6.1754, 106.8272)
        val hi = GeoCoordinate(-6.1944, 106.8229)
        val dist = GeoMath.distanceMeters(monas, hi)
        assertTrue("Expected ~2160m, got $dist", dist in 2050.0..2280.0)

        val bearing = GeoMath.bearingDegrees(monas, hi)
        assertEquals("Selatan", GeoMath.cardinalDirectionId(bearing))

        val mid = GeoMath.interpolatePoint(monas, hi, 0.5)
        val snap = GeoMath.snapToPolyline(mid, listOf(monas, hi))
        assertTrue("Snap error should be near 0, got ${snap.distanceFromPolylineMeters}", snap.distanceFromPolylineMeters < 2.0)

        assertEquals("45m", GeoMath.formatDistance(44.2))
        assertEquals("1.5km", GeoMath.formatDistance(1520.0))
    }

    @Test
    fun band6Formatter_asciiSafeAndCustomTemplatesWork() {
        val step = RouteStep(
            index = 1,
            maneuver = ManeuverType.LEFT,
            instruction = "Belok kiri ke Jl. Thamrin",
            verbalInstruction = "Belok kiri ke Jalan Thamrin",
            streetName = "Jl. Thamrin",
            distanceMeters = 120.0,
            durationSeconds = 20.0,
            startPoint = GeoCoordinate(-6.18, 106.82),
            beginShapeIndex = 0,
            endShapeIndex = 1,
        )
        val state = NavUiState(
            isNavigating = true,
            currentStep = step,
            distanceToTurnMeters = 120.0,
            remainingDistanceMeters = 2400.0,
            speedKmh = 40f,
            bearingDeg = 180f,
            etaMillis = 1_700_000_000_000L,
        )

        val asciiPayload = Band6Formatter.formatNavigationAlert(
            state,
            BandSettings(templateMode = BandTemplateMode.ASCII_BOLD),
            AlertKind.TURN_APPROACH,
        )
        assertTrue(asciiPayload.title.contains("[KIRI]"))
        assertTrue(asciiPayload.title.all { it.code < 128 || it == '…' || it == '•' })

        val customPayload = Band6Formatter.formatNavigationAlert(
            state,
            BandSettings(
                templateMode = BandTemplateMode.CUSTOM,
                customTitleTemplate = "{action} {dist}",
                customBodyTemplate = "{street} ({speed} km/j) {bearing}",
            ),
            AlertKind.TURN_APPROACH,
        )
        assertEquals("KIRI 120m", customPayload.title)
        assertTrue(customPayload.body.contains("Jl. Thamrin (40 km/j) S"))

        val ext = Band6Formatter.formatExternalNavBridge(
            "GMaps",
            "200 m",
            "Belok kanan ke Jl. Sudirman",
            BandSettings(templateMode = BandTemplateMode.ASCII_BOLD),
        )
        assertTrue(ext.title.startsWith("[KANAN]"))

        val call = Band6Formatter.formatIncomingCallBridge("WhatsApp", "Budi")
        assertEquals("[PANGGILAN] WhatsApp", call.title)
        assertEquals("Budi", call.body)
    }

    @Test
    fun navigationEngine_handlesCheckpointsOffRouteCameraAndArrival() {
        val geom = listOf(
            GeoCoordinate(-6.1700, 106.8200),
            GeoCoordinate(-6.1750, 106.8200), // ~556m south
            GeoCoordinate(-6.1750, 106.8240), // ~443m east
        )
        val steps = listOf(
            RouteStep(0, ManeuverType.DEPART, "Mulai", "Mulai", "Jl. A", 556.0, 60.0, geom[0], 0, 1),
            RouteStep(1, ManeuverType.LEFT, "Belok kiri ke Jl. B", "Belok kiri ke Jalan B", "Jl. B", 443.0, 50.0, geom[1], 1, 2),
            RouteStep(2, ManeuverType.ARRIVE, "Tiba", "Tiba", "Tujuan", 0.0, 0.0, geom[2], 2, 2),
        )
        val route = NavRoute(
            id = "r1",
            summaryLabel = "Test",
            provider = "Test",
            profile = TravelProfile.MOTORBIKE,
            totalDistanceMeters = 999.0,
            totalDurationSeconds = 110.0,
            hasToll = false,
            hasHighway = false,
            hasFerry = false,
            geometry = geom,
            steps = steps,
            waypoints = listOf(
                NamedPlace("a", "Start", "", geom[0].lat, geom[0].lon),
                NamedPlace("b", "Finish", "", geom[2].lat, geom[2].lon),
            ),
        )

        val settings = BandSettings(
            deliveryMode = BandDeliveryMode.SMART_CHECKPOINTS,
            offRouteThresholdMeters = 35,
            autoReroute = true,
            cameraAlertEnabled = true,
            cameraAlertRadiusMeters = 200,
        )
        val engine = NavigationEngine()
        val start = engine.start(route, settings, isSimulating = false, nowMs = 1000L)
        assertNotNull(start.bandAlert)
        assertEquals(AlertKind.NAV_START, start.bandAlert?.alertKind)

        engine.setSafetyData(
            cameras = listOf(SpeedCamera("cam1", GeoCoordinate(-6.1730, 106.8200), 50, "Kamera")),
            limits = emptyList(),
        )

        // Trigger speed camera near -6.1730, 106.8200
        val camTick = engine.onLocationUpdate(GeoCoordinate(-6.1725, 106.8200), 10f, 180f, 5f, settings, false, nowMs = 2000L)
        assertEquals(AlertKind.SPEED_CAMERA, camTick.bandAlert?.alertKind)

        // Simulate 3 off-route fixes -> should trigger auto-reroute
        val offCoord = GeoCoordinate(-6.1725, 106.8230)
        engine.onLocationUpdate(offCoord, 10f, 180f, 5f, settings, false, nowMs = 20_000L)
        engine.onLocationUpdate(offCoord, 10f, 180f, 5f, settings, false, nowMs = 21_000L)
        val rTick = engine.onLocationUpdate(offCoord, 10f, 180f, 5f, settings, false, nowMs = 22_000L)
        assertTrue(rTick.state.isOffRoute)
        assertTrue(rTick.shouldReroute)

        // Arrive at destination
        val arriveTick = engine.onLocationUpdate(geom[2], 2f, 90f, 5f, settings, false, nowMs = 30_000L)
        assertTrue(arriveTick.justArrived)
        assertEquals(AlertKind.ARRIVED, arriveTick.bandAlert?.alertKind)
        assertFalse(arriveTick.state.isNavigating)
    }

    @Test
    fun gpxManager_roundTripPreservesRoute() {
        val track = listOf(
            GeoCoordinate(-6.2000, 106.8000),
            GeoCoordinate(-6.2020, 106.8000),
            GeoCoordinate(-6.2020, 106.8030),
            GeoCoordinate(-6.2020, 106.8060),
        )
        val gpx = GpxManager.exportGpx("Touring Jakarta", track, 1_700_000_000_000L)
        val imported = GpxManager.importGpx(gpx)
        assertNotNull(imported)
        assertEquals("Touring Jakarta", imported!!.summaryLabel)
        assertEquals(4, imported.geometry.size)
        assertTrue(imported.steps.size >= 2)
    }

    @Test
    fun geocoder_extractsCoordinatesFromUrlsAndRawText() {
        val g = GeocoderClient()
        val c1 = g.parseDirectCoordinates("-6.1754, 106.8272")
        assertNotNull(c1)
        assertEquals(-6.1754, c1!!.lat, 1e-5)

        val c2 = g.parseDirectCoordinates("https://www.google.com/maps/@-6.9175,107.6191,15z")
        assertNotNull(c2)
        assertEquals(-6.9175, c2!!.lat, 1e-5)

        val c3 = g.parseDirectCoordinates("geo:-7.7956,110.3695?q=Jogja")
        assertNotNull(c3)
        assertEquals(110.3695, c3!!.lon, 1e-5)
    }
}
