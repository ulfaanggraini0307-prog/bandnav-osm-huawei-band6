package com.bandnav.osm.ui

import android.graphics.Color as AndroidColor
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.bandnav.osm.data.model.GeoCoordinate
import com.bandnav.osm.data.model.NamedPlace
import com.bandnav.osm.data.model.NavRoute
import com.bandnav.osm.data.model.NavUiState
import com.bandnav.osm.data.model.PoiCategory
import com.bandnav.osm.data.model.PoiItem
import com.bandnav.osm.data.model.RouteOptions
import com.bandnav.osm.data.model.TravelProfile
import com.bandnav.osm.data.osm.OsmMapLayer
import com.bandnav.osm.data.osm.TileSources
import com.bandnav.osm.nav.GeoMath
import com.bandnav.osm.ui.components.ManeuverBadge
import com.bandnav.osm.ui.theme.AmberWarn
import com.bandnav.osm.ui.theme.BgDeep
import com.bandnav.osm.ui.theme.BorderSubtle
import com.bandnav.osm.ui.theme.CyanAccent
import com.bandnav.osm.ui.theme.Emerald
import com.bandnav.osm.ui.theme.RedAlert
import com.bandnav.osm.ui.theme.SurfaceCard
import com.bandnav.osm.ui.theme.SurfaceDark
import com.bandnav.osm.ui.theme.TextMuted
import com.bandnav.osm.ui.theme.TextPrimary
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import kotlin.math.roundToInt

@Composable
fun MapScreen(
    mapLayer: OsmMapLayer,
    onChangeLayer: (OsmMapLayer) -> Unit,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    searchResults: List<NamedPlace>,
    isSearching: Boolean,
    onSelectSearchResult: (NamedPlace) -> Unit,
    onClearSearch: () -> Unit,
    onMapLongPress: (GeoCoordinate) -> Unit,
    currentUserCoord: GeoCoordinate,
    waypoints: List<NamedPlace>,
    routes: List<NavRoute>,
    selectedRouteIndex: Int,
    onSelectRouteIndex: (Int) -> Unit,
    profile: TravelProfile,
    onSelectProfile: (TravelProfile) -> Unit,
    routeOptions: RouteOptions,
    onUpdateRouteOptions: (RouteOptions) -> Unit,
    isRouting: Boolean,
    statusMessage: String?,
    onDismissStatus: () -> Unit,
    activePoiCategory: PoiCategory?,
    pois: List<PoiItem>,
    onTogglePoiCategory: (PoiCategory) -> Unit,
    onRouteToPoi: (PoiItem) -> Unit,
    onSaveDestination: (NamedPlace) -> Unit,
    onStartNavigation: (NavRoute) -> Unit,
    onStartSimulation: (NavRoute) -> Unit,
    onStopNavigation: () -> Unit,
    onOpenHud: () -> Unit,
    onOpenBand6Tab: () -> Unit,
    onCacheOfflineTiles: (MapView) -> Unit,
    navState: NavUiState,
    onRecenterRequest: () -> Unit,
) {
    val context = LocalContext.current
    var showLayerSheet by remember { mutableStateOf(false) }
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }
    var followUser by remember { mutableStateOf(true) }

    val selectedRoute = routes.getOrNull(selectedRouteIndex) ?: navState.activeRoute

    DisposableEffect(Unit) {
        onDispose {
            mapViewRef?.onPause()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(BgDeep)) {
        // OpenStreetMap Interactive MapView
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                MapView(ctx).apply {
                    setMultiTouchControls(true)
                    setTileSource(TileSources.forLayer(mapLayer))
                    controller.setZoom(14.5)
                    controller.setCenter(GeoPoint(currentUserCoord.lat, currentUserCoord.lon))
                    isTilesScaledToDpi = true
                    onResume()
                    mapViewRef = this
                }
            },
            update = { map ->
                val expectedSource = TileSources.forLayer(mapLayer)
                if (map.tileProvider.tileSource.name() != expectedSource.name()) {
                    map.setTileSource(expectedSource)
                }

                map.overlays.clear()

                // Map tap / long-press handler
                map.overlays.add(
                    MapEventsOverlay(
                        object : MapEventsReceiver {
                            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean = false
                            override fun longPressHelper(p: GeoPoint?): Boolean {
                                if (p != null) {
                                    onMapLongPress(GeoCoordinate(p.latitude, p.longitude))
                                    return true
                                }
                                return false
                            }
                        },
                    ),
                )

                // Draw alternative routes first
                routes.forEachIndexed { idx, r ->
                    if (idx != selectedRouteIndex) {
                        val poly = Polyline().apply {
                            setPoints(r.geometry.map { GeoPoint(it.lat, it.lon) })
                            outlinePaint.color = AndroidColor.parseColor("#64748B")
                            outlinePaint.strokeWidth = 9f
                            setOnClickListener { _, _, _ ->
                                onSelectRouteIndex(idx)
                                true
                            }
                        }
                        map.overlays.add(poly)
                    }
                }

                // Draw selected / active route prominently
                selectedRoute?.let { r ->
                    val outline = Polyline().apply {
                        setPoints(r.geometry.map { GeoPoint(it.lat, it.lon) })
                        outlinePaint.color = AndroidColor.parseColor("#041F17")
                        outlinePaint.strokeWidth = 18f
                    }
                    val mainLine = Polyline().apply {
                        setPoints(r.geometry.map { GeoPoint(it.lat, it.lon) })
                        outlinePaint.color = if (navState.isOffRoute) {
                            AndroidColor.parseColor("#EF4444")
                        } else {
                            AndroidColor.parseColor("#00E5A3")
                        }
                        outlinePaint.strokeWidth = 12f
                    }
                    map.overlays.add(outline)
                    map.overlays.add(mainLine)
                }

                // POI markers
                pois.forEach { poi ->
                    val marker = Marker(map).apply {
                        position = GeoPoint(poi.coord.lat, poi.coord.lon)
                        title = "${poi.name} (${GeoMath.formatDistance(poi.distanceMeters)})"
                        snippet = "Ketuk untuk jadikan tujuan"
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        setOnMarkerClickListener { _, _ ->
                            onRouteToPoi(poi)
                            true
                        }
                    }
                    map.overlays.add(marker)
                }

                // Waypoints
                waypoints.forEachIndexed { idx, wp ->
                    val label = when {
                        idx == 0 -> "Awal: ${wp.name}"
                        idx == waypoints.lastIndex -> "Tujuan: ${wp.name}"
                        else -> "Singgah $idx: ${wp.name}"
                    }
                    val marker = Marker(map).apply {
                        position = GeoPoint(wp.lat, wp.lon)
                        title = label
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    }
                    map.overlays.add(marker)
                }

                // User / simulated rider position marker
                val riderPos = navState.currentCoord ?: currentUserCoord
                val riderMarker = Marker(map).apply {
                    position = GeoPoint(riderPos.lat, riderPos.lon)
                    title = if (navState.isSimulating) "Simulasi (${navState.speedKmh.roundToInt()} km/j)" else "Posisi Anda"
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    icon = context.getDrawable(com.bandnav.osm.R.drawable.ic_nav_arrow)?.mutate()?.apply {
                        setTint(AndroidColor.parseColor("#38BDF8"))
                    }
                    rotation = navState.bearingDeg
                }
                map.overlays.add(riderMarker)

                if (navState.isNavigating && followUser) {
                    map.controller.animateTo(GeoPoint(riderPos.lat, riderPos.lon))
                }
                map.invalidate()
            },
        )

        // Top Search & Active Turn Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            if (navState.isNavigating && navState.currentStep != null) {
                // Live Navigation Banner
                Surface(
                    color = Color(0xEE0B1920),
                    shape = RoundedCornerShape(18.dp),
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.5.dp, if (navState.isOffRoute) RedAlert else Emerald, RoundedCornerShape(18.dp))
                        .clickable { onOpenHud() },
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ManeuverBadge(
                            type = navState.currentStep.maneuver,
                            size = 54.dp,
                            tint = if (navState.isOffRoute) RedAlert else Emerald,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (navState.isOffRoute) {
                                    "KELUAR RUTE • ${GeoMath.formatDistance(navState.offRouteDistanceMeters)}"
                                } else {
                                    GeoMath.formatDistance(navState.distanceToTurnMeters)
                                },
                                color = if (navState.isOffRoute) RedAlert else Emerald,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Black,
                            )
                            Text(
                                text = navState.currentStep.streetName.ifBlank { navState.currentStep.actionLabel() },
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            navState.nextStep?.let { next ->
                                Text(
                                    text = "Berikutnya: ${next.actionLabel()}",
                                    color = TextMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(onClick = onOpenHud) {
                                Icon(Icons.Rounded.Speed, contentDescription = "HUD", tint = CyanAccent)
                            }
                            Text("HUD", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                // Mini live Band 6 preview pill
                navState.lastBandPayload?.let { payload ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xDD111827))
                            .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                            .clickable { onOpenBand6Tab() }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Watch, contentDescription = null, tint = Emerald, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Band 6: ${payload.title}  •  ${payload.body.lineSequence().firstOrNull().orEmpty()}",
                            color = TextPrimary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                }
            } else {
                // Search Bar + Profile/POI Chips
                Surface(
                    color = Color(0xEE111827),
                    shape = RoundedCornerShape(16.dp),
                    shadowElevation = 6.dp,
                    modifier = Modifier.fillMaxWidth().border(1.dp, BorderSubtle, RoundedCornerShape(16.dp)),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = Emerald, modifier = Modifier.padding(start = 8.dp))
                        TextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            placeholder = { Text("Cari tujuan, jalan, atau lat,lon...", color = TextMuted, fontSize = 14.sp) },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { onSubmitSearch() }),
                            modifier = Modifier.weight(1f),
                        )
                        if (isSearching) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Emerald, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        } else if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = onClearSearch) {
                                Icon(Icons.Rounded.Close, contentDescription = "Hapus", tint = TextMuted)
                            }
                        }
                    }
                }

                // Autocomplete dropdown
                if (searchResults.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        color = SurfaceCard,
                        shape = RoundedCornerShape(14.dp),
                        shadowElevation = 10.dp,
                        modifier = Modifier.fillMaxWidth().height((searchResults.size * 58).coerceAtMost(260).dp),
                    ) {
                        LazyColumn {
                            items(searchResults) { place ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSelectSearchResult(place) }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                ) {
                                    Text(place.name, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (place.subtitle.isNotBlank()) {
                                        Text(place.subtitle, color = TextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Quick POI category chips
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PoiCategory.entries.forEach { cat ->
                        val selected = activePoiCategory == cat
                        FilterChip(
                            selected = selected,
                            onClick = { onTogglePoiCategory(cat) },
                            label = { Text(cat.label, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = Color(0xDD182235),
                                labelColor = TextPrimary,
                                selectedContainerColor = Color(cat.badgeColorHex),
                                selectedLabelColor = Color.White,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = BorderSubtle,
                                selectedBorderColor = Color.Transparent,
                            ),
                        )
                    }
                }
            }

            statusMessage?.let { msg ->
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xEE1E293B))
                        .border(1.dp, AmberWarn.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        .clickable { onDismissStatus() }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(msg, color = AmberWarn, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Icon(Icons.Rounded.Close, contentDescription = null, tint = TextMuted, modifier = Modifier.size(16.dp))
                }
            }
        }

        // Right floating map controls
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MapFabButton(icon = Icons.Rounded.Layers, label = "Layer", onClick = { showLayerSheet = !showLayerSheet })
            MapFabButton(icon = Icons.Rounded.MyLocation, label = "GPS", onClick = {
                followUser = true
                onRecenterRequest()
                mapViewRef?.controller?.animateTo(
                    GeoPoint((navState.currentCoord ?: currentUserCoord).lat, (navState.currentCoord ?: currentUserCoord).lon),
                )
            })
            MapFabButton(icon = Icons.Rounded.Download, label = "Offline", onClick = {
                mapViewRef?.let { onCacheOfflineTiles(it) }
            })
        }

        // Layer picker popover
        if (showLayerSheet) {
            Surface(
                color = SurfaceDark,
                shape = RoundedCornerShape(16.dp),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 68.dp)
                    .width(210.dp)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp)),
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text("Gaya Peta OpenStreetMap", color = Emerald, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    OsmMapLayer.entries.forEach { layer ->
                        val active = mapLayer == layer
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) Emerald.copy(alpha = 0.16f) else Color.Transparent)
                                .clickable {
                                    onChangeLayer(layer)
                                    showLayerSheet = false
                                }
                                .padding(8.dp),
                        ) {
                            Text(layer.label, color = if (active) Emerald else TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(layer.desc, color = TextMuted, fontSize = 10.sp)
                        }
                    }
                }
            }
        }

        // Bottom Sheet Card (Route summary / Start / Simulation / Live Stats)
        Surface(
            color = Color(0xF5111827),
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            shadowElevation = 14.dp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .border(1.dp, BorderSubtle, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                if (navState.isNavigating || navState.hasArrived) {
                    // Active Trip Strip
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = if (navState.hasArrived) "SAMPAI TUJUAN" else GeoMath.formatDuration(navState.remainingDurationSeconds),
                                color = if (navState.hasArrived) CyanAccent else Emerald,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Black,
                            )
                            Text(
                                text = "${GeoMath.formatDistance(navState.remainingDistanceMeters)} • ETA ${GeoMath.formatClockHm(navState.etaMillis)} • ${navState.speedKmh.roundToInt()} km/j",
                                color = TextMuted,
                                fontSize = 12.sp,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = onOpenHud,
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("HUD", fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = onStopNavigation,
                                colors = ButtonDefaults.buttonColors(containerColor = RedAlert, contentColor = Color.White),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Stop")
                            }
                        }
                    }
                } else {
                    // Travel profile selector
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TravelProfile.entries.forEach { p ->
                            val sel = profile == p
                            FilterChip(
                                selected = sel,
                                onClick = { onSelectProfile(p) },
                                label = { Text(p.shortLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Emerald,
                                    selectedLabelColor = Color(0xFF03140E),
                                    containerColor = SurfaceCard,
                                    labelColor = TextPrimary,
                                ),
                            )
                        }
                        FilterChip(
                            selected = routeOptions.avoidTolls,
                            onClick = { onUpdateRouteOptions(routeOptions.copy(avoidTolls = !routeOptions.avoidTolls)) },
                            label = { Text("No Tol", fontSize = 11.sp) },
                        )
                        FilterChip(
                            selected = routeOptions.avoidFerries,
                            onClick = { onUpdateRouteOptions(routeOptions.copy(avoidFerries = !routeOptions.avoidFerries)) },
                            label = { Text("No Feri", fontSize = 11.sp) },
                        )
                    }

                    if (isRouting) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(color = Emerald, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("Menghitung rute OpenStreetMap...", color = TextPrimary, fontSize = 13.sp)
                        }
                    } else if (routes.isNotEmpty() && selectedRoute != null) {
                        Spacer(Modifier.height(8.dp))
                        // Route alternatives selector
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            routes.forEachIndexed { idx, r ->
                                val active = idx == selectedRouteIndex
                                Column(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (active) Emerald.copy(alpha = 0.16f) else SurfaceCard)
                                        .border(1.dp, if (active) Emerald else BorderSubtle, RoundedCornerShape(12.dp))
                                        .clickable { onSelectRouteIndex(idx) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = "${GeoMath.formatDuration(r.totalDurationSeconds)} • ${GeoMath.formatDistance(r.totalDistanceMeters)}",
                                        color = if (active) Emerald else TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                    )
                                    Text(
                                        text = buildString {
                                            append(r.summaryLabel)
                                            append(" (${r.provider})")
                                            if (r.hasToll) append(" • Tol")
                                        },
                                        color = TextMuted,
                                        fontSize = 10.sp,
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { onStartNavigation(selectedRoute) },
                                colors = ButtonDefaults.buttonColors(containerColor = Emerald, contentColor = Color(0xFF04140F)),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1.3f).height(48.dp),
                            ) {
                                Icon(Icons.Rounded.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Mulai", fontWeight = FontWeight.ExtraBold)
                            }
                            OutlinedButton(
                                onClick = { onStartSimulation(selectedRoute) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Demo", fontWeight = FontWeight.Bold)
                            }
                            waypoints.lastOrNull()?.let { dest ->
                                IconButton(
                                    onClick = { onSaveDestination(dest) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(SurfaceCard),
                                ) {
                                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Simpan", tint = CyanAccent)
                                }
                            }
                        }
                    } else {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Cari tempat, pilih POI di atas, atau tekan lama peta OpenStreetMap untuk menentukan tujuan ke Huawei Band 6.",
                            color = TextMuted,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MapFabButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(Color(0xEE111827))
            .border(1.dp, BorderSubtle, CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = TextPrimary, modifier = Modifier.size(21.dp))
    }
}
