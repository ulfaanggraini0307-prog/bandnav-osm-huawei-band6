package com.bandnav.osm

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.bandnav.osm.data.model.AlertKind
import com.bandnav.osm.data.model.GeoCoordinate
import com.bandnav.osm.data.model.NamedPlace
import com.bandnav.osm.data.model.NavRoute
import com.bandnav.osm.data.model.PoiCategory
import com.bandnav.osm.data.model.PoiItem
import com.bandnav.osm.data.model.RouteOptions
import com.bandnav.osm.data.model.TravelProfile
import com.bandnav.osm.data.model.TripRecord
import com.bandnav.osm.data.osm.GpxManager
import com.bandnav.osm.data.osm.TileSources
import com.bandnav.osm.nav.Band6Formatter
import com.bandnav.osm.nav.Band6NotificationSender
import com.bandnav.osm.nav.NavigationController
import com.bandnav.osm.nav.NavigationService
import com.bandnav.osm.nav.VoiceGuidanceManager
import com.bandnav.osm.ui.Band6Screen
import com.bandnav.osm.ui.HudScreen
import com.bandnav.osm.ui.MapScreen
import com.bandnav.osm.ui.RoutesScreen
import com.bandnav.osm.ui.theme.BandNavTheme
import com.bandnav.osm.ui.theme.Emerald
import com.bandnav.osm.ui.theme.SurfaceDark
import com.bandnav.osm.ui.theme.TextMuted
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.osmdroid.views.MapView
import java.io.File
import java.util.UUID

class MainActivity : ComponentActivity() {
    private var incomingSharedCoord by mutableStateOf<GeoCoordinate?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        extractIncomingLocation(intent)
        setContent {
            BandNavTheme {
                BandNavRoot(
                    app = application as BandNavApp,
                    incomingCoord = incomingSharedCoord,
                    onConsumeIncomingCoord = { incomingSharedCoord = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        extractIncomingLocation(intent)
    }

    private fun extractIncomingLocation(intent: Intent?) {
        val app = application as BandNavApp
        val rawText = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        } ?: return
        app.geocoder.parseDirectCoordinates(rawText)?.let {
            incomingSharedCoord = it
        }
    }
}

private enum class AppTab(val label: String) {
    MAP("Peta"),
    ROUTES("Rute"),
    BAND6("Band 6"),
    HUD("HUD"),
}

@SuppressLint("MissingPermission")
@Composable
private fun BandNavRoot(
    app: BandNavApp,
    incomingCoord: GeoCoordinate?,
    onConsumeIncomingCoord: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bandSettings by app.bandSettings.collectAsState()
    val mapLayer by app.mapLayer.collectAsState()
    val navState by NavigationController.navState.collectAsState()

    val directNotifier = remember { Band6NotificationSender(context) }
    val previewVoice = remember { VoiceGuidanceManager(context) }
    DisposableEffect(Unit) {
        onDispose { previewVoice.shutdown() }
    }

    var currentTab by remember { mutableStateOf(AppTab.MAP) }
    // Default center: Jakarta (Monas) until real GPS lock arrives
    var currentUserCoord by remember { mutableStateOf(GeoCoordinate(-6.1754, 106.8272)) }

    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<NamedPlace>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var searchJob by remember { mutableStateOf<Job?>(null) }

    var waypoints by remember { mutableStateOf<List<NamedPlace>>(emptyList()) }
    var routes by remember { mutableStateOf<List<NavRoute>>(emptyList()) }
    var selectedRouteIndex by remember { mutableIntStateOf(0) }
    var profile by remember { mutableStateOf(TravelProfile.MOTORBIKE) }
    var routeOptions by remember { mutableStateOf(RouteOptions()) }
    var isRouting by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    var activePoiCategory by remember { mutableStateOf<PoiCategory?>(null) }
    var pois by remember { mutableStateOf<List<PoiItem>>(emptyList()) }

    var savedPlaces by remember { mutableStateOf(app.preferences.loadSavedPlaces()) }
    var recentSearches by remember { mutableStateOf(app.preferences.loadRecentSearches()) }
    var trips by remember { mutableStateOf(app.preferences.loadTrips()) }

    fun refreshLastLocation() {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine) return
        val lm = context.getSystemService(LocationManager::class.java) ?: return
        val loc = runCatching {
            lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        }.getOrNull()
        if (loc != null) {
            currentUserCoord = GeoCoordinate(loc.latitude, loc.longitude)
        }
    }

    fun calculateRoute(newWaypoints: List<NamedPlace> = waypoints, newProfile: TravelProfile = profile, newOptions: RouteOptions = routeOptions) {
        if (newWaypoints.size < 2) return
        waypoints = newWaypoints
        scope.launch {
            isRouting = true
            statusMessage = null
            try {
                val res = app.router.findRoutes(newWaypoints, newProfile, newOptions)
                routes = res.routes
                selectedRouteIndex = 0
                if (res.warning != null) statusMessage = res.warning
            } catch (e: Exception) {
                statusMessage = e.message ?: "Gagal menghitung rute"
            } finally {
                isRouting = false
            }
        }
    }

    fun setDestination(dest: NamedPlace) {
        val origin = NamedPlace("origin", "Lokasi Saya", "GPS", currentUserCoord.lat, currentUserCoord.lon)
        app.preferences.addRecentSearch(dest)
        recentSearches = app.preferences.loadRecentSearches()
        searchResults = emptyList()
        searchQuery = dest.name
        calculateRoute(listOf(origin, dest))
    }

    // Request runtime location & notification permissions cleanly
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { refreshLastLocation() }

    LaunchedEffect(Unit) {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = perms.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            refreshLastLocation()
        }
    }

    // Handle geo: / shared Google Maps links
    LaunchedEffect(incomingCoord) {
        val c = incomingCoord ?: return@LaunchedEffect
        val place = app.geocoder.reverseGeocode(c)
        setDestination(place)
        currentTab = AppTab.MAP
        onConsumeIncomingCoord()
    }

    // Keep screen on during HUD mode
    DisposableEffect(currentTab, bandSettings.keepScreenOnHud) {
        val activity = context as? ComponentActivity
        if (currentTab == AppTab.HUD && bandSettings.keepScreenOnHud) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose { }
    }

    // GPX file importer
    val gpxPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                val imported = GpxManager.importGpx(text, profile = profile)
                if (imported != null) {
                    routes = listOf(imported)
                    selectedRouteIndex = 0
                    waypoints = imported.waypoints
                    statusMessage = "GPX dimuat: ${imported.summaryLabel} (${com.bandnav.osm.nav.GeoMath.formatDistance(imported.totalDistanceMeters)})"
                    currentTab = AppTab.MAP
                } else {
                    statusMessage = "File GPX tidak valid atau titik kurang dari 2."
                }
            }.onFailure {
                statusMessage = "Gagal membaca GPX: ${it.message}"
            }
        }
    }

    fun shareTripGpx(trip: TripRecord) {
        val path = trip.gpxFilePath ?: return
        val file = File(path)
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/gpx+xml"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Track GPX: ${trip.title}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Bagikan File GPX"))
    }

    // Refresh trip history whenever navigation ends
    LaunchedEffect(navState.isNavigating, navState.hasArrived) {
        trips = app.preferences.loadTrips()
    }

    Scaffold(
        containerColor = SurfaceDark,
        bottomBar = {
            NavigationBar(containerColor = SurfaceDark) {
                AppTab.entries.forEach { tab ->
                    val icon = when (tab) {
                        AppTab.MAP -> Icons.Rounded.Map
                        AppTab.ROUTES -> Icons.Rounded.AltRoute
                        AppTab.BAND6 -> Icons.Rounded.Watch
                        AppTab.HUD -> Icons.Rounded.Speed
                    }
                    NavigationBarItem(
                        selected = currentTab == tab,
                        onClick = { currentTab = tab },
                        icon = { Icon(icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color(0xFF04140F),
                            selectedTextColor = Emerald,
                            indicatorColor = Emerald,
                            unselectedIconColor = TextMuted,
                            unselectedTextColor = TextMuted,
                        ),
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (currentTab) {
                AppTab.MAP -> MapScreen(
                    mapLayer = mapLayer,
                    onChangeLayer = { app.updateMapLayer(it) },
                    searchQuery = searchQuery,
                    onSearchQueryChange = { q ->
                        searchQuery = q
                        searchJob?.cancel()
                        if (q.trim().length >= 3) {
                            searchJob = scope.launch {
                                delay(380)
                                isSearching = true
                                searchResults = app.geocoder.search(q, currentUserCoord)
                                isSearching = false
                            }
                        } else {
                            searchResults = emptyList()
                        }
                    },
                    onSubmitSearch = {
                        searchJob?.cancel()
                        scope.launch {
                            isSearching = true
                            val found = app.geocoder.search(searchQuery, currentUserCoord)
                            isSearching = false
                            if (found.size == 1) setDestination(found[0]) else searchResults = found
                        }
                    },
                    searchResults = searchResults,
                    isSearching = isSearching,
                    onSelectSearchResult = { setDestination(it) },
                    onClearSearch = {
                        searchQuery = ""
                        searchResults = emptyList()
                    },
                    onMapLongPress = { coord ->
                        scope.launch {
                            val place = app.geocoder.reverseGeocode(coord)
                            if (waypoints.size >= 2) {
                                // Append as intermediate waypoint stop or start new route
                                setDestination(place)
                                statusMessage = "Tujuan diubah ke: ${place.name}"
                            } else {
                                setDestination(place)
                            }
                        }
                    },
                    currentUserCoord = currentUserCoord,
                    waypoints = waypoints,
                    routes = routes,
                    selectedRouteIndex = selectedRouteIndex,
                    onSelectRouteIndex = { selectedRouteIndex = it },
                    profile = profile,
                    onSelectProfile = {
                        profile = it
                        if (waypoints.size >= 2) calculateRoute(waypoints, it, routeOptions)
                    },
                    routeOptions = routeOptions,
                    onUpdateRouteOptions = {
                        routeOptions = it
                        if (waypoints.size >= 2) calculateRoute(waypoints, profile, it)
                    },
                    isRouting = isRouting,
                    statusMessage = statusMessage,
                    onDismissStatus = { statusMessage = null },
                    activePoiCategory = activePoiCategory,
                    pois = pois,
                    onTogglePoiCategory = { cat ->
                        if (activePoiCategory == cat) {
                            activePoiCategory = null
                            pois = emptyList()
                        } else {
                            activePoiCategory = cat
                            scope.launch {
                                statusMessage = "Mencari ${cat.label} terdekat di OSM..."
                                val found = app.overpassClient.fetchNearbyPois(
                                    navState.currentCoord ?: currentUserCoord,
                                    cat,
                                )
                                pois = found
                                statusMessage = if (found.isEmpty()) "Tidak ada ${cat.label} di sekitar." else "${found.size} ${cat.label} ditemukan. Ketuk pin untuk navigasi."
                            }
                        }
                    },
                    onRouteToPoi = { poi ->
                        val dest = NamedPlace(poi.id, poi.name, poi.address.ifBlank { poi.category.label }, poi.coord.lat, poi.coord.lon, poi.category.id)
                        setDestination(dest)
                    },
                    onSaveDestination = { place ->
                        app.preferences.savePlace(place.copy(id = UUID.randomUUID().toString()))
                        savedPlaces = app.preferences.loadSavedPlaces()
                        statusMessage = "'${place.name}' disimpan ke Favorit."
                    },
                    onStartNavigation = { route ->
                        NavigationService.startNavigation(context, route, simulate = false)
                    },
                    onStartSimulation = { route ->
                        NavigationService.startNavigation(context, route, simulate = true)
                        currentTab = AppTab.HUD
                    },
                    onStopNavigation = { NavigationService.stopNavigation(context) },
                    onOpenHud = { currentTab = AppTab.HUD },
                    onOpenBand6Tab = { currentTab = AppTab.BAND6 },
                    onCacheOfflineTiles = { mapView ->
                        val activeRoute = routes.getOrNull(selectedRouteIndex) ?: navState.activeRoute
                        val box = if (activeRoute != null) {
                            TileSources.boundingBoxForRoute(activeRoute.geometry)
                        } else {
                            mapView.boundingBox
                        }
                        if (box != null) {
                            statusMessage = "Mengunduh tile peta offline..."
                            scope.launch {
                                TileSources.cacheRouteTiles(mapView, box) { count, errors ->
                                    statusMessage = if (errors == 0) {
                                        "Area offline tersimpan (~$count tile)."
                                    } else {
                                        "Selesai offline (~$count tile, $errors gagal)."
                                    }
                                }
                            }
                        }
                    },
                    navState = navState,
                    onRecenterRequest = { refreshLastLocation() },
                )

                AppTab.ROUTES -> RoutesScreen(
                    waypoints = waypoints,
                    activeRoute = routes.getOrNull(selectedRouteIndex) ?: navState.activeRoute,
                    savedPlaces = savedPlaces,
                    recentSearches = recentSearches,
                    trips = trips,
                    onSwapWaypoints = {
                        if (waypoints.size >= 2) {
                            calculateRoute(waypoints.reversed())
                        }
                    },
                    onRemoveWaypoint = { idx ->
                        val updated = waypoints.toMutableList().also { it.removeAt(idx) }
                        waypoints = updated
                        if (updated.size >= 2) calculateRoute(updated) else routes = emptyList()
                    },
                    onSelectSavedPlace = { place ->
                        setDestination(place)
                        currentTab = AppTab.MAP
                    },
                    onDeleteSavedPlace = { id ->
                        app.preferences.deleteSavedPlace(id)
                        savedPlaces = app.preferences.loadSavedPlaces()
                    },
                    onImportGpxClick = { gpxPicker.launch(arrayOf("*/*")) },
                    onShareTripGpx = { shareTripGpx(it) },
                    onClearRoute = {
                        waypoints = emptyList()
                        routes = emptyList()
                        selectedRouteIndex = 0
                    },
                )

                AppTab.BAND6 -> Band6Screen(
                    settings = bandSettings,
                    navState = navState,
                    onUpdateSettings = { app.updateBandSettings(it) },
                    onSendTestNotification = {
                        val payload = Band6Formatter.formatNavigationAlert(
                            state = navState,
                            settings = bandSettings,
                            alertKind = AlertKind.TEST,
                        )
                        directNotifier.pushToBand6(payload, bandSettings.repostCancelDelayMs, forceRepost = true)
                        NavigationController.recordTestPayload(payload)
                    },
                    onTestVoice = {
                        previewVoice.applyLocale(bandSettings.useIndonesianVoice)
                        val msg = if (bandSettings.useIndonesianVoice) {
                            "Dalam seratus dua puluh meter, belok kanan ke Jalan Jenderal Sudirman."
                        } else {
                            "In one hundred twenty meters, turn right onto Jalan Jenderal Sudirman."
                        }
                        previewVoice.speak(msg, flush = true)
                    },
                )

                AppTab.HUD -> HudScreen(
                    navState = navState,
                    voiceEnabled = bandSettings.voiceGuidanceEnabled,
                    onToggleVoice = { app.updateBandSettings { it.copy(voiceGuidanceEnabled = !it.voiceGuidanceEnabled) } },
                    onTogglePause = { NavigationController.togglePause() },
                    onSetSimSpeed = { NavigationController.setSimulationSpeed(it) },
                    onStopNavigation = { NavigationService.stopNavigation(context) },
                )
            }
        }
    }
}

