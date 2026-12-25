package com.bandnav.osm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bandnav.osm.data.model.NamedPlace
import com.bandnav.osm.data.model.NavRoute
import com.bandnav.osm.data.model.TripRecord
import com.bandnav.osm.nav.GeoMath
import com.bandnav.osm.ui.components.ManeuverBadge
import com.bandnav.osm.ui.theme.BgDeep
import com.bandnav.osm.ui.theme.BorderSubtle
import com.bandnav.osm.ui.theme.CyanAccent
import com.bandnav.osm.ui.theme.Emerald
import com.bandnav.osm.ui.theme.RedAlert
import com.bandnav.osm.ui.theme.SurfaceCard
import com.bandnav.osm.ui.theme.TextMuted
import com.bandnav.osm.ui.theme.TextPrimary

@Composable
fun RoutesScreen(
    waypoints: List<NamedPlace>,
    activeRoute: NavRoute?,
    savedPlaces: List<NamedPlace>,
    recentSearches: List<NamedPlace>,
    trips: List<TripRecord>,
    onSwapWaypoints: () -> Unit,
    onRemoveWaypoint: (Int) -> Unit,
    onSelectSavedPlace: (NamedPlace) -> Unit,
    onDeleteSavedPlace: (String) -> Unit,
    onImportGpxClick: () -> Unit,
    onShareTripGpx: (TripRecord) -> Unit,
    onClearRoute: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDeep)
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("Rute, GPX & Favorit", color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Black)
                    Text("Kelola titik singgah, belokan, & log perjalanan", color = TextMuted, fontSize = 12.sp)
                }
                Button(
                    onClick = onImportGpxClick,
                    colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = Color(0xFF04121D)),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Impor GPX", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Waypoints Card
        if (waypoints.isNotEmpty()) {
            item {
                Surface(
                    color = SurfaceCard,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, BorderSubtle, RoundedCornerShape(16.dp)),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Titik Perjalanan (${waypoints.size})", color = Emerald, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Row {
                                if (waypoints.size >= 2) {
                                    IconButton(onClick = onSwapWaypoints) {
                                        Icon(Icons.Rounded.SwapVert, contentDescription = "Tukar", tint = CyanAccent)
                                    }
                                }
                                OutlinedButton(onClick = onClearRoute, shape = RoundedCornerShape(10.dp)) {
                                    Text("Reset", fontSize = 11.sp)
                                }
                            }
                        }
                        waypoints.forEachIndexed { idx, wp ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Rounded.Place,
                                    contentDescription = null,
                                    tint = when (idx) {
                                        0 -> CyanAccent
                                        waypoints.lastIndex -> Emerald
                                        else -> Color(0xFFF59E0B)
                                    },
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(wp.name, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (wp.subtitle.isNotBlank()) {
                                        Text(wp.subtitle, color = TextMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                if (idx > 0) {
                                    IconButton(onClick = { onRemoveWaypoint(idx) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Hapus", tint = TextMuted, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Turn-by-turn breakdown
        if (activeRoute != null) {
            item {
                Text(
                    text = "Daftar Belokan (${activeRoute.steps.size} langkah • ${activeRoute.provider})",
                    color = Emerald,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                )
            }
            itemsIndexed(activeRoute.steps) { idx, step ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceCard)
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ManeuverBadge(step.maneuver, size = 38.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${idx + 1}. ${step.instruction}",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Band 6: ${step.asciiIconLabel()} • ${GeoMath.formatDistance(step.distanceMeters)}",
                            color = TextMuted,
                            fontSize = 11.sp,
                        )
                    }
                }
            }
        }

        // Saved Places
        item {
            Spacer(Modifier.height(4.dp))
            Text("Tempat Favorit (${savedPlaces.size})", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        if (savedPlaces.isEmpty()) {
            item {
                Text("Belum ada favorit. Tekan ikon bookmark saat rute tampil di tab Peta.", color = TextMuted, fontSize = 12.sp)
            }
        } else {
            items(savedPlaces) { p ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceCard)
                        .clickable { onSelectSavedPlace(p) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Bookmark, contentDescription = null, tint = CyanAccent)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(p.name, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(p.subtitle, color = TextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { onDeleteSavedPlace(p.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Hapus", tint = RedAlert.copy(alpha = 0.8f), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Recent searches
        if (recentSearches.isNotEmpty()) {
            item {
                Spacer(Modifier.height(4.dp))
                Text("Pencarian Terakhir", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            items(recentSearches.take(5)) { p ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceCard)
                        .clickable { onSelectSavedPlace(p) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.History, contentDescription = null, tint = TextMuted)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(p.name, color = TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(p.subtitle, color = TextMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // Trip History & GPX Export
        item {
            Spacer(Modifier.height(4.dp))
            Text("Riwayat Trip & Ekspor GPX (${trips.size})", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        if (trips.isEmpty()) {
            item {
                Text("Riwayat otomatis tersimpan saat perjalanan/simulasi > 150m selesai.", color = TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(16.dp))
            }
        } else {
            items(trips) { trip ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceCard)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(trip.title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(
                            text = "${trip.profile.shortLabel} • ${GeoMath.formatDistance(trip.distanceMeters)} • ${GeoMath.formatDuration(trip.durationSeconds.toDouble())}",
                            color = TextMuted,
                            fontSize = 11.sp,
                        )
                    }
                    if (trip.gpxFilePath != null) {
                        IconButton(onClick = { onShareTripGpx(trip) }) {
                            Icon(Icons.Rounded.Share, contentDescription = "Bagikan GPX", tint = Emerald)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
