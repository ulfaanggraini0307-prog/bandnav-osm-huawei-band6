package com.bandnav.osm.nav

import com.bandnav.osm.data.model.AlertKind
import com.bandnav.osm.data.model.BandDeliveryMode
import com.bandnav.osm.data.model.BandNotificationPayload
import com.bandnav.osm.data.model.BandSettings
import com.bandnav.osm.data.model.GeoCoordinate
import com.bandnav.osm.data.model.NavRoute
import com.bandnav.osm.data.model.NavUiState
import com.bandnav.osm.data.model.RoadSpeedLimit
import com.bandnav.osm.data.model.SpeedCamera
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin navigation state machine driving both real GPS tracking and Demo Simulation mode.
 * Computes polyline snap, turn step progression, remaining distance/ETA, off-route detection,
 * speed camera/limit alerts, and Huawei Band 6 smart alert checkpoint triggers.
 */
class NavigationEngine {
    data class TickOutput(
        val state: NavUiState,
        val bandAlert: BandNotificationPayload? = null,
        val voicePrompt: String? = null,
        val shouldReroute: Boolean = false,
        val justArrived: Boolean = false,
    )

    private var route: NavRoute? = null
    private var cumDistances: DoubleArray = DoubleArray(0)
    private var currentStepIdx: Int = 0
    private var lastSnapSegIdx: Int = 0
    private var offRouteStrikes: Int = 0
    private var lastRerouteMs: Long = 0L
    private var lastAlertStepIdx: Int = -1
    private val triggeredCheckpoints = mutableSetOf<String>()
    private val triggeredCameras = mutableSetOf<String>()
    private var lastLiveAlertTraveledM: Double = -1000.0
    private var lastSpeedAlertMs: Long = 0L
    private var traveledM: Double = 0.0
    private var lastCoord: GeoCoordinate? = null
    private var startedAtMs: Long = 0L
    private var alertsSentCount: Int = 0
    private var lastBandPayload: BandNotificationPayload? = null
    private val recordedTrack = mutableListOf<GeoCoordinate>()
    private var speedCameras: List<SpeedCamera> = emptyList()
    private var roadSpeedLimits: List<RoadSpeedLimit> = emptyList()
    private var hasArrived: Boolean = false

    fun start(
        newRoute: NavRoute,
        settings: BandSettings,
        isSimulating: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): TickOutput {
        route = newRoute
        cumDistances = GeoMath.cumulativeDistances(newRoute.geometry)
        currentStepIdx = if (newRoute.steps.size > 1) 1 else 0
        lastSnapSegIdx = 0
        offRouteStrikes = 0
        lastRerouteMs = nowMs
        lastAlertStepIdx = -1
        triggeredCheckpoints.clear()
        triggeredCameras.clear()
        lastLiveAlertTraveledM = 0.0
        lastSpeedAlertMs = 0L
        traveledM = 0.0
        lastCoord = newRoute.geometry.firstOrNull()
        startedAtMs = nowMs
        alertsSentCount = 0
        recordedTrack.clear()
        newRoute.geometry.firstOrNull()?.let { recordedTrack.add(it) }
        hasArrived = false

        val firstStep = newRoute.steps.getOrNull(currentStepIdx)
        val nextStep = newRoute.steps.getOrNull(currentStepIdx + 1)
        val distToTurn = if (firstStep != null && cumDistances.isNotEmpty()) {
            cumDistances.getOrElse(firstStep.beginShapeIndex.coerceIn(0, cumDistances.lastIndex)) { 0.0 }
        } else {
            newRoute.totalDistanceMeters
        }
        val state = NavUiState(
            isNavigating = true,
            isSimulating = isSimulating,
            currentCoord = newRoute.geometry.firstOrNull(),
            bearingDeg = (newRoute.steps.firstOrNull()?.bearingAfter ?: 0.0).toFloat(),
            activeRoute = newRoute,
            currentStepIndex = currentStepIdx,
            currentStep = firstStep,
            nextStep = nextStep,
            distanceToTurnMeters = distToTurn,
            remainingDistanceMeters = newRoute.totalDistanceMeters,
            remainingDurationSeconds = newRoute.totalDurationSeconds,
            etaMillis = nowMs + (newRoute.totalDurationSeconds * 1000.0).toLong(),
            recordedTrack = recordedTrack.toList(),
        )
        val startAlert = Band6Formatter.formatNavigationAlert(state, settings, AlertKind.NAV_START, nowMs)
        lastBandPayload = startAlert
        alertsSentCount++
        val voice = "Navigasi dimulai. Total jarak ${GeoMath.formatDistance(newRoute.totalDistanceMeters)}. ${firstStep?.verbalInstruction.orEmpty()}"
        return TickOutput(
            state = state.copy(lastBandPayload = startAlert, alertsSentCount = alertsSentCount),
            bandAlert = startAlert,
            voicePrompt = if (settings.voiceGuidanceEnabled) voice else null,
        )
    }

    fun replaceRouteAfterReroute(newRoute: NavRoute, settings: BandSettings, nowMs: Long = System.currentTimeMillis()): TickOutput {
        val keptTrack = recordedTrack.toList()
        val keptTraveled = traveledM
        val keptStarted = startedAtMs
        val out = start(newRoute, settings, isSimulating = false, nowMs = nowMs)
        recordedTrack.clear()
        recordedTrack.addAll(keptTrack)
        traveledM = keptTraveled
        startedAtMs = keptStarted
        return out.copy(
            state = out.state.copy(
                traveledDistanceMeters = traveledM,
                recordedTrack = recordedTrack.toList(),
            ),
            voicePrompt = if (settings.voiceGuidanceEnabled) "Rute baru ditemukan. ${newRoute.steps.getOrNull(1)?.verbalInstruction.orEmpty()}" else null,
        )
    }

    fun setSafetyData(cameras: List<SpeedCamera>, limits: List<RoadSpeedLimit>) {
        speedCameras = cameras
        roadSpeedLimits = limits
    }

    fun stop(): NavUiState {
        route = null
        hasArrived = false
        return NavUiState(recordedTrack = recordedTrack.toList())
    }

    fun onLocationUpdate(
        coord: GeoCoordinate,
        speedMps: Float,
        bearingDeg: Float,
        accuracyMeters: Float,
        settings: BandSettings,
        isSimulating: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): TickOutput {
        val activeRoute = route ?: return TickOutput(NavUiState())
        val geom = activeRoute.geometry
        if (geom.size < 2 || hasArrived) {
            return TickOutput(NavUiState(isNavigating = !hasArrived, hasArrived = hasArrived, activeRoute = activeRoute, currentCoord = coord))
        }

        // Accumulate traveled distance & track recording
        lastCoord?.let { prev ->
            val delta = GeoMath.distanceMeters(prev, coord)
            if (delta in 1.5..400.0) {
                traveledM += delta
                recordedTrack.add(coord)
            }
        }
        lastCoord = coord

        // Snap forward near last segment, fallback to full polyline if far off
        val localSnap = GeoMath.snapToPolyline(
            point = coord,
            polyline = geom,
            startIndex = max(0, lastSnapSegIdx - 3),
            endIndex = min(geom.lastIndex - 1, lastSnapSegIdx + 60),
        )
        val snap = if (localSnap.distanceFromPolylineMeters > 60.0) {
            GeoMath.snapToPolyline(coord, geom)
        } else {
            localSnap
        }
        lastSnapSegIdx = snap.segmentIndex

        val offRoute = snap.distanceFromPolylineMeters > settings.offRouteThresholdMeters
        if (offRoute) offRouteStrikes++ else offRouteStrikes = 0

        var shouldReroute = false
        if (offRoute && offRouteStrikes >= 3 && settings.autoReroute && !isSimulating && (nowMs - lastRerouteMs) > 15_000L) {
            shouldReroute = true
            lastRerouteMs = nowMs
        }

        // Advance step monotonically once user passes the step maneuver point
        val steps = activeRoute.steps
        while (currentStepIdx < steps.lastIndex) {
            val step = steps[currentStepIdx]
            val distToVertex = GeoMath.distanceAlongPolyline(geom, snap.segmentIndex, snap.snappedPoint, step.beginShapeIndex)
            val passedVertex = snap.segmentIndex > step.beginShapeIndex || (snap.segmentIndex == step.beginShapeIndex && snap.t > 0.75)
            if (passedVertex || (distToVertex < 14.0 && currentStepIdx < steps.lastIndex - 1)) {
                currentStepIdx++
            } else {
                break
            }
        }

        val currentStep = steps.getOrNull(currentStepIdx)
        val nextStep = steps.getOrNull(currentStepIdx + 1)
        val distToTurn = if (currentStep != null) {
            GeoMath.distanceAlongPolyline(geom, snap.segmentIndex, snap.snappedPoint, currentStep.beginShapeIndex)
        } else {
            0.0
        }

        val totalLen = cumDistances.lastOrNull()?.takeIf { it > 0 } ?: activeRoute.totalDistanceMeters
        val remainingDist = GeoMath.distanceAlongPolyline(geom, snap.segmentIndex, snap.snappedPoint, geom.lastIndex)
        val fraction = ((totalLen - remainingDist) / totalLen).toFloat().coerceIn(0f, 1f)

        val speedKmh = (speedMps * 3.6f).coerceAtLeast(0f)
        val effectiveSpeedKmh = when {
            speedKmh >= 8f -> speedKmh.toDouble()
            else -> activeRoute.profile.avgSpeedKmh
        }
        val remainingSec = (remainingDist / 1000.0) / max(3.0, effectiveSpeedKmh) * 3600.0
        val etaMs = nowMs + (remainingSec * 1000.0).toLong()

        // Arrival check
        val distToDest = GeoMath.distanceMeters(coord, geom.last())
        val justArrived = distToDest < 28.0 && remainingDist < 65.0
        if (justArrived) hasArrived = true

        // Speed limit & camera check
        val nearestLimit = roadSpeedLimits.minByOrNull { GeoMath.distanceMeters(coord, it.coord) }
            ?.takeIf { GeoMath.distanceMeters(coord, it.coord) < 120.0 }?.maxSpeedKmh
        val activeLimit = nearestLimit ?: settings.defaultMaxSpeedKmh
        val isOverspeed = settings.speedAlertEnabled && speedKmh > (activeLimit + settings.overspeedMarginKmh)

        val nearestCamEntry = speedCameras
            .map { it to GeoMath.distanceMeters(coord, it.coord) }
            .minByOrNull { it.second }
        val nearCam = if (settings.cameraAlertEnabled && nearestCamEntry != null && nearestCamEntry.second <= settings.cameraAlertRadiusMeters) {
            nearestCamEntry.first
        } else {
            null
        }
        val nearCamDist = if (nearCam != null && nearestCamEntry != null) nearestCamEntry.second else 0.0

        val computedBearing = if (bearingDeg > 0.1f) {
            bearingDeg
        } else {
            val nextIdx = (snap.segmentIndex + 1).coerceAtMost(geom.lastIndex)
            GeoMath.bearingDegrees(geom[snap.segmentIndex], geom[nextIdx]).toFloat()
        }

        val state = NavUiState(
            isNavigating = !hasArrived,
            isSimulating = isSimulating,
            currentCoord = coord,
            bearingDeg = computedBearing,
            speedKmh = speedKmh,
            accuracyMeters = accuracyMeters,
            activeRoute = activeRoute,
            currentStepIndex = currentStepIdx,
            currentStep = currentStep,
            nextStep = nextStep,
            distanceToTurnMeters = distToTurn,
            remainingDistanceMeters = remainingDist,
            remainingDurationSeconds = remainingSec,
            etaMillis = etaMs,
            currentSpeedLimitKmh = activeLimit,
            isOverspeed = isOverspeed,
            nearbyCamera = nearCam,
            nearbyCameraDistanceMeters = nearCamDist,
            isOffRoute = offRoute,
            offRouteDistanceMeters = snap.distanceFromPolylineMeters,
            isRerouting = shouldReroute,
            hasArrived = hasArrived,
            progressFraction = if (hasArrived) 1f else fraction,
            lastBandPayload = lastBandPayload,
            alertsSentCount = alertsSentCount,
            traveledDistanceMeters = traveledM,
            elapsedSeconds = max(0L, (nowMs - startedAtMs) / 1000L),
            recordedTrack = recordedTrack.toList(),
        )

        var emittedAlert: BandNotificationPayload? = null
        var voicePrompt: String? = null

        when {
            justArrived -> {
                emittedAlert = Band6Formatter.formatNavigationAlert(state, settings, AlertKind.ARRIVED, nowMs)
                voicePrompt = "Anda telah tiba di tujuan."
            }

            shouldReroute -> {
                emittedAlert = Band6Formatter.formatNavigationAlert(state, settings, AlertKind.REROUTING, nowMs)
                voicePrompt = "Anda keluar dari rute. Menghitung ulang jalur."
            }

            offRoute && offRouteStrikes == 3 -> {
                emittedAlert = Band6Formatter.formatNavigationAlert(state, settings, AlertKind.OFF_ROUTE, nowMs)
                voicePrompt = "Anda keluar jalur sejauh ${GeoMath.formatDistance(snap.distanceFromPolylineMeters)}."
            }

            nearCam != null && triggeredCameras.add(nearCam.id) -> {
                emittedAlert = Band6Formatter.formatNavigationAlert(state, settings, AlertKind.SPEED_CAMERA, nowMs)
                voicePrompt = "Hati-hati, kamera kecepatan ${GeoMath.formatDistance(nearCamDist)} di depan."
            }

            isOverspeed && (nowMs - lastSpeedAlertMs) > 25_000L -> {
                lastSpeedAlertMs = nowMs
                emittedAlert = Band6Formatter.formatNavigationAlert(state, settings, AlertKind.SPEED_LIMIT, nowMs)
                voicePrompt = "Kecepatan melebihi batas $activeLimit kilometer per jam."
            }

            else -> {
                val turnTrigger = evaluateTurnTrigger(currentStepIdx, distToTurn, settings)
                if (turnTrigger != null) {
                    emittedAlert = Band6Formatter.formatNavigationAlert(state, settings, turnTrigger, nowMs)
                    val actionText = currentStep?.actionLabel().orEmpty()
                    val streetText = currentStep?.streetName.orEmpty()
                    voicePrompt = if (turnTrigger == AlertKind.TURN_NOW) {
                        "Sekarang $actionText $streetText"
                    } else {
                        "Dalam ${GeoMath.formatDistance(distToTurn)}, $actionText $streetText"
                    }
                }
            }
        }

        if (emittedAlert != null) {
            lastBandPayload = emittedAlert
            alertsSentCount++
        }

        return TickOutput(
            state = state.copy(lastBandPayload = lastBandPayload, alertsSentCount = alertsSentCount),
            bandAlert = emittedAlert,
            voicePrompt = if (settings.voiceGuidanceEnabled) voicePrompt else null,
            shouldReroute = shouldReroute,
            justArrived = justArrived,
        )
    }

    private fun evaluateTurnTrigger(stepIdx: Int, distMeters: Double, settings: BandSettings): AlertKind? {
        return when (settings.deliveryMode) {
            BandDeliveryMode.TURN_ONLY -> {
                val keyEnter = "enter_$stepIdx"
                val keyNow = "now_$stepIdx"
                when {
                    distMeters <= 30.0 && settings.checkpointNow && triggeredCheckpoints.add(keyNow) -> AlertKind.TURN_NOW
                    stepIdx != lastAlertStepIdx && triggeredCheckpoints.add(keyEnter) -> {
                        lastAlertStepIdx = stepIdx
                        AlertKind.TURN_FAR
                    }
                    else -> null
                }
            }

            BandDeliveryMode.LIVE_INTERVAL -> {
                val step = settings.liveIntervalMeters.coerceAtLeast(50).toDouble()
                if (distMeters <= 25.0 && triggeredCheckpoints.add("live_now_$stepIdx")) {
                    AlertKind.TURN_NOW
                } else if (abs(traveledM - lastLiveAlertTraveledM) >= step) {
                    lastLiveAlertTraveledM = traveledM
                    if (distMeters <= 80.0) AlertKind.TURN_APPROACH else AlertKind.TURN_FAR
                } else {
                    null
                }
            }

            BandDeliveryMode.SMART_CHECKPOINTS -> {
                val checkpoints = listOfNotNull(
                    if (settings.checkpointNow) 28.0 to ("cp_now" to AlertKind.TURN_NOW) else null,
                    if (settings.checkpoint50m) 60.0 to ("cp_50" to AlertKind.TURN_APPROACH) else null,
                    if (settings.checkpoint100m) 120.0 to ("cp_100" to AlertKind.TURN_APPROACH) else null,
                    if (settings.checkpoint200m) 230.0 to ("cp_200" to AlertKind.TURN_FAR) else null,
                    if (settings.checkpoint500m) 530.0 to ("cp_500" to AlertKind.TURN_FAR) else null,
                )
                for ((threshold, info) in checkpoints) {
                    val (label, kind) = info
                    val key = "${stepIdx}_$label"
                    if (distMeters <= threshold && triggeredCheckpoints.add(key)) {
                        // Also mark coarser checkpoints as passed so we don't emit stale ones
                        if (threshold <= 120.0) {
                            triggeredCheckpoints.add("${stepIdx}_cp_500")
                            triggeredCheckpoints.add("${stepIdx}_cp_200")
                        }
                        if (threshold <= 28.0) {
                            triggeredCheckpoints.add("${stepIdx}_cp_100")
                            triggeredCheckpoints.add("${stepIdx}_cp_50")
                        }
                        return kind
                    }
                }
                if (stepIdx != lastAlertStepIdx) {
                    lastAlertStepIdx = stepIdx
                    if (distMeters > 530.0) return AlertKind.TURN_FAR
                }
                null
            }
        }
    }
}
