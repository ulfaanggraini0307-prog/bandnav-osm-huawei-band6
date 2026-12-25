package com.bandnav.osm.nav

import com.bandnav.osm.data.model.AlertKind
import com.bandnav.osm.data.model.BandNotificationPayload
import com.bandnav.osm.data.model.BandSettings
import com.bandnav.osm.data.model.BandTemplateMode
import com.bandnav.osm.data.model.ManeuverType
import com.bandnav.osm.data.model.NavUiState
import com.bandnav.osm.data.model.RouteStep
import kotlin.math.roundToInt

/**
 * Formats navigation cues specifically for the Huawei Band 6 1.47" AMOLED screen (194 x 368 px).
 * Supports anti-tofu ASCII mode, Unicode arrows, ultra-compact motorbike glance, detailed ETA mode,
 * and a user-editable token template.
 */
object Band6Formatter {
    fun formatNavigationAlert(
        state: NavUiState,
        settings: BandSettings,
        alertKind: AlertKind,
        nowMs: Long = System.currentTimeMillis(),
    ): BandNotificationPayload {
        val step = state.currentStep
        val next = state.nextStep
        val distText = GeoMath.formatDistance(state.distanceToTurnMeters)
        val remText = GeoMath.formatDistance(state.remainingDistanceMeters)
        val etaText = if (state.etaMillis > 0L) GeoMath.formatClockHm(state.etaMillis) else "--:--"
        val speedText = "${state.speedKmh.roundToInt()}"
        val limitVal = state.currentSpeedLimitKmh ?: settings.defaultMaxSpeedKmh
        val bearingText = GeoMath.shortCardinal(state.bearingDeg.toDouble())
        val streetRaw = step?.streetName?.ifBlank { step.actionLabel() } ?: "Rute Aktif"
        val nextAction = next?.shortActionLabel() ?: "SAMPAI"

        return when (alertKind) {
            AlertKind.ARRIVED -> BandNotificationPayload(
                title = if (settings.templateMode == BandTemplateMode.UNICODE_ARROW) "★ SAMPAI TUJUAN" else "[SAMPAI] TUJUAN",
                body = "${GeoMath.truncateSmart(state.activeRoute?.waypoints?.lastOrNull()?.name ?: streetRaw, 42)}\nTotal: ${GeoMath.formatDistance(state.traveledDistanceMeters)}",
                alertKind = alertKind,
                timestampMs = nowMs,
                deduplicationKey = "arrived_${state.activeRoute?.id}",
            )

            AlertKind.OFF_ROUTE -> BandNotificationPayload(
                title = "! KELUAR RUTE ${GeoMath.formatDistance(state.offRouteDistanceMeters)}",
                body = if (settings.autoReroute) "Menghitung ulang rute otomatis..." else "Arah kembali ke jalur $bearingText",
                alertKind = alertKind,
                timestampMs = nowMs,
                deduplicationKey = "offroute_${(nowMs / 15_000)}",
            )

            AlertKind.REROUTING -> BandNotificationPayload(
                title = "↻ RUTE ULANG",
                body = "Mencari jalur OSM baru...",
                alertKind = alertKind,
                timestampMs = nowMs,
                deduplicationKey = "reroute_${(nowMs / 10_000)}",
            )

            AlertKind.SPEED_CAMERA -> {
                val camDist = GeoMath.formatDistance(state.nearbyCameraDistanceMeters)
                val maxLabel = state.nearbyCamera?.maxSpeedKmh?.let { " • Maks $it" } ?: ""
                BandNotificationPayload(
                    title = "! KAMERA $camDist",
                    body = "Kecepatan $speedText km/j$maxLabel\n${GeoMath.truncateSmart(streetRaw, 30)}",
                    alertKind = alertKind,
                    timestampMs = nowMs,
                    deduplicationKey = "cam_${state.nearbyCamera?.id}",
                )
            }

            AlertKind.SPEED_LIMIT -> BandNotificationPayload(
                title = "! $speedText/$limitVal km/j",
                body = "Melebihi batas!\n${step?.asciiIconLabel() ?: "[LURUS]"} $distText • ${GeoMath.truncateSmart(streetRaw, 22)}",
                alertKind = alertKind,
                timestampMs = nowMs,
                deduplicationKey = "speed_${limitVal}_${(nowMs / 20_000)}",
            )

            AlertKind.TEST -> formatFromTemplate(
                step = step ?: RouteStep(
                    index = 1,
                    maneuver = ManeuverType.RIGHT,
                    instruction = "Belok kanan ke Jl. Jend. Sudirman",
                    verbalInstruction = "Dalam 120 meter belok kanan ke Jalan Jenderal Sudirman",
                    streetName = "Jl. Jend. Sudirman",
                    distanceMeters = 120.0,
                    durationSeconds = 25.0,
                    startPoint = com.bandnav.osm.data.model.GeoCoordinate(-6.2088, 106.8456),
                    beginShapeIndex = 0,
                    endShapeIndex = 1,
                ),
                next = next,
                distText = if (step != null) distText else "120m",
                remText = if (step != null) remText else "4.2km",
                etaText = if (step != null) etaText else "14:25",
                speedText = if (step != null) speedText else "42",
                limitText = "$limitVal",
                bearingText = bearingText,
                streetRaw = if (step != null) streetRaw else "Jl. Jend. Sudirman",
                nextAction = if (step != null) nextAction else "KIRI",
                settings = settings,
                alertKind = alertKind,
                nowMs = nowMs,
                dedupKey = "test_$nowMs",
            )

            else -> formatFromTemplate(
                step = step,
                next = next,
                distText = distText,
                remText = remText,
                etaText = etaText,
                speedText = speedText,
                limitText = "$limitVal",
                bearingText = bearingText,
                streetRaw = streetRaw,
                nextAction = nextAction,
                settings = settings,
                alertKind = alertKind,
                nowMs = nowMs,
                dedupKey = "step_${state.currentStepIndex}_${alertKind.name}_${distText}",
            )
        }
    }

    private fun formatFromTemplate(
        step: RouteStep?,
        next: RouteStep?,
        distText: String,
        remText: String,
        etaText: String,
        speedText: String,
        limitText: String,
        bearingText: String,
        streetRaw: String,
        nextAction: String,
        settings: BandSettings,
        alertKind: AlertKind,
        nowMs: Long,
        dedupKey: String,
    ): BandNotificationPayload {
        val m = step?.maneuver ?: ManeuverType.STRAIGHT
        val asciiIcon = step?.asciiIconLabel() ?: m.asciiIcon
        val unicodeIcon = m.unicodeIcon
        val shortAction = step?.shortActionLabel() ?: m.shortAction
        val streetShort = GeoMath.truncateSmart(streetRaw, 34)
        val streetTiny = GeoMath.truncateSmart(streetRaw, 22)

        val (title, body) = when (settings.templateMode) {
            BandTemplateMode.ASCII_BOLD -> {
                val t = "$asciiIcon $distText"
                val b = buildString {
                    append(streetShort)
                    if (next != null) {
                        append("\nLalu: ${next.shortActionLabel()} (${GeoMath.formatDistance(step?.distanceMeters ?: 0.0)})")
                    }
                    append("\n$remText • ETA $etaText")
                }
                t to b
            }

            BandTemplateMode.UNICODE_ARROW -> {
                val t = "$unicodeIcon $distText  $shortAction"
                val b = buildString {
                    append(streetShort)
                    if (next != null) {
                        append("\n${next.maneuver.unicodeIcon} ${next.shortActionLabel()}")
                    }
                    append(" • $remText • $etaText")
                }
                t to b
            }

            BandTemplateMode.COMPACT_MOTO -> {
                val prefix = if (alertKind == AlertKind.TURN_NOW) ">> " else ""
                val t = "$prefix$shortAction $distText"
                val b = "$streetTiny\n$remText | $etaText | $speedText km/j"
                t to b
            }

            BandTemplateMode.DETAILED -> {
                val t = "$asciiIcon $distText ($speedText km/j)"
                val b = buildString {
                    append(GeoMath.truncateSmart(step?.instruction ?: streetRaw, 54))
                    if (next != null) {
                        append("\nBrkt: ${next.actionLabel()}")
                    }
                    append("\nSisa $remText • ETA $etaText • $bearingText")
                }
                t to b
            }

            BandTemplateMode.CUSTOM -> {
                val tokens = mapOf(
                    "{icon}" to asciiIcon,
                    "{uicon}" to unicodeIcon,
                    "{action}" to shortAction,
                    "{dist}" to distText,
                    "{street}" to streetShort,
                    "{next}" to nextAction,
                    "{eta}" to etaText,
                    "{rem}" to remText,
                    "{speed}" to speedText,
                    "{limit}" to limitText,
                    "{bearing}" to bearingText,
                    "{step}" to "${(step?.index ?: 0) + 1}",
                )
                applyTokens(settings.customTitleTemplate, tokens) to
                    applyTokens(settings.customBodyTemplate, tokens)
            }
        }

        return BandNotificationPayload(
            title = GeoMath.truncateSmart(title, 36),
            body = body.trim().take(180),
            alertKind = alertKind,
            timestampMs = nowMs,
            deduplicationKey = dedupKey,
        )
    }

    fun formatExternalNavBridge(
        sourceApp: String,
        rawTitle: String,
        rawText: String,
        settings: BandSettings,
        nowMs: Long = System.currentTimeMillis(),
    ): BandNotificationPayload {
        val combined = "$rawTitle $rawText".lowercase()
        val arrow = when {
            combined.contains("kiri tajam") || combined.contains("sharp left") -> if (settings.templateMode == BandTemplateMode.UNICODE_ARROW) "↙" else "[KR TAJAM]"
            combined.contains("kanan tajam") || combined.contains("sharp right") -> if (settings.templateMode == BandTemplateMode.UNICODE_ARROW) "↘" else "[KN TAJAM]"
            combined.contains("putar balik") || combined.contains("u-turn") -> if (settings.templateMode == BandTemplateMode.UNICODE_ARROW) "↩" else "[PUTAR]"
            combined.contains("belok kiri") || combined.contains("turn left") || combined.contains("ke kiri") -> if (settings.templateMode == BandTemplateMode.UNICODE_ARROW) "←" else "[KIRI]"
            combined.contains("belok kanan") || combined.contains("turn right") || combined.contains("ke kanan") -> if (settings.templateMode == BandTemplateMode.UNICODE_ARROW) "→" else "[KANAN]"
            combined.contains("bundaran") || combined.contains("roundabout") -> if (settings.templateMode == BandTemplateMode.UNICODE_ARROW) "↻" else "[BUNDARAN]"
            else -> if (settings.templateMode == BandTemplateMode.UNICODE_ARROW) "↑" else "[LURUS]"
        }
        val title = "$arrow ${GeoMath.truncateSmart(rawTitle.ifBlank { sourceApp }, 24)}"
        val body = GeoMath.truncateSmart(rawText.ifBlank { rawTitle }, 96)
        return BandNotificationPayload(
            title = title,
            body = body,
            alertKind = AlertKind.TURN_APPROACH,
            timestampMs = nowMs,
            deduplicationKey = "ext_${title}_$body",
        )
    }

    fun formatIncomingCallBridge(
        appLabel: String,
        callerName: String,
        nowMs: Long = System.currentTimeMillis(),
    ): BandNotificationPayload {
        return BandNotificationPayload(
            title = "[PANGGILAN] $appLabel",
            body = GeoMath.truncateSmart(callerName.ifBlank { "Panggilan Masuk" }, 48),
            alertKind = AlertKind.TURN_NOW,
            timestampMs = nowMs,
            deduplicationKey = "call_${appLabel}_${callerName}_${nowMs / 8_000}",
        )
    }

    private fun applyTokens(template: String, tokens: Map<String, String>): String {
        var result = template
        tokens.forEach { (key, value) ->
            result = result.replace(key, value)
        }
        return result
    }
}
