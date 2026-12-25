package com.bandnav.osm.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DirectionsBoat
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.ForkLeft
import androidx.compose.material.icons.rounded.ForkRight
import androidx.compose.material.icons.rounded.Merge
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.RampLeft
import androidx.compose.material.icons.rounded.RampRight
import androidx.compose.material.icons.rounded.RoundaboutRight
import androidx.compose.material.icons.rounded.SouthEast
import androidx.compose.material.icons.rounded.SouthWest
import androidx.compose.material.icons.rounded.UTurnLeft
import androidx.compose.material.icons.rounded.UTurnRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bandnav.osm.data.model.AlertKind
import com.bandnav.osm.data.model.BandNotificationPayload
import com.bandnav.osm.data.model.ManeuverType
import com.bandnav.osm.nav.GeoMath
import com.bandnav.osm.ui.theme.AmberWarn
import com.bandnav.osm.ui.theme.CyanAccent
import com.bandnav.osm.ui.theme.Emerald
import com.bandnav.osm.ui.theme.RedAlert

fun maneuverIconVector(type: ManeuverType): ImageVector = when (type) {
    ManeuverType.DEPART -> Icons.Rounded.ArrowUpward
    ManeuverType.STRAIGHT -> Icons.Rounded.ArrowUpward
    ManeuverType.SLIGHT_LEFT -> Icons.Rounded.NorthWest
    ManeuverType.LEFT -> Icons.Rounded.ArrowBack
    ManeuverType.SHARP_LEFT -> Icons.Rounded.SouthWest
    ManeuverType.SLIGHT_RIGHT -> Icons.Rounded.NorthEast
    ManeuverType.RIGHT -> Icons.Rounded.ArrowForward
    ManeuverType.SHARP_RIGHT -> Icons.Rounded.SouthEast
    ManeuverType.UTURN_LEFT -> Icons.Rounded.UTurnLeft
    ManeuverType.UTURN_RIGHT -> Icons.Rounded.UTurnRight
    ManeuverType.ROUNDABOUT -> Icons.Rounded.RoundaboutRight
    ManeuverType.MERGE -> Icons.Rounded.Merge
    ManeuverType.RAMP_LEFT -> Icons.Rounded.RampLeft
    ManeuverType.RAMP_RIGHT -> Icons.Rounded.RampRight
    ManeuverType.KEEP_LEFT -> Icons.Rounded.ForkLeft
    ManeuverType.KEEP_RIGHT -> Icons.Rounded.ForkRight
    ManeuverType.FERRY -> Icons.Rounded.DirectionsBoat
    ManeuverType.WAYPOINT -> Icons.Rounded.Place
    ManeuverType.ARRIVE -> Icons.Rounded.Flag
}

@Composable
fun ManeuverBadge(
    type: ManeuverType,
    size: Dp = 44.dp,
    tint: Color = Emerald,
    bgColor: Color = Color(0xFF0A2A22),
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = maneuverIconVector(type),
            contentDescription = type.actionId,
            tint = tint,
            modifier = Modifier.size(size * 0.62f),
        )
    }
}

/**
 * Proportional live simulator of the Huawei Band 6 1.47" AMOLED display (194 x 368 px).
 * Renders the exact notification title & body that will be pushed through Huawei Health.
 */
@Composable
fun Band6LiveSimulator(
    payload: BandNotificationPayload,
    modifier: Modifier = Modifier,
) {
    val accent = when (payload.alertKind) {
        AlertKind.OFF_ROUTE, AlertKind.SPEED_CAMERA, AlertKind.SPEED_LIMIT -> RedAlert
        AlertKind.REROUTING -> AmberWarn
        AlertKind.ARRIVED -> CyanAccent
        else -> Emerald
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Top strap stub
        Box(
            modifier = Modifier
                .width(96.dp)
                .height(16.dp)
                .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                .background(Color(0xFF1E2532)),
        )
        // Metallic Band 6 body + side button
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(156.dp) // ~194:368 aspect ratio with 292.dp height
                    .height(276.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color(0xFF06070A))
                    .border(4.dp, Color(0xFF334155), RoundedCornerShape(26.dp))
                    .padding(horizontal = 10.dp, vertical = 14.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Status row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(accent.copy(alpha = 0.2f))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = payload.alertKind.label,
                                color = accent,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            text = GeoMath.formatClockHm(payload.timestampMs),
                            color = Color(0xFF94A3B8),
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    // Title (prominent like Band 6 incoming message header)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(accent.copy(alpha = 0.7f)),
                    )
                    Spacer(Modifier.height(10.dp))

                    Text(
                        text = payload.title,
                        color = Color.White,
                        fontSize = 17.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Spacer(Modifier.height(10.dp))

                    Text(
                        text = payload.body,
                        color = Color(0xFFD1FAE5).copy(alpha = 0.92f),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 7,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Spacer(Modifier.weight(1f))

                    Text(
                        text = "BandNav OSM • 194×368",
                        color = Color(0xFF475569),
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            // Side physical button on Band 6
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height(42.dp)
                    .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                    .background(Color(0xFF475569)),
            )
        }
        // Bottom strap stub
        Box(
            modifier = Modifier
                .width(96.dp)
                .height(16.dp)
                .clip(RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp))
                .background(Color(0xFF1E2532)),
        )
    }
}
