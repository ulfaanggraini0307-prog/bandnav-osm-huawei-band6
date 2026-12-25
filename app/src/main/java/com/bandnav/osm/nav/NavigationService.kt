package com.bandnav.osm.nav

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import com.bandnav.osm.BandNavApp
import com.bandnav.osm.data.model.GeoCoordinate
import com.bandnav.osm.data.model.NamedPlace
import com.bandnav.osm.data.model.NavRoute
import com.bandnav.osm.data.model.RouteOptions
import com.bandnav.osm.data.model.TripRecord
import com.bandnav.osm.data.osm.GpxManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

class NavigationService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var locationManager: LocationManager
    private lateinit var notifier: Band6NotificationSender
    private lateinit var voice: VoiceGuidanceManager
    private var wakeLock: PowerManager.WakeLock? = null
    private var simJob: Job? = null
    private var rerouteJob: Job? = null
    private var isLocationRegistered = false

    private val locationListener = LocationListener { loc ->
        handleRealLocation(loc)
    }

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        notifier = Band6NotificationSender(this)
        voice = VoiceGuidanceManager(this)
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BandNavOSM::NavWakeLock").apply {
            setReferenceCounted(false)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_GPS -> {
                val route = NavigationController.pendingRoute ?: return stopSafely()
                startForegroundSafe("BandNav OSM Aktif", "Menunggu sinyal GPS...")
                acquireWakeLock()
                beginSession(route, simulate = false)
            }

            ACTION_START_SIM -> {
                val route = NavigationController.pendingRoute ?: return stopSafely()
                startForegroundSafe("Simulasi BandNav OSM", "Menjalankan demo rute...")
                acquireWakeLock()
                beginSession(route, simulate = true)
            }

            ACTION_STOP -> {
                saveTripIfMeaningful()
                stopSafely()
            }

            ACTION_TEST_BAND -> {
                val app = application as BandNavApp
                val settings = app.bandSettings.value
                val payload = Band6Formatter.formatNavigationAlert(
                    state = NavigationController.navState.value,
                    settings = settings,
                    alertKind = com.bandnav.osm.data.model.AlertKind.TEST,
                )
                notifier.pushToBand6(payload, settings.repostCancelDelayMs, forceRepost = true)
                NavigationController.recordTestPayload(payload)
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundSafe(title: String, body: String) {
        val notification = notifier.buildForegroundNotification(title, body)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                Band6NotificationSender.FG_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            )
        } else {
            startForeground(Band6NotificationSender.FG_NOTIFICATION_ID, notification)
        }
    }

    private fun beginSession(route: NavRoute, simulate: Boolean) {
        val app = application as BandNavApp
        val settings = app.bandSettings.value
        voice.applyLocale(settings.useIndonesianVoice)

        val engine = NavigationController.engine
        val startOut = engine.start(route, settings, isSimulating = simulate)
        NavigationController.updateState(startOut.state)

        // Fetch speed cameras & maxspeed corridor data asynchronously
        serviceScope.launch(Dispatchers.IO) {
            val safety = app.overpassClient.fetchRouteSafetyData(route.geometry)
            engine.setSafetyData(safety.cameras, safety.speedLimits)
        }

        startOut.bandAlert?.let {
            notifier.pushToBand6(it, settings.repostCancelDelayMs, forceRepost = true)
        }
        startOut.voicePrompt?.let { voice.speak(it, flush = true) }

        simJob?.cancel()
        unregisterLocationUpdates()
        if (simulate) {
            runSimulation(route)
        } else {
            registerLocationUpdates()
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerLocationUpdates() {
        try {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    1000L,
                    2f,
                    locationListener,
                    Looper.getMainLooper(),
                )
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    3000L,
                    5f,
                    locationListener,
                    Looper.getMainLooper(),
                )
            }
            isLocationRegistered = true
        } catch (_: SecurityException) {
            notifier.updateForegroundNotification("Izin Lokasi Diperlukan", "Aktifkan izin GPS untuk navigasi.")
        }
    }

    private fun unregisterLocationUpdates() {
        if (isLocationRegistered) {
            try {
                locationManager.removeUpdates(locationListener)
            } catch (_: Exception) {
            }
            isLocationRegistered = false
        }
    }

    private fun handleRealLocation(loc: Location) {
        val app = application as BandNavApp
        val settings = app.bandSettings.value
        val out = NavigationController.engine.onLocationUpdate(
            coord = GeoCoordinate(loc.latitude, loc.longitude),
            speedMps = if (loc.hasSpeed()) loc.speed else 0f,
            bearingDeg = if (loc.hasBearing()) loc.bearing else 0f,
            accuracyMeters = if (loc.hasAccuracy()) loc.accuracy else 15f,
            settings = settings,
            isSimulating = false,
        )
        processTickOutput(out, settings)
    }

    private fun runSimulation(route: NavRoute) {
        val geom = route.geometry
        if (geom.size < 2) return
        val cum = GeoMath.cumulativeDistances(geom)
        val total = cum.last()
        var distCursor = 0.0

        simJob = serviceScope.launch {
            while (isActive && distCursor <= total) {
                val ui = NavigationController.navState.value
                if (!ui.isPaused) {
                    val simFactor = ui.simulationSpeed.coerceIn(1f, 15f)
                    val baseSpeedMps = when (route.profile) {
                        com.bandnav.osm.data.model.TravelProfile.MOTORBIKE -> 11.5f
                        com.bandnav.osm.data.model.TravelProfile.CAR -> 13.5f
                        com.bandnav.osm.data.model.TravelProfile.BICYCLE -> 5.0f
                        com.bandnav.osm.data.model.TravelProfile.FOOT -> 1.6f
                    }
                    distCursor = (distCursor + baseSpeedMps * simFactor).coerceAtMost(total)

                    val segIdx = (0 until cum.lastIndex).firstOrNull { cum[it + 1] >= distCursor } ?: (cum.lastIndex - 1)
                    val segLen = (cum[segIdx + 1] - cum[segIdx]).coerceAtLeast(0.01)
                    val frac = (distCursor - cum[segIdx]) / segLen
                    val pos = GeoMath.interpolatePoint(geom[segIdx], geom[segIdx + 1], frac)
                    val bearing = GeoMath.bearingDegrees(geom[segIdx], geom[segIdx + 1]).toFloat()

                    val settings = (application as BandNavApp).bandSettings.value
                    val out = NavigationController.engine.onLocationUpdate(
                        coord = pos,
                        speedMps = baseSpeedMps,
                        bearingDeg = bearing,
                        accuracyMeters = 3f,
                        settings = settings,
                        isSimulating = true,
                    )
                    processTickOutput(out, settings)
                    if (out.justArrived) break
                }
                delay(1000L)
            }
        }
    }

    private fun processTickOutput(
        out: NavigationEngine.TickOutput,
        settings: com.bandnav.osm.data.model.BandSettings,
    ) {
        NavigationController.updateState(out.state)

        val fgTitle = if (out.state.hasArrived) {
            "Tiba di Tujuan"
        } else {
            "${out.state.currentStep?.shortActionLabel() ?: "NAV"} • ${GeoMath.formatDistance(out.state.distanceToTurnMeters)}"
        }
        val fgBody = "Sisa ${GeoMath.formatDistance(out.state.remainingDistanceMeters)} • ETA ${GeoMath.formatClockHm(out.state.etaMillis)}"
        notifier.updateForegroundNotification(fgTitle, fgBody)

        out.bandAlert?.let { alert ->
            notifier.pushToBand6(alert, settings.repostCancelDelayMs)
        }
        out.voicePrompt?.let { prompt ->
            voice.applyLocale(settings.useIndonesianVoice)
            voice.speak(prompt, flush = out.bandAlert?.alertKind?.urgent == true)
        }
        if (out.shouldReroute) {
            triggerAutoReroute(out.state.currentCoord ?: return, out.state.activeRoute ?: return)
        }
        if (out.justArrived) {
            saveTripIfMeaningful()
        }
    }

    private fun triggerAutoReroute(current: GeoCoordinate, oldRoute: NavRoute) {
        if (rerouteJob?.isActive == true) return
        val dest = oldRoute.waypoints.lastOrNull() ?: return
        val app = application as BandNavApp
        rerouteJob = serviceScope.launch {
            try {
                val origin = NamedPlace("reroute_origin", "Posisi Saat Ini", "", current.lat, current.lon)
                val res = app.router.findRoutes(
                    waypoints = listOf(origin, dest),
                    profile = oldRoute.profile,
                    options = RouteOptions(avoidTolls = !oldRoute.hasToll, requestAlternatives = false),
                    allowOfflineCompassFallback = false,
                )
                val newRoute = res.routes.firstOrNull() ?: return@launch
                val settings = app.bandSettings.value
                val replaced = NavigationController.engine.replaceRouteAfterReroute(newRoute, settings)
                NavigationController.updateState(replaced.state)
                replaced.bandAlert?.let { notifier.pushToBand6(it, settings.repostCancelDelayMs, forceRepost = true) }
                replaced.voicePrompt?.let { voice.speak(it, flush = true) }
            } catch (_: Exception) {
                // keep existing route if reroute request fails
            }
        }
    }

    private fun saveTripIfMeaningful() {
        val state = NavigationController.navState.value
        val route = state.activeRoute ?: return
        if (state.traveledDistanceMeters < 150.0 || state.recordedTrack.size < 3) return
        val title = route.waypoints.lastOrNull()?.name ?: route.summaryLabel
        val gpxContent = GpxManager.exportGpx(title, state.recordedTrack)
        val gpxDir = File(filesDir, "gpx").apply { mkdirs() }
        val file = File(gpxDir, "trip_${System.currentTimeMillis()}.gpx")
        runCatching { file.writeText(gpxContent) }
        val app = application as BandNavApp
        app.preferences.addTrip(
            TripRecord(
                id = UUID.randomUUID().toString(),
                title = title,
                profile = route.profile,
                distanceMeters = state.traveledDistanceMeters,
                durationSeconds = state.elapsedSeconds,
                startedAtMs = System.currentTimeMillis() - state.elapsedSeconds * 1000L,
                gpxFilePath = file.absolutePath,
            ),
        )
    }

    private fun acquireWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(4 * 60 * 60 * 1000L) // up to 4 hours max
            }
        }
    }

    private fun stopSafely(): Int {
        simJob?.cancel()
        rerouteJob?.cancel()
        unregisterLocationUpdates()
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        NavigationController.updateState(NavigationController.engine.stop())
        notifier.clearBandAlert()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        simJob?.cancel()
        rerouteJob?.cancel()
        unregisterLocationUpdates()
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        voice.shutdown()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START_GPS = "com.bandnav.osm.action.START_GPS"
        const val ACTION_START_SIM = "com.bandnav.osm.action.START_SIM"
        const val ACTION_STOP = "com.bandnav.osm.action.STOP"
        const val ACTION_TEST_BAND = "com.bandnav.osm.action.TEST_BAND"

        fun startNavigation(context: Context, route: NavRoute, simulate: Boolean) {
            NavigationController.pendingRoute = route
            val intent = Intent(context, NavigationService::class.java).apply {
                action = if (simulate) ACTION_START_SIM else ACTION_START_GPS
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopNavigation(context: Context) {
            context.startService(Intent(context, NavigationService::class.java).setAction(ACTION_STOP))
        }

        fun sendTestAlert(context: Context) {
            context.startService(Intent(context, NavigationService::class.java).setAction(ACTION_TEST_BAND))
        }
    }
}
