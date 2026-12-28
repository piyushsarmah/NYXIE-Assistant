package com.nyxie.companion.model

import androidx.compose.ui.graphics.Color
import org.json.JSONObject

enum class NyxieState(val label: String) {
    IDLE("Idle"),
    LISTENING("Listening"),
    PROCESSING("Processing"),
    EXECUTING("Executing"),
    SPEAKING("Speaking"),
    CONFIRMATION_REQUIRED("Confirmation Required"),
    DISCONNECTED("Disconnected"),
}

data class NyxieThemeSpec(
    val id: String,
    val name: String,
    val isLight: Boolean,
    val background: Color,
    val backgroundGlow: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val cardBorder: Color,
    val primary: Color,
    val secondary: Color,
    val text: Color,
    val textMuted: Color,
    val teal: Color,
    val lime: Color,
    val violet: Color,
    val amber: Color,
    val coral: Color,
    val animations: Boolean = true,
)

object NyxieThemes {
    val presets: List<NyxieThemeSpec> = listOf(
        NyxieThemeSpec(
            id = "cinema_dark",
            name = "Cinema Dark",
            isLight = false,
            background = Color(0xFF090814),
            backgroundGlow = Color(0xFF1D1538),
            surface = Color(0xFF151326),
            surfaceElevated = Color(0xFF1F1C36),
            cardBorder = Color(0xFF2B2648),
            primary = Color(0xFFF8F7FF),
            secondary = Color(0xFF8B5CF6),
            text = Color(0xFFF6F5FC),
            textMuted = Color(0xFF9892B2),
            teal = Color(0xFF38BDF8),
            lime = Color(0xFF22C55E),
            violet = Color(0xFFA855F7),
            amber = Color(0xFFF59E0B),
            coral = Color(0xFFEC4899),
        ),
        NyxieThemeSpec(
            id = "cinematic_light",
            name = "Cinematic Light",
            isLight = true,
            background = Color(0xFFF2EFF5),
            backgroundGlow = Color(0xFFE3D8EE),
            surface = Color(0xEBFFFFFF),
            surfaceElevated = Color(0xFFF8F6FB),
            cardBorder = Color(0x1C181424),
            primary = Color(0xFF161320),
            secondary = Color(0xFF6D28D9),
            text = Color(0xFF14111D),
            textMuted = Color(0xFF645D73),
            teal = Color(0xFF0D9488),
            lime = Color(0xFF4D7C0F),
            violet = Color(0xFF7C3AED),
            amber = Color(0xFFD97706),
            coral = Color(0xFFEA580C),
        ),
        NyxieThemeSpec(
            id = "obsidian",
            name = "Obsidian",
            isLight = false,
            background = Color(0xFF090B0E),
            backgroundGlow = Color(0xFF171C26),
            surface = Color(0xFF12161D),
            surfaceElevated = Color(0xFF1B202B),
            cardBorder = Color(0x22FFFFFF),
            primary = Color(0xFFE2E8F0),
            secondary = Color(0xFF64748B),
            text = Color(0xFFF1F5F9),
            textMuted = Color(0xFF94A3B8),
            teal = Color(0xFF2DD4BF),
            lime = Color(0xFF84CC16),
            violet = Color(0xFF94A3B8),
            amber = Color(0xFFF59E0B),
            coral = Color(0xFFF97316),
        ),
        NyxieThemeSpec(
            id = "neon_pulse",
            name = "Neon Pulse",
            isLight = false,
            background = Color(0xFF050A12),
            backgroundGlow = Color(0xFF0B2239),
            surface = Color(0xFF0D1726),
            surfaceElevated = Color(0xFF132238),
            cardBorder = Color(0x3322D3EE),
            primary = Color(0xFF22D3EE),
            secondary = Color(0xFF0EA5E9),
            text = Color(0xFFE0F2FE),
            textMuted = Color(0xFF7DD3FC),
            teal = Color(0xFF22D3EE),
            lime = Color(0xFF4ADE80),
            violet = Color(0xFF818CF8),
            amber = Color(0xFFFBBF24),
            coral = Color(0xFFFB7185),
        ),
        NyxieThemeSpec(
            id = "crimson",
            name = "Crimson",
            isLight = false,
            background = Color(0xFF0B0607),
            backgroundGlow = Color(0xFF2B0E14),
            surface = Color(0xFF180C0F),
            surfaceElevated = Color(0xFF231116),
            cardBorder = Color(0x33EF4444),
            primary = Color(0xFFEF4444),
            secondary = Color(0xFF991B1B),
            text = Color(0xFFFEE2E2),
            textMuted = Color(0xFFFCA5A5),
            teal = Color(0xFF2DD4BF),
            lime = Color(0xFF84CC16),
            violet = Color(0xFFF472B6),
            amber = Color(0xFFF59E0B),
            coral = Color(0xFFEF4444),
        ),
        NyxieThemeSpec(
            id = "phantom",
            name = "Phantom",
            isLight = false,
            background = Color(0xFF090512),
            backgroundGlow = Color(0xFF241042),
            surface = Color(0xFF140C24),
            surfaceElevated = Color(0xFF1E1236),
            cardBorder = Color(0x33A855F7),
            primary = Color(0xFFC084FC),
            secondary = Color(0xFF7C3AED),
            text = Color(0xFFF3E8FF),
            textMuted = Color(0xFFC4B5FD),
            teal = Color(0xFF2DD4BF),
            lime = Color(0xFFA3E635),
            violet = Color(0xFFC084FC),
            amber = Color(0xFFFBBF24),
            coral = Color(0xFFF43F5E),
        ),
        NyxieThemeSpec(
            id = "aurora",
            name = "Aurora",
            isLight = false,
            background = Color(0xFF060B12),
            backgroundGlow = Color(0xFF102A2E),
            surface = Color(0xFF0E1722),
            surfaceElevated = Color(0xFF152232),
            cardBorder = Color(0x3334D399),
            primary = Color(0xFF34D399),
            secondary = Color(0xFF818CF8),
            text = Color(0xFFECFDF5),
            textMuted = Color(0xFF99F6E4),
            teal = Color(0xFF34D399),
            lime = Color(0xFFA3E635),
            violet = Color(0xFF818CF8),
            amber = Color(0xFFFBBF24),
            coral = Color(0xFFFB7185),
        ),
        NyxieThemeSpec(
            id = "minimal",
            name = "Minimal",
            isLight = false,
            background = Color(0xFF0A0A0C),
            backgroundGlow = Color(0xFF0A0A0C),
            surface = Color(0xFF141418),
            surfaceElevated = Color(0xFF1C1C22),
            cardBorder = Color(0x18FFFFFF),
            primary = Color(0xFFE4E4E7),
            secondary = Color(0xFF52525B),
            text = Color(0xFFFAFAFA),
            textMuted = Color(0xFFA1A1AA),
            teal = Color(0xFF2DD4BF),
            lime = Color(0xFF84CC16),
            violet = Color(0xFFA78BFA),
            amber = Color(0xFFF59E0B),
            coral = Color(0xFFF97316),
            animations = false,
        ),
    )

    fun byId(id: String): NyxieThemeSpec = presets.firstOrNull { it.id == id } ?: presets.first()
}

enum class ConnectionPreference(val id: String, val label: String) {
    AUTO("auto", "Automatic"),
    LAN("lan", "LAN Only"),
    TAILSCALE("tailscale", "Tailscale"),
    CLOUDFLARE("cloudflare", "Cloudflare"),
    ;

    companion object {
        fun fromId(id: String): ConnectionPreference = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

enum class ConnectionPhase(val label: String) {
    SEARCHING("Searching for laptop"),
    CONNECTING("Connecting"),
    AUTHENTICATING("Authenticating"),
    CONNECTED_LAN("Connected via LAN"),
    CONNECTED_TAILSCALE("Connected via Tailscale"),
    CONNECTED_CLOUDFLARE("Connected via Cloudflare"),
    SWITCHING("Switching connection"),
    RECONNECTING("Reconnecting"),
    DESKTOP_OFFLINE("Desktop offline"),
    AUTH_REQUIRED("Authentication required"),
}

data class DiscoveredLaptop(
    val pcId: String,
    val pcName: String,
    val host: String,
    val port: Int,
    val tls: Boolean,
    val serviceName: String,
)

data class RouteAvailability(
    val activeTransport: String = "none", // none | lan | tailscale | cloudflare
    val phase: ConnectionPhase = ConnectionPhase.DESKTOP_OFFLINE,
    val lanAvailable: Boolean = false,
    val lanLatencyMs: Long = -1L,
    val tailscaleAvailable: Boolean = false,
    val tailscaleLatencyMs: Long = -1L,
    val tailscaleDirectOrRelay: String = "",
    val cloudflareAvailable: Boolean = false,
    val cloudflareLatencyMs: Long = -1L,
    val detail: String = "",
)

data class ParsedQrPairing(
    val pcId: String,
    val pcName: String,
    val host: String,
    val port: Int,
    val tls: Boolean,
    val certSha256: String,
    val pin: String,
    val nonce: String,
    val exp: Long,
    val lanHost: String,
    val lanPort: Int,
    val lanTls: Boolean,
    val tailscaleIp: String,
    val tailscaleDns: String,
    val cloudflareUrl: String,
)

data class PairedHost(
    val pcId: String,
    val pcName: String,
    val host: String,
    val port: Int,
    val tls: Boolean,
    val certSha256: String,
    val token: String,
    val lanHost: String = "",
    val lanPort: Int = 8765,
    val lanTls: Boolean = true,
    val lanCertSha256: String = "",
    val tailscaleIp: String = "",
    val tailscaleDns: String = "",
    val cloudflareUrl: String = "",
    val connectionPreference: String = "auto",
    val activeTransport: String = "",
    val lastConnectedAtMs: Long = 0L,
    val lastLatencyMs: Long = -1L,
) {
    fun httpBase(): String {
        val scheme = if (tls) "https" else "http"
        val defaultPort = if (tls) 443 else 80
        return if (port == defaultPort || port <= 0) "$scheme://$host" else "$scheme://$host:$port"
    }

    fun wsScheme(): String = if (tls) "wss" else "ws"

    fun wsBase(): String {
        val scheme = wsScheme()
        val defaultPort = if (tls) 443 else 80
        return if (port == defaultPort || port <= 0) "$scheme://$host" else "$scheme://$host:$port"
    }

    fun isCloudflare(): Boolean =
        activeTransport == "cloudflare" ||
            host.endsWith(".trycloudflare.com", ignoreCase = true) ||
            (tls && port == 443 && certSha256.isBlank())

    fun isTailscale(): Boolean =
        activeTransport == "tailscale" ||
            host.endsWith(".ts.net", ignoreCase = true) ||
            host.startsWith("100.")

    fun hasLanFallback(): Boolean = lanHost.isNotBlank() && lanHost != host

    fun tailscaleTarget(): String = tailscaleDns.ifBlank { tailscaleIp }

    fun toJson(): JSONObject = JSONObject().apply {
        put("pc_id", pcId)
        put("pc_name", pcName)
        put("host", host)
        put("port", port)
        put("tls", tls)
        put("cert_sha256", certSha256)
        put("token", token)
        put("lan_host", lanHost)
        put("lan_port", lanPort)
        put("lan_tls", lanTls)
        put("lan_cert_sha256", lanCertSha256)
        put("tailscale_ip", tailscaleIp)
        put("tailscale_dns", tailscaleDns)
        put("cloudflare_url", cloudflareUrl)
        put("connection_preference", connectionPreference)
        put("active_transport", activeTransport)
        put("last_connected_at_ms", lastConnectedAtMs)
        put("last_latency_ms", lastLatencyMs)
    }

    companion object {
        fun fromJson(o: JSONObject): PairedHost = PairedHost(
            pcId = o.optString("pc_id"),
            pcName = o.optString("pc_name", "Windows Laptop"),
            host = o.optString("host"),
            port = o.optInt("port", 8765),
            tls = o.optBoolean("tls", true),
            certSha256 = o.optString("cert_sha256", ""),
            token = o.optString("token", ""),
            lanHost = o.optString("lan_host", ""),
            lanPort = o.optInt("lan_port", 8765),
            lanTls = o.optBoolean("lan_tls", true),
            lanCertSha256 = o.optString("lan_cert_sha256", ""),
            tailscaleIp = o.optString("tailscale_ip", ""),
            tailscaleDns = o.optString("tailscale_dns", ""),
            cloudflareUrl = o.optString("cloudflare_url", ""),
            connectionPreference = o.optString("connection_preference", "auto"),
            activeTransport = o.optString("active_transport", ""),
            lastConnectedAtMs = o.optLong("last_connected_at_ms", 0L),
            lastLatencyMs = o.optLong("last_latency_ms", -1L),
        )
    }
}

data class ForecastDay(val day: String, val high: Int?, val low: Int?, val code: Int)
data class BatteryItem(val name: String, val percent: Int, val plugged: Boolean, val kind: String)

data class DashboardTelemetry(
    val cpuUsage: Float = 0f,
    val cpuTemp: Float? = null,
    val cpuPerCore: List<Float> = emptyList(),
    val cpuHistory: List<Float> = emptyList(),
    val gpuUsage: Float = 0f,
    val gpuTemp: Float? = null,
    val gpuPowerW: Float? = null,
    val gpuFanPct: Float? = null,
    val gpuClockMhz: Int? = null,
    val gpuMemUsedMb: Int? = null,
    val gpuMemTotalMb: Int? = null,
    val gpuHistory: List<Float> = emptyList(),
    val ramUsedGb: Float = 0f,
    val ramTotalGb: Float = 0f,
    val ramPercent: Float = 0f,
    val ramHistory: List<Float> = emptyList(),
    val storageUsedGb: Float? = null,
    val storageTotalGb: Float? = null,
    val storagePercent: Float? = null,
    val netDownMbs: Float = 0f,
    val netUpKbs: Float = 0f,
    val pingMs: Float? = null,
    val netHistory: List<Float> = emptyList(),
    val mediaSource: String = "WINDOWS MEDIA",
    val mediaTitle: String = "Nothing Playing",
    val mediaArtist: String = "System Audio",
    val mediaPlaying: Boolean = false,
    val mediaVolume: Int = 50,
    val mediaMuted: Boolean = false,
    val mediaPositionSec: Int = 0,
    val mediaDurationSec: Int = 0,
    val mediaArtB64: String = "",
    val weatherCity: String = "Local",
    val weatherTempC: Int? = null,
    val weatherCondition: String = "Loading...",
    val weatherHighC: Int? = null,
    val weatherLowC: Int? = null,
    val weatherFeelsC: Int? = null,
    val sunrise: String = "06:30",
    val sunset: String = "18:00",
    val aqi: Int? = null,
    val pm25: Int? = null,
    val pm10: Int? = null,
    val o3: Int? = null,
    val no2: Int? = null,
    val forecast: List<ForecastDay> = emptyList(),
    val batteries: List<BatteryItem> = emptyList(),
)

data class CodingToolQuota(
    val id: String,
    val name: String,
    val tier: String,
    val running: Boolean,
    val session5hPct: Int,
    val weeklyPct: Int,
    val resetIn: String,
    val pace: String,
    val updatedLabel: String,
)

data class CodingSessionEntry(
    val tool: String,
    val project: String,
    val status: String,
    val ageLabel: String,
)

data class CodingCommandState(
    val tools: List<CodingToolQuota> = emptyList(),
    val sessions: List<CodingSessionEntry> = emptyList(),
    val working: Int = 0,
    val waiting: Int = 0,
    val idle: Int = 0,
)

data class TodoItem(
    val id: Long,
    val title: String,
    val badge: String,
    val done: Boolean,
    val dueDate: String = "",
    val icon: String = "task",
    val colorTheme: String = "violet",
    val carriedFrom: String = "",
)
data class NotificationItem(val id: Long, val title: String, val body: String, val level: String, val ts: String)
data class RuleItem(val id: String, val label: String, val enabled: Boolean)

data class DeviceRecord(
    val deviceId: String,
    val deviceName: String,
    val platform: String,
    val lastSeen: String,
    val revoked: Boolean,
    val online: Boolean,
)

data class AuditLogItem(
    val id: Long,
    val ts: String,
    val deviceId: String,
    val action: String,
    val status: String,
    val detail: String,
)

data class ConfirmationPrompt(
    val requestId: String,
    val action: String,
    val summary: String,
)

data class UserProfile(
    val name: String = "Owner",
    val avatarB64: String = "",
    val age: String = "",
    val height: String = "",
    val weight: String = "",
    val bio: String = "",
    val instagram: String = "",
    val twitter: String = "",
    val facebook: String = "",
    val youtube: String = "",
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("avatar_b64", avatarB64)
        put("age", age)
        put("height", height)
        put("weight", weight)
        put("bio", bio)
        put("instagram", instagram)
        put("twitter", twitter)
        put("facebook", facebook)
        put("youtube", youtube)
    }

    companion object {
        fun fromJson(o: JSONObject): UserProfile = UserProfile(
            name = o.optString("name", "Owner").ifBlank { "Owner" },
            avatarB64 = o.optString("avatar_b64", ""),
            age = o.optString("age", ""),
            height = o.optString("height", ""),
            weight = o.optString("weight", ""),
            bio = o.optString("bio", ""),
            instagram = o.optString("instagram", ""),
            twitter = o.optString("twitter", ""),
            facebook = o.optString("facebook", ""),
            youtube = o.optString("youtube", ""),
        )
    }
}

data class AiChatMessage(
    val id: Long,
    val provider: String,
    val role: String,
    val content: String,
    val ts: String = "",
)

data class CustomShortcutSpec(
    val id: String,
    val label: String,
    val action: String,
    val icon: String = "bolt",
    val tintHex: String = "#A78BFA",
    val groupName: String = "Apps",
    val customPath: String = "",
    val sortOrder: Int = 0,
)
