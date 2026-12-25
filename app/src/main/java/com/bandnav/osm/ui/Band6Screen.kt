package com.bandnav.osm.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bandnav.osm.data.model.AlertKind
import com.bandnav.osm.data.model.BandDeliveryMode
import com.bandnav.osm.data.model.BandSettings
import com.bandnav.osm.data.model.BandTemplateMode
import com.bandnav.osm.data.model.NavUiState
import com.bandnav.osm.nav.Band6Formatter
import com.bandnav.osm.ui.components.Band6LiveSimulator
import com.bandnav.osm.ui.theme.AmberWarn
import com.bandnav.osm.ui.theme.BgDeep
import com.bandnav.osm.ui.theme.BorderSubtle
import com.bandnav.osm.ui.theme.CyanAccent
import com.bandnav.osm.ui.theme.Emerald
import com.bandnav.osm.ui.theme.SurfaceCard
import com.bandnav.osm.ui.theme.TextMuted
import com.bandnav.osm.ui.theme.TextPrimary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Band6Screen(
    settings: BandSettings,
    navState: NavUiState,
    onUpdateSettings: ((BandSettings) -> BandSettings) -> Unit,
    onSendTestNotification: () -> Unit,
    onTestVoice: () -> Unit,
) {
    val context = LocalContext.current
    val previewPayload = Band6Formatter.formatNavigationAlert(
        state = navState,
        settings = settings,
        alertKind = AlertKind.TEST,
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDeep)
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Spacer(Modifier.height(10.dp))
            Text("Huawei Band 6 Studio", color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Black)
            Text(
                "Simulasi layar AMOLED 194×368 & mesin push anti-spam untuk Huawei Health",
                color = TextMuted,
                fontSize = 12.sp,
            )
        }

        // Live Band 6 Simulator Card
        item {
            Surface(
                color = SurfaceCard,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp, BorderSubtle, RoundedCornerShape(18.dp)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    Band6LiveSimulator(payload = navState.lastBandPayload ?: previewPayload)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Terkirim: ${navState.alertsSentCount}x", color = Emerald, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(
                            "LiteOS Band 6 tidak mendukung install app AppGallery. BandNav OSM mendorong notifikasi kategori MESSAGE + reset jeda otomatis agar layar selalu menyala & bergetar.",
                            color = TextMuted,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                        )
                        Button(
                            onClick = onSendTestNotification,
                            colors = ButtonDefaults.buttonColors(containerColor = Emerald, contentColor = Color(0xFF04140F)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Test Band 6", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = onTestVoice,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Test Suara", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Template Mode Picker
        item {
            SectionCard(title = "Format Tampilan Band 6") {
                BandTemplateMode.entries.forEach { mode ->
                    val selected = settings.templateMode == mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) Emerald.copy(alpha = 0.14f) else Color.Transparent)
                            .border(1.dp, if (selected) Emerald else BorderSubtle, RoundedCornerShape(12.dp))
                            .clickable { onUpdateSettings { it.copy(templateMode = mode) } }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(mode.label, color = if (selected) Emerald else TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(mode.desc, color = TextMuted, fontSize = 11.sp)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }

                if (settings.templateMode == BandTemplateMode.CUSTOM) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Token: {icon} {uicon} {action} {dist} {street} {next} {eta} {rem} {speed} {limit} {bearing} {step}",
                        color = CyanAccent,
                        fontSize = 10.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = settings.customTitleTemplate,
                        onValueChange = { v -> onUpdateSettings { it.copy(customTitleTemplate = v) } },
                        label = { Text("Template Judul") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = settings.customBodyTemplate,
                        onValueChange = { v -> onUpdateSettings { it.copy(customBodyTemplate = v) } },
                        label = { Text("Template Isi") },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // Delivery Mode & Checkpoints
        item {
            SectionCard(title = "Ritme Getaran & Checkpoint") {
                BandDeliveryMode.entries.forEach { mode ->
                    val selected = settings.deliveryMode == mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) CyanAccent.copy(alpha = 0.14f) else Color.Transparent)
                            .border(1.dp, if (selected) CyanAccent else BorderSubtle, RoundedCornerShape(10.dp))
                            .clickable { onUpdateSettings { it.copy(deliveryMode = mode) } }
                            .padding(10.dp),
                    ) {
                        Column {
                            Text(mode.label, color = if (selected) CyanAccent else TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(mode.desc, color = TextMuted, fontSize = 11.sp)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }

                if (settings.deliveryMode == BandDeliveryMode.SMART_CHECKPOINTS) {
                    Spacer(Modifier.height(6.dp))
                    Text("Titik Jarak Pemicu Getar", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CpChip("500m", settings.checkpoint500m) { onUpdateSettings { s -> s.copy(checkpoint500m = !s.checkpoint500m) } }
                        CpChip("200m", settings.checkpoint200m) { onUpdateSettings { s -> s.copy(checkpoint200m = !s.checkpoint200m) } }
                        CpChip("100m", settings.checkpoint100m) { onUpdateSettings { s -> s.copy(checkpoint100m = !s.checkpoint100m) } }
                        CpChip("50m", settings.checkpoint50m) { onUpdateSettings { s -> s.copy(checkpoint50m = !s.checkpoint50m) } }
                        CpChip("Belok!", settings.checkpointNow) { onUpdateSettings { s -> s.copy(checkpointNow = !s.checkpointNow) } }
                    }
                } else if (settings.deliveryMode == BandDeliveryMode.LIVE_INTERVAL) {
                    Text("Interval update: tiap ${settings.liveIntervalMeters} meter", color = TextPrimary, fontSize = 12.sp)
                    Slider(
                        value = settings.liveIntervalMeters.toFloat(),
                        onValueChange = { v -> onUpdateSettings { it.copy(liveIntervalMeters = v.toInt()) } },
                        valueRange = 50f..500f,
                        colors = SliderDefaults.colors(thumbColor = Emerald, activeTrackColor = Emerald),
                    )
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    "Jeda cancel+repost Huawei Health: ${settings.repostCancelDelayMs} ms",
                    color = TextPrimary,
                    fontSize = 12.sp,
                )
                Text(
                    "Membantu Band 6 mendeteksi notifikasi baru tanpa dianggap duplikat.",
                    color = TextMuted,
                    fontSize = 10.sp,
                )
                Slider(
                    value = settings.repostCancelDelayMs.toFloat(),
                    onValueChange = { v -> onUpdateSettings { it.copy(repostCancelDelayMs = v.toInt()) } },
                    valueRange = 0f..500f,
                    colors = SliderDefaults.colors(thumbColor = CyanAccent, activeTrackColor = CyanAccent),
                )
            }
        }

        // Safety, Reroute & Voice
        item {
            SectionCard(title = "Reroute, Kecepatan, Kamera & Suara") {
                SettingSwitch("Auto-Reroute saat keluar jalur", "Hitung ulang rute OSM otomatis", settings.autoReroute) {
                    onUpdateSettings { s -> s.copy(autoReroute = it) }
                }
                Text("Batas off-route: ${settings.offRouteThresholdMeters} meter", color = TextMuted, fontSize = 11.sp)
                Slider(
                    value = settings.offRouteThresholdMeters.toFloat(),
                    onValueChange = { v -> onUpdateSettings { it.copy(offRouteThresholdMeters = v.toInt()) } },
                    valueRange = 20f..120f,
                    colors = SliderDefaults.colors(thumbColor = AmberWarn, activeTrackColor = AmberWarn),
                )
                SettingSwitch("Peringatan Batas Kecepatan", "Default maks ${settings.defaultMaxSpeedKmh} km/j (jika OSM kosong)", settings.speedAlertEnabled) {
                    onUpdateSettings { s -> s.copy(speedAlertEnabled = it) }
                }
                if (settings.speedAlertEnabled) {
                    Slider(
                        value = settings.defaultMaxSpeedKmh.toFloat(),
                        onValueChange = { v -> onUpdateSettings { it.copy(defaultMaxSpeedKmh = v.toInt()) } },
                        valueRange = 30f..120f,
                    )
                }
                SettingSwitch("Peringatan Kamera Kecepatan (OSM)", "Getar ${settings.cameraAlertRadiusMeters}m sebelum kamera", settings.cameraAlertEnabled) {
                    onUpdateSettings { s -> s.copy(cameraAlertEnabled = it) }
                }
                SettingSwitch("Panduan Suara (TTS)", "Tetap bersuara saat layar HP mati", settings.voiceGuidanceEnabled) {
                    onUpdateSettings { s -> s.copy(voiceGuidanceEnabled = it) }
                }
                SettingSwitch("Bahasa Suara Indonesia (id-ID)", "Matikan untuk English", settings.useIndonesianVoice) {
                    onUpdateSettings { s -> s.copy(useIndonesianVoice = it) }
                }
            }
        }

        // Optional Bridge (Google Maps/Waze/OsmAnd + VoIP Calls)
        item {
            SectionCard(title = "Bridge Eksternal & Panggilan (Opsional)") {
                SettingSwitch(
                    "Bridge Google Maps / Waze / OsmAnd",
                    "Teruskan notifikasi belokan dari app lain ke Band 6",
                    settings.bridgeExternalNav,
                ) { onUpdateSettings { s -> s.copy(bridgeExternalNav = it) } }

                SettingSwitch(
                    "Notifikasi Panggilan VoIP ke Band 6",
                    "WhatsApp, Telegram, Messenger, Zalo, Viber, LINE, Signal",
                    settings.bridgeIncomingCalls,
                ) { onUpdateSettings { s -> s.copy(bridgeIncomingCalls = it) } }

                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Akses Notif", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                                context.startActivity(intent)
                            }.onFailure {
                                runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Anti-Kill", fontSize = 11.sp)
                    }
                }
            }
        }

        // Huawei Health Setup Guide
        item {
            SectionCard(title = "Checklist Setup Huawei Band 6") {
                val steps = listOf(
                    "1. Buka Huawei Health → Perangkat → Huawei Band 6 → Notifikasi.",
                    "2. Aktifkan sakelar Notifikasi, lalu centang 'BandNav OSM'.",
                    "3. Di Pengaturan HP → Baterai → Kelola manual untuk BandNav OSM & Huawei Health (Izinkan latar belakang).",
                    "4. Matikan 'Jangan Ganggu' di Band 6 & tekan 'Test Band 6' di atas untuk cek apakah panah terbaca rapi.",
                    "5. Jika panah Unicode muncul kotak (□), gunakan preset 'ASCII Aman'.",
                )
                steps.forEach { line ->
                    Text(line, color = TextPrimary, fontSize = 12.sp, lineHeight = 17.sp)
                    Spacer(Modifier.height(4.dp))
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Surface(
        color = SurfaceCard,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, BorderSubtle, RoundedCornerShape(16.dp)),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, color = Emerald, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun SettingSwitch(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = TextMuted, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF04140F), checkedTrackColor = Emerald),
        )
    }
}

@Composable
private fun CpChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontSize = 11.sp) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = Emerald,
            selectedLabelColor = Color(0xFF04140F),
        ),
    )
}
