package com.nyxie.companion.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyxie.companion.model.*
import com.nyxie.companion.network.NyxieClient
import com.nyxie.companion.ui.components.CinemaCard
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProfileTabScreen(
    client: NyxieClient,
    theme: NyxieThemeSpec,
    profile: UserProfile,
    state: NyxieState,
    activeHost: PairedHost?,
    savedHosts: List<PairedHost>,
    devices: List<DeviceRecord>,
    logs: List<AuditLogItem>,
) {
    val ctx = LocalContext.current
    val connectionInfo by client.connectionInfo.collectAsState()
    val routeStatus by client.routeStatus.collectAsState()
    val discovered by client.discoveredLaptops.collectAsState()
    val mdnsScanning by client.mdnsScanning.collectAsState()
    var draft by remember(profile) { mutableStateOf(profile) }

    var hostIp by remember(activeHost) { mutableStateOf(activeHost?.host ?: "") }
    var port by remember(activeHost) { mutableStateOf((activeHost?.port ?: 8765).toString()) }
    var pin by remember { mutableStateOf("") }
    var tls by remember(activeHost) { mutableStateOf(activeHost?.tls ?: true) }
    var certSha by remember { mutableStateOf(activeHost?.certSha256 ?: "") }
    var pairStatus by remember { mutableStateOf<String?>(null) }
    var pairBusy by remember { mutableStateOf(false) }

    var showScanner by remember { mutableStateOf(false) }
    var showEditEndpoints by remember { mutableStateOf(false) }
    var showTailscaleHelp by remember { mutableStateOf(false) }

    var editLanIp by remember(activeHost) { mutableStateOf(activeHost?.lanHost ?: "") }
    var editLanPort by remember(activeHost) { mutableStateOf((activeHost?.lanPort ?: 8765).toString()) }
    var editTsIp by remember(activeHost) { mutableStateOf(activeHost?.tailscaleIp ?: "") }
    var editTsDns by remember(activeHost) { mutableStateOf(activeHost?.tailscaleDns ?: "") }
    var editCfUrl by remember(activeHost) { mutableStateOf(activeHost?.cloudflareUrl ?: "") }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            ctx.contentResolver.openInputStream(uri)?.use { stream ->
                val raw = BitmapFactory.decodeStream(stream)
                if (raw != null) {
                    val scaled = Bitmap.createScaledBitmap(raw, 256, 256, true)
                    val out = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
                    val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    draft = draft.copy(avatarB64 = b64)
                }
            }
        } catch (_: Exception) {
        }
    }

    if (showScanner) {
        QrScannerScreen(
            theme = theme,
            onResult = { parsed ->
                showScanner = false
                hostIp = parsed.host
                port = parsed.port.toString()
                pin = parsed.pin
                tls = parsed.tls
                certSha = parsed.certSha256
                pairBusy = true
                client.pair(
                    host = parsed.host,
                    port = parsed.port,
                    pin = parsed.pin,
                    useTls = parsed.tls,
                    certSha256 = parsed.certSha256,
                    lanHost = parsed.lanHost,
                    lanPort = parsed.lanPort,
                    lanTls = parsed.lanTls,
                    lanCertSha256 = parsed.certSha256,
                    tailscaleIp = parsed.tailscaleIp,
                    tailscaleDns = parsed.tailscaleDns,
                    cloudflareUrl = parsed.cloudflareUrl,
                    nonce = parsed.nonce,
                ) { ok, msg ->
                    pairBusy = false
                    pairStatus = msg
                    if (ok) client.refreshSecurityData()
                }
            },
            onClose = { showScanner = false },
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Centered Profile Hero & Live Status Summary (matching reference Profile card)
        CinemaCard(theme = theme, tint = theme.secondary) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier.clickable { imagePicker.launch("image/*") },
                    contentAlignment = Alignment.BottomEnd,
                ) {
                    Surface(
                        shape = CircleShape,
                        border = BorderStroke(2.5.dp, theme.secondary),
                        color = Color.Transparent,
                        modifier = Modifier.padding(2.dp),
                    ) {
                        ProfileAvatarImage(draft.avatarB64, draft.name, theme, sizeDp = 82)
                    }
                    Surface(shape = CircleShape, color = theme.secondary, modifier = Modifier.size(26.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.CameraAlt, contentDescription = "Pick Photo", tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                    }
                }
                Text(timeGreeting(draft.name), color = theme.primary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = activeHost?.pcName?.let { "$it · Tap photo to update avatar" } ?: "Personal Companion · Tap photo to update",
                    color = theme.textMuted,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${savedHosts.size}", color = theme.primary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("Paired PCs", color = theme.textMuted, fontSize = 10.sp)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(routeStatus.activeTransport.uppercase(), color = theme.teal, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("Transport", color = theme.textMuted, fontSize = 10.sp)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${devices.size}", color = theme.secondary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("Devices", color = theme.textMuted, fontSize = 10.sp)
                    }
                }
            }
        }

        // 2. Personal Metrics, Bio & Social Handles
        CinemaCard(theme = theme) {
            Text("PROFILE, BIO & SOCIAL HANDLES", color = theme.secondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = draft.name, onValueChange = { draft = draft.copy(name = it) }, label = { Text("Name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = draft.age, onValueChange = { draft = draft.copy(age = it) }, label = { Text("Age") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(value = draft.height, onValueChange = { draft = draft.copy(height = it) }, label = { Text("Height") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(value = draft.weight, onValueChange = { draft = draft.copy(weight = it) }, label = { Text("Weight") }, modifier = Modifier.weight(1f), singleLine = true)
            }
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = draft.bio, onValueChange = { draft = draft.copy(bio = it) }, label = { Text("About / Bio") }, modifier = Modifier.fillMaxWidth(), maxLines = 3)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = draft.instagram, onValueChange = { draft = draft.copy(instagram = it) }, label = { Text("Instagram") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(value = draft.twitter, onValueChange = { draft = draft.copy(twitter = it) }, label = { Text("Twitter / X") }, modifier = Modifier.weight(1f), singleLine = true)
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = draft.facebook, onValueChange = { draft = draft.copy(facebook = it) }, label = { Text("Facebook") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(value = draft.youtube, onValueChange = { draft = draft.copy(youtube = it) }, label = { Text("YouTube") }, modifier = Modifier.weight(1f), singleLine = true)
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { client.saveProfile(draft) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = theme.primary, contentColor = theme.background),
            ) { Text("Save & Sync Profile", fontWeight = FontWeight.Bold) }
        }

        // 3. Devices & Connectivity Section (Hybrid Transport Control)
        CinemaCard(theme = theme) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("DEVICES & CONNECTIVITY", color = theme.secondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                IconButton(onClick = { client.reconnectControl(); client.refreshSecurityData() }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reconnect & Refresh", tint = theme.primary, modifier = Modifier.size(16.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("Paired Laptop: ${activeHost?.pcName ?: "Not Paired"}", color = theme.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (activeHost != null) {
                Text("Device ID: ${activeHost.pcId}", color = theme.textMuted, fontSize = 10.sp)
            }
            Text(
                text = routeStatus.phase.label,
                color = if (state == NyxieState.DISCONNECTED) Color(0xFFEF4444) else Color(0xFF22C55E),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
            if (connectionInfo.isNotBlank()) {
                Text(connectionInfo, color = theme.textMuted, fontSize = 10.sp)
            }
            val lastOk = activeHost?.lastConnectedAtMs?.takeIf { it > 0L }?.let {
                SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(it))
            } ?: "Never"
            val latLabel = activeHost?.lastLatencyMs?.takeIf { it > 0L }?.let { "$it ms" } ?: "--"
            Text("Latency: $latLabel  •  Last Connected: $lastOk", color = theme.textMuted, fontSize = 11.sp)

            Spacer(Modifier.height(8.dp))
            // Availability Chips (LAN / Tailscale / Cloudflare)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                @Composable
                fun RouteBadge(label: String, avail: Boolean, ms: Long, modifier: Modifier) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (avail) Color(0xFF22C55E).copy(alpha = 0.14f) else theme.surfaceElevated,
                        border = BorderStroke(1.dp, if (avail) Color(0xFF22C55E).copy(alpha = 0.45f) else theme.cardBorder),
                        modifier = modifier,
                    ) {
                        Column(Modifier.padding(horizontal = 8.dp, vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(label, color = if (avail) Color(0xFF22C55E) else theme.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(if (avail && ms > 0) "${ms}ms" else if (avail) "OK" else "Offline", color = theme.textMuted, fontSize = 9.sp)
                        }
                    }
                }
                RouteBadge("LAN", routeStatus.lanAvailable, routeStatus.lanLatencyMs, Modifier.weight(1f))
                RouteBadge("Tailscale", routeStatus.tailscaleAvailable, routeStatus.tailscaleLatencyMs, Modifier.weight(1f))
                RouteBadge("Cloudflare", routeStatus.cloudflareAvailable, routeStatus.cloudflareLatencyMs, Modifier.weight(1f))
            }

            if (activeHost != null) {
                Spacer(Modifier.height(8.dp))
                Text("CONNECTION PREFERENCE", color = theme.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ConnectionPreference.entries.forEach { pref ->
                        val selected = activeHost.connectionPreference == pref.id
                        FilterChip(
                            selected = selected,
                            onClick = { client.setConnectionPreference(pref) },
                            label = { Text(pref.label, fontSize = 10.sp) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { client.reconnectControl() },
                    border = BorderStroke(1.dp, theme.cardBorder),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.Sync, null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reconnect", fontSize = 11.sp)
                }
                if (activeHost != null) {
                    OutlinedButton(
                        onClick = { showEditEndpoints = !showEditEndpoints },
                        border = BorderStroke(1.dp, theme.cardBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Edit Addresses", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = { client.forgetHost(activeHost.pcId) },
                        border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.5f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text("Forget", fontSize = 11.sp, color = Color(0xFFEF4444))
                    }
                }
            }

            if (showEditEndpoints && activeHost != null) {
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = editLanIp, onValueChange = { editLanIp = it }, label = { Text("LAN IP") }, modifier = Modifier.weight(2f), singleLine = true)
                        OutlinedTextField(value = editLanPort, onValueChange = { editLanPort = it }, label = { Text("Port") }, modifier = Modifier.weight(1f), singleLine = true)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = editTsIp, onValueChange = { editTsIp = it }, label = { Text("Tailscale IP") }, modifier = Modifier.weight(1f), singleLine = true)
                        OutlinedTextField(value = editTsDns, onValueChange = { editTsDns = it }, label = { Text("MagicDNS Host") }, modifier = Modifier.weight(1.3f), singleLine = true)
                    }
                    OutlinedTextField(value = editCfUrl, onValueChange = { editCfUrl = it }, label = { Text("Cloudflare Fallback URL") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Button(
                        onClick = {
                            client.updateAllEndpoints(editLanIp, editLanPort.toIntOrNull() ?: 8765, editTsIp, editTsDns, editCfUrl)
                            showEditEndpoints = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Save Endpoints (No Re-Pair Needed)")
                    }
                }
            }

            if (savedHosts.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("SWITCH PAIRED PC", color = theme.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                savedHosts.forEach { item ->
                    Surface(
                        onClick = { client.switchHost(item) },
                        shape = RoundedCornerShape(10.dp),
                        color = theme.surfaceElevated,
                        border = BorderStroke(1.dp, if (item.pcId == activeHost?.pcId) theme.secondary else theme.cardBorder),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    ) {
                        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("${item.pcName} (${item.httpBase()})", color = theme.text, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            if (item.pcId == activeHost?.pcId) Text("ACTIVE", color = Color(0xFF22C55E), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // 4. Pair Laptop: Find My Laptop, Scan QR (CameraX+ML Kit), Address & PIN
        CinemaCard(theme = theme) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("PAIRING (FIND LAPTOP · QR · PIN)", color = theme.secondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = { showTailscaleHelp = !showTailscaleHelp }) {
                    Text("Tailscale Guide", fontSize = 10.sp, color = theme.teal)
                }
            }
            if (showTailscaleHelp) {
                Text(
                    "Install the official Tailscale client on Windows & Android (Play Store) and sign into the same account. NYXIE auto-detects your 100.x.y.z / MagicDNS address for encrypted remote control anywhere.",
                    color = theme.textMuted,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.height(6.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { showScanner = true },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = theme.secondary, contentColor = Color.White),
                ) {
                    Icon(Icons.Default.QrCodeScanner, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Scan QR", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = { if (mdnsScanning) client.stopMdnsDiscovery() else client.startMdnsDiscovery() },
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, theme.cardBorder),
                ) {
                    Icon(Icons.Default.WifiFind, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (mdnsScanning) "Scanning..." else "Find My Laptop", fontSize = 12.sp)
                }
            }
            discovered.forEach { d ->
                Spacer(Modifier.height(6.dp))
                Surface(
                    onClick = {
                        hostIp = d.host
                        port = d.port.toString()
                        tls = d.tls
                        pairStatus = "Found ${d.pcName} at ${d.host}:${d.port} — enter 6-digit PIN"
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = theme.surfaceElevated,
                    border = BorderStroke(1.dp, theme.teal.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${d.pcName} (${d.host}:${d.port})", color = theme.text, fontSize = 12.sp)
                        Text("USE", color = theme.teal, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = port == "8765" && !hostIp.contains("trycloudflare.com", ignoreCase = true) && !hostIp.endsWith(".ts.net", ignoreCase = true),
                    onClick = { port = "8765"; tls = true },
                    label = { Text("LAN", fontSize = 11.sp) },
                )
                FilterChip(
                    selected = hostIp.startsWith("100.") || hostIp.endsWith(".ts.net", ignoreCase = true),
                    onClick = { port = "8765"; tls = true },
                    label = { Text("Tailscale", fontSize = 11.sp) },
                )
                FilterChip(
                    selected = port == "443" || hostIp.contains("trycloudflare.com", ignoreCase = true),
                    onClick = { port = "443"; tls = true; certSha = "" },
                    label = { Text("Cloudflare", fontSize = 11.sp) },
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = hostIp,
                    onValueChange = { next ->
                        hostIp = next
                        if (next.contains("trycloudflare.com", ignoreCase = true) || (next.startsWith("https://", ignoreCase = true) && !next.contains(".ts.net"))) {
                            port = "443"
                            tls = true
                            certSha = ""
                        } else if (next.endsWith(".ts.net", ignoreCase = true) || next.startsWith("100.")) {
                            if (port == "443" || port.isBlank()) port = "8765"
                            tls = true
                        }
                    },
                    label = { Text("LAN / Tailscale / Cloudflare") },
                    placeholder = { Text("192.168.x.x or laptop.ts.net", fontSize = 11.sp) },
                    modifier = Modifier.weight(2.2f),
                    singleLine = true,
                )
                OutlinedTextField(value = port, onValueChange = { port = it }, label = { Text("Port") }, modifier = Modifier.weight(1f), singleLine = true)
            }
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = pin, onValueChange = { pin = it }, label = { Text("6-Digit PIN") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = tls, onCheckedChange = { tls = it })
                Text("Encrypted TLS (HTTPS / WSS)", color = theme.text, fontSize = 12.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        pairBusy = true
                        client.pair(hostIp, port.toIntOrNull() ?: 8765, pin, tls, certSha) { ok, msg ->
                            pairBusy = false
                            pairStatus = msg
                            if (ok) client.refreshSecurityData()
                        }
                    },
                    enabled = !pairBusy && hostIp.isNotBlank() && pin.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (pairBusy) "Pairing..." else "Connect & Pair PC")
                }
                if (activeHost != null) {
                    OutlinedButton(
                        onClick = {
                            client.updateRemoteEndpoint(hostIp, port.toIntOrNull() ?: 8765, tls, certSha)
                            pairStatus = "Updated URL & reconnecting..."
                        },
                        enabled = !pairBusy && hostIp.isNotBlank(),
                        border = BorderStroke(1.dp, theme.cardBorder),
                    ) {
                        Text("Update URL", fontSize = 12.sp)
                    }
                }
            }
            pairStatus?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, color = theme.teal, fontSize = 12.sp)
            }
        }

        // 5. Authorized Devices & Audit Logs
        CinemaCard(theme = theme) {
            Text("AUTHORIZED SESSIONS (${devices.size})", color = theme.secondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            devices.forEach { d ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(d.deviceName, color = theme.text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (d.revoked) "REVOKED" else if (d.online) "ONLINE" else "OFFLINE",
                            color = if (d.revoked) Color(0xFFEF4444) else if (d.online) Color(0xFF22C55E) else theme.textMuted,
                            fontSize = 10.sp,
                        )
                    }
                    if (!d.revoked) {
                        TextButton(onClick = { client.revokeDevice(d.deviceId) }) {
                            Text("Revoke", color = Color(0xFFEF4444), fontSize = 11.sp)
                        }
                    }
                }
            }
            if (logs.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("RECENT ACTIVITY LOG", color = theme.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                logs.take(5).forEach { l ->
                    Text("• ${l.action} (${l.status}) ${l.detail}", color = theme.textMuted, fontSize = 10.sp, maxLines = 1)
                }
            }
        }
    }
}
