package com.nyxie.companion.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.nyxie.companion.model.ConnectionPhase
import com.nyxie.companion.model.ConnectionPreference
import com.nyxie.companion.model.DiscoveredLaptop
import com.nyxie.companion.model.PairedHost
import com.nyxie.companion.model.RouteAvailability
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ResolvedEndpoint(
    val transport: String, // lan | tailscale | cloudflare
    val host: String,
    val port: Int,
    val tls: Boolean,
    val certSha256: String,
    val latencyMs: Long,
    val tunnelStatus: String = "",
)

class HybridConnectionManager(
    context: Context,
    private val scope: CoroutineScope,
    private val httpBuilder: (expectedSha256: String?, timeoutMs: Long) -> OkHttpClient,
    private val onSwitchEndpoint: (PairedHost, ResolvedEndpoint) -> Unit,
) {
    private val appContext = context.applicationContext
    private val connectivityManager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager

    private val _discoveredLaptops = MutableStateFlow<List<DiscoveredLaptop>>(emptyList())
    val discoveredLaptops: StateFlow<List<DiscoveredLaptop>> = _discoveredLaptops.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _routeStatus = MutableStateFlow(RouteAvailability())
    val routeStatus: StateFlow<RouteAvailability> = _routeStatus.asStateFlow()

    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var lastNetworkEvaluateAt = 0L
    private var lastSwitchAt = 0L
    private var probeJob: Job? = null
    private var registeredNetworkCb = false

    fun updatePhase(phase: ConnectionPhase, detail: String = _routeStatus.value.detail, transport: String = _routeStatus.value.activeTransport) {
        _routeStatus.value = _routeStatus.value.copy(
            phase = phase,
            detail = detail,
            activeTransport = transport,
        )
    }

    fun startNetworkMonitor(activeHostProvider: () -> PairedHost?, onNetworkChanged: () -> Unit) {
        if (registeredNetworkCb) return
        try {
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager.registerNetworkCallback(req, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    scheduleEvaluate(activeHostProvider, onNetworkChanged, immediate = false)
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    scheduleEvaluate(activeHostProvider, onNetworkChanged, immediate = false)
                }

                override fun onLost(network: Network) {
                    scheduleEvaluate(activeHostProvider, onNetworkChanged, immediate = true)
                }
            })
            registeredNetworkCb = true
        } catch (_: Exception) {
        }
    }

    private fun scheduleEvaluate(
        activeHostProvider: () -> PairedHost?,
        onNetworkChanged: () -> Unit,
        immediate: Boolean,
    ) {
        val now = System.currentTimeMillis()
        if (!immediate && now - lastNetworkEvaluateAt < 2500L) return
        lastNetworkEvaluateAt = now
        if (activeHostProvider() != null) {
            onNetworkChanged()
        }
    }

    fun hasVpnActive(): Boolean {
        return try {
            val net = connectivityManager.activeNetwork ?: return false
            val caps = connectivityManager.getNetworkCapabilities(net) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        } catch (_: Exception) {
            false
        }
    }

    fun hasLocalTransport(): Boolean {
        return try {
            val net = connectivityManager.activeNetwork ?: return false
            val caps = connectivityManager.getNetworkCapabilities(net) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        } catch (_: Exception) {
            true
        }
    }

    fun startMdnsDiscovery(onMatchedHostUpdate: ((DiscoveredLaptop) -> Unit)? = null) {
        stopMdnsDiscovery()
        _discoveredLaptops.value = emptyList()
        _scanning.value = true
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                _scanning.value = true
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!serviceInfo.serviceType.contains("_nyxie")) return
                try {
                    @Suppress("DEPRECATION")
                    nsdManager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {}
                        override fun onServiceResolved(info: NsdServiceInfo) {
                            val ip = info.host?.hostAddress ?: return
                            val attrs = info.attributes
                            val pcId = attrs["pc_id"]?.toString(Charsets.UTF_8) ?: ""
                            val pcName = attrs["pc_name"]?.toString(Charsets.UTF_8) ?: info.serviceName
                            val tls = (attrs["tls"]?.toString(Charsets.UTF_8) ?: "1") == "1"
                            val item = DiscoveredLaptop(
                                pcId = pcId.ifBlank { ip },
                                pcName = pcName,
                                host = ip,
                                port = info.port.takeIf { it > 0 } ?: 8765,
                                tls = tls,
                                serviceName = info.serviceName,
                            )
                            val filtered = _discoveredLaptops.value.filterNot { it.pcId == item.pcId || it.host == item.host }
                            _discoveredLaptops.value = filtered + item
                            onMatchedHostUpdate?.invoke(item)
                        }
                    })
                } catch (_: Exception) {
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                _discoveredLaptops.value = _discoveredLaptops.value.filterNot { it.serviceName == serviceInfo.serviceName }
            }

            override fun onDiscoveryStopped(serviceType: String) {
                _scanning.value = false
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                _scanning.value = false
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                _scanning.value = false
            }
        }
        discoveryListener = listener
        try {
            nsdManager.discoverServices("_nyxie._tcp.", NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
            _scanning.value = false
        }
    }

    fun stopMdnsDiscovery() {
        discoveryListener?.let {
            try {
                nsdManager.stopServiceDiscovery(it)
            } catch (_: Exception) {
            }
        }
        discoveryListener = null
        _scanning.value = false
    }

    private fun buildCandidates(host: PairedHost): List<Triple<String, String, Int>> {
        val pref = ConnectionPreference.fromId(host.connectionPreference)
        val out = mutableListOf<Triple<String, String, Int>>()

        fun addLan() {
            val h = host.lanHost.ifBlank {
                if (!host.isCloudflare() && !host.isTailscale()) host.host else ""
            }
            if (h.isNotBlank()) out.add(Triple("lan", h, host.lanPort.takeIf { it > 0 } ?: host.port))
        }

        fun addTailscale() {
            val port = host.lanPort.takeIf { it > 0 } ?: 8765
            if (host.tailscaleDns.isNotBlank()) out.add(Triple("tailscale", host.tailscaleDns, port))
            if (host.tailscaleIp.isNotBlank() && host.tailscaleIp != host.tailscaleDns) out.add(Triple("tailscale", host.tailscaleIp, port))
            if (host.tailscaleDns.isBlank() && host.tailscaleIp.isBlank() && host.isTailscale()) {
                out.add(Triple("tailscale", host.host, host.port))
            }
        }

        fun addCloudflare() {
            val cf = host.cloudflareUrl.trim()
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore("/")
            if (cf.isNotBlank()) {
                out.add(Triple("cloudflare", cf, 443))
            } else if (host.isCloudflare() && host.host.isNotBlank()) {
                out.add(Triple("cloudflare", host.host, host.port.takeIf { it > 0 } ?: 443))
            }
        }

        when (pref) {
            ConnectionPreference.LAN -> addLan()
            ConnectionPreference.TAILSCALE -> addTailscale()
            ConnectionPreference.CLOUDFLARE -> addCloudflare()
            ConnectionPreference.AUTO -> {
                if (hasLocalTransport() || hasVpnActive()) {
                    addLan()
                } else {
                    // Cellular without Wi-Fi/Ethernet still tries LAN last if hotspot/USB tether is on
                    addTailscale()
                    addLan()
                    addCloudflare()
                    return out.distinctBy { "${it.first}:${it.second}:${it.third}" }
                }
                addTailscale()
                addCloudflare()
            }
        }
        return out.distinctBy { "${it.first}:${it.second}:${it.third}" }
    }

    private fun probeEndpoint(host: PairedHost, transport: String, addr: String, port: Int): ResolvedEndpoint? {
        val tls = if (transport == "cloudflare") true else host.lanTls
        val sha = if (transport == "cloudflare") "" else host.lanCertSha256.ifBlank { host.certSha256 }
        val timeoutMs = when (transport) {
            "lan" -> 950L
            "tailscale" -> 1600L
            else -> 3800L
        }
        val scheme = if (tls) "https" else "http"
        val defaultPort = if (tls) 443 else 80
        val url = if (port == defaultPort) "$scheme://$addr/api/health" else "$scheme://$addr:$port/api/health"
        val t0 = System.nanoTime()
        return try {
            val client = httpBuilder(sha.ifBlank { null }, timeoutMs)
            client.newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: "{}"
                val obj = JSONObject(body)
                val remotePcId = obj.optString("pc_id", "")
                // Endpoint Identity Verification: reject unrelated hosts on reused DHCP IPs
                if (host.pcId.isNotBlank() && remotePcId.isNotBlank() && remotePcId != host.pcId) {
                    return null
                }
                val rttMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                ResolvedEndpoint(
                    transport = transport,
                    host = addr,
                    port = port,
                    tls = tls,
                    certSha256 = sha,
                    latencyMs = rttMs,
                    tunnelStatus = obj.optString("tunnel_status", ""),
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    fun selectAndConnect(
        host: PairedHost,
        forceSwitch: Boolean = false,
        currentlyConnected: Boolean = false,
    ) {
        probeJob?.cancel()
        probeJob = scope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            if (!forceSwitch && currentlyConnected && (now - lastSwitchAt) < 15_000L) {
                return@launch
            }
            if (!currentlyConnected) {
                updatePhase(ConnectionPhase.SEARCHING, "Probing configured routes...")
            }

            val candidates = buildCandidates(host)
            var lanBest: ResolvedEndpoint? = null
            var tsBest: ResolvedEndpoint? = null
            var cfBest: ResolvedEndpoint? = null

            for ((transport, addr, port) in candidates) {
                val res = probeEndpoint(host, transport, addr, port) ?: continue
                when (transport) {
                    "lan" -> if (lanBest == null) lanBest = res
                    "tailscale" -> if (tsBest == null) tsBest = res
                    "cloudflare" -> if (cfBest == null) cfBest = res
                }
                // Early exit once preferred local route responds in Automatic mode
                if (transport == "lan" && host.connectionPreference == "auto") {
                    break
                }
            }

            val chosen = when (ConnectionPreference.fromId(host.connectionPreference)) {
                ConnectionPreference.LAN -> lanBest
                ConnectionPreference.TAILSCALE -> tsBest
                ConnectionPreference.CLOUDFLARE -> cfBest
                ConnectionPreference.AUTO -> lanBest ?: tsBest ?: cfBest
            }

            _routeStatus.value = _routeStatus.value.copy(
                lanAvailable = lanBest != null,
                lanLatencyMs = lanBest?.latencyMs ?: -1L,
                tailscaleAvailable = tsBest != null,
                tailscaleLatencyMs = tsBest?.latencyMs ?: -1L,
                cloudflareAvailable = cfBest != null,
                cloudflareLatencyMs = cfBest?.latencyMs ?: -1L,
            )

            if (chosen == null) {
                if (!currentlyConnected) {
                    val hint = when {
                        host.connectionPreference == "tailscale" && !hasVpnActive() -> "Turn on the Tailscale app on your phone"
                        host.connectionPreference == "lan" -> "Desktop unreachable on local Wi-Fi"
                        else -> "Desktop unreachable on LAN, Tailscale & Cloudflare"
                    }
                    updatePhase(ConnectionPhase.DESKTOP_OFFLINE, hint, "none")
                }
                return@launch
            }

            val alreadyOnSame = currentlyConnected &&
                host.host == chosen.host &&
                host.port == chosen.port &&
                host.activeTransport == chosen.transport
            if (alreadyOnSame && !forceSwitch) {
                return@launch
            }

            lastSwitchAt = System.currentTimeMillis()
            updatePhase(
                if (currentlyConnected) ConnectionPhase.SWITCHING else ConnectionPhase.CONNECTING,
                "Using ${chosen.transport.uppercase()} (${chosen.latencyMs} ms)",
                chosen.transport,
            )
            onSwitchEndpoint(host, chosen)
        }
    }
}
