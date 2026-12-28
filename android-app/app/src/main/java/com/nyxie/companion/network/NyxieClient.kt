package com.nyxie.companion.network

import android.content.Context
import android.content.SharedPreferences
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.nyxie.companion.model.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetAddress
import java.net.UnknownHostException
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

class NyxieClient(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("nyxie_private_prefs", Context.MODE_PRIVATE)
    private val securePrefs: SharedPreferences = createEncryptedPrefs(appContext, prefs)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun createEncryptedPrefs(ctx: Context, legacyPrefs: SharedPreferences): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(ctx)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            val enc = EncryptedSharedPreferences.create(
                ctx,
                "nyxie_secure_vault",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
            // Migrate legacy paired_hosts out of plain SharedPreferences
            val legacyHosts = legacyPrefs.getString("paired_hosts", null)
            if (!legacyHosts.isNullOrBlank() && enc.getString("paired_hosts", null).isNullOrBlank()) {
                enc.edit().putString("paired_hosts", legacyHosts).apply()
                legacyPrefs.edit().remove("paired_hosts").apply()
            }
            enc
        } catch (_: Exception) {
            legacyPrefs
        }
    }

    val deviceId: String = securePrefs.getString("device_id", null) ?: run {
        val legacy = prefs.getString("device_id", null)
        val id = legacy ?: "nyxie-mob-${UUID.randomUUID().toString().take(8)}"
        securePrefs.edit().putString("device_id", id).apply()
        id
    }
    val deviceName: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim()

    private val _hosts = MutableStateFlow(loadHosts())
    val hosts: StateFlow<List<PairedHost>> = _hosts.asStateFlow()

    private val _activeHost = MutableStateFlow(loadActiveHost())
    val activeHost: StateFlow<PairedHost?> = _activeHost.asStateFlow()

    private val _state = MutableStateFlow(NyxieState.DISCONNECTED)
    val state: StateFlow<NyxieState> = _state.asStateFlow()

    private val _theme = MutableStateFlow(NyxieThemes.byId(prefs.getString("theme_id", "cinema_dark") ?: "cinema_dark"))
    val theme: StateFlow<NyxieThemeSpec> = _theme.asStateFlow()

    private val _dashboard = MutableStateFlow(DashboardTelemetry())
    val dashboard: StateFlow<DashboardTelemetry> = _dashboard.asStateFlow()

    private val _coding = MutableStateFlow(CodingCommandState())
    val coding: StateFlow<CodingCommandState> = _coding.asStateFlow()

    private val _todos = MutableStateFlow<List<TodoItem>>(emptyList())
    val todos: StateFlow<List<TodoItem>> = _todos.asStateFlow()

    private val _notifications = MutableStateFlow<List<NotificationItem>>(emptyList())
    val notifications: StateFlow<List<NotificationItem>> = _notifications.asStateFlow()

    private val _rules = MutableStateFlow<List<RuleItem>>(emptyList())
    val rules: StateFlow<List<RuleItem>> = _rules.asStateFlow()

    private val _screenFrame = MutableStateFlow<ImageBitmap?>(null)
    val screenFrame: StateFlow<ImageBitmap?> = _screenFrame.asStateFlow()

    private val _fpsActual = MutableStateFlow(0)
    val fpsActual: StateFlow<Int> = _fpsActual.asStateFlow()

    private val _devices = MutableStateFlow<List<DeviceRecord>>(emptyList())
    val devices: StateFlow<List<DeviceRecord>> = _devices.asStateFlow()

    private val _logs = MutableStateFlow<List<AuditLogItem>>(emptyList())
    val logs: StateFlow<List<AuditLogItem>> = _logs.asStateFlow()

    private val _pcClipboard = MutableStateFlow("")
    val pcClipboard: StateFlow<String> = _pcClipboard.asStateFlow()

    private val _pendingConfirm = MutableStateFlow<ConfirmationPrompt?>(null)
    val pendingConfirm: StateFlow<ConfirmationPrompt?> = _pendingConfirm.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private val _profile = MutableStateFlow(loadLocalProfile())
    val profile: StateFlow<UserProfile> = _profile.asStateFlow()

    private val _aiMessages = MutableStateFlow<List<AiChatMessage>>(emptyList())
    val aiMessages: StateFlow<List<AiChatMessage>> = _aiMessages.asStateFlow()

    private val _ollamaModels = MutableStateFlow<List<String>>(emptyList())
    val ollamaModels: StateFlow<List<String>> = _ollamaModels.asStateFlow()

    private val _aiBusy = MutableStateFlow(false)
    val aiBusy: StateFlow<Boolean> = _aiBusy.asStateFlow()

    private val _aiCapabilities = MutableStateFlow<JSONObject?>(null)
    val aiCapabilities: StateFlow<JSONObject?> = _aiCapabilities.asStateFlow()

    private val _shortcuts = MutableStateFlow<List<CustomShortcutSpec>>(emptyList())
    val shortcuts: StateFlow<List<CustomShortcutSpec>> = _shortcuts.asStateFlow()

    private val _connectionInfo = MutableStateFlow("")
    val connectionInfo: StateFlow<String> = _connectionInfo.asStateFlow()

    private var controlWs: WebSocket? = null
    private var screenWs: WebSocket? = null
    private var reconnectJob: Job? = null
    private var stopAutoReconnect = false
    private var frameCount = 0
    private var fpsWindowStart = System.currentTimeMillis()

    val connectionManager = HybridConnectionManager(
        context = appContext,
        scope = scope,
        httpBuilder = { sha, timeoutMs -> buildHttpClient(sha, timeoutMs) },
        onSwitchEndpoint = { host, chosen ->
            val updated = host.copy(
                host = chosen.host,
                port = chosen.port,
                tls = chosen.tls,
                certSha256 = chosen.certSha256,
                activeTransport = chosen.transport,
                lastLatencyMs = chosen.latencyMs,
            )
            saveHosts(_hosts.value.filterNot { it.pcId == updated.pcId } + updated)
            _activeHost.value = updated
            openWebSocket(updated, chosen.transport)
        },
    )

    val discoveredLaptops: StateFlow<List<DiscoveredLaptop>> = connectionManager.discoveredLaptops
    val mdnsScanning: StateFlow<Boolean> = connectionManager.scanning
    val routeStatus: StateFlow<RouteAvailability> = connectionManager.routeStatus

    init {
        connectionManager.startNetworkMonitor(
            activeHostProvider = { _activeHost.value },
            onNetworkChanged = {
                val h = _activeHost.value ?: return@startNetworkMonitor
                connectionManager.selectAndConnect(
                    host = h,
                    forceSwitch = _state.value == NyxieState.DISCONNECTED,
                    currentlyConnected = _state.value != NyxieState.DISCONNECTED,
                )
            },
        )
    }

    fun startMdnsDiscovery() {
        connectionManager.startMdnsDiscovery { discovered ->
            val cur = _activeHost.value ?: return@startMdnsDiscovery
            if (cur.pcId == discovered.pcId && cur.lanHost != discovered.host) {
                val updated = cur.copy(lanHost = discovered.host, lanPort = discovered.port, lanTls = discovered.tls)
                saveHosts(_hosts.value.filterNot { it.pcId == updated.pcId } + updated)
                if (_activeHost.value?.pcId == updated.pcId) _activeHost.value = updated
            }
        }
    }

    fun stopMdnsDiscovery() {
        connectionManager.stopMdnsDiscovery()
    }

    fun onAppForeground() {
        controlWs?.send(JSONObject().put("type", "telemetry.resume").toString())
        val h = _activeHost.value
        if (h != null && _state.value == NyxieState.DISCONNECTED && !stopAutoReconnect) {
            connectControl()
        }
    }

    fun onAppBackground() {
        controlWs?.send(JSONObject().put("type", "telemetry.pause").toString())
    }

    private fun dohLookup(hostname: String): List<InetAddress> {
        val client = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
        for (resolverIp in listOf("1.1.1.1", "1.0.0.1")) {
            try {
                val req = Request.Builder()
                    .url("https://$resolverIp/dns-query?name=$hostname&type=A")
                    .header("Accept", "application/dns-json")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val obj = JSONObject(resp.body?.string() ?: "{}")
                    val answers = obj.optJSONArray("Answer") ?: return@use
                    val addrs = mutableListOf<InetAddress>()
                    for (i in 0 until answers.length()) {
                        val ans = answers.getJSONObject(i)
                        if (ans.optInt("type") == 1) {
                            val ip = ans.optString("data")
                            if (ip.isNotBlank()) addrs.add(InetAddress.getByName(ip))
                        }
                    }
                    if (addrs.isNotEmpty()) return addrs
                }
            } catch (_: Exception) {
            }
        }
        return emptyList()
    }

    private val cloudflareFallbackDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            return try {
                Dns.SYSTEM.lookup(hostname)
            } catch (e: UnknownHostException) {
                val doh = dohLookup(hostname)
                if (doh.isNotEmpty()) doh else throw e
            }
        }
    }

    private fun buildHttpClient(expectedSha256: String?, connectTimeoutMs: Long = 12_000L): OkHttpClient {
        val baseBuilder = OkHttpClient.Builder()
            .dns(cloudflareFallbackDns)
            .connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)

        // Public HTTPS (e.g. Cloudflare Tunnel) uses Android's real CA verification
        if (expectedSha256.isNullOrBlank()) {
            return baseBuilder.build()
        }

        val tm = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                if (chain != null && chain.isNotEmpty()) {
                    val fp = MessageDigest.getInstance("SHA-256")
                        .digest(chain[0].encoded)
                        .joinToString("") { "%02x".format(it) }
                    if (!fp.equals(expectedSha256, ignoreCase = true)) {
                        throw SecurityException("Pinned TLS certificate fingerprint mismatch")
                    }
                }
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val ssl = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(tm), SecureRandom())
        }
        return baseBuilder
            .sslSocketFactory(ssl.socketFactory, tm)
            .hostnameVerifier { _, _ -> true }
            .build()
    }

    private data class NormalizedEndpoint(
        val host: String,
        val port: Int,
        val tls: Boolean,
        val certSha256: String,
    )

    private fun isIpLiteral(h: String): Boolean {
        return h.matches(Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")) || h.equals("localhost", ignoreCase = true)
    }

    private fun normalizeEndpoint(
        rawHost: String,
        port: Int,
        useTls: Boolean,
        certSha256: String,
    ): NormalizedEndpoint {
        val trimmed = rawHost.trim()
        val hasHttpsPrefix = trimmed.startsWith("https://", ignoreCase = true) || trimmed.startsWith("wss://", ignoreCase = true)
        val hasHttpPrefix = trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("ws://", ignoreCase = true)
        val withoutScheme = trimmed
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("wss://")
            .removePrefix("ws://")
            .substringBefore("/")
            .trim()
        val hostOnly = withoutScheme.substringBefore(":")
        val inlinePort = withoutScheme.substringAfter(":", "").toIntOrNull()

        val isTailscaleHost = hostOnly.endsWith(".ts.net", ignoreCase = true) || hostOnly.startsWith("100.")
        val isCloudflareDomain = hostOnly.endsWith(".trycloudflare.com", ignoreCase = true) ||
            (hasHttpsPrefix && inlinePort == null && !isTailscaleHost && !isIpLiteral(hostOnly)) ||
            (!isTailscaleHost && !isIpLiteral(hostOnly) && port == 443)

        val effectiveTls = if (isCloudflareDomain) true else if (hasHttpPrefix) false else useTls
        val effectivePort = when {
            inlinePort != null && inlinePort > 0 -> inlinePort
            isCloudflareDomain -> 443
            port > 0 -> port
            effectiveTls -> 8765
            else -> 80
        }
        val effectiveSha = if (isCloudflareDomain || (effectiveTls && effectivePort == 443)) "" else certSha256
        return NormalizedEndpoint(hostOnly, effectivePort, effectiveTls, effectiveSha)
    }

    private fun loadHosts(): List<PairedHost> {
        val raw = securePrefs.getString("paired_hosts", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { PairedHost.fromJson(arr.getJSONObject(it)) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveHosts(list: List<PairedHost>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        securePrefs.edit().putString("paired_hosts", arr.toString()).apply()
        _hosts.value = list
    }

    private fun loadActiveHost(): PairedHost? {
        val id = prefs.getString("active_pc_id", null) ?: return _hosts.value.firstOrNull()
        return _hosts.value.firstOrNull { it.pcId == id } ?: _hosts.value.firstOrNull()
    }

    private fun loadLocalProfile(): UserProfile {
        val raw = prefs.getString("user_profile", null) ?: return UserProfile()
        return try {
            UserProfile.fromJson(JSONObject(raw))
        } catch (_: Exception) {
            UserProfile()
        }
    }

    fun saveProfile(p: UserProfile) {
        _profile.value = p
        prefs.edit().putString("user_profile", p.toJson().toString()).apply()
        controlWs?.send(JSONObject().put("type", "profile.save").put("profile", p.toJson()).toString())
        _notice.value = "Profile saved & synced"
    }

    fun selectTheme(spec: NyxieThemeSpec) {
        prefs.edit().putString("theme_id", spec.id).apply()
        _theme.value = spec
    }

    fun clearNotice() {
        _notice.value = null
    }

    fun pair(
        host: String,
        port: Int,
        pin: String,
        useTls: Boolean = true,
        certSha256: String = "",
        lanHost: String = "",
        lanPort: Int = 8765,
        lanTls: Boolean = true,
        lanCertSha256: String = "",
        tailscaleIp: String = "",
        tailscaleDns: String = "",
        cloudflareUrl: String = "",
        nonce: String = "",
        onDone: (Boolean, String) -> Unit,
    ) {
        scope.launch {
            try {
                val ep = normalizeEndpoint(host, port, useTls, certSha256)
                if (ep.host.isBlank()) {
                    onDone(false, "Invalid address — enter LAN IP, Tailscale IP/MagicDNS, or Cloudflare URL")
                    return@launch
                }
                val cleanPin = pin.trim()
                if (cleanPin.length != 6 || !cleanPin.all { it.isDigit() }) {
                    onDone(false, "Enter the 6-digit pairing PIN shown on your PC")
                    return@launch
                }
                val scheme = if (ep.tls) "https" else "http"
                val defaultPort = if (ep.tls) 443 else 80
                val baseUrl = if (ep.port == defaultPort) "$scheme://${ep.host}" else "$scheme://${ep.host}:${ep.port}"
                val client = buildHttpClient(ep.certSha256.ifBlank { null })
                val body = JSONObject().apply {
                    put("pin", cleanPin)
                    put("device_id", deviceId)
                    put("device_name", deviceName)
                    put("platform", "android")
                    if (nonce.isNotBlank()) put("nonce", nonce)
                }
                val req = Request.Builder()
                    .url("$baseUrl/api/pair")
                    .post(body.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                client.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string() ?: "{}"
                    if (!resp.isSuccessful) {
                        val detail = try {
                            JSONObject(raw).optString("detail", "")
                        } catch (_: Exception) {
                            ""
                        }
                        val msg = when (resp.code) {
                            403 -> detail.ifBlank { "Incorrect 6-digit PIN" }
                            410 -> detail.ifBlank { "Pairing PIN or QR expired — refresh QR on PC" }
                            429 -> detail.ifBlank { "Too many failed attempts — wait 60 seconds" }
                            else -> detail.ifBlank { "Pairing failed (HTTP ${resp.code})" }
                        }
                        onDone(false, msg)
                        return@launch
                    }
                    val obj = JSONObject(raw)
                    val epJson = obj.optJSONObject("endpoints")
                    val tsObj = epJson?.optJSONObject("tailscale")
                    val cfObj = epJson?.optJSONObject("cloudflare")

                    val resolvedLanHost = epJson?.optString("lan_host", "")?.ifBlank { lanHost.trim() } ?: lanHost.trim().ifBlank {
                        if (!ep.host.endsWith(".trycloudflare.com") && !ep.host.startsWith("100.") && !ep.host.endsWith(".ts.net")) ep.host else ""
                    }
                    val resolvedLanPort = epJson?.optInt("lan_port", lanPort) ?: lanPort
                    val resolvedLanSha = if (lanCertSha256.isNotBlank()) lanCertSha256 else obj.optString("cert_sha256", "")
                    val resolvedTsIp = tsObj?.optString("tailscale_ip", "")?.ifBlank { tailscaleIp } ?: tailscaleIp
                    val resolvedTsDns = tsObj?.optString("magic_dns", "")?.ifBlank { tailscaleDns } ?: tailscaleDns
                    val resolvedCfUrl = cfObj?.optString("public_url", "")?.ifBlank { cloudflareUrl } ?: cloudflareUrl.ifBlank {
                        if (ep.host.endsWith(".trycloudflare.com", ignoreCase = true)) "https://${ep.host}" else ""
                    }

                    val initialTransport = when {
                        ep.host.endsWith(".trycloudflare.com", ignoreCase = true) || ep.port == 443 -> "cloudflare"
                        ep.host.endsWith(".ts.net", ignoreCase = true) || ep.host.startsWith("100.") -> "tailscale"
                        else -> "lan"
                    }

                    val item = PairedHost(
                        pcId = obj.getString("pc_id"),
                        pcName = obj.getString("pc_name"),
                        host = ep.host,
                        port = ep.port,
                        tls = ep.tls,
                        certSha256 = if (ep.certSha256.isBlank() && ep.port == 443) "" else obj.optString("cert_sha256", ep.certSha256),
                        token = obj.getString("token"),
                        lanHost = resolvedLanHost,
                        lanPort = resolvedLanPort,
                        lanTls = lanTls,
                        lanCertSha256 = resolvedLanSha,
                        tailscaleIp = resolvedTsIp,
                        tailscaleDns = resolvedTsDns,
                        cloudflareUrl = resolvedCfUrl,
                        connectionPreference = "auto",
                        activeTransport = initialTransport,
                        lastConnectedAtMs = System.currentTimeMillis(),
                    )
                    saveHosts(_hosts.value.filterNot { it.pcId == item.pcId } + item)
                    switchHost(item)
                    onDone(true, "Paired with ${item.pcName}")
                }
            } catch (e: java.net.UnknownHostException) {
                onDone(false, "Cannot resolve address '${host.trim()}' — check URL or enable Tailscale")
            } catch (e: java.net.SocketTimeoutException) {
                onDone(false, "Connection timed out — ensure NYXIE is running on your PC")
            } catch (e: java.net.ConnectException) {
                onDone(false, "Desktop server unavailable at $host:$port")
            } catch (e: Exception) {
                onDone(false, e.message ?: "Pairing error")
            }
        }
    }

    fun setConnectionPreference(pref: ConnectionPreference) {
        val current = _activeHost.value ?: return
        val updated = current.copy(connectionPreference = pref.id)
        saveHosts(_hosts.value.filterNot { it.pcId == updated.pcId } + updated)
        _activeHost.value = updated
        _notice.value = "Connection mode: ${pref.label}"
        connectionManager.selectAndConnect(updated, forceSwitch = true, currentlyConnected = _state.value != NyxieState.DISCONNECTED)
    }

    fun updateAllEndpoints(
        lanHost: String,
        lanPort: Int,
        tailscaleIp: String,
        tailscaleDns: String,
        cloudflareUrl: String,
    ) {
        val current = _activeHost.value ?: return
        val cleanCf = cloudflareUrl.trim()
        val updated = current.copy(
            lanHost = lanHost.trim(),
            lanPort = lanPort.takeIf { it > 0 } ?: 8765,
            tailscaleIp = tailscaleIp.trim(),
            tailscaleDns = tailscaleDns.trim(),
            cloudflareUrl = cleanCf,
        )
        saveHosts(_hosts.value.filterNot { it.pcId == updated.pcId } + updated)
        _activeHost.value = updated
        _notice.value = "Updated endpoints for ${updated.pcName}"
        connectionManager.selectAndConnect(updated, forceSwitch = true, currentlyConnected = false)
    }

    fun forgetHost(pcId: String) {
        val remaining = _hosts.value.filterNot { it.pcId == pcId }
        saveHosts(remaining)
        if (_activeHost.value?.pcId == pcId) {
            stopAutoReconnect = true
            controlWs?.close(1000, "Forgotten")
            screenWs?.close(1000, "Forgotten")
            _state.value = NyxieState.DISCONNECTED
            val next = remaining.firstOrNull()
            _activeHost.value = next
            if (next != null) {
                prefs.edit().putString("active_pc_id", next.pcId).apply()
                connectControl()
            } else {
                prefs.edit().remove("active_pc_id").apply()
            }
        }
    }

    fun updateRemoteEndpoint(
        rawHost: String,
        port: Int,
        useTls: Boolean = true,
        certSha256: String = "",
    ) {
        val current = _activeHost.value ?: return
        val ep = normalizeEndpoint(rawHost, port, useTls, certSha256)
        if (ep.host.isBlank()) return
        val updated = current.copy(
            host = ep.host,
            port = ep.port,
            tls = ep.tls,
            certSha256 = ep.certSha256,
            cloudflareUrl = if (ep.host.endsWith(".trycloudflare.com", ignoreCase = true)) "https://${ep.host}" else current.cloudflareUrl,
        )
        saveHosts(_hosts.value.filterNot { it.pcId == updated.pcId } + updated)
        _notice.value = "Updated endpoint to ${updated.httpBase()}"
        switchHost(updated)
    }

    fun useLanFallback() {
        setConnectionPreference(ConnectionPreference.LAN)
    }

    fun switchHost(host: PairedHost) {
        prefs.edit().putString("active_pc_id", host.pcId).apply()
        _activeHost.value = host
        connectControl()
    }

    fun reconnectControl() {
        val host = _activeHost.value ?: return
        connectionManager.selectAndConnect(host, forceSwitch = true, currentlyConnected = false)
    }

    fun connectControl() {
        val host = _activeHost.value ?: return
        connectionManager.selectAndConnect(host, forceSwitch = true, currentlyConnected = false)
    }

    private fun openWebSocket(host: PairedHost, transportLabel: String) {
        reconnectJob?.cancel()
        stopAutoReconnect = false
        controlWs?.close(1000, "Switch")
        val http = buildHttpClient(host.certSha256.ifBlank { null })
        val url = "${host.wsBase()}/ws/control?token=${host.token}&device_id=$deviceId"
        _connectionInfo.value = "Connecting via ${transportLabel.uppercase()} (${host.httpBase()})..."
        connectionManager.updatePhase(ConnectionPhase.AUTHENTICATING, "Authenticating via ${transportLabel.uppercase()}", transportLabel)

        controlWs = http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _state.value = NyxieState.IDLE
                val phase = when (transportLabel) {
                    "lan" -> ConnectionPhase.CONNECTED_LAN
                    "tailscale" -> ConnectionPhase.CONNECTED_TAILSCALE
                    "cloudflare" -> ConnectionPhase.CONNECTED_CLOUDFLARE
                    else -> ConnectionPhase.CONNECTED_LAN
                }
                _connectionInfo.value = "${phase.label} (${host.host}) · ${host.lastLatencyMs.takeIf { it > 0 }?.let { "${it}ms" } ?: "OK"}"
                connectionManager.updatePhase(phase, _connectionInfo.value, transportLabel)
                val stamped = host.copy(lastConnectedAtMs = System.currentTimeMillis(), activeTransport = transportLabel)
                saveHosts(_hosts.value.filterNot { it.pcId == stamped.pcId } + stamped)
                _activeHost.value = stamped
                refreshSecurityData()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val msg = JSONObject(text)
                    when (msg.optString("type")) {
                        "hello", "dashboard.state" -> {
                            msg.optJSONObject("telemetry")?.let { parseTelemetry(it) }
                            msg.optJSONObject("coding")?.let { parseCoding(it) }
                            msg.optJSONArray("todos")?.let { parseTodos(it) }
                            msg.optJSONArray("notifications")?.let { parseNotifications(it) }
                            msg.optJSONArray("rules")?.let { parseRules(it) }
                            msg.optJSONArray("shortcuts")?.let { parseShortcuts(it) }
                            msg.optJSONObject("endpoints")?.let { syncEndpointsFromServer(it) }
                            msg.optJSONObject("profile")?.let {
                                val p = UserProfile.fromJson(it)
                                _profile.value = p
                                prefs.edit().putString("user_profile", p.toJson().toString()).apply()
                            }
                            msg.optJSONArray("ai_messages")?.let { parseAiMessages(it) }
                        }
                        "ai.reply" -> {
                            _aiBusy.value = false
                            msg.optJSONArray("messages")?.let { parseAiMessages(it) }
                        }
                        "ai.models" -> msg.optJSONObject("ollama")?.optJSONArray("models")?.let { arr ->
                            _ollamaModels.value = (0 until arr.length()).map { arr.optString(it) }
                        }
                        "profile.update" -> msg.optJSONObject("profile")?.let {
                            val p = UserProfile.fromJson(it)
                            _profile.value = p
                            prefs.edit().putString("user_profile", p.toJson().toString()).apply()
                        }
                        "todos.update" -> msg.optJSONArray("todos")?.let { parseTodos(it) }
                        "notifications.update" -> msg.optJSONArray("notifications")?.let { parseNotifications(it) }
                        "rules.update" -> msg.optJSONArray("rules")?.let { parseRules(it) }
                        "shortcuts.update" -> msg.optJSONArray("shortcuts")?.let { parseShortcuts(it) }
                        "clipboard.value" -> _pcClipboard.value = msg.optString("text", "")
                        "confirmation.request" -> {
                            _state.value = NyxieState.CONFIRMATION_REQUIRED
                            _pendingConfirm.value = ConfirmationPrompt(
                                requestId = msg.getString("request_id"),
                                action = msg.getString("action"),
                                summary = msg.getString("summary"),
                            )
                        }
                        "ack" -> {
                            _state.value = NyxieState.IDLE
                            if (!msg.optBoolean("ok", true)) {
                                _notice.value = msg.optString("error", "Command failed")
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                _state.value = NyxieState.DISCONNECTED
                if (code == 4001 || code == 4003) {
                    stopAutoReconnect = true
                    _connectionInfo.value = reason.ifBlank { "Authentication required / Session revoked" }
                    connectionManager.updatePhase(ConnectionPhase.AUTH_REQUIRED, _connectionInfo.value, "none")
                } else if (code != 1000 && !stopAutoReconnect && controlWs === webSocket) {
                    _connectionInfo.value = "Disconnected ($reason) · Reconnecting..."
                    connectionManager.updatePhase(ConnectionPhase.RECONNECTING, _connectionInfo.value)
                    scheduleReconnect(host)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _state.value = NyxieState.DISCONNECTED
                if (response?.code == 401 || response?.code == 403) {
                    stopAutoReconnect = true
                    _connectionInfo.value = "Session unauthorized (HTTP ${response.code}) — Re-pair with PIN/QR"
                    connectionManager.updatePhase(ConnectionPhase.AUTH_REQUIRED, _connectionInfo.value, "none")
                } else if (!stopAutoReconnect && controlWs === webSocket) {
                    _connectionInfo.value = "${t.message ?: "Network lost"} · Reconnecting..."
                    connectionManager.updatePhase(ConnectionPhase.RECONNECTING, _connectionInfo.value)
                    scheduleReconnect(host)
                }
            }
        })
    }

    private fun scheduleReconnect(targetHost: PairedHost) {
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(4000L)
            if (!stopAutoReconnect && _activeHost.value?.pcId == targetHost.pcId && _state.value == NyxieState.DISCONNECTED) {
                connectionManager.selectAndConnect(targetHost, forceSwitch = true, currentlyConnected = false)
            }
        }
    }

    private fun syncEndpointsFromServer(ep: JSONObject) {
        val current = _activeHost.value ?: return
        val remotePcId = ep.optString("pc_id", current.pcId)
        if (remotePcId != current.pcId) return
        val tsObj = ep.optJSONObject("tailscale")
        val cfObj = ep.optJSONObject("cloudflare")
        val updated = current.copy(
            pcName = ep.optString("pc_name", current.pcName).ifBlank { current.pcName },
            lanHost = ep.optString("lan_host", current.lanHost).ifBlank { current.lanHost },
            lanPort = ep.optInt("lan_port", current.lanPort),
            lanTls = ep.optBoolean("lan_tls", current.lanTls),
            lanCertSha256 = ep.optString("lan_cert_sha256", current.lanCertSha256).ifBlank { current.lanCertSha256 },
            tailscaleIp = tsObj?.optString("tailscale_ip", "")?.ifBlank { current.tailscaleIp } ?: current.tailscaleIp,
            tailscaleDns = tsObj?.optString("magic_dns", "")?.ifBlank { current.tailscaleDns } ?: current.tailscaleDns,
            cloudflareUrl = cfObj?.optString("public_url", "")?.ifBlank { current.cloudflareUrl } ?: current.cloudflareUrl,
        )
        if (updated != current) {
            saveHosts(_hosts.value.filterNot { it.pcId == updated.pcId } + updated)
            _activeHost.value = updated
        }
    }

    private fun parseShortcuts(arr: JSONArray) {
        _shortcuts.value = (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            CustomShortcutSpec(
                id = o.optString("id"),
                label = o.optString("label"),
                action = o.optString("action"),
                icon = o.optString("icon", "bolt"),
                tintHex = o.optString("tint", "#A78BFA"),
                groupName = o.optString("group_name", "Apps"),
                customPath = o.optString("custom_path", ""),
                sortOrder = o.optInt("sort_order", i),
            )
        }
    }

    fun saveShortcuts(items: List<CustomShortcutSpec>) {
        _shortcuts.value = items
        val arr = JSONArray()
        items.forEachIndexed { idx, s ->
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("label", s.label)
                    .put("action", s.action)
                    .put("icon", s.icon)
                    .put("tint", s.tintHex)
                    .put("group_name", s.groupName)
                    .put("custom_path", s.customPath)
                    .put("sort_order", idx)
            )
        }
        controlWs?.send(JSONObject().put("type", "shortcuts.save").put("shortcuts", arr).toString())
    }

    private fun parseFloatList(arr: JSONArray?): List<Float> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { arr.optDouble(it, 0.0).toFloat() }
    }

    private fun parseTelemetry(o: JSONObject) {
        val cpu = o.optJSONObject("cpu")
        val gpu = o.optJSONObject("gpu")
        val ram = o.optJSONObject("ram")
        val net = o.optJSONObject("network")
        val media = o.optJSONObject("media")
        val weather = o.optJSONObject("weather")

        val fcList = mutableListOf<ForecastDay>()
        weather?.optJSONArray("forecast")?.let { arr ->
            for (i in 0 until arr.length()) {
                val f = arr.getJSONObject(i)
                fcList.add(
                    ForecastDay(
                        day = f.optString("day").takeLast(5),
                        high = if (f.isNull("high")) null else f.optInt("high"),
                        low = if (f.isNull("low")) null else f.optInt("low"),
                        code = f.optInt("code", 0),
                    )
                )
            }
        }

        val batList = mutableListOf<BatteryItem>()
        o.optJSONArray("batteries")?.let { arr ->
            for (i in 0 until arr.length()) {
                val b = arr.getJSONObject(i)
                batList.add(
                    BatteryItem(
                        name = b.optString("name"),
                        percent = b.optInt("percent"),
                        plugged = b.optBoolean("plugged"),
                        kind = b.optString("kind", "laptop"),
                    )
                )
            }
        }

        val storage = o.optJSONObject("storage")

        _dashboard.value = DashboardTelemetry(
            cpuUsage = cpu?.optDouble("usage", 0.0)?.toFloat() ?: 0f,
            cpuTemp = if (cpu != null && !cpu.isNull("temp_c")) cpu.optDouble("temp_c").toFloat() else null,
            cpuPerCore = parseFloatList(cpu?.optJSONArray("per_core")),
            cpuHistory = parseFloatList(cpu?.optJSONArray("history")),
            gpuUsage = gpu?.optDouble("usage", 0.0)?.toFloat() ?: 0f,
            gpuTemp = if (gpu != null && !gpu.isNull("temp_c")) gpu.optDouble("temp_c").toFloat() else null,
            gpuPowerW = if (gpu != null && !gpu.isNull("power_w")) gpu.optDouble("power_w").toFloat() else null,
            gpuFanPct = if (gpu != null && !gpu.isNull("fan_pct")) gpu.optDouble("fan_pct").toFloat() else null,
            gpuClockMhz = if (gpu != null && !gpu.isNull("clock_mhz")) gpu.optInt("clock_mhz") else null,
            gpuMemUsedMb = if (gpu != null && !gpu.isNull("mem_used_mb")) gpu.optInt("mem_used_mb") else null,
            gpuMemTotalMb = if (gpu != null && !gpu.isNull("mem_total_mb")) gpu.optInt("mem_total_mb") else null,
            gpuHistory = parseFloatList(gpu?.optJSONArray("history")),
            ramUsedGb = ram?.optDouble("used_gb", 0.0)?.toFloat() ?: 0f,
            ramTotalGb = ram?.optDouble("total_gb", 0.0)?.toFloat() ?: 0f,
            ramPercent = ram?.optDouble("percent", 0.0)?.toFloat() ?: 0f,
            ramHistory = parseFloatList(ram?.optJSONArray("history")),
            storageUsedGb = if (storage != null && !storage.isNull("used_gb")) storage.optDouble("used_gb").toFloat() else null,
            storageTotalGb = if (storage != null && !storage.isNull("total_gb")) storage.optDouble("total_gb").toFloat() else null,
            storagePercent = if (storage != null && !storage.isNull("percent")) storage.optDouble("percent").toFloat() else null,
            netDownMbs = net?.optDouble("down_mbs", 0.0)?.toFloat() ?: 0f,
            netUpKbs = net?.optDouble("up_kbs", 0.0)?.toFloat() ?: 0f,
            pingMs = if (net != null && !net.isNull("ping_ms")) net.optDouble("ping_ms").toFloat() else null,
            netHistory = parseFloatList(net?.optJSONArray("history")),
            mediaSource = media?.optString("source", "WINDOWS MEDIA") ?: "WINDOWS MEDIA",
            mediaTitle = media?.optString("title", "Nothing Playing") ?: "Nothing Playing",
            mediaArtist = media?.optString("artist", "System Audio") ?: "System Audio",
            mediaPlaying = media?.optBoolean("playing", false) ?: false,
            mediaVolume = media?.optInt("volume", 50) ?: 50,
            mediaMuted = media?.optBoolean("muted", false) ?: false,
            mediaPositionSec = media?.optInt("position_sec", 0) ?: 0,
            mediaDurationSec = media?.optInt("duration_sec", 0) ?: 0,
            mediaArtB64 = media?.optString("art_b64", "") ?: "",
            weatherCity = weather?.optString("city", "Local") ?: "Local",
            weatherTempC = if (weather != null && !weather.isNull("temp_c")) weather.optInt("temp_c") else null,
            weatherCondition = weather?.optString("condition", "Offline") ?: "Offline",
            weatherHighC = if (weather != null && !weather.isNull("high_c")) weather.optInt("high_c") else null,
            weatherLowC = if (weather != null && !weather.isNull("low_c")) weather.optInt("low_c") else null,
            weatherFeelsC = if (weather != null && !weather.isNull("feels_c")) weather.optInt("feels_c") else null,
            sunrise = weather?.optString("sunrise", "06:30") ?: "06:30",
            sunset = weather?.optString("sunset", "18:00") ?: "18:00",
            aqi = if (weather != null && !weather.isNull("aqi")) weather.optInt("aqi") else null,
            pm25 = if (weather != null && !weather.isNull("pm25")) weather.optInt("pm25") else null,
            pm10 = if (weather != null && !weather.isNull("pm10")) weather.optInt("pm10") else null,
            o3 = if (weather != null && !weather.isNull("o3")) weather.optInt("o3") else null,
            no2 = if (weather != null && !weather.isNull("no2")) weather.optInt("no2") else null,
            forecast = fcList,
            batteries = batList,
        )
    }

    private fun parseCoding(o: JSONObject) {
        val tools = mutableListOf<CodingToolQuota>()
        o.optJSONArray("tools")?.let { arr ->
            for (i in 0 until arr.length()) {
                val t = arr.getJSONObject(i)
                tools.add(
                    CodingToolQuota(
                        id = t.optString("id"),
                        name = t.optString("name"),
                        tier = t.optString("tier"),
                        running = t.optBoolean("running"),
                        session5hPct = t.optInt("session_5h_pct"),
                        weeklyPct = t.optInt("weekly_pct"),
                        resetIn = t.optString("reset_in"),
                        pace = t.optString("pace"),
                        updatedLabel = t.optString("updated_label"),
                    )
                )
            }
        }
        val sessions = mutableListOf<CodingSessionEntry>()
        o.optJSONArray("sessions")?.let { arr ->
            for (i in 0 until arr.length()) {
                val s = arr.getJSONObject(i)
                sessions.add(
                    CodingSessionEntry(
                        tool = s.optString("tool"),
                        project = s.optString("project"),
                        status = s.optString("status"),
                        ageLabel = s.optString("age_label"),
                    )
                )
            }
        }
        val c = o.optJSONObject("counts")
        _coding.value = CodingCommandState(
            tools = tools,
            sessions = sessions,
            working = c?.optInt("working", 0) ?: 0,
            waiting = c?.optInt("waiting", 0) ?: 0,
            idle = c?.optInt("idle", 0) ?: 0,
        )
    }

    private fun parseTodos(arr: JSONArray) {
        _todos.value = (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            TodoItem(
                id = o.optLong("id"),
                title = o.optString("title"),
                badge = o.optString("badge"),
                done = o.optBoolean("done"),
                dueDate = o.optString("due_date", ""),
                icon = o.optString("icon", "task"),
                colorTheme = o.optString("color_theme", "violet"),
                carriedFrom = o.optString("carried_from", ""),
            )
        }
    }

    private fun parseNotifications(arr: JSONArray) {
        _notifications.value = (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            NotificationItem(o.optLong("id"), o.optString("title"), o.optString("body"), o.optString("level"), o.optString("ts"))
        }
    }

    private fun parseRules(arr: JSONArray) {
        _rules.value = (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            RuleItem(o.optString("id"), o.optString("label"), o.optBoolean("enabled"))
        }
    }

    private fun parseAiMessages(arr: JSONArray) {
        _aiMessages.value = (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            AiChatMessage(
                id = o.optLong("id"),
                provider = o.optString("provider", "offline"),
                role = o.optString("role", "assistant"),
                content = o.optString("content", ""),
                ts = o.optString("ts", ""),
            )
        }
    }

    fun sendAiMessage(text: String, provider: String, model: String) {
        if (text.isBlank()) return
        if (_state.value == NyxieState.DISCONNECTED) {
            val userMsg = AiChatMessage(System.currentTimeMillis(), provider, "user", text)
            val replyText = if (provider == "offline") {
                "Phone Offline Mode: PC is currently disconnected. Connect to your Windows PC to run desktop commands or local Ollama models."
            } else {
                "PC is disconnected. Connect to your Windows agent to route requests through $provider."
            }
            val botMsg = AiChatMessage(System.currentTimeMillis() + 1, provider, "assistant", replyText)
            _aiMessages.value = _aiMessages.value + userMsg + botMsg
            return
        }
        _aiBusy.value = true
        val ok = controlWs?.send(
            JSONObject()
                .put("type", "ai.chat")
                .put("id", UUID.randomUUID().toString().take(8))
                .put("text", text)
                .put("provider", provider)
                .put("model", model)
                .toString()
        ) ?: false
        if (!ok) _aiBusy.value = false
    }

    fun stopAiWaiting() {
        _aiBusy.value = false
    }

    fun clearAiMessages() {
        _aiBusy.value = false
        _aiMessages.value = emptyList()
        controlWs?.send(JSONObject().put("type", "ai.clear").toString())
    }

    fun refreshAiModels() {
        controlWs?.send(JSONObject().put("type", "ai.models").toString())
        val host = _activeHost.value ?: return
        scope.launch {
            try {
                val http = buildHttpClient(host.certSha256.ifBlank { null })
                http.newCall(Request.Builder().url("${host.httpBase()}/api/ai/status?token=${host.token}").build()).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val obj = JSONObject(resp.body?.string() ?: "{}")
                        _aiCapabilities.value = obj
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    fun testAiProvider(provider: String, model: String, onResult: (Boolean, String) -> Unit) {
        val host = _activeHost.value ?: run {
            onResult(false, "PC disconnected")
            return
        }
        scope.launch {
            try {
                val http = buildHttpClient(host.certSha256.ifBlank { null }, 20_000L)
                val body = JSONObject().put("provider", provider).put("model", model).toString()
                val req = Request.Builder()
                    .url("${host.httpBase()}/api/ai/test?token=${host.token}")
                    .post(body.toRequestBody("application/json".toMediaType()))
                    .build()
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string() ?: "{}"
                    val obj = JSONObject(raw)
                    onResult(obj.optBoolean("ok", false), obj.optString("reply", raw))
                }
            } catch (e: Exception) {
                onResult(false, e.message ?: "Test failed")
            }
        }
    }

    fun updateAiSettings(
        provider: String,
        model: String,
        ollamaUrl: String,
        openAiKey: String,
        geminiKey: String,
        claudeKey: String,
        executionMode: String = "auto",
    ) {
        val host = _activeHost.value ?: return
        scope.launch {
            try {
                val http = buildHttpClient(host.certSha256.ifBlank { null })
                val body = JSONObject().apply {
                    put("ai_provider", provider)
                    put("ai_execution_mode", executionMode)
                    put("ai_model", model)
                    if (ollamaUrl.isNotBlank()) put("ollama_url", ollamaUrl)
                    if (openAiKey.isNotBlank()) put("openai_api_key", openAiKey)
                    if (geminiKey.isNotBlank()) put("gemini_api_key", geminiKey)
                    if (claudeKey.isNotBlank()) put("claude_api_key", claudeKey)
                }
                val req = Request.Builder()
                    .url("${host.httpBase()}/api/settings?token=${host.token}")
                    .put(body.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                http.newCall(req).execute().use { resp ->
                    _notice.value = if (resp.isSuccessful) "AI provider settings saved in Windows Credential Manager" else "Save failed (${resp.code})"
                    if (resp.isSuccessful) refreshAiModels()
                }
            } catch (e: Exception) {
                _notice.value = e.message ?: "Error saving AI settings"
            }
        }
    }

    fun startScreenStream(fps: Int = 18, quality: Int = 62, maxWidth: Int = 1280) {
        val host = _activeHost.value ?: return
        stopScreenStream()
        val http = buildHttpClient(host.certSha256.ifBlank { null })
        val url = "${host.wsBase()}/ws/screen?token=${host.token}&device_id=$deviceId&fps=$fps&quality=$quality&max_width=$maxWidth"

        screenWs = http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                val arr = bytes.toByteArray()
                val bmp = BitmapFactory.decodeByteArray(arr, 0, arr.size)
                if (bmp != null) {
                    _screenFrame.value = bmp.asImageBitmap()
                    frameCount++
                    val now = System.currentTimeMillis()
                    if (now - fpsWindowStart >= 1000L) {
                        _fpsActual.value = frameCount
                        frameCount = 0
                        fpsWindowStart = now
                    }
                }
            }
        })
    }

    fun stopScreenStream() {
        screenWs?.close(1000, "Paused")
        screenWs = null
    }

    fun sendDeckAction(action: String, params: JSONObject = JSONObject()) {
        controlWs?.send(
            JSONObject()
                .put("type", "deck.action")
                .put("id", UUID.randomUUID().toString().take(8))
                .put("action", action)
                .put("params", params)
                .toString()
        )
    }

    fun toggleTodo(id: Long) {
        controlWs?.send(JSONObject().put("type", "todo.toggle").put("todo_id", id).toString())
    }

    fun addTodo(
        title: String,
        dueDate: String = "",
        icon: String = "task",
        colorTheme: String = "violet",
    ) {
        controlWs?.send(
            JSONObject()
                .put("type", "todo.add")
                .put("title", title)
                .put("due_date", dueDate)
                .put("icon", icon)
                .put("color_theme", colorTheme)
                .toString()
        )
    }

    fun deleteTodo(id: Long) {
        controlWs?.send(JSONObject().put("type", "todo.delete").put("todo_id", id).toString())
    }

    fun resetTodos(mode: String = "completed", dueDate: String = "") {
        controlWs?.send(
            JSONObject()
                .put("type", "todo.reset")
                .put("mode", mode)
                .put("due_date", dueDate)
                .toString()
        )
    }

    fun toggleRule(ruleId: String) {
        controlWs?.send(JSONObject().put("type", "rule.toggle").put("rule_id", ruleId).toString())
    }

    fun clearNotifications() {
        controlWs?.send(JSONObject().put("type", "notifications.clear").toString())
    }

    fun sendMouse(op: String, params: JSONObject = JSONObject()) {
        controlWs?.send(JSONObject().put("type", "mouse").put("op", op).put("params", params).toString())
    }

    fun typeText(text: String) {
        if (text.isEmpty()) return
        controlWs?.send(
            JSONObject()
                .put("type", "keyboard.type")
                .put("id", UUID.randomUUID().toString().take(8))
                .put("text", text)
                .toString()
        )
    }

    fun sendHotkey(keys: List<String>) {
        controlWs?.send(
            JSONObject()
                .put("type", "keyboard.hotkey")
                .put("id", UUID.randomUUID().toString().take(8))
                .put("keys", JSONArray(keys))
                .toString()
        )
    }

    fun fetchPcClipboard() {
        controlWs?.send(JSONObject().put("type", "clipboard.get").put("id", "clip").toString())
    }

    fun pushPcClipboard(text: String) {
        controlWs?.send(JSONObject().put("type", "clipboard.set").put("id", "clip-set").put("text", text).toString())
        _notice.value = "Sent clipboard to Windows"
    }

    fun sendSensitiveAction(action: String) {
        _state.value = NyxieState.PROCESSING
        controlWs?.send(
            JSONObject()
                .put("type", "system.action")
                .put("id", UUID.randomUUID().toString().take(8))
                .put("action", action)
                .toString()
        )
    }

    fun answerConfirmation(approved: Boolean) {
        val req = _pendingConfirm.value ?: return
        _pendingConfirm.value = null
        _state.value = if (approved) NyxieState.EXECUTING else NyxieState.IDLE
        controlWs?.send(
            JSONObject()
                .put("type", "confirmation.response")
                .put("request_id", req.requestId)
                .put("approved", approved)
                .toString()
        )
    }

    fun refreshSecurityData() {
        val host = _activeHost.value ?: return
        scope.launch {
            try {
                val http = buildHttpClient(host.certSha256.ifBlank { null })
                http.newCall(Request.Builder().url("${host.httpBase()}/api/devices?token=${host.token}").build()).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val arr = JSONObject(resp.body?.string() ?: "{}").optJSONArray("devices") ?: JSONArray()
                        _devices.value = (0 until arr.length()).map {
                            val o = arr.getJSONObject(it)
                            DeviceRecord(
                                deviceId = o.optString("device_id"),
                                deviceName = o.optString("device_name"),
                                platform = o.optString("platform"),
                                lastSeen = o.optString("last_seen"),
                                revoked = o.optInt("revoked", 0) == 1,
                                online = o.optBoolean("online", false),
                            )
                        }
                    }
                }
                http.newCall(Request.Builder().url("${host.httpBase()}/api/logs?token=${host.token}").build()).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val arr = JSONObject(resp.body?.string() ?: "{}").optJSONArray("logs") ?: JSONArray()
                        _logs.value = (0 until arr.length()).map {
                            val o = arr.getJSONObject(it)
                            AuditLogItem(
                                id = o.optLong("id"),
                                ts = o.optString("ts"),
                                deviceId = o.optString("device_id"),
                                action = o.optString("action"),
                                status = o.optString("status"),
                                detail = o.optString("detail"),
                            )
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    fun revokeDevice(targetDeviceId: String) {
        val host = _activeHost.value ?: return
        scope.launch {
            try {
                val http = buildHttpClient(host.certSha256.ifBlank { null })
                val req = Request.Builder()
                    .url("${host.httpBase()}/api/devices/$targetDeviceId/revoke?token=${host.token}")
                    .post("{}".toRequestBody("application/json".toMediaType()))
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        _notice.value = "Session revoked for $targetDeviceId"
                        refreshSecurityData()
                    }
                }
            } catch (e: Exception) {
                _notice.value = e.message
            }
        }
    }
}
