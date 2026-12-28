package com.nyxie.companion.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyxie.companion.model.NyxieThemeSpec
import com.nyxie.companion.model.PairedHost
import com.nyxie.companion.network.NyxieClient

@Composable
fun PairingScreen(
    client: NyxieClient,
    theme: NyxieThemeSpec,
    hosts: List<PairedHost>,
    activeHost: PairedHost?,
    onDone: () -> Unit,
) {
    val discovered by client.discoveredLaptops.collectAsState()
    val scanning by client.mdnsScanning.collectAsState()

    var hostIp by remember { mutableStateOf(activeHost?.host ?: "") }
    var port by remember { mutableStateOf((activeHost?.port ?: 8765).toString()) }
    var pin by remember { mutableStateOf("") }
    var tls by remember { mutableStateOf(activeHost?.tls ?: true) }
    var certSha by remember { mutableStateOf(activeHost?.certSha256 ?: "") }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }
    var showTailscaleHelp by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { client.stopMdnsDiscovery() }
    }

    if (showQrScanner) {
        QrScannerScreen(
            theme = theme,
            onResult = { parsed ->
                showQrScanner = false
                hostIp = parsed.host
                port = parsed.port.toString()
                pin = parsed.pin
                tls = parsed.tls
                certSha = parsed.certSha256
                busy = true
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
                    busy = false
                    status = msg
                    if (ok) onDone()
                }
            },
            onClose = { showQrScanner = false },
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(theme.background)
            .displayCutoutPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("NYXIE 2.0 • PAIR LAPTOP", color = theme.primary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Pair once · Automatic LAN, Tailscale & Cloudflare switching", color = theme.textMuted, fontSize = 12.sp)
            }
            if (activeHost != null) {
                IconButton(onClick = onDone) { Icon(Icons.Default.Close, null, tint = theme.text) }
            }
        }

        // Option 1: Find My Laptop (mDNS)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = theme.surface,
            border = BorderStroke(1.dp, theme.cardBorder),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("1. FIND MY LAPTOP (LOCAL WI-FI)", color = theme.secondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    OutlinedButton(
                        onClick = { if (scanning) client.stopMdnsDiscovery() else client.startMdnsDiscovery() },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Icon(if (scanning) Icons.Default.Stop else Icons.Default.WifiFind, null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (scanning) "Scanning..." else "Find My Laptop", fontSize = 11.sp)
                    }
                }
                if (discovered.isEmpty()) {
                    Text(
                        if (scanning) "Listening for NYXIE desktops on LAN..." else "Tap Find My Laptop on the same Wi-Fi/hotspot to discover your PC automatically.",
                        color = theme.textMuted,
                        fontSize = 11.sp,
                    )
                } else {
                    discovered.forEach { d ->
                        Surface(
                            onClick = {
                                val existing = hosts.firstOrNull { it.pcId == d.pcId }
                                if (existing != null) {
                                    client.switchHost(existing.copy(lanHost = d.host, lanPort = d.port, host = d.host, port = d.port))
                                    onDone()
                                } else {
                                    hostIp = d.host
                                    port = d.port.toString()
                                    tls = d.tls
                                    status = "Selected ${d.pcName} (${d.host}). Enter the 6-digit PIN shown on PC."
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = theme.surfaceElevated,
                            border = BorderStroke(1.dp, theme.teal.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column {
                                    Text(d.pcName, color = theme.text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text("${d.host}:${d.port} • mDNS Verified", color = theme.teal, fontSize = 11.sp)
                                }
                                Text(
                                    if (hosts.any { it.pcId == d.pcId }) "CONNECT" else "SELECT",
                                    color = theme.primary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Option 2 & 3: QR Scan + Manual Address & 6-Digit PIN
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = theme.surface,
            border = BorderStroke(1.dp, theme.cardBorder),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("2. SCAN QR CODE OR ENTER ADDRESS & PIN", color = theme.secondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Button(
                    onClick = { showQrScanner = true },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = theme.primary, contentColor = theme.background),
                ) {
                    Icon(Icons.Default.QrCodeScanner, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Scan Pairing QR Code", fontWeight = FontWeight.Bold)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = port == "8765" && !hostIp.contains("trycloudflare.com", ignoreCase = true) && !hostIp.endsWith(".ts.net", ignoreCase = true),
                        onClick = { port = "8765"; tls = true },
                        label = { Text("LAN / Wi-Fi", fontSize = 11.sp) },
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
                        label = { Text("LAN IP, Tailscale Host, or Cloudflare") },
                        placeholder = { Text("192.168.1.x / laptop.ts.net", fontSize = 11.sp) },
                        modifier = Modifier.weight(2.2f),
                        singleLine = true,
                    )
                    OutlinedTextField(value = port, onValueChange = { port = it }, label = { Text("Port") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                OutlinedTextField(value = pin, onValueChange = { pin = it }, label = { Text("6-Digit PIN") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = tls, onCheckedChange = { tls = it })
                        Text("TLS Encryption", color = theme.text, fontSize = 12.sp)
                    }
                    TextButton(onClick = { showTailscaleHelp = !showTailscaleHelp }) {
                        Text("Tailscale Setup?", fontSize = 11.sp, color = theme.teal)
                    }
                }
                if (showTailscaleHelp) {
                    Text(
                        "For anywhere access without Wi-Fi or port forwarding: install the official Tailscale app on both Windows and Android (Play Store), sign into the same private account, and toggle Tailscale ON.",
                        color = theme.textMuted,
                        fontSize = 11.sp,
                    )
                }
                Button(
                    onClick = {
                        busy = true
                        client.pair(hostIp, port.toIntOrNull() ?: 8765, pin, tls, certSha) { ok, msg ->
                            busy = false
                            status = msg
                            if (ok) onDone()
                        }
                    },
                    enabled = !busy && hostIp.isNotBlank() && pin.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (busy) "Connecting..." else "Pair Laptop")
                }
                status?.let { Text(it, color = theme.teal, fontSize = 12.sp) }
            }
        }

        if (hosts.isNotEmpty()) {
            Text("TRUSTED LAPTOPS (${hosts.size})", color = theme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            LazyColumn(modifier = Modifier.heightIn(max = 220.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(hosts) { item ->
                    Surface(
                        onClick = {
                            client.switchHost(item)
                            onDone()
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = theme.surface,
                        border = BorderStroke(1.dp, if (item.pcId == activeHost?.pcId) theme.primary else theme.cardBorder),
                    ) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(item.pcName, color = theme.text, fontWeight = FontWeight.Bold)
                                Text(
                                    "${item.httpBase()} • LAN ${item.lanHost.ifBlank { "-" }}${if (item.tailscaleTarget().isNotBlank()) " • TS ${item.tailscaleTarget()}" else ""}",
                                    color = theme.textMuted,
                                    fontSize = 11.sp,
                                )
                            }
                            if (item.pcId == activeHost?.pcId) {
                                Text("ACTIVE", color = Color(0xFF22C55E), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            IconButton(onClick = { client.forgetHost(item.pcId) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.DeleteOutline, "Forget", tint = Color(0xFFEF4444), modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
