package com.nyxie.companion.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyxie.companion.model.NyxieThemeSpec
import com.nyxie.companion.network.NyxieClient

@Composable
fun DevicesSecurityScreen(
    client: NyxieClient,
    theme: NyxieThemeSpec,
) {
    val devices by client.devices.collectAsState()
    val logs by client.logs.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("AUTHORIZED SESSIONS", color = theme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                IconButton(onClick = { client.refreshSecurityData() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = theme.primary)
                }
            }
        }

        items(devices) { d ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = theme.surface,
                border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.28f)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(d.deviceName, color = theme.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(
                            "${d.deviceId} • ${if (d.revoked) "REVOKED" else if (d.online) "ONLINE" else "OFFLINE"}",
                            color = if (d.revoked) Color(0xFFEF4444) else if (d.online) Color(0xFF34D399) else theme.text.copy(alpha = 0.6f),
                            fontSize = 11.sp,
                        )
                    }
                    if (!d.revoked) {
                        IconButton(onClick = { client.revokeDevice(d.deviceId) }) {
                            Icon(Icons.Default.Block, contentDescription = "Revoke", tint = Color(0xFFEF4444))
                        }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(6.dp))
            Text("SENSITIVE CONFIRMATION GATE TEST", color = theme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { client.sendSensitiveAction("system.restart") }, modifier = Modifier.weight(1f)) {
                    Text("Test Restart Gate", color = Color(0xFFF59E0B), fontSize = 11.sp)
                }
                OutlinedButton(onClick = { client.sendSensitiveAction("system.shutdown") }, modifier = Modifier.weight(1f)) {
                    Text("Test Shutdown Gate", color = Color(0xFFEF4444), fontSize = 11.sp)
                }
            }
        }

        item {
            Spacer(Modifier.height(6.dp))
            Text("ACTIVITY AUDIT LOG (${logs.size})", color = theme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }

        items(logs) { log ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = theme.surface.copy(alpha = 0.7f),
            ) {
                Column(Modifier.fillMaxWidth().padding(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(log.action, color = theme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text(log.status.uppercase(), color = if (log.status == "ok") Color(0xFF34D399) else Color(0xFFEF4444), fontSize = 10.sp)
                    }
                    if (log.detail.isNotBlank()) {
                        Text(log.detail, color = theme.text.copy(alpha = 0.75f), fontSize = 11.sp)
                    }
                }
            }
        }
    }
}
