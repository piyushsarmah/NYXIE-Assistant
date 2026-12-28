package com.nyxie.companion.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyxie.companion.model.*
import com.nyxie.companion.network.NyxieClient
import com.nyxie.companion.ui.components.*
import kotlinx.coroutines.delay
import org.json.JSONObject

@Composable
fun PageHomeOverview(
    client: NyxieClient,
    theme: NyxieThemeSpec,
    telemetry: DashboardTelemetry,
    coding: CodingCommandState,
    pcName: String,
    connected: Boolean,
) {
    val ctx = LocalContext.current
    var googleQuery by remember { mutableStateOf("") }
    val phoneBat = remember {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 100
    }
    val claudePct = coding.tools.firstOrNull { it.id == "claude" }?.session5hPct ?: 0
    val codexPct = coding.tools.firstOrNull { it.id == "codex" }?.session5hPct ?: 0
    val quickApps = remember(theme) { buildControlDeckSpecs(theme).take(4) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        val shortLandscape = wide && maxHeight < 480.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (shortLandscape) Modifier else Modifier.verticalScroll(rememberScrollState()))
                .padding(
                    horizontal = if (shortLandscape) 12.dp else 16.dp,
                    vertical = if (shortLandscape) 4.dp else 10.dp,
                ),
            verticalArrangement = if (shortLandscape) Arrangement.SpaceBetween else Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (connected) Color(0xFF22C55E) else Color(0xFFEF4444)),
                )
                Text(
                    text = "$pcName  ·  Phone $phoneBat%  ·  Claude $claudePct%  ·  Codex $codexPct%",
                    color = theme.textMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                )
                if (coding.waiting > 0) {
                    Text(
                        text = "· ${coding.waiting} waiting",
                        color = Color(0xFFF87171),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            if (!shortLandscape) {
                // Quick Google Search Pill matching reference Search bar + violet action chip
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = theme.surface,
                    border = BorderStroke(1.dp, theme.cardBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AuthenticAppIcon("google", theme.secondary, size = 18.dp)
                        OutlinedTextField(
                            value = googleQuery,
                            onValueChange = { googleQuery = it },
                            placeholder = { Text("Search Google or PC...", color = theme.textMuted, fontSize = 12.sp) },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent,
                                focusedTextColor = theme.text,
                                unfocusedTextColor = theme.text,
                            ),
                        )
                        FilledIconButton(
                            onClick = {
                                val q = googleQuery.trim()
                                if (q.isNotEmpty()) {
                                    if (connected) {
                                        client.sendDeckAction("browser.search", JSONObject().put("query", q).put("engine", "google"))
                                    } else {
                                        val url = "https://www.google.com/search?q=${Uri.encode(q)}"
                                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                    }
                                    googleQuery = ""
                                }
                            },
                            modifier = Modifier.size(34.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = theme.secondary,
                                contentColor = Color.White,
                            ),
                        ) {
                            Icon(Icons.Default.Search, contentDescription = "Search", modifier = Modifier.size(17.dp))
                        }
                        if (connected) {
                            IconButton(
                                onClick = {
                                    val q = googleQuery.trim()
                                    if (q.isNotEmpty()) {
                                        val url = "https://www.google.com/search?q=${Uri.encode(q)}"
                                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                        googleQuery = ""
                                    }
                                },
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(Icons.Default.PhoneAndroid, contentDescription = "Search on Phone", tint = theme.textMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            // Hero Row: Electric Violet Bento Card + Matte Media Player
            if (wide) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CinemaCard(theme = theme, gradientAccent = !theme.isLight, modifier = Modifier.weight(1f), padding = if (shortLandscape) 10.dp else 14.dp) {
                        LiveClockHero(telemetry, theme, compact = shortLandscape)
                    }
                    MediaHeroCard(telemetry, client, theme, compact = shortLandscape, modifier = Modifier.weight(1.1f))
                }
            } else {
                CinemaCard(theme = theme, gradientAccent = !theme.isLight, padding = 16.dp) {
                    LiveClockHero(telemetry, theme)
                }
                MediaHeroCard(telemetry, client, theme)
            }

            // Quick App Shortcuts (hardware telemetry lives strictly on Slide 1 Hardware Monitor)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                quickApps.forEach { btn ->
                    DeckTileButton(
                        spec = btn,
                        theme = theme,
                        large = false,
                        compact = shortLandscape,
                        modifier = Modifier.weight(1f).height(if (shortLandscape) 44.dp else 58.dp),
                    ) {
                        client.sendDeckAction(btn.action)
                    }
                }
            }

            // Active AI Agents & Session Summary Strip
            CinemaCard(theme = theme, padding = if (shortLandscape) 8.dp else 12.dp) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf("claude" to "Claude", "codex" to "Codex", "gemini" to "Gemini").forEach { (id, lbl) ->
                            val tool = coding.tools.firstOrNull { it.id == id }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                AuthenticAppIcon(id, theme.secondary, size = 14.dp)
                                Text(
                                    text = "$lbl ${tool?.session5hPct ?: 0}%",
                                    color = if (tool?.running == true) Color(0xFF22C55E) else theme.text,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                    Text("${coding.working} active", color = theme.textMuted, fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
fun PageGaugesAndQuickDeck(
    client: NyxieClient,
    theme: NyxieThemeSpec,
    telemetry: DashboardTelemetry,
    connected: Boolean = false,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        val shortLandscape = wide && maxHeight < 480.dp
        val ringSz = if (shortLandscape) 52.dp else 72.dp
        val cardPad = if (shortLandscape) 6.dp else 10.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (shortLandscape) Modifier else Modifier.verticalScroll(rememberScrollState()))
                .padding(horizontal = if (shortLandscape) 12.dp else 16.dp, vertical = if (shortLandscape) 4.dp else 14.dp),
            verticalArrangement = if (shortLandscape) Arrangement.SpaceBetween else Arrangement.spacedBy(10.dp),
        ) {
            val cpuCard = @Composable { mod: Modifier ->
                CinemaCard(theme = theme, modifier = mod, padding = cardPad) {
                    CircularRingGauge(
                        percent = telemetry.cpuUsage,
                        centerText = "${telemetry.cpuUsage.toInt()}",
                        centerUnit = "%",
                        label = "CPU",
                        subtitle = telemetry.cpuTemp?.let { "${it.toInt()}°C" } ?: "Temp N/A",
                        accent = theme.teal,
                        gradientEnd = theme.secondary,
                        dialTicks = true,
                        theme = theme,
                        ringSize = ringSz,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            val gpuCard = @Composable { mod: Modifier ->
                CinemaCard(theme = theme, modifier = mod, padding = cardPad) {
                    val vram = if (telemetry.gpuMemUsedMb != null && telemetry.gpuMemTotalMb != null) {
                        "${telemetry.gpuMemUsedMb}/${telemetry.gpuMemTotalMb}MB"
                    } else {
                        telemetry.gpuPowerW?.let { "${it.toInt()} W" } ?: "GPU"
                    }
                    CircularRingGauge(
                        percent = telemetry.gpuUsage,
                        centerText = "${telemetry.gpuUsage.toInt()}",
                        centerUnit = "%",
                        label = "GPU",
                        subtitle = telemetry.gpuTemp?.let { "${it.toInt()}°C · $vram" } ?: vram,
                        accent = theme.lime,
                        gradientEnd = theme.teal,
                        dialTicks = true,
                        theme = theme,
                        ringSize = ringSz,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            val ramCard = @Composable { mod: Modifier ->
                CinemaCard(theme = theme, modifier = mod, padding = cardPad) {
                    CircularRingGauge(
                        percent = telemetry.ramPercent,
                        centerText = "${telemetry.ramUsedGb}",
                        centerUnit = "GB",
                        label = "RAM",
                        subtitle = "/ ${telemetry.ramTotalGb} GB",
                        accent = theme.violet,
                        gradientEnd = theme.coral,
                        dialTicks = true,
                        theme = theme,
                        ringSize = ringSz,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            val diskCard = @Composable { mod: Modifier ->
                val diskPct = telemetry.storagePercent ?: 0f
                CinemaCard(theme = theme, modifier = mod, padding = cardPad) {
                    CircularRingGauge(
                        percent = diskPct,
                        centerText = telemetry.storagePercent?.let { "${it.toInt()}" } ?: "--",
                        centerUnit = "%",
                        label = "STORAGE",
                        subtitle = if (telemetry.storageUsedGb != null && telemetry.storageTotalGb != null) {
                            "${telemetry.storageUsedGb}/${telemetry.storageTotalGb} GB"
                        } else "Unavailable",
                        accent = theme.amber,
                        gradientEnd = theme.coral,
                        dialTicks = true,
                        theme = theme,
                        ringSize = ringSz,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (wide) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    cpuCard(Modifier.weight(1f))
                    gpuCard(Modifier.weight(1f))
                    ramCard(Modifier.weight(1f))
                    diskCard(Modifier.weight(1f))
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    cpuCard(Modifier.weight(1f))
                    gpuCard(Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ramCard(Modifier.weight(1f))
                    diskCard(Modifier.weight(1f))
                }
            }

            val perCoreCard = @Composable { mod: Modifier ->
                CinemaCard(theme = theme, modifier = mod, padding = if (shortLandscape) 8.dp else 12.dp) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("CPU CORES (${telemetry.cpuPerCore.size})", color = theme.teal, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(
                            if (telemetry.cpuTemp != null) "${telemetry.cpuTemp.toInt()}°C" else "CPU Temp Unavailable",
                            color = theme.textMuted,
                            fontSize = 10.sp,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    if (telemetry.cpuPerCore.isEmpty()) {
                        Text(if (connected) "Awaiting core telemetry..." else "Desktop offline", color = theme.textMuted, fontSize = 11.sp)
                    } else {
                        val coreSlice = telemetry.cpuPerCore.take(12)
                        VerticalPillBarChart(
                            values = coreSlice,
                            accent = theme.secondary,
                            secondaryAccent = theme.teal,
                            theme = theme,
                            barHeight = if (shortLandscape) 34.dp else 56.dp,
                            labels = coreSlice.indices.map { "C${it + 1}" },
                        )
                    }
                }
            }

            val netStatusCard = @Composable { mod: Modifier ->
                CinemaCard(theme = theme, modifier = mod, padding = if (shortLandscape) 8.dp else 12.dp) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("NETWORK & CONNECTION", color = theme.amber, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(if (connected) "ONLINE" else "OFFLINE", color = if (connected) Color(0xFF22C55E) else Color(0xFFEF4444), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "↓ ${telemetry.netDownMbs} MB/s  ·  ↑ ${telemetry.netUpKbs} KB/s  ·  Ping ${telemetry.pingMs?.let { "${it.toInt()} ms" } ?: "N/A"}",
                        color = theme.text,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            if (wide) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    perCoreCard(Modifier.weight(1.25f))
                    netStatusCard(Modifier.weight(0.95f))
                }
            } else {
                perCoreCard(Modifier.fillMaxWidth())
                netStatusCard(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
fun PageFullControlDeck(
    client: NyxieClient,
    theme: NyxieThemeSpec,
    customShortcuts: List<CustomShortcutSpec> = emptyList(),
) {
    val builtIn = remember(theme) { buildControlDeckSpecs(theme) }
    val combined = remember(builtIn, customShortcuts) {
        builtIn + customShortcuts.map { sc ->
            DeckButtonSpec(
                label = sc.label,
                action = sc.action,
                icon = Icons.Default.Bolt,
                tint = theme.secondary,
                group = sc.groupName.ifBlank { "Custom" },
                customPath = sc.customPath,
            )
        }
    }
    var showAddDialog by remember { mutableStateOf(false) }
    var newLabel by remember { mutableStateOf("") }
    var newPath by remember { mutableStateOf("") }

    fun triggerSpec(btn: DeckButtonSpec) {
        val params = JSONObject().apply {
            btn.params.forEach { (k, v) -> put(k, v) }
            if (btn.customPath.isNotBlank()) put("custom_path", btn.customPath)
        }
        if (btn.sensitive) {
            client.sendSensitiveAction(btn.action)
        } else {
            client.sendDeckAction(btn.action, params)
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = theme.surface,
            title = { Text("Add Custom Shortcut", color = theme.primary, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = newLabel, onValueChange = { newLabel = it }, label = { Text("Label (e.g. Figma)") }, singleLine = true)
                    OutlinedTextField(value = newPath, onValueChange = { newPath = it }, label = { Text("PC Path or URL (https://...)") }, singleLine = true)
                    if (customShortcuts.isNotEmpty()) {
                        Text("Custom Shortcuts (tap delete to remove):", color = theme.textMuted, fontSize = 11.sp)
                        customShortcuts.forEach { sc ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(sc.label, color = theme.text, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                IconButton(onClick = {
                                    client.saveShortcuts(customShortcuts.filterNot { it.id == sc.id })
                                }, modifier = Modifier.size(26.dp)) {
                                    Icon(Icons.Default.Delete, null, tint = Color(0xFFEF4444), modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val lbl = newLabel.trim()
                    val path = newPath.trim()
                    if (lbl.isNotBlank() && path.isNotBlank()) {
                        val added = CustomShortcutSpec(
                            id = "sc-${System.currentTimeMillis()}",
                            label = lbl,
                            action = "app.custom",
                            customPath = path,
                            groupName = "Custom",
                            sortOrder = customShortcuts.size,
                        )
                        client.saveShortcuts(customShortcuts + added)
                        newLabel = ""
                        newPath = ""
                        showAddDialog = false
                    }
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Close") }
            },
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        val cols = if (wide) 5 else 3
        val compactTiles = wide && maxHeight < 460.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (wide) 12.dp else 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("APPS & SYSTEM CONTROLS", color = theme.secondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                OutlinedButton(
                    onClick = { showAddDialog = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    border = BorderStroke(1.dp, theme.cardBorder),
                ) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Customize", fontSize = 11.sp)
                }
            }
            combined.chunked(cols).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { btn ->
                        DeckTileButton(
                            spec = btn,
                            theme = theme,
                            large = !compactTiles && !wide,
                            compact = compactTiles,
                            modifier = Modifier.weight(1f).height(if (compactTiles) 56.dp else 76.dp),
                        ) {
                            triggerSpec(btn)
                        }
                    }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
fun PageAiCodingQuotas(
    theme: NyxieThemeSpec,
    coding: CodingCommandState,
) {
    val tools = coding.tools.ifEmpty {
        listOf(
            CodingToolQuota("claude", "Claude", "Local", false, 0, 0, "idle", "Plenty left", "idle"),
            CodingToolQuota("codex", "Codex", "Local", false, 0, 0, "idle", "On pace", "idle"),
            CodingToolQuota("gemini", "Gemini", "Local", false, 0, 0, "idle", "Plenty left", "idle"),
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        val shortLandscape = wide && maxHeight < 480.dp
        val quotaRingSize = if (shortLandscape) 74.dp else 104.dp
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = if (shortLandscape) 6.dp else 16.dp),
        ) {
            val renderToolCard: @Composable (CodingToolQuota, Modifier) -> Unit = { tool, mod ->
                val accent = when (tool.id) {
                    "claude" -> Color(0xFFEA7C52)
                    "codex" -> theme.primary
                    else -> theme.violet
                }
                CinemaCard(theme = theme, modifier = mod, padding = if (shortLandscape) 10.dp else 14.dp) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AuthenticAppIcon(tool.id, accent, size = 18.dp)
                            Text(tool.name, color = theme.text, fontSize = if (shortLandscape) 15.sp else 18.sp, fontWeight = FontWeight.Bold)
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = accent.copy(alpha = 0.16f),
                            ) {
                                Text(tool.tier, color = accent, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                            }
                        }
                        Text(tool.updatedLabel, color = theme.textMuted, fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(if (shortLandscape) 8.dp else 16.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        CircularRingGauge(
                            percent = tool.session5hPct.toFloat(),
                            centerText = "${tool.session5hPct}",
                            centerUnit = "%",
                            label = "5-hour session",
                            subtitle = tool.resetIn,
                            accent = accent,
                            theme = theme,
                            showPaceTick = true,
                            ringSize = quotaRingSize,
                        )
                        CircularRingGauge(
                            percent = tool.weeklyPct.toFloat(),
                            centerText = "${tool.weeklyPct}",
                            centerUnit = "%",
                            label = "Weekly",
                            subtitle = tool.pace,
                            accent = accent,
                            theme = theme,
                            showPaceTick = true,
                            ringSize = quotaRingSize,
                        )
                    }
                    Spacer(Modifier.height(if (shortLandscape) 4.dp else 10.dp))
                    Text(
                        text = if (tool.running) "Process Active" else "Local Session Scan",
                        color = if (tool.running) Color(0xFF22C55E) else theme.textMuted,
                        fontSize = 11.sp,
                    )
                }
            }

            if (wide) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    tools.take(3).forEach { tool -> renderToolCard(tool, Modifier.weight(1f)) }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    tools.forEach { tool -> renderToolCard(tool, Modifier.fillMaxWidth()) }
                }
            }
        }
    }
}

@Composable
fun PageFocusAndSessions(
    client: NyxieClient,
    theme: NyxieThemeSpec,
    coding: CodingCommandState,
    rules: List<RuleItem>,
) {
    var modeIdx by remember { mutableIntStateOf(0) } // 0=Focus(25m), 1=Short Break(5m), 2=Long Break(15m)
    val totalSeconds = when (modeIdx) {
        1 -> 5 * 60
        2 -> 15 * 60
        else -> 25 * 60
    }
    var secondsLeft by remember { mutableIntStateOf(25 * 60) }
    var running by remember { mutableStateOf(false) }

    LaunchedEffect(running) {
        while (running && secondsLeft > 0) {
            delay(1000L)
            secondsLeft--
        }
        if (secondsLeft == 0) running = false
    }

    val mm = secondsLeft / 60
    val ss = secondsLeft % 60
    val claude = coding.tools.firstOrNull { it.id == "claude" }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        val wide = maxWidth >= 600.dp
        val shortLandscape = wide && maxHeight < 480.dp

        val focusCard: @Composable (Modifier) -> Unit = { mod ->
            CinemaCard(theme = theme, modifier = mod, padding = if (shortLandscape) 10.dp else 16.dp) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(theme.surfaceElevated)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf("Focus" to 25 * 60, "Short Break" to 5 * 60, "Long Break" to 15 * 60).forEachIndexed { idx, (lbl, secs) ->
                            val sel = modeIdx == idx
                            Surface(
                                onClick = {
                                    modeIdx = idx
                                    secondsLeft = secs
                                    running = false
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = if (sel) theme.secondary else Color.Transparent,
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(Modifier.padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        lbl,
                                        color = if (sel) Color.White else theme.textMuted,
                                        fontSize = 10.sp,
                                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(if (shortLandscape) 8.dp else 14.dp))
                    CircularRingGauge(
                        percent = ((totalSeconds - secondsLeft) / totalSeconds.toFloat().coerceAtLeast(1f)) * 100f,
                        centerText = "%02d:%02d".format(mm, ss),
                        centerUnit = "",
                        label = when (modeIdx) { 1 -> "SHORT BREAK"; 2 -> "LONG BREAK"; else -> "FOCUS" },
                        subtitle = if (running) "In session" else "Ready",
                        accent = theme.secondary,
                        gradientEnd = theme.coral,
                        theme = theme,
                        ringSize = if (shortLandscape) 86.dp else 124.dp,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilledIconButton(
                            onClick = { secondsLeft = totalSeconds; running = false },
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = theme.surfaceElevated),
                        ) { Icon(Icons.Default.Refresh, null, tint = theme.text) }
                        FilledIconButton(
                            onClick = { running = !running },
                            modifier = Modifier.size(48.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = theme.secondary),
                        ) { Icon(if (running) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Color.White) }
                        FilledIconButton(
                            onClick = {
                                val nextMode = (modeIdx + 1) % 3
                                modeIdx = nextMode
                                secondsLeft = when (nextMode) { 1 -> 5 * 60; 2 -> 15 * 60; else -> 25 * 60 }
                                running = false
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = theme.surfaceElevated),
                        ) { Icon(Icons.Default.SkipNext, null, tint = theme.text) }
                    }
                }
            }
        }

        val sessionsCard: @Composable (Modifier) -> Unit = { mod ->
            CinemaCard(theme = theme, modifier = mod, padding = if (shortLandscape) 10.dp else 14.dp) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("AI CODING SESSIONS", color = Color(0xFFEA7C52), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("${coding.working} working · ${coding.waiting} waiting · ${coding.idle} idle", color = theme.textMuted, fontSize = 10.sp)
                }
                Spacer(Modifier.height(8.dp))
                if (coding.sessions.isEmpty()) {
                    Text("No active local AI coding sessions detected.", color = theme.textMuted, fontSize = 12.sp)
                } else {
                    coding.sessions.take(6).forEach { s ->
                        val dotColor = when (s.status) {
                            "waiting" -> Color(0xFFEF4444)
                            "working" -> theme.amber
                            else -> theme.textMuted
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = theme.surfaceElevated,
                            border = BorderStroke(1.dp, if (s.status == "waiting") dotColor.copy(alpha = 0.5f) else theme.cardBorder),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AuthenticAppIcon(s.tool, dotColor, size = 16.dp)
                                    Text(s.project, color = theme.text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                }
                                Text(
                                    text = if (s.status == "waiting") "waiting · ${s.ageLabel}" else s.ageLabel,
                                    color = if (s.status == "waiting") dotColor else theme.textMuted,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (wide) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                focusCard(Modifier.weight(0.85f))
                sessionsCard(Modifier.weight(1.35f))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                focusCard(Modifier.fillMaxWidth())
                sessionsCard(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
fun PageStudioOnAirAndNotifications(
    client: NyxieClient,
    theme: NyxieThemeSpec,
    telemetry: DashboardTelemetry,
    rules: List<RuleItem>,
    notifications: List<NotificationItem>,
) {
    var onAir by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        val wide = maxWidth >= 600.dp

        val leftCol: @Composable (Modifier) -> Unit = { mod ->
            Column(modifier = mod, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CinemaCard(theme = theme) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(if (onAir) "Studio Live" else "OBS Standby", color = theme.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                telemetry.batteries.firstOrNull()?.let { "Laptop Battery ${it.percent}%" } ?: "AC Power",
                                color = theme.textMuted,
                                fontSize = 11.sp,
                            )
                        }
                        Surface(
                            onClick = { onAir = !onAir },
                            shape = RoundedCornerShape(12.dp),
                            color = if (onAir) Color(0xFFDC2626) else Color(0xFF7F1D1D),
                            border = BorderStroke(1.5.dp, Color(0xFFFCA5A5)),
                        ) {
                            Text(
                                text = "ON AIR",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.5.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
                CinemaCard(theme = theme) {
                    Text("AUTOMATION RULES", color = theme.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    rules.forEach { r ->
                        Surface(
                            onClick = { client.toggleRule(r.id) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (r.enabled) theme.violet.copy(alpha = 0.18f) else theme.surfaceElevated,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        ) {
                            Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(r.label, color = theme.text, fontSize = 13.sp)
                                Box(Modifier.size(8.dp).clip(CircleShape).background(if (r.enabled) Color(0xFFD946EF) else theme.textMuted.copy(alpha = 0.35f)))
                            }
                        }
                    }
                }
            }
        }

        val notifCol: @Composable (Modifier) -> Unit = { mod ->
            CinemaCard(theme = theme, modifier = mod) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("NOTIFICATIONS", color = theme.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { client.clearNotifications() }) {
                        Text("Clear", color = theme.textMuted, fontSize = 11.sp)
                    }
                }
                if (notifications.isEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                        Text("No notifications.\nSend alerts via POST /api/notify", color = theme.textMuted, fontSize = 12.sp)
                    }
                } else {
                    notifications.take(6).forEach { n ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = theme.surfaceElevated,
                            border = BorderStroke(1.dp, Color(0xFF22C55E).copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Text(n.title, color = theme.text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                if (n.body.isNotBlank()) Text(n.body, color = theme.textMuted, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        if (wide) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                leftCol(Modifier.weight(1f))
                notifCol(Modifier.weight(1f))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                leftCol(Modifier.fillMaxWidth())
                notifCol(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
fun PageTodoAndAlerts(
    client: NyxieClient,
    theme: NyxieThemeSpec,
    todos: List<TodoItem>,
    notifications: List<NotificationItem>,
) {
    var newTodo by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {

        CinemaCard(theme = theme) {
            Text("TO DO", color = theme.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newTodo,
                    onValueChange = { newTodo = it },
                    placeholder = { Text("Add task...", fontSize = 12.sp) },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                )
                Button(onClick = {
                    if (newTodo.isNotBlank()) {
                        client.addTodo(newTodo)
                        newTodo = ""
                    }
                }) { Text("Add") }
            }
            Spacer(Modifier.height(8.dp))
            todos.forEach { t ->
                Surface(
                    onClick = { client.toggleTodo(t.id) },
                    shape = RoundedCornerShape(10.dp),
                    color = theme.surfaceElevated,
                    border = BorderStroke(1.dp, if (t.done) Color(0xFF22C55E).copy(alpha = 0.45f) else theme.amber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(t.title, color = theme.text, fontSize = 13.sp)
                        Text(if (t.done) "done" else t.badge, color = if (t.done) Color(0xFF22C55E) else theme.amber, fontSize = 11.sp)
                    }
                }
            }
        }

        CinemaCard(theme = theme) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("NOTIFICATIONS", color = theme.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = { client.clearNotifications() }) { Text("Clear", color = theme.textMuted, fontSize = 11.sp) }
            }
            if (notifications.isEmpty()) {
                Text("Send alerts via POST /api/notify", color = theme.textMuted, fontSize = 12.sp)
            } else {
                notifications.take(5).forEach { n ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = theme.surfaceElevated,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Text(n.title, color = theme.text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            if (n.body.isNotBlank()) Text(n.body, color = theme.textMuted, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PageEnvironmentAndClock(
    theme: NyxieThemeSpec,
    telemetry: DashboardTelemetry,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        val shortLandscape = wide && maxHeight < 480.dp
        val clockSize = if (shortLandscape) 156.dp else 210.dp

        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = if (shortLandscape) 6.dp else 16.dp),
        ) {
            val clockBox: @Composable (Modifier) -> Unit = { mod ->
                Box(modifier = mod, contentAlignment = Alignment.Center) {
                    AnalogClockView(theme = theme, modifier = Modifier.size(clockSize))
                }
            }

            val rightCards: @Composable (Modifier) -> Unit = { mod ->
                Column(modifier = mod, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SunMoonCard(telemetry, theme, modifier = Modifier.weight(1f))
                        CinemaCard(theme = theme, modifier = Modifier.weight(1f)) {
                            Text("QUOTE", color = theme.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "\"A journey of a thousand miles begins with a single step.\"",
                                color = theme.text,
                                fontSize = 13.sp,
                                fontStyle = FontStyle.Italic,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text("— Laozi", color = theme.textMuted, fontSize = 11.sp)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CinemaCard(theme = theme, modifier = Modifier.weight(1f)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("AIR QUALITY", color = theme.lime, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text(telemetry.weatherCity, color = theme.textMuted, fontSize = 10.sp)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(telemetry.aqi?.toString() ?: "--", color = theme.lime, fontSize = 32.sp, fontWeight = FontWeight.Light)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "PM2.5 ${telemetry.pm25 ?: "-"} · PM10 ${telemetry.pm10 ?: "-"} · O3 ${telemetry.o3 ?: "-"}",
                                color = theme.textMuted,
                                fontSize = 10.sp,
                            )
                        }
                        CinemaCard(theme = theme, modifier = Modifier.weight(1f)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("FORECAST", color = theme.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text(telemetry.weatherCity, color = theme.textMuted, fontSize = 10.sp)
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                (telemetry.forecast.ifEmpty {
                                    listOf(ForecastDay("Today", telemetry.weatherHighC, telemetry.weatherLowC, 0))
                                }).forEach { f ->
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(f.day, color = theme.textMuted, fontSize = 10.sp)
                                        Icon(Icons.Default.Cloud, null, tint = theme.text, modifier = Modifier.size(18.dp).padding(vertical = 2.dp))
                                        Text("${f.high ?: "--"}° ${f.low ?: "--"}°", color = theme.text, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (wide) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    clockBox(Modifier.weight(0.75f))
                    rightCards(Modifier.weight(1.45f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    clockBox(Modifier.fillMaxWidth())
                    rightCards(Modifier.fillMaxWidth())
                }
            }
        }
    }
}
