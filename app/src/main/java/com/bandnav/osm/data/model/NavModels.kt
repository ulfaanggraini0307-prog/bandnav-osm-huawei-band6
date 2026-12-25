package com.bandnav.osm.data.model

data class GeoCoordinate(
    val lat: Double,
    val lon: Double,
)

enum class TravelProfile(
    val id: String,
    val label: String,
    val shortLabel: String,
    val valhallaCosting: String,
    val osrmProfile: String,
    val avgSpeedKmh: Double,
) {
    MOTORBIKE("motorbike", "Sepeda Motor", "Motor", "motorcycle", "driving", 34.0),
    CAR("car", "Mobil", "Mobil", "auto", "driving", 38.0),
    BICYCLE("bicycle", "Sepeda", "Sepeda", "bicycle", "bike", 15.0),
    FOOT("foot", "Jalan Kaki", "Jalan", "pedestrian", "foot", 4.8),
}

data class RouteOptions(
    val avoidTolls: Boolean = true,
    val avoidHighways: Boolean = false,
    val avoidFerries: Boolean = false,
    val requestAlternatives: Boolean = true,
)

enum class ManeuverType(
    val asciiIcon: String,
    val unicodeIcon: String,
    val actionId: String,
    val shortAction: String,
) {
    DEPART("[MULAI]", "▲", "Mulai jalan", "MULAI"),
    STRAIGHT("[LURUS]", "↑", "Lurus", "LURUS"),
    SLIGHT_LEFT("[SR KIRI]", "↖", "Serong kiri", "SR KIRI"),
    LEFT("[KIRI]", "←", "Belok kiri", "KIRI"),
    SHARP_LEFT("[KR TAJAM]", "↙", "Belok kiri tajam", "KR TJM"),
    SLIGHT_RIGHT("[SR KANAN]", "↗", "Serong kanan", "SR KANAN"),
    RIGHT("[KANAN]", "→", "Belok kanan", "KANAN"),
    SHARP_RIGHT("[KN TAJAM]", "↘", "Belok kanan tajam", "KN TJM"),
    UTURN_LEFT("[PUTAR]", "↩", "Putar balik kiri", "PUTAR"),
    UTURN_RIGHT("[PUTAR]", "↪", "Putar balik kanan", "PUTAR"),
    ROUNDABOUT("[BUNDARAN]", "↻", "Bundaran", "BNDRN"),
    MERGE("[GABUNG]", "⤤", "Gabung jalur", "GABUNG"),
    RAMP_LEFT("[RMP KIRI]", "↖", "Ambil jalur kiri", "RMP KR"),
    RAMP_RIGHT("[RMP KANAN]", "↗", "Ambil jalur kanan", "RMP KN"),
    KEEP_LEFT("[TETAP KIRI]", "↰", "Tetap di kiri", "KIRI"),
    KEEP_RIGHT("[TETAP KANAN]", "↱", "Tetap di kanan", "KANAN"),
    FERRY("[FERI]", "⛴", "Naik feri", "FERI"),
    WAYPOINT("[SINGGAH]", "◆", "Titik singgah", "STOP"),
    ARRIVE("[SAMPAI]", "★", "Tiba di tujuan", "SAMPAI"),
}

data class RouteStep(
    val index: Int,
    val maneuver: ManeuverType,
    val instruction: String,
    val verbalInstruction: String,
    val streetName: String,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val startPoint: GeoCoordinate,
    val beginShapeIndex: Int,
    val endShapeIndex: Int,
    val roundaboutExit: Int? = null,
    val bearingAfter: Double? = null,
) {
    fun actionLabel(): String {
        return if (maneuver == ManeuverType.ROUNDABOUT && roundaboutExit != null && roundaboutExit > 0) {
            "Bundaran keluar ke-$roundaboutExit"
        } else {
            maneuver.actionId
        }
    }

    fun shortActionLabel(): String {
        return if (maneuver == ManeuverType.ROUNDABOUT && roundaboutExit != null && roundaboutExit > 0) {
            "BNDRN #$roundaboutExit"
        } else {
            maneuver.shortAction
        }
    }

    fun asciiIconLabel(): String {
        return if (maneuver == ManeuverType.ROUNDABOUT && roundaboutExit != null && roundaboutExit > 0) {
            "[BUNDARAN $roundaboutExit]"
        } else {
            maneuver.asciiIcon
        }
    }
}

data class NavRoute(
    val id: String,
    val summaryLabel: String,
    val provider: String, // "Valhalla", "OSRM", "GPX", "Offline Kompas"
    val profile: TravelProfile,
    val totalDistanceMeters: Double,
    val totalDurationSeconds: Double,
    val hasToll: Boolean,
    val hasHighway: Boolean,
    val hasFerry: Boolean,
    val geometry: List<GeoCoordinate>,
    val steps: List<RouteStep>,
    val waypoints: List<NamedPlace>,
)

data class NamedPlace(
    val id: String,
    val name: String,
    val subtitle: String,
    val lat: Double,
    val lon: Double,
    val category: String = "",
    val savedAtMs: Long = 0L,
) {
    fun toCoord(): GeoCoordinate = GeoCoordinate(lat, lon)
}

enum class PoiCategory(
    val id: String,
    val label: String,
    val overpassClause: String,
    val badgeColorHex: Long,
) {
    FUEL("fuel", "SPBU", "[\"amenity\"=\"fuel\"]", 0xFFEF4444),
    CHARGING("charging", "Charging", "[\"amenity\"=\"charging_station\"]", 0xFF22C55E),
    PARKING("parking", "Parkir", "[\"amenity\"=\"parking\"]", 0xFF3B82F6),
    MOSQUE("mosque", "Masjid", "[\"amenity\"=\"place_of_worship\"][\"religion\"=\"muslim\"]", 0xFF10B981),
    WORKSHOP("workshop", "Bengkel", "[\"shop\"~\"car_repair|motorcycle_repair\"]", 0xFFF59E0B),
    HOSPITAL("hospital", "RS/Apotek", "[\"amenity\"~\"hospital|clinic|pharmacy\"]", 0xFFEC4899),
    ATM("atm", "ATM/Bank", "[\"amenity\"~\"atm|bank\"]", 0xFF8B5CF6),
    FOOD("food", "Makan/Toko", "[\"amenity\"~\"restaurant|cafe\"]", 0xFFF97316),
}

data class PoiItem(
    val id: String,
    val name: String,
    val category: PoiCategory,
    val coord: GeoCoordinate,
    val distanceMeters: Double,
    val address: String = "",
)

data class SpeedCamera(
    val id: String,
    val coord: GeoCoordinate,
    val maxSpeedKmh: Int?,
    val label: String,
)

data class RoadSpeedLimit(
    val coord: GeoCoordinate,
    val maxSpeedKmh: Int,
    val roadName: String = "",
)

enum class BandTemplateMode(val id: String, val label: String, val desc: String) {
    ASCII_BOLD("ascii", "ASCII Aman", "Bebas kotak □ di semua firmware Band 6"),
    UNICODE_ARROW("unicode", "Panah Unicode", "Simbol ← ↑ → ↩ ringkas & jelas"),
    COMPACT_MOTO("compact", "Ringkas Motor", "1 lirikan super singkat saat berkendara"),
    DETAILED("detail", "Lengkap + ETA", "Jarak, nama jalan, sisa rute, ETA & kecepatan"),
    CUSTOM("custom", "Template Kustom", "Atur sendiri susunan teks notifikasi"),
}

enum class BandDeliveryMode(val id: String, val label: String, val desc: String) {
    SMART_CHECKPOINTS("smart", "Cerdas (Rekomendasi)", "Getar hanya di titik jarak penting agar tidak spam"),
    TURN_ONLY("turn_only", "Hanya Belokan Baru", "Kirim 1x saat masuk segmen belokan & saat dekat"),
    LIVE_INTERVAL("live", "Interval Aktif", "Update berkala tiap jarak/waktu tertentu"),
}

data class BandSettings(
    val templateMode: BandTemplateMode = BandTemplateMode.ASCII_BOLD,
    val deliveryMode: BandDeliveryMode = BandDeliveryMode.SMART_CHECKPOINTS,
    val customTitleTemplate: String = "{icon} {dist} | {speed} km/j",
    val customBodyTemplate: String = "{street}\nBrkt: {next}\nSisa {rem} • ETA {eta}",
    val checkpoint500m: Boolean = true,
    val checkpoint200m: Boolean = true,
    val checkpoint100m: Boolean = true,
    val checkpoint50m: Boolean = true,
    val checkpointNow: Boolean = true,
    val repostCancelDelayMs: Int = 220,
    val liveIntervalMeters: Int = 150,
    val offRouteThresholdMeters: Int = 38,
    val autoReroute: Boolean = true,
    val speedAlertEnabled: Boolean = true,
    val defaultMaxSpeedKmh: Int = 60,
    val overspeedMarginKmh: Int = 5,
    val cameraAlertEnabled: Boolean = true,
    val cameraAlertRadiusMeters: Int = 300,
    val voiceGuidanceEnabled: Boolean = true,
    val useIndonesianVoice: Boolean = true,
    val bridgeExternalNav: Boolean = false,
    val bridgeIncomingCalls: Boolean = false,
    val keepScreenOnHud: Boolean = true,
)

enum class AlertKind(val label: String, val urgent: Boolean) {
    NAV_START("NAV MULAI", true),
    TURN_FAR("PERSIAPAN", false),
    TURN_APPROACH("DEKAT", true),
    TURN_NOW("BELOK", true),
    OFF_ROUTE("KELUAR RUTE", true),
    REROUTING("HITUNG ULANG", true),
    SPEED_LIMIT("CEPAT!", true),
    SPEED_CAMERA("KAMERA!", true),
    ARRIVED("SAMPAI", true),
    TEST("TEST", true),
}

data class BandNotificationPayload(
    val title: String,
    val body: String,
    val alertKind: AlertKind,
    val timestampMs: Long,
    val deduplicationKey: String,
)

data class NavUiState(
    val isNavigating: Boolean = false,
    val isSimulating: Boolean = false,
    val isPaused: Boolean = false,
    val simulationSpeed: Float = 2f,
    val currentCoord: GeoCoordinate? = null,
    val bearingDeg: Float = 0f,
    val speedKmh: Float = 0f,
    val accuracyMeters: Float = 0f,
    val activeRoute: NavRoute? = null,
    val currentStepIndex: Int = 0,
    val currentStep: RouteStep? = null,
    val nextStep: RouteStep? = null,
    val distanceToTurnMeters: Double = 0.0,
    val remainingDistanceMeters: Double = 0.0,
    val remainingDurationSeconds: Double = 0.0,
    val etaMillis: Long = 0L,
    val currentSpeedLimitKmh: Int? = null,
    val isOverspeed: Boolean = false,
    val nearbyCamera: SpeedCamera? = null,
    val nearbyCameraDistanceMeters: Double = 0.0,
    val isOffRoute: Boolean = false,
    val offRouteDistanceMeters: Double = 0.0,
    val isRerouting: Boolean = false,
    val hasArrived: Boolean = false,
    val progressFraction: Float = 0f,
    val lastBandPayload: BandNotificationPayload? = null,
    val alertsSentCount: Int = 0,
    val traveledDistanceMeters: Double = 0.0,
    val elapsedSeconds: Long = 0L,
    val recordedTrack: List<GeoCoordinate> = emptyList(),
)

data class TripRecord(
    val id: String,
    val title: String,
    val profile: TravelProfile,
    val distanceMeters: Double,
    val durationSeconds: Long,
    val startedAtMs: Long,
    val gpxFilePath: String? = null,
)
