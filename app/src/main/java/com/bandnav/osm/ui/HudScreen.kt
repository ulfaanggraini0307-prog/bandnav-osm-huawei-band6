package com.bandnav.osm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bandnav.osm.data.model.ManeuverType
import com.bandnav.osm.data.model.NavUiState
import com.bandnav.osm.nav.GeoMath
import com.bandnav.osm.ui.components.maneuverIconVector
import com.bandnav.osm.ui.theme.AmberWarn
import com.bandnav.osm.ui.theme.CyanAccent
import com.bandnav.osm.ui.theme.Emerald
import com.bandnav.osm.ui.theme.RedAlert
import com.bandnav.osm.ui.theme.SurfaceCard
import com.bandnav.osm.ui.theme.TextMuted
import com.bandnav.osm.ui.theme.TextPrimary
import kotlin.math.roundToInt

@Composable
fun HudScreen(
    navState: NavUiState,
    voiceEnabled: Boolean,
    onToggleVoice: () -> Unit,
    onTogglePause: () -> Unit,
    onSetSimSpeed: (Float) -> Unit,
    onStopNavigation: () -> Unit,
) {
    var mirrorMode by remember { mutableStateOf(false) }
    val step = navState.currentStep
    val accent = when {
        navState.hasArrived -> CyanAccent
        navState.isOffRoute || navState.isOverspeed || navState.nearbyCamera != null -> RedAlert
        navState.distanceToTurnMeters <= 60.0 -> AmberWarn
        else -> Emerald
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { scaleY = if (mirrorMode) -1f else 1f },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top controls row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceCard)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = when {
                            navState.hasArrived -> "SELESAI"
                            navState.isSimulating -> "SIMULASI ${navState.simulationSpeed.toInt()}×"
                            navState.isNavigating -> "GPS AKTIF"
                            else -> "STANDBY HUD"
                        },
                        color = accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                    )
                }

                Row {
                    IconButton(onClick = onToggleVoice) {
                        Icon(
                            if (voiceEnabled) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                            contentDescription = "Suara",
                            tint = if (voiceEnabled) Emerald else TextMuted,
                        )
                    }
                    IconButton(onClick = { mirrorMode = !mirrorMode }) {
                        Icon(Icons.Rounded.Flip, contentDescription = "Mirror", tint = if (mirrorMode) CyanAccent else TextMuted)
                    }
                }
            }

            // Camera / Overspeed banner
            if (navState.nearbyCamera != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(RedAlert.copy(alpha = 0.25f))
                        .border(1.dp, RedAlert, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "KAMERA KECEPATAN ${GeoMath.formatDistance(navState.nearbyCameraDistanceMeters)}",
                        color = RedAlert,
                        fontWeight = FontWeight.Black,
                        fontSize = 14.sp,
                    )
                }
            }

            // Center giant turn display
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = maneuverIconVector(step?.maneuver ?: ManeuverType.STRAIGHT),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(116.dp),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (navState.isNavigating) {
                        GeoMath.formatDistance(navState.distanceToTurnMeters)
                    } else if (navState.hasArrived) {
                        "SAMPAI"
                    } else {
                        "--"
                    },
                    color = accent,
                    fontSize = 54.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    text = step?.streetName?.ifBlank { step.actionLabel() }
                        ?: "Mulai navigasi atau demo di tab Peta",
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                navState.nextStep?.let { next ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Lalu: ${next.actionLabel()}",
                        color = TextMuted,
                        fontSize = 14.sp,
                    )
                }
            }

            // Progress bar
            LinearProgressIndicator(
                progress = { navState.progressFraction.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = accent,
                trackColor = Color(0xFF1F2937),
            )

            // Speedometer + Speed Limit + ETA Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${navState.speedKmh.roundToInt()}",
                        color = if (navState.isOverspeed) RedAlert else TextPrimary,
                        fontSize = 44.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text("KM/J", color = TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }

                // Classic red-ring speed limit badge
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .border(6.dp, RedAlert, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "${navState.currentSpeedLimitKmh ?: 60}",
                        color = Color.Black,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Black,
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (navState.etaMillis > 0L) GeoMath.formatClockHm(navState.etaMillis) else "--:--",
                        color = CyanAccent,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        text = GeoMath.formatDistance(navState.remainingDistanceMeters),
                        color = TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            // Simulation speed bar
            if (navState.isSimulating) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(1f, 2f, 5f, 10f).forEach { spd ->
                        val active = navState.simulationSpeed == spd
                        FilterChip(
                            selected = active,
                            onClick = { onSetSimSpeed(spd) },
                            label = { Text("${spd.toInt()}×", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyanAccent,
                                selectedLabelColor = Color.Black,
                            ),
                        )
                    }
                    IconButton(onClick = onTogglePause) {
                        Icon(
                            if (navState.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = "Jeda",
                            tint = AmberWarn,
                        )
                    }
                }
            }

            // Stop button
            if (navState.isNavigating || navState.hasArrived) {
                Button(
                    onClick = onStopNavigation,
                    colors = ButtonDefaults.buttonColors(containerColor = RedAlert, contentColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Akhiri Navigasi", fontWeight = FontWeight.ExtraBold)
                }
            } else {
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}
