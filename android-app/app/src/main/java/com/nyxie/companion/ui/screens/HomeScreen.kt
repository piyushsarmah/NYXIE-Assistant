package com.nyxie.companion.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyxie.companion.model.ConnectionPhase
import com.nyxie.companion.model.NyxieState
import com.nyxie.companion.model.NyxieThemeSpec
import com.nyxie.companion.model.NyxieThemes
import com.nyxie.companion.network.NyxieClient
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    client: NyxieClient,
    onOpenPairing: () -> Unit,
    onToggleOrientation: () -> Unit,
) {
    val theme by client.theme.collectAsState()
    val state by client.state.collectAsState()
    val activeHost by client.activeHost.collectAsState()
    val pendingConfirm by client.pendingConfirm.collectAsState()
    val notice by client.notice.collectAsState()

    var bottomTab by remember { mutableIntStateOf(0) } // 0=Home, 1=Search, 2=To-Do, 3=Profile
    val homePageCount = 9
    val pagerState = rememberPagerState(pageCount = { homePageCount })
    val scope = rememberCoroutineScope()
    var fullscreenDesktop by remember { mutableStateOf(false) }
    var showThemeMenu by remember { mutableStateOf(false) }

    val connected = state != NyxieState.DISCONNECTED

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(theme.backgroundGlow, theme.background),
                )
            )
            .displayCutoutPadding(),
    ) {
        val isShortLandscape = maxHeight < 480.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // Top Utility Bar (isolated greeting & connection pill to prevent telemetry-driven redraws)
            if (!(bottomTab == 0 && pagerState.currentPage == 8 && fullscreenDesktop)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = if (isShortLandscape) 2.dp else 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HeaderTitleSlot(
                        client = client,
                        bottomTab = bottomTab,
                        pageIdx = pagerState.currentPage,
                        theme = theme,
                        modifier = Modifier.weight(1f),
                    )

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        HeaderConnectionBadge(client = client, connected = connected, theme = theme)
                        IconButton(onClick = onToggleOrientation, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Default.ScreenRotation, contentDescription = "Rotate", tint = theme.textMuted, modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = {
                                bottomTab = 0
                                scope.launch { pagerState.animateScrollToPage(8) }
                            },
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(Icons.Default.DesktopWindows, contentDescription = "Live Desktop", tint = theme.textMuted, modifier = Modifier.size(16.dp))
                        }
                        Box {
                            IconButton(onClick = { showThemeMenu = true }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Default.Palette, contentDescription = "Themes", tint = theme.secondary, modifier = Modifier.size(17.dp))
                            }
                            DropdownMenu(expanded = showThemeMenu, onDismissRequest = { showThemeMenu = false }) {
                                NyxieThemes.presets.forEach { preset ->
                                    DropdownMenuItem(
                                        text = { Text(preset.name) },
                                        onClick = {
                                            client.selectTheme(preset)
                                            showThemeMenu = false
                                        },
                                    )
                                }
                            }
                        }
                        IconButton(onClick = onOpenPairing, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Default.QrCode2, contentDescription = "Pair", tint = theme.textMuted, modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }

            // Tab Content: each slide/tab collects only the StateFlows it consumes so swipes stay at 60 FPS
            Box(modifier = Modifier.weight(1f)) {
                when (bottomTab) {
                    0 -> Column(Modifier.fillMaxSize()) {
                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = 0,
                            userScrollEnabled = !(pagerState.currentPage == 8 && fullscreenDesktop),
                            modifier = Modifier.weight(1f),
                        ) { page ->
                            when (page) {
                                0 -> OverviewPageSlot(client, theme, activeHost?.pcName ?: "LAPTOP", connected)
                                1 -> GaugesAndDeckPageSlot(client, theme, connected)
                                2 -> FullDeckPageSlot(client, theme)
                                3 -> AiQuotasPageSlot(client, theme)
                                4 -> FocusAndSessionsPageSlot(client, theme)
                                5 -> StudioPageSlot(client, theme)
                                6 -> TodoAlertsPageSlot(client, theme)
                                7 -> EnvironmentPageSlot(client, theme)
                                8 -> LiveDesktopScreen(
                                    client = client,
                                    theme = theme,
                                    fullscreen = fullscreenDesktop,
                                    onToggleFullscreen = { fullscreenDesktop = !fullscreenDesktop },
                                )
                            }
                        }
                        if (!(pagerState.currentPage == 8 && fullscreenDesktop)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                for (idx in 0 until homePageCount) {
                                    val active = pagerState.currentPage == idx
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 3.dp)
                                            .height(5.dp)
                                            .width(if (active) 18.dp else 5.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(if (active) theme.primary else theme.textMuted.copy(alpha = 0.35f))
                                            .clickable { scope.launch { pagerState.animateScrollToPage(idx) } },
                                    )
                                }
                            }
                        }
                    }
                    1 -> SearchTabSlot(client, theme, connected)
                    2 -> TodoTabSlot(client, theme)
                    3 -> ProfileTabSlot(client, theme, state)
                }
            }

            // 4-Tab Floating Pill Bottom Navigation Dock: Home, Search, To-Do, Profile
            if (!(bottomTab == 0 && pagerState.currentPage == 8 && fullscreenDesktop)) {
                Surface(
                    color = theme.surface.copy(alpha = 0.97f),
                    border = BorderStroke(1.dp, theme.cardBorder),
                    shape = RoundedCornerShape(24.dp),
                    shadowElevation = if (theme.isLight) 8.dp else 4.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = if (isShortLandscape) 14.dp else 12.dp,
                            vertical = if (isShortLandscape) 3.dp else 6.dp,
                        ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = if (isShortLandscape) 3.dp else 6.dp, horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val tabs = remember {
                            listOf(
                                Triple(0, "Home", Icons.Default.Home),
                                Triple(1, "Search", Icons.Default.Search),
                                Triple(2, "To-Do", Icons.Default.Checklist),
                                Triple(3, "Profile", Icons.Default.Person),
                            )
                        }
                        tabs.forEach { (idx, label, icon) ->
                            val selected = bottomTab == idx
                            if (isShortLandscape) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (selected) theme.secondary.copy(alpha = 0.24f) else Color.Transparent)
                                        .clickable {
                                            bottomTab = idx
                                            if (idx == 3) client.refreshSecurityData()
                                            if (idx == 1) client.refreshAiModels()
                                        }
                                        .padding(horizontal = 14.dp, vertical = 5.dp),
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = label,
                                        tint = if (selected) theme.secondary else theme.textMuted,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = label,
                                        color = if (selected) theme.primary else theme.textMuted,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    )
                                }
                            } else {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (selected) theme.secondary.copy(alpha = 0.22f) else Color.Transparent)
                                        .clickable {
                                            bottomTab = idx
                                            if (idx == 3) client.refreshSecurityData()
                                            if (idx == 1) client.refreshAiModels()
                                        }
                                        .padding(horizontal = 18.dp, vertical = 6.dp),
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = label,
                                        tint = if (selected) theme.secondary else theme.textMuted,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = label,
                                        color = if (selected) theme.primary else theme.textMuted,
                                        fontSize = 10.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        notice?.let { msg ->
            LaunchedEffect(msg) {
                kotlinx.coroutines.delay(2600)
                client.clearNotice()
            }
            Surface(
                color = theme.surfaceElevated,
                border = BorderStroke(1.dp, Color(0xFF22C55E).copy(alpha = 0.55f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 72.dp),
            ) {
                Text(
                    text = msg,
                    color = theme.text,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        pendingConfirm?.let { req ->
            AlertDialog(
                onDismissRequest = { client.answerConfirmation(false) },
                containerColor = theme.surface,
                title = { Text("Confirmation Required", color = Color(0xFFF59E0B), fontWeight = FontWeight.Bold) },
                text = { Text(req.summary, color = theme.text) },
                confirmButton = {
                    Button(
                        onClick = { client.answerConfirmation(true) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                    ) { Text("Approve", color = Color.White) }
                },
                dismissButton = {
                    OutlinedButton(onClick = { client.answerConfirmation(false) }) {
                        Text("Deny", color = Color(0xFFEF4444))
                    }
                },
            )
        }
    }
}

@Composable
private fun HeaderTitleSlot(
    client: NyxieClient,
    bottomTab: Int,
    pageIdx: Int,
    theme: NyxieThemeSpec,
    modifier: Modifier = Modifier,
) {
    val profile by client.profile.collectAsState()
    val host by client.activeHost.collectAsState()
    val titles = remember {
        listOf(
            "Overview",
            "Hardware Monitor",
            "Control Deck",
            "AI Quotas",
            "Focus & Sessions",
            "Studio & Alerts",
            "Quick Notes",
            "Environment",
            "Live Desktop",
        )
    }
    val headline = when (bottomTab) {
        0 -> if (pageIdx == 0) timeGreeting(profile.name) else titles.getOrElse(pageIdx) { "NYXIE" }
        1 -> "Search & AI"
        2 -> "To-Do Calendar"
        else -> "Devices & Profile"
    }
    val subtitle = when (bottomTab) {
        0 -> host?.pcName ?: "Personal Companion"
        1 -> "Google · Local & Cloud AI"
        2 -> "Schedule & Daily Tasks"
        else -> host?.pcName ?: "Account & Pairing"
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        ProfileAvatarImage(profile.avatarB64, profile.name, theme, sizeDp = 30)
        Column {
            Text(
                text = headline,
                color = theme.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Text(
                text = subtitle,
                color = theme.textMuted,
                fontSize = 9.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun HeaderConnectionBadge(
    client: NyxieClient,
    connected: Boolean,
    theme: NyxieThemeSpec,
) {
    val route by client.routeStatus.collectAsState()
    val host by client.activeHost.collectAsState()
    val (label, dot) = when {
        connected && route.activeTransport == "lan" -> "LAN ${host?.lastLatencyMs?.takeIf { it > 0 }?.let { "${it}ms" } ?: ""}".trim() to Color(0xFF22C55E)
        connected && route.activeTransport == "tailscale" -> "TS ${host?.lastLatencyMs?.takeIf { it > 0 }?.let { "${it}ms" } ?: ""}".trim() to Color(0xFF38BDF8)
        connected && route.activeTransport == "cloudflare" -> "CF ${host?.lastLatencyMs?.takeIf { it > 0 }?.let { "${it}ms" } ?: ""}".trim() to Color(0xFFF59E0B)
        route.phase == ConnectionPhase.RECONNECTING || route.phase == ConnectionPhase.SWITCHING || route.phase == ConnectionPhase.SEARCHING -> "Sync..." to Color(0xFFF59E0B)
        else -> "Offline" to Color(0xFFEF4444)
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = dot.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, dot.copy(alpha = 0.45f)),
        modifier = Modifier.clickable { client.reconnectControl() },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(dot))
            Text(label, color = theme.text, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun OverviewPageSlot(client: NyxieClient, theme: NyxieThemeSpec, pcName: String, connected: Boolean) {
    val telemetry by client.dashboard.collectAsState()
    val coding by client.coding.collectAsState()
    PageHomeOverview(client, theme, telemetry, coding, pcName, connected)
}

@Composable
private fun GaugesAndDeckPageSlot(client: NyxieClient, theme: NyxieThemeSpec, connected: Boolean) {
    val telemetry by client.dashboard.collectAsState()
    PageGaugesAndQuickDeck(client, theme, telemetry, connected)
}

@Composable
private fun FullDeckPageSlot(client: NyxieClient, theme: NyxieThemeSpec) {
    val customShortcuts by client.shortcuts.collectAsState()
    PageFullControlDeck(client, theme, customShortcuts)
}

@Composable
private fun AiQuotasPageSlot(client: NyxieClient, theme: NyxieThemeSpec) {
    val coding by client.coding.collectAsState()
    PageAiCodingQuotas(theme, coding)
}

@Composable
private fun FocusAndSessionsPageSlot(client: NyxieClient, theme: NyxieThemeSpec) {
    val coding by client.coding.collectAsState()
    val rules by client.rules.collectAsState()
    PageFocusAndSessions(client, theme, coding, rules)
}

@Composable
private fun StudioPageSlot(client: NyxieClient, theme: NyxieThemeSpec) {
    val telemetry by client.dashboard.collectAsState()
    val rules by client.rules.collectAsState()
    val notifications by client.notifications.collectAsState()
    PageStudioOnAirAndNotifications(client, theme, telemetry, rules, notifications)
}

@Composable
private fun TodoAlertsPageSlot(client: NyxieClient, theme: NyxieThemeSpec) {
    val todos by client.todos.collectAsState()
    val notifications by client.notifications.collectAsState()
    PageTodoAndAlerts(client, theme, todos, notifications)
}

@Composable
private fun EnvironmentPageSlot(client: NyxieClient, theme: NyxieThemeSpec) {
    val telemetry by client.dashboard.collectAsState()
    PageEnvironmentAndClock(theme, telemetry)
}

@Composable
private fun SearchTabSlot(client: NyxieClient, theme: NyxieThemeSpec, connected: Boolean) {
    val aiMessages by client.aiMessages.collectAsState()
    val ollamaModels by client.ollamaModels.collectAsState()
    SearchTabScreen(client, theme, connected, aiMessages, ollamaModels)
}

@Composable
private fun TodoTabSlot(client: NyxieClient, theme: NyxieThemeSpec) {
    val todos by client.todos.collectAsState()
    TodoTabScreen(client, theme, todos)
}

@Composable
private fun ProfileTabSlot(client: NyxieClient, theme: NyxieThemeSpec, state: com.nyxie.companion.model.NyxieState) {
    val profile by client.profile.collectAsState()
    val activeHost by client.activeHost.collectAsState()
    val hosts by client.hosts.collectAsState()
    val devices by client.devices.collectAsState()
    val logs by client.logs.collectAsState()
    ProfileTabScreen(client, theme, profile, state, activeHost, hosts, devices, logs)
}
