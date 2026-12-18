package id.laprax.linefollower.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.laprax.linefollower.LfViewModel
import id.laprax.linefollower.SavedPlan
import id.laprax.linefollower.ble.LfBle
import id.laprax.linefollower.ble.Protocol
import id.laprax.linefollower.ble.Protocol.Turn
import java.util.Locale
import kotlin.math.abs

private val GREEN = Color(0xFF3FB950)
private val RED = Color(0xFFF06458)
private val AMBER = Color(0xFFE9B44C)
private val TEAL = Color(0xFF6FB3A0)

private enum class TabKind { CONNECT, CALIB, ROUTE, RUN, TUNE }

@Composable
fun LfApp(vm: LfViewModel, onNeedPermission: () -> Unit) {
    val state by vm.state.collectAsState()
    var tab by remember { mutableIntStateOf(0) }

    val tabs = listOf(
        "Hubung" to TabKind.CONNECT,
        "Kalibrasi" to TabKind.CALIB,
        "Route" to TabKind.ROUTE,
        "Jalan" to TabKind.RUN,
        "Tuning" to TabKind.TUNE,
    )

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { Header(state) },
        bottomBar = {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp,
                ) {
                    tabs.forEachIndexed { index, (title, kind) ->
                        val selected = index == tab
                        NavigationBarItem(
                            selected = selected,
                            onClick = { tab = index },
                            icon = {
                                NavTabIcon(
                                    kind = kind,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            },
                            label = {
                                Text(
                                    text = title,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            ),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (tab) {
                0 -> ConnectTab(state, vm, onNeedPermission)
                1 -> CalibTab(state, vm)
                2 -> RouteTab(state, vm)
                3 -> RunTab(state, vm)
                else -> TuneTab(state, vm)
            }
        }
    }
}

// ------------------------------------------------------------------ header

@Composable
private fun Header(state: LfViewModel.UiState) {
    val (label, color) = when (val c = state.connection) {
        is LfBle.State.Connected -> c.name to GREEN
        is LfBle.State.Connecting -> "Menyambung ${c.name}" to AMBER
        LfBle.State.Scanning -> "Mencari..." to AMBER
        is LfBle.State.Failed -> c.reason to RED
        LfBle.State.Idle -> "Terputus" to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "LF Dashboard",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    state.firmware?.let { "Firmware v$it" } ?: "Line Follower BLE",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Surface(
                color = color.copy(alpha = 0.14f),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
            ) {
                Row(
                    Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .background(color, CircleShape)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = color,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

// -------------------------------------------------------------- hubungkan

@Composable
private fun ConnectTab(
    state: LfViewModel.UiState,
    vm: LfViewModel,
    onNeedPermission: () -> Unit,
) {
    val isScanning = state.connection is LfBle.State.Scanning
    val connectingName = (state.connection as? LfBle.State.Connecting)?.name

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        if (state.connected) {
            val name = (state.connection as? LfBle.State.Connected)?.name ?: "LF"
            Card(
                Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
                border = BorderStroke(1.dp, GREEN.copy(alpha = 0.45f)),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(10.dp)
                                .background(GREEN, CircleShape)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            name,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        state.firmware?.let { fw ->
                            PillBadge("v$fw", TEAL)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Terhubung via BLE. Kalibrasi, route, dan kontrol robot siap digunakan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    OutlinedButton(
                        onClick = { vm.disconnect() },
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, RED.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = RED),
                    ) {
                        Text("Putuskan Koneksi")
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        if (state.connection is LfBle.State.Failed) {
            Banner("Koneksi gagal: ${(state.connection as LfBle.State.Failed).reason}", RED)
            Spacer(Modifier.height(12.dp))
        }

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = {
                    if (isScanning) {
                        vm.stopScan()
                    } else if (!vm.hasPermissions()) {
                        onNeedPermission()
                    } else {
                        vm.scan()
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = MaterialTheme.shapes.medium,
                colors = if (isScanning) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
            ) {
                if (isScanning) {
                    CircularProgressIndicator(
                        Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = AMBER,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Mencari Robot... (Ketuk untuk berhenti)")
                } else {
                    Text("Cari Robot", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "PERANGKAT TERDETEKSI",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (state.devices.isNotEmpty()) {
                Text(
                    "${state.devices.size} ditemukan",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        if (state.devices.isEmpty()) {
            Card(
                Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BluetoothRadarIcon(
                        color = if (isScanning) AMBER else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(36.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (isScanning) "Memindai perangkat LF-*..." else "Belum ada robot ditemukan",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Pastikan robot menyala dan Bluetooth aktif, lalu tekan Cari Robot.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(state.devices, key = { _, d -> d.address }) { _, device ->
                    val isThisConnecting = connectingName == device.name
                    Card(
                        Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RssiBars(
                                rssi = device.rssi,
                                modifier = Modifier.size(width = 20.dp, height = 16.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    device.name,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${device.address}  •  ${device.rssi} dBm",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            FilledTonalButton(
                                onClick = { vm.connect(device.address) },
                                enabled = connectingName == null,
                                shape = MaterialTheme.shapes.small,
                            ) {
                                if (isThisConnecting) {
                                    CircularProgressIndicator(
                                        Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Text("Sambung")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------- kalibrasi

@Composable
private fun CalibTab(state: LfViewModel.UiState, vm: LfViewModel) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Panduan langkah ringkas
        Card(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Langkah Kalibrasi", style = MaterialTheme.typography.titleSmall)
                StepRow("1", "Taruh sensor di atas kertas putih, tekan Simpan PUTIH.")
                StepRow("2", "Taruh sensor di atas garis hitam, tekan Simpan HITAM.")
                StepRow("3", "Pastikan status valid, lalu tekan Simpan ke Robot.")
            }
        }

        // Sensor Live Card
        SensorLiveCard(frame = state.frame, calib = state.calib, height = 136.dp)

        // Tombol aksi kalibrasi
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(
                onClick = { vm.markWhite() },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                Box(
                    Modifier
                        .size(10.dp)
                        .background(Color(0xFFF0F4F8), CircleShape)
                )
                Spacer(Modifier.width(8.dp))
                Text("Simpan PUTIH", fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            FilledTonalButton(
                onClick = { vm.markBlack() },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = Color(0xFF0A0D12),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Box(
                    Modifier
                        .size(10.dp)
                        .background(Color(0xFF1F2630), CircleShape)
                        .border(1.dp, MaterialTheme.colorScheme.onSurfaceVariant, CircleShape)
                )
                Spacer(Modifier.width(8.dp))
                Text("Simpan HITAM", fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }

        Button(
            onClick = { vm.saveCalib() },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            enabled = state.calibValid == true,
            shape = MaterialTheme.shapes.medium,
        ) {
            Text("Simpan ke Robot", fontWeight = FontWeight.SemiBold)
        }

        var confirmResetCalib by remember { mutableStateOf(false) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { vm.requestCalib() },
                modifier = Modifier.weight(1f),
                enabled = state.connected,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Text("Baca dari Robot", fontSize = 13.sp)
            }
            OutlinedButton(
                onClick = { confirmResetCalib = true },
                modifier = Modifier.weight(1f),
                enabled = state.connected,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, RED.copy(alpha = 0.45f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = RED),
            ) {
                Text("Reset Kalibrasi", fontSize = 13.sp)
            }
        }
        if (confirmResetCalib) {
            ConfirmResetDialog(
                title = "Reset Kalibrasi ke Default?",
                message = "Data kalibrasi (Min, Max, Threshold) di robot dan memori NVS akan dikosongkan ke default.",
                onConfirm = {
                    confirmResetCalib = false
                    vm.resetCalib()
                },
                onDismiss = { confirmResetCalib = false },
            )
        }

        when (state.calibValid) {
            true -> Banner("Kalibrasi valid — siap disimpan atau dijalankan", GREEN)
            false -> Banner("Belum valid — span terlalu kecil (< 50) di salah satu kanal", RED)
            null -> Banner("Kalibrasi belum dibaca dari robot", MaterialTheme.colorScheme.onSurfaceVariant)
        }

        // Threshold Global (semua kanal sekaligus)
        var globalThrText by remember(state.calib[1]?.thr) {
            mutableStateOf((state.calib[1]?.thr ?: 420).toString())
        }
        Card(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Threshold Hitam Global (0–1000)", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Atur ambang batas deteksi garis hitam untuk semua sensor sekaligus, atau ketuk S1–S8 di bawah untuk kalibrasi/threshold per sensor.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = globalThrText,
                        onValueChange = { s -> globalThrText = s.filter { it.isDigit() }.take(4) },
                        label = { Text("Threshold") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(
                        onClick = {
                            val v = (globalThrText.toIntOrNull() ?: 420).coerceIn(50, 950)
                            globalThrText = v.toString()
                            vm.setThresholdAll(v)
                        },
                        enabled = state.connected,
                        modifier = Modifier.height(52.dp),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text("Set Semua")
                    }
                }
            }
        }

        if (state.calib.isNotEmpty() || state.frame != null) {
            var selectedCh by remember { mutableStateOf<Int?>(null) }
            Card(
                Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Detail & Kalibrasi Per Sensor",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "Ketuk S1–S8 untuk edit",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth()) {
                        Cell("CH", 0.55f, true)
                        Cell("RAW", 0.9f, true)
                        Cell("MIN", 0.85f, true)
                        Cell("MAX", 0.85f, true)
                        Cell("SPAN", 0.85f, true)
                        Cell("THR", 0.75f, true)
                    }
                    HorizontalDivider(
                        Modifier.padding(vertical = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    (1..8).forEach { ch ->
                        val row = state.calib[ch] ?: Protocol.CalibRow(ch, 0, 4095, 0, 420)
                        val liveRaw = state.frame?.raw?.getOrNull(ch - 1)
                        val ok = row.span >= 50
                        val expanded = selectedCh == ch
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (expanded) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                                .clickable { selectedCh = if (expanded) null else ch }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Cell("S$ch", 0.55f, false, MaterialTheme.colorScheme.primary)
                            Cell(liveRaw?.toString() ?: "-", 0.9f, false, TEAL)
                            Cell(row.min.toString(), 0.85f, false)
                            Cell(row.max.toString(), 0.85f, false)
                            Cell(row.span.toString(), 0.85f, false, if (ok) GREEN else RED)
                            Cell(row.thr.toString(), 0.75f, false, AMBER)
                        }

                        if (expanded) {
                            var minText by remember(ch, row.min) { mutableStateOf(row.min.toString()) }
                            var maxText by remember(ch, row.max) { mutableStateOf(row.max.toString()) }
                            var thrText by remember(ch, row.thr) { mutableStateOf(row.thr.toString()) }

                            Surface(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Column(
                                    Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            "Kalibrasi & Threshold S$ch",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (liveRaw != null) {
                                            PillBadge("RAW $liveRaw", TEAL)
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { vm.markWhiteChannel(ch) },
                                            enabled = state.connected,
                                            modifier = Modifier.weight(1f),
                                            shape = MaterialTheme.shapes.small,
                                        ) {
                                            Text("Ambil Putih S$ch", fontSize = 12.sp)
                                        }
                                        OutlinedButton(
                                            onClick = { vm.markBlackChannel(ch) },
                                            enabled = state.connected,
                                            modifier = Modifier.weight(1f),
                                            shape = MaterialTheme.shapes.small,
                                        ) {
                                            Text("Ambil Hitam S$ch", fontSize = 12.sp)
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedTextField(
                                            value = minText,
                                            onValueChange = { s -> minText = s.filter { it.isDigit() }.take(4) },
                                            label = { Text("Min") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            modifier = Modifier.weight(1f),
                                        )
                                        OutlinedTextField(
                                            value = maxText,
                                            onValueChange = { s -> maxText = s.filter { it.isDigit() }.take(4) },
                                            label = { Text("Max") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            modifier = Modifier.weight(1f),
                                        )
                                        OutlinedTextField(
                                            value = thrText,
                                            onValueChange = { s -> thrText = s.filter { it.isDigit() }.take(4) },
                                            label = { Text("Thr") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            val mn = (minText.toIntOrNull() ?: row.min).coerceIn(0, 4095)
                                            val mx = (maxText.toIntOrNull() ?: row.max).coerceIn(0, 4095)
                                            val th = (thrText.toIntOrNull() ?: row.thr).coerceIn(50, 950)
                                            vm.setCalibChannel(ch, mn, mx, th)
                                        },
                                        enabled = state.connected,
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = MaterialTheme.shapes.small,
                                    ) {
                                        Text("Terapkan S$ch (Jangan lupa Simpan ke Robot)")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepRow(num: String, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(20.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                num,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ------------------------------------------------------------------ route

@Composable
private fun RouteTab(state: LfViewModel.UiState, vm: LfViewModel) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Sisi start segmented selector
        Card(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Sisi Start", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Arah awal robot di lintasan",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SideSegment("KIRI", selected = state.side == 'L') {
                        if (state.side != 'L') vm.setSide('L')
                    }
                    SideSegment("KANAN", selected = state.side == 'R') {
                        if (state.side != 'R') vm.setSide('R')
                    }
                }
            }
        }

        // Plan tersimpan lokal di HP
        SavedPlansCard(state = state, vm = vm)

        // D-Pad tambah persimpangan
        Card(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "Tambah Persimpangan",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                val routeFull = state.route.size >= LfViewModel.MAX_ROUTE
                TurnButton("↑", "Lurus", MaterialTheme.colorScheme.primary, enabled = !routeFull) {
                    vm.addTurn(Turn.STRAIGHT)
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TurnButton("←", "Kiri", MaterialTheme.colorScheme.primary, enabled = !routeFull) {
                        vm.addTurn(Turn.LEFT)
                    }
                    TurnButton("→", "Kanan", MaterialTheme.colorScheme.primary, enabled = !routeFull) {
                        vm.addTurn(Turn.RIGHT)
                    }
                }
                Spacer(Modifier.height(8.dp))
                TurnButton("↓", "Finish", GREEN, enabled = !routeFull) {
                    vm.addTurn(Turn.FINISH)
                }
            }
        }

        // Urutan route
        Card(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.padding(14.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Urutan Langkah",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    PillBadge("${state.route.size}/${LfViewModel.MAX_ROUTE} langkah", if (state.route.size >= LfViewModel.MAX_ROUTE) RED else AMBER)
                }

                if (state.route.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        itemsIndexed(state.route) { idx, turn ->
                            Surface(
                                color = turnColor(turn).copy(alpha = 0.14f),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, turnColor(turn).copy(alpha = 0.35f)),
                            ) {
                                Text(
                                    "${idx + 1}:${symbol(turn)}",
                                    Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    color = turnColor(turn),
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                if (state.route.isEmpty()) {
                    Text(
                        "Belum ada langkah. Gunakan tombol arah di atas atau muat dari robot.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    var expandedJunction by remember { mutableStateOf<Int?>(null) }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.route.forEachIndexed { index, turn ->
                            val tint = turnColor(turn)
                            val jt = state.junctionTimings[index] ?: Protocol.JunctionTiming()
                            val expanded = expandedJunction == index
                            val isTurnStep = turn == Turn.LEFT || turn == Turn.RIGHT
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = MaterialTheme.shapes.small,
                                border = if (jt.isCustom) BorderStroke(1.dp, AMBER.copy(alpha = 0.5f)) else null,
                            ) {
                                Column(Modifier.fillMaxWidth()) {
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = isTurnStep) {
                                                expandedJunction = if (expanded) null else index
                                            }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            "${index + 1}",
                                            modifier = Modifier.width(24.dp),
                                            fontSize = 12.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Box(
                                            Modifier
                                                .size(26.dp)
                                                .background(tint.copy(alpha = 0.16f), RoundedCornerShape(6.dp)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                symbol(turn),
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = tint,
                                            )
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                label(turn),
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Medium,
                                            )
                                            if (jt.isCustom) {
                                                val parts = buildList {
                                                    if (jt.pre >= 0) add("pre:${jt.pre}")
                                                    if (jt.tmin >= 0) add("tmin:${jt.tmin}")
                                                    if (jt.brk >= 0) add("brk:${jt.brk}")
                                                    if (jt.tto >= 0) add("tto:${jt.tto}")
                                                    if (jt.pwm >= 0) add("pwm:${jt.pwm}")
                                                    if (jt.pbrk == 0) add("pbrk:OFF")
                                                    else if (jt.pbrk > 0) add("pbrk:${jt.pbrk}")
                                                }
                                                Text(
                                                    parts.joinToString(" "),
                                                    fontSize = 10.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = AMBER,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        if (isTurnStep) {
                                            MiniButton(
                                                text = if (expanded) "▴" else "▾",
                                                tint = if (jt.isCustom || expanded) AMBER else MaterialTheme.colorScheme.onSurfaceVariant,
                                            ) {
                                                expandedJunction = if (expanded) null else index
                                            }
                                            Spacer(Modifier.width(4.dp))
                                        }
                                        MiniButton("↑", enabled = index > 0) {
                                            if (expandedJunction == index) expandedJunction = index - 1
                                            vm.moveTurn(index, -1)
                                        }
                                        Spacer(Modifier.width(4.dp))
                                        MiniButton("↓", enabled = index < state.route.lastIndex) {
                                            if (expandedJunction == index) expandedJunction = index + 1
                                            vm.moveTurn(index, 1)
                                        }
                                        Spacer(Modifier.width(4.dp))
                                        MiniButton("✕", tint = RED) {
                                            if (expandedJunction == index) expandedJunction = null
                                            vm.removeTurn(index)
                                        }
                                    }

                                    if (expanded && isTurnStep) {
                                        var preTxt by remember(index, jt.pre) { mutableStateOf(if (jt.pre >= 0) jt.pre.toString() else "") }
                                        var tminTxt by remember(index, jt.tmin) { mutableStateOf(if (jt.tmin >= 0) jt.tmin.toString() else "") }
                                        var brkTxt by remember(index, jt.brk) { mutableStateOf(if (jt.brk >= 0) jt.brk.toString() else "") }
                                        var ttoTxt by remember(index, jt.tto) { mutableStateOf(if (jt.tto >= 0) jt.tto.toString() else "") }
                                        var pwmTxt by remember(index, jt.pwm) { mutableStateOf(if (jt.pwm >= 0) jt.pwm.toString() else "") }
                                        // pbrkMode: -1 = Global, 0 = OFF, 1 = ON
                                        var pbrkMode by remember(index, jt.pbrk) {
                                            mutableIntStateOf(
                                                when {
                                                    jt.pbrk < 0 -> -1
                                                    jt.pbrk == 0 -> 0
                                                    else -> 1
                                                }
                                            )
                                        }
                                        var pbrkMsTxt by remember(index, jt.pbrk) {
                                            mutableStateOf(
                                                if (jt.pbrk > 0) jt.pbrk.toString() else state.timing.preBrakeMs.toString()
                                            )
                                        }

                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                        Column(
                                            Modifier
                                                .fillMaxWidth()
                                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.65f))
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text(
                                                "Timing Belok J${index + 1} (kosong = ikut global)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                OutlinedTextField(
                                                    value = preTxt,
                                                    onValueChange = { s -> preTxt = s.filter { it.isDigit() }.take(4) },
                                                    label = { Text("pre", fontSize = 11.sp) },
                                                    placeholder = { Text("${state.timing.pre}", fontSize = 12.sp) },
                                                    singleLine = true,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                    modifier = Modifier.weight(1f),
                                                )
                                                OutlinedTextField(
                                                    value = tminTxt,
                                                    onValueChange = { s -> tminTxt = s.filter { it.isDigit() }.take(4) },
                                                    label = { Text("tmin", fontSize = 11.sp) },
                                                    placeholder = { Text("${state.timing.tmin}", fontSize = 12.sp) },
                                                    singleLine = true,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                    modifier = Modifier.weight(1f),
                                                )
                                                OutlinedTextField(
                                                    value = brkTxt,
                                                    onValueChange = { s -> brkTxt = s.filter { it.isDigit() }.take(3) },
                                                    label = { Text("brk", fontSize = 11.sp) },
                                                    placeholder = { Text("${state.timing.brk}", fontSize = 12.sp) },
                                                    singleLine = true,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                OutlinedTextField(
                                                    value = ttoTxt,
                                                    onValueChange = { s -> ttoTxt = s.filter { it.isDigit() }.take(4) },
                                                    label = { Text("tto (ms)", fontSize = 11.sp) },
                                                    placeholder = { Text("${state.timing.tto}", fontSize = 12.sp) },
                                                    singleLine = true,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                    modifier = Modifier.weight(1f),
                                                )
                                                OutlinedTextField(
                                                    value = pwmTxt,
                                                    onValueChange = { s -> pwmTxt = s.filter { it.isDigit() }.take(3) },
                                                    label = { Text("Turn PWM", fontSize = 11.sp) },
                                                    placeholder = { Text("${state.timing.turnPwm}", fontSize = 12.sp) },
                                                    singleLine = true,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text(
                                                    "Rem Sblm Belok",
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                                Row(
                                                    Modifier
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                                        .padding(3.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                ) {
                                                    SideSegment("Global", selected = pbrkMode == -1) { pbrkMode = -1 }
                                                    SideSegment("ON", selected = pbrkMode == 1) { pbrkMode = 1 }
                                                    SideSegment("OFF", selected = pbrkMode == 0) { pbrkMode = 0 }
                                                }
                                            }
                                            if (pbrkMode == 1) {
                                                OutlinedTextField(
                                                    value = pbrkMsTxt,
                                                    onValueChange = { s -> pbrkMsTxt = s.filter { it.isDigit() }.take(3) },
                                                    label = { Text("Durasi rem sblm belok J${index + 1} (ms)", fontSize = 11.sp) },
                                                    placeholder = { Text("${state.timing.preBrakeMs}", fontSize = 12.sp) },
                                                    singleLine = true,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OutlinedButton(
                                                    onClick = {
                                                        preTxt = ""
                                                        tminTxt = ""
                                                        brkTxt = ""
                                                        ttoTxt = ""
                                                        pwmTxt = ""
                                                        pbrkMode = -1
                                                        pbrkMsTxt = state.timing.preBrakeMs.toString()
                                                        vm.updateJunctionTiming(index, Protocol.JunctionTiming())
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                    shape = MaterialTheme.shapes.small,
                                                ) {
                                                    Text("Reset Global", fontSize = 12.sp)
                                                }
                                                Button(
                                                    onClick = {
                                                        val pbrkVal = when (pbrkMode) {
                                                            0 -> 0
                                                            1 -> (pbrkMsTxt.toIntOrNull() ?: state.timing.preBrakeMs).coerceIn(1, 500)
                                                            else -> -1
                                                        }
                                                        val updated = Protocol.JunctionTiming(
                                                            pre = preTxt.toIntOrNull()?.coerceIn(0, 800) ?: -1,
                                                            tmin = tminTxt.toIntOrNull()?.coerceIn(0, 1500) ?: -1,
                                                            brk = brkTxt.toIntOrNull()?.coerceIn(0, 500) ?: -1,
                                                            tto = ttoTxt.toIntOrNull()?.coerceIn(300, 5000) ?: -1,
                                                            pwm = pwmTxt.toIntOrNull()?.coerceIn(120, 900) ?: -1,
                                                            pbrk = pbrkVal,
                                                        )
                                                        vm.updateJunctionTiming(index, updated)
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                    shape = MaterialTheme.shapes.small,
                                                ) {
                                                    Text("Simpan J${index + 1}", fontSize = 12.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Tombol kirim, muat, kosongkan
        Button(
            onClick = { vm.sendRoute() },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = MaterialTheme.shapes.medium,
        ) {
            Text("Kirim + Simpan ke Robot", fontWeight = FontWeight.SemiBold)
        }
        var confirmResetRoute by remember { mutableStateOf(false) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { vm.requestRoute() },
                modifier = Modifier.weight(1f),
                enabled = state.connected,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Text("Muat dari Robot", fontSize = 13.sp)
            }
            OutlinedButton(
                onClick = { vm.clearRoute() },
                modifier = Modifier.weight(1f),
                enabled = state.route.isNotEmpty(),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Text("Kosongkan", fontSize = 13.sp)
            }
        }
        OutlinedButton(
            onClick = { confirmResetRoute = true },
            modifier = Modifier.fillMaxWidth(),
            enabled = state.connected,
            shape = MaterialTheme.shapes.medium,
            border = BorderStroke(1.dp, RED.copy(alpha = 0.45f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = RED),
        ) {
            Text("Reset Route ke Default", fontSize = 13.sp)
        }
        if (confirmResetRoute) {
            ConfirmResetDialog(
                title = "Reset Route ke Default?",
                message = "Urutan persimpangan di robot dan memori NVS akan dikembalikan ke route bawaan firmware.",
                onConfirm = {
                    confirmResetRoute = false
                    vm.resetRoute()
                },
                onDismiss = { confirmResetRoute = false },
            )
        }
    }
}

@Composable
private fun SavedPlansCard(state: LfViewModel.UiState, vm: LfViewModel) {
    var showSaveDialog by remember { mutableStateOf(false) }
    var planNameText by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<SavedPlan?>(null) }

    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Plan Tersimpan (HP)", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Simpan kombinasi sisi, route & timing per junction",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = {
                        planNameText = "Plan ${state.savedPlans.size + 1}"
                        showSaveDialog = true
                    },
                    enabled = state.route.isNotEmpty(),
                    shape = MaterialTheme.shapes.small,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text("+ Simpan", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            if (state.savedPlans.isEmpty()) {
                Text(
                    "Belum ada plan tersimpan. Susun route di bawah lalu ketuk + Simpan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.savedPlans.forEach { plan ->
                        val customCount = plan.junctionTimings.values.count { it.isCustom }
                        val preview = plan.route.joinToString(",") { it.code.toString() }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        plan.name,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    PillBadge("Sisi ${plan.side}", TEAL)
                                    if (customCount > 0) {
                                        Spacer(Modifier.width(4.dp))
                                        PillBadge("${customCount}J custom", AMBER)
                                    }
                                }
                                Text(
                                    preview,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = { vm.loadPlan(plan.id) },
                                        modifier = Modifier.weight(1f),
                                        shape = MaterialTheme.shapes.small,
                                        contentPadding = PaddingValues(vertical = 4.dp),
                                    ) {
                                        Text("Muat", fontSize = 12.sp)
                                    }
                                    Button(
                                        onClick = { vm.uploadPlan(plan.id) },
                                        enabled = state.connected,
                                        modifier = Modifier.weight(1.3f),
                                        shape = MaterialTheme.shapes.small,
                                        contentPadding = PaddingValues(vertical = 4.dp),
                                    ) {
                                        Text("Upload ke Robot", fontSize = 12.sp)
                                    }
                                    MiniButton("✕", tint = RED) {
                                        pendingDelete = plan
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Simpan Plan di HP") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Menyimpan sisi start (${state.side}), ${state.route.size} langkah route, dan timing per junction saat ini. Nama yang sama akan menimpa plan lama.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = planNameText,
                        onValueChange = { planNameText = it.take(32) },
                        label = { Text("Nama Plan") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.saveCurrentPlan(planNameText)
                    showSaveDialog = false
                }) {
                    Text("Simpan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) {
                    Text("Batal")
                }
            },
        )
    }

    pendingDelete?.let { plan ->
        ConfirmResetDialog(
            title = "Hapus Plan '${plan.name}'?",
            message = "Plan akan dihapus dari penyimpanan HP. Route yang sedang aktif di robot tidak ikut terhapus.",
            onConfirm = {
                vm.deletePlan(plan.id)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

@Composable
private fun SideSegment(text: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        label = "sideBg",
    )
    val fg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "sideFg",
    )
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
        )
    }
}

@Composable
private fun TurnButton(symbol: String, label: String, accent: Color, enabled: Boolean = true, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledTonalButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.size(64.dp),
            shape = MaterialTheme.shapes.medium,
            contentPadding = PaddingValues(0.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = accent.copy(alpha = 0.16f),
                contentColor = accent,
            ),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.38f)),
        ) {
            Text(symbol, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            label,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MiniButton(
    text: String,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(width = 34.dp, height = 30.dp),
        shape = RoundedCornerShape(6.dp),
        contentPadding = PaddingValues(0.dp),
        border = BorderStroke(
            1.dp,
            if (enabled) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant,
        ),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = tint),
    ) {
        Text(text, fontSize = 12.sp)
    }
}

private fun turnColor(turn: Turn) = when (turn) {
    Turn.STRAIGHT -> AMBER
    Turn.LEFT -> TEAL
    Turn.RIGHT -> Color(0xFF7AA2F7)
    Turn.FINISH -> GREEN
}

private fun symbol(turn: Turn) = when (turn) {
    Turn.STRAIGHT -> "↑"
    Turn.LEFT -> "←"
    Turn.RIGHT -> "→"
    Turn.FINISH -> "↓"
}

private fun label(turn: Turn) = when (turn) {
    Turn.STRAIGHT -> "Lurus"
    Turn.LEFT -> "Kiri"
    Turn.RIGHT -> "Kanan"
    Turn.FINISH -> "Finish"
}

// -------------------------------------------------------------------- jalan

@Composable
private fun RunTab(state: LfViewModel.UiState, vm: LfViewModel) {
    val status = state.status
    val running = status?.state == "RUN" || status?.state == "TURN" || status?.state == "UTURN"
    val btnColor by animateColorAsState(
        when {
            !state.connected -> MaterialTheme.colorScheme.surfaceVariant
            running -> RED
            else -> GREEN
        },
        label = "startStopColor",
    )

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Button(
            onClick = { vm.startStop() },
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp),
            enabled = state.connected,
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.buttonColors(
                containerColor = btnColor,
                contentColor = Color(0xFF0D1117),
                disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        ) {
            PlayStopIcon(running = running, color = if (state.connected) Color(0xFF0D1117) else MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Text(
                when {
                    !state.connected -> "HUBUNGKAN ROBOT"
                    running -> "STOP"
                    else -> "START"
                },
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
            )
        }

        if (status?.lost == true) {
            Banner("Garis hilang — robot keluar lintasan", RED)
        } else if (status != null && !status.calibOk) {
            Banner("Kalibrasi belum valid — lakukan kalibrasi terlebih dahulu", AMBER)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val stateColor = when (status?.state) {
                "RUN", "TURN" -> GREEN
                "UTURN" -> AMBER
                "IDLE", "READY" -> AMBER
                "ERROR", "ERR", "FAULT" -> RED
                else -> MaterialTheme.colorScheme.onSurface
            }
            Stat("State", status?.state ?: "-", Modifier.weight(1f), valueColor = stateColor)
            Stat(
                "Junction",
                status?.let { "${it.junction}/${it.total}" } ?: "-",
                Modifier.weight(1f),
            )
            Stat("Sisi", status?.side?.toString() ?: "-", Modifier.weight(1f))
        }

        if (status != null && status.total > 0) {
            val progress = (status.junction.toFloat() / status.total.toFloat()).coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = GREEN,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
        }

        SensorLiveCard(frame = state.frame, calib = state.calib, height = 130.dp)

        // Motor PWM & Hitam
        Card(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Motor PWM & Deteksi",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    PillBadge(
                        "Hitam: ${status?.black ?: 0}",
                        if ((status?.black ?: 0) > 0) AMBER else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PwmGauge("PWM Kiri", status?.pwmL ?: 0, Modifier.weight(1f))
                    PwmGauge("PWM Kanan", status?.pwmR ?: 0, Modifier.weight(1f))
                }
            }
        }

        // Terminal Log Card
        Card(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = Color(0xFF090C10)),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.padding(12.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "LOG KOMUNIKASI",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${state.log.size}",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(6.dp))
                if (state.log.isEmpty()) {
                    Text(
                        "Belum ada log.",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        state.log.takeLast(12).forEach { line ->
                            val lineColor = when {
                                line.startsWith("OK") -> GREEN
                                line.startsWith("Ditolak") || line.contains("gagal", ignoreCase = true) -> RED
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Text(
                                "> $line",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = lineColor,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PwmGauge(label: String, pwm: Int, modifier: Modifier = Modifier) {
    val fraction by animateFloatAsState(
        targetValue = (abs(pwm).coerceIn(0, 1000) / 1000f),
        animationSpec = tween(durationMillis = 120),
        label = "pwmGauge",
    )
    val isReverse = pwm < 0
    val barColor = if (isReverse) RED else TEAL

    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small,
    ) {
        Column(Modifier.padding(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    pwm.toString(),
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isReverse) RED else MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .background(barColor, RoundedCornerShape(999.dp))
                )
            }
        }
    }
}

// ------------------------------------------------------------------- tuning

@Composable
private fun TuneTab(state: LfViewModel.UiState, vm: LfViewModel) {
    var kp by remember(state.tuning) { mutableStateOf(state.tuning?.kp ?: 100f) }
    var ki by remember(state.tuning) { mutableStateOf(state.tuning?.ki ?: 0f) }
    var kd by remember(state.tuning) { mutableStateOf(state.tuning?.kd ?: 0.15f) }
    var base by remember(state.tuning) { mutableStateOf(state.tuning?.base?.toFloat() ?: 500f) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Parameter PID", style = MaterialTheme.typography.titleSmall)
                SliderRow("Kp", kp, 0f..400f, step = 5f) { kp = it }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SliderRow("Ki", ki, 0f..50f, step = 0.5f) { ki = it }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SliderRow("Kd", kd, 0f..5f, step = 0.05f) { kd = it }
            }
        }

        Card(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.padding(14.dp)) {
                Text("Kecepatan Dasar", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                SliderRow("Base PWM", base, 120f..900f, step = 10f) { base = it }
            }
        }

        Button(
            onClick = { vm.saveTuningAndBase(kp, ki, kd, base.toInt()) },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            enabled = state.connected,
            shape = MaterialTheme.shapes.medium,
        ) {
            Text("Kirim + Simpan ke Robot", fontWeight = FontWeight.SemiBold)
        }

        var confirmResetTune by remember { mutableStateOf(false) }
        var confirmResetAll by remember { mutableStateOf(false) }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { vm.applyTuningAndBase(kp, ki, kd, base.toInt()) },
                modifier = Modifier.weight(1f),
                enabled = state.connected,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Text("Terapkan Saja", fontSize = 13.sp)
            }
            OutlinedButton(
                onClick = { confirmResetTune = true },
                modifier = Modifier.weight(1f),
                enabled = state.connected,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, RED.copy(alpha = 0.45f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = RED),
            ) {
                Text("Reset PID & PWM", fontSize = 13.sp)
            }
        }

        Banner(
            "Gunakan Kirim + Simpan agar PID dan Base PWM tersimpan di NVS dan bertahan setelah robot dimatikan.",
            MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Timing Belok & U-Turn Global
        var gPre by remember(state.timing) { mutableStateOf(state.timing.pre.toString()) }
        var gTmin by remember(state.timing) { mutableStateOf(state.timing.tmin.toString()) }
        var gBrk by remember(state.timing) { mutableStateOf(state.timing.brk.toString()) }
        var gTto by remember(state.timing) { mutableStateOf(state.timing.tto.toString()) }
        var gLto by remember(state.timing) { mutableStateOf(state.timing.lto.toString()) }
        var gCd by remember(state.timing) { mutableStateOf(state.timing.cd.toString()) }
        var gUmin by remember(state.timing) { mutableStateOf(state.timing.umin.toString()) }
        var gPause by remember(state.timing) { mutableStateOf(state.timing.pause.toString()) }
        var gTurnPwm by remember(state.timing) { mutableStateOf(if (state.timing.turnManual) state.timing.turnPwm.toString() else "") }
        var gRoundTrip by remember(state.timing) { mutableStateOf(state.timing.roundTrip) }
        var gPreBrake by remember(state.timing) { mutableStateOf(state.timing.preBrake) }
        var gPreBrakeMs by remember(state.timing) { mutableStateOf(state.timing.preBrakeMs.toString()) }

        Card(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Timing Belok & U-Turn (Global)", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = gPre,
                        onValueChange = { s -> gPre = s.filter { it.isDigit() }.take(4) },
                        label = { Text("pre (ms)", fontSize = 11.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = gTmin,
                        onValueChange = { s -> gTmin = s.filter { it.isDigit() }.take(4) },
                        label = { Text("tmin (ms)", fontSize = 11.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = gBrk,
                        onValueChange = { s -> gBrk = s.filter { it.isDigit() }.take(3) },
                        label = { Text("brk (ms)", fontSize = 11.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = gTto,
                        onValueChange = { s -> gTto = s.filter { it.isDigit() }.take(4) },
                        label = { Text("tto (ms)", fontSize = 11.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = gLto,
                        onValueChange = { s -> gLto = s.filter { it.isDigit() }.take(4) },
                        label = { Text("lto (ms)", fontSize = 11.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = gCd,
                        onValueChange = { s -> gCd = s.filter { it.isDigit() }.take(4) },
                        label = { Text("cd (ms)", fontSize = 11.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = gPause,
                        onValueChange = { s -> gPause = s.filter { it.isDigit() }.take(5) },
                        label = { Text("pause (ms)", fontSize = 11.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = gUmin,
                        onValueChange = { s -> gUmin = s.filter { it.isDigit() }.take(4) },
                        label = { Text("umin (ms)", fontSize = 11.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = gTurnPwm,
                        onValueChange = { s -> gTurnPwm = s.filter { it.isDigit() }.take(3) },
                        label = { Text("Turn PWM (kosong=auto)", fontSize = 11.sp) },
                        placeholder = { Text("${state.timing.turnPwm}", fontSize = 12.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Pulang-Pergi", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            SideSegment("ON", selected = gRoundTrip) { gRoundTrip = true }
                            SideSegment("OFF", selected = !gRoundTrip) { gRoundTrip = false }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = gPreBrakeMs,
                        onValueChange = { s -> gPreBrakeMs = s.filter { it.isDigit() }.take(3) },
                        label = { Text("Durasi rem sblm belok (ms)", fontSize = 11.sp) },
                        enabled = gPreBrake,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Rem Sblm Belok", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            SideSegment("ON", selected = gPreBrake) { gPreBrake = true }
                            SideSegment("OFF", selected = !gPreBrake) { gPreBrake = false }
                        }
                    }
                }
                val buildCfg = {
                    Protocol.TimingConfig(
                        pre = (gPre.toIntOrNull() ?: state.timing.pre).coerceIn(0, 800),
                        tmin = (gTmin.toIntOrNull() ?: state.timing.tmin).coerceIn(0, 1500),
                        brk = (gBrk.toIntOrNull() ?: state.timing.brk).coerceIn(0, 500),
                        tto = (gTto.toIntOrNull() ?: state.timing.tto).coerceIn(300, 5000),
                        lto = (gLto.toIntOrNull() ?: state.timing.lto).coerceIn(200, 5000),
                        cd = (gCd.toIntOrNull() ?: state.timing.cd).coerceIn(0, 1000),
                        umin = (gUmin.toIntOrNull() ?: state.timing.umin).coerceIn(0, 2000),
                        pause = (gPause.toIntOrNull() ?: state.timing.pause).coerceIn(0, 10000),
                        roundTrip = gRoundTrip,
                        turnPwm = state.timing.turnPwm,
                        turnManual = gTurnPwm.isNotBlank(),
                        preBrake = gPreBrake,
                        preBrakeMs = (gPreBrakeMs.toIntOrNull() ?: state.timing.preBrakeMs).coerceIn(0, 500),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val manualPwm = gTurnPwm.toIntOrNull()?.coerceIn(120, 900)
                            vm.applyGlobalTiming(buildCfg(), manualPwm, save = false)
                        },
                        enabled = state.connected,
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text("Terapkan Timing", fontSize = 12.sp)
                    }
                    Button(
                        onClick = {
                            val manualPwm = gTurnPwm.toIntOrNull()?.coerceIn(120, 900)
                            vm.applyGlobalTiming(buildCfg(), manualPwm, save = true)
                        },
                        enabled = state.connected,
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text("Simpan Timing", fontSize = 12.sp)
                    }
                }
            }
        }

        Card(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, RED.copy(alpha = 0.35f)),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Reset Semua Pengaturan", style = MaterialTheme.typography.titleSmall, color = RED)
                Text(
                    "Kembalikan Kalibrasi, PID & Base PWM, serta Route ke nilai bawaan firmware dan hapus seluruh simpanan NVS.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = { confirmResetAll = true },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = state.connected,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, RED.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = RED),
                ) {
                    Text("Reset Semua ke Default", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (confirmResetTune) {
            ConfirmResetDialog(
                title = "Reset PID & Base PWM?",
                message = "Nilai Kp, Ki, Kd, dan Base PWM akan dikembalikan ke default firmware dan dihapus dari NVS.",
                onConfirm = {
                    confirmResetTune = false
                    vm.resetTuning()
                },
                onDismiss = { confirmResetTune = false },
            )
        }
        if (confirmResetAll) {
            ConfirmResetDialog(
                title = "Reset Semua Pengaturan?",
                message = "Kalibrasi sensor, PID & Base PWM, serta Route akan direset ke default pabrik dan seluruh NVS dihapus.",
                onConfirm = {
                    confirmResetAll = false
                    vm.resetAll()
                },
                onDismiss = { confirmResetAll = false },
            )
        }
    }
}

@Composable
private fun SliderRow(
    name: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    onChange: (Float) -> Unit,
) {
    val formatted = if (range.endInclusive > 50f) {
        value.toInt().toString()
    } else {
        String.format(Locale.US, "%.3f", value)
    }

    Column(Modifier.padding(vertical = 4.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                name,
                modifier = Modifier.weight(1f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
            MiniButton("−", enabled = value > range.start) {
                onChange((value - step).coerceIn(range.start, range.endInclusive))
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(6.dp),
            ) {
                Text(
                    formatted,
                    modifier = Modifier
                        .width(68.dp)
                        .padding(vertical = 4.dp),
                    textAlign = TextAlign.Center,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.width(8.dp))
            MiniButton("+", enabled = value < range.endInclusive) {
                onChange((value + step).coerceIn(range.start, range.endInclusive))
            }
        }
        Slider(
            value = value,
            onValueChange = { raw ->
                val snapped = (kotlin.math.round((raw - range.start) / step) * step + range.start)
                    .coerceIn(range.start, range.endInclusive)
                onChange(snapped)
            },
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
        )
    }
}

// -------------------------------------------------------------------- parts

@Composable
private fun SensorLiveCard(
    frame: Protocol.SensorFrame?,
    calib: Map<Int, Protocol.CalibRow> = emptyMap(),
    height: Dp,
) {
    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Sensor Garis",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                if (frame != null) {
                    val posText = String.format(Locale.US, "%.2f", frame.position)
                    PillBadge("pos $posText", if (frame.lost) RED else TEAL)
                    Spacer(Modifier.width(6.dp))
                    PillBadge("blk ${frame.black}", AMBER)
                } else {
                    PillBadge("Menunggu data", MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(12.dp))
            SensorBars(frame, calib = calib, height = height)
        }
    }
}

@Composable
private fun SensorBars(
    frame: Protocol.SensorFrame?,
    calib: Map<Int, Protocol.CalibRow> = emptyMap(),
    height: Dp,
) {
    val values = frame?.values ?: List(8) { 0 }
    val rawValues = frame?.raw ?: emptyList()

    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
    ) {
        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            values.forEachIndexed { idx, value ->
                val thr = calib[idx + 1]?.thr ?: 420
                val targetFraction = (value.coerceIn(0, 1000) / 1000f).coerceIn(0.03f, 1f)
                val fraction by animateFloatAsState(
                    targetValue = targetFraction,
                    animationSpec = tween(durationMillis = 90),
                    label = "sensorBar$idx",
                )
                val onLine = value >= thr

                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(fraction)
                                .background(
                                    if (onLine) AMBER else MaterialTheme.colorScheme.surfaceVariant,
                                    RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
                                )
                        )
                        Canvas(Modifier.fillMaxSize()) {
                            val thrFrac = (thr.coerceIn(0, 1000) / 1000f)
                            val y = size.height * (1f - thrFrac)
                            drawLine(
                                color = Color(0xFF8B949E),
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 1.2.dp.toPx(),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        value.toString(),
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        color = if (onLine) AMBER else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                    Text(
                        rawValues.getOrNull(idx)?.toString() ?: "-",
                        fontSize = 8.sp,
                        fontFamily = FontFamily.Monospace,
                        color = TEAL.copy(alpha = 0.9f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                    Text(
                        "S${idx + 1}",
                        fontSize = 9.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun Stat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Surface(
        modifier,
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                label,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                value,
                fontSize = 16.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Banner(text: String, color: Color) {
    Surface(
        Modifier.fillMaxWidth(),
        color = color.copy(alpha = 0.12f),
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
    ) {
        Text(
            text,
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            fontSize = 12.sp,
            color = color,
        )
    }
}

@Composable
private fun ConfirmResetDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = { Text(message, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = RED),
            ) {
                Text("Ya, Reset", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        },
    )
}

@Composable
private fun PillBadge(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(999.dp),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            color = color,
        )
    }
}

@Composable
private fun RowScope.Cell(text: String, weight: Float, header: Boolean, color: Color? = null) {
    Text(
        text,
        modifier = Modifier.weight(weight),
        fontSize = 12.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
        color = color ?: if (header) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
    )
}

// ------------------------------------------------------------ custom icons

@Composable
private fun NavTabIcon(kind: TabKind, color: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (kind) {
            TabKind.CONNECT -> {
                val p = Path().apply {
                    moveTo(w * 0.5f, h * 0.12f)
                    lineTo(w * 0.5f, h * 0.88f)
                    lineTo(w * 0.78f, h * 0.65f)
                    lineTo(w * 0.25f, h * 0.32f)
                    moveTo(w * 0.5f, h * 0.12f)
                    lineTo(w * 0.78f, h * 0.35f)
                    lineTo(w * 0.25f, h * 0.68f)
                }
                drawPath(p, color = color, style = stroke)
            }
            TabKind.CALIB -> {
                // Bar sensor 3 batang
                drawRoundRect(color, Offset(w * 0.14f, h * 0.48f), Size(w * 0.18f, h * 0.38f), CornerRadius(2.dp.toPx()))
                drawRoundRect(color, Offset(w * 0.41f, h * 0.2f), Size(w * 0.18f, h * 0.66f), CornerRadius(2.dp.toPx()))
                drawRoundRect(color, Offset(w * 0.68f, h * 0.36f), Size(w * 0.18f, h * 0.50f), CornerRadius(2.dp.toPx()))
            }
            TabKind.ROUTE -> {
                // Jalur belok sederhana
                val p = Path().apply {
                    moveTo(w * 0.25f, h * 0.82f)
                    lineTo(w * 0.25f, h * 0.45f)
                    lineTo(w * 0.72f, h * 0.45f)
                    lineTo(w * 0.72f, h * 0.2f)
                }
                drawPath(p, color = color, style = stroke)
                drawCircle(color, radius = 2.2.dp.toPx(), center = Offset(w * 0.25f, h * 0.82f))
                drawCircle(color, radius = 2.2.dp.toPx(), center = Offset(w * 0.72f, h * 0.2f))
            }
            TabKind.RUN -> {
                val p = Path().apply {
                    moveTo(w * 0.28f, h * 0.18f)
                    lineTo(w * 0.82f, h * 0.5f)
                    lineTo(w * 0.28f, h * 0.82f)
                    close()
                }
                drawPath(p, color = color, style = stroke)
            }
            TabKind.TUNE -> {
                // 3 slider horizontal
                listOf(0.25f to 0.38f, 0.5f to 0.68f, 0.75f to 0.44f).forEach { (yFrac, knobX) ->
                    val y = h * yFrac
                    drawLine(color, Offset(w * 0.14f, y), Offset(w * 0.86f, y), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(color, radius = 2.6.dp.toPx(), center = Offset(w * knobX, y))
                }
            }
        }
    }
}

@Composable
private fun RssiBars(rssi: Int, modifier: Modifier = Modifier) {
    val level = when {
        rssi >= -60 -> 4
        rssi >= -72 -> 3
        rssi >= -84 -> 2
        else -> 1
    }
    val activeColor = when (level) {
        4, 3 -> GREEN
        2 -> AMBER
        else -> RED
    }
    val inactiveColor = MaterialTheme.colorScheme.outline

    Canvas(modifier) {
        val barWidth = size.width / 5.5f
        val gap = (size.width - barWidth * 4) / 3f
        for (i in 0 until 4) {
            val barH = size.height * ((i + 1) / 4f)
            val x = i * (barWidth + gap)
            val y = size.height - barH
            drawRoundRect(
                color = if (i < level) activeColor else inactiveColor,
                topLeft = Offset(x, y),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(1.5.dp.toPx()),
            )
        }
    }
}

@Composable
private fun BluetoothRadarIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val p = Path().apply {
            moveTo(w * 0.5f, h * 0.14f)
            lineTo(w * 0.5f, h * 0.86f)
            lineTo(w * 0.74f, h * 0.66f)
            lineTo(w * 0.28f, h * 0.34f)
            moveTo(w * 0.5f, h * 0.14f)
            lineTo(w * 0.74f, h * 0.34f)
            lineTo(w * 0.28f, h * 0.66f)
        }
        drawPath(p, color = color, style = stroke)
    }
}

@Composable
private fun PlayStopIcon(running: Boolean, color: Color) {
    Canvas(Modifier.size(18.dp)) {
        if (running) {
            drawRoundRect(
                color = color,
                topLeft = Offset(size.width * 0.18f, size.height * 0.18f),
                size = Size(size.width * 0.64f, size.height * 0.64f),
                cornerRadius = CornerRadius(3.dp.toPx()),
            )
        } else {
            val p = Path().apply {
                moveTo(size.width * 0.22f, size.height * 0.14f)
                lineTo(size.width * 0.86f, size.height * 0.5f)
                lineTo(size.width * 0.22f, size.height * 0.86f)
                close()
            }
            drawPath(p, color = color)
        }
    }
}