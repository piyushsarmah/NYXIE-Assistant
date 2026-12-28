package com.nyxie.companion.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyxie.companion.model.DashboardTelemetry
import com.nyxie.companion.model.NyxieThemeSpec
import com.nyxie.companion.network.NyxieClient
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun CinemaCard(
    theme: NyxieThemeSpec,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    borderTint: Color? = null,
    padding: Dp = 14.dp,
    gradientAccent: Boolean = false,
    cornerRadius: Dp = 22.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val bgBrush = if (gradientAccent) {
        Brush.linearGradient(
            listOf(
                Color(0xFF7C3AED),
                Color(0xFF6D28D9),
                Color(0xFF4F46E5),
            )
        )
    } else {
        val bgTop = tint?.copy(alpha = if (theme.isLight) 0.14f else 0.18f) ?: theme.surface
        Brush.verticalGradient(listOf(bgTop, theme.surface))
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(cornerRadius),
        color = if (gradientAccent) Color(0xFF6D28D9) else theme.surface,
        shadowElevation = if (theme.isLight || gradientAccent) 6.dp else 0.dp,
        border = BorderStroke(
            1.dp,
            borderTint ?: if (gradientAccent) Color(0x44FFFFFF) else theme.cardBorder,
        ),
    ) {
        Column(
            modifier = Modifier
                .background(bgBrush)
                .padding(padding),
            content = content,
        )
    }
}

@Composable
fun LiveClockHero(
    telemetry: DashboardTelemetry,
    theme: NyxieThemeSpec,
    compact: Boolean = false,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000L)
        }
    }
    val hhmm = remember(now) { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now)) }
    val secs = remember(now) { SimpleDateFormat("ss", Locale.getDefault()).format(Date(now)) }
    val dateStr = remember(now) { SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(Date(now)) }

    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 1.dp else 2.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                text = hhmm,
                color = theme.text,
                fontSize = if (compact) 38.sp else 54.sp,
                fontWeight = FontWeight.ExtraLight,
                letterSpacing = (-1).sp,
                lineHeight = if (compact) 40.sp else 56.sp,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = secs,
                color = theme.textMuted,
                fontSize = if (compact) 12.sp else 16.sp,
                fontWeight = FontWeight.Light,
                modifier = Modifier.padding(top = if (compact) 5.dp else 8.dp),
            )
        }
        Text(text = dateStr, color = theme.text.copy(alpha = 0.85f), fontSize = if (compact) 12.sp else 14.sp, fontWeight = FontWeight.Normal)
        Spacer(Modifier.height(if (compact) 2.dp else 6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Default.WbSunny, contentDescription = null, tint = theme.amber, modifier = Modifier.size(if (compact) 18.dp else 24.dp))
            Text(
                text = telemetry.weatherTempC?.let { "${it}°" } ?: "--°",
                color = theme.text,
                fontSize = if (compact) 19.sp else 24.sp,
                fontWeight = FontWeight.Light,
            )
            Column {
                Text(
                    text = "${telemetry.weatherCondition} · ${telemetry.weatherCity}",
                    color = theme.text.copy(alpha = 0.9f),
                    fontSize = if (compact) 10.sp else 11.sp,
                )
                val hi = telemetry.weatherHighC?.let { "↑$it°" } ?: ""
                val lo = telemetry.weatherLowC?.let { "↓$it°" } ?: ""
                val fl = telemetry.weatherFeelsC?.let { " · Feels like $it°" } ?: ""
                Text(
                    text = "$hi $lo$fl".trim().ifBlank { "Weather syncing..." },
                    color = theme.textMuted,
                    fontSize = if (compact) 9.sp else 10.sp,
                )
            }
        }
    }
}

@Composable
fun MediaHeroCard(
    telemetry: DashboardTelemetry,
    client: NyxieClient,
    theme: NyxieThemeSpec,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var volSlider by remember(telemetry.mediaVolume) { mutableFloatStateOf(telemetry.mediaVolume.toFloat()) }
    val artBitmap = remember(telemetry.mediaArtB64) {
        if (telemetry.mediaArtB64.isBlank()) null
        else try {
            val bytes = Base64.decode(telemetry.mediaArtB64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }
    val hasTimeline = telemetry.mediaDurationSec > 0
    val progressRatio = if (hasTimeline) {
        (telemetry.mediaPositionSec.toFloat() / telemetry.mediaDurationSec.toFloat()).coerceIn(0f, 1f)
    } else 0f

    fun fmtSec(sec: Int): String = "%d:%02d".format((sec / 60).coerceAtLeast(0), (sec % 60).coerceAtLeast(0))

    CinemaCard(theme = theme, modifier = modifier, padding = if (compact) 10.dp else 14.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (artBitmap != null) {
                Image(
                    bitmap = artBitmap,
                    contentDescription = "Album Artwork",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(if (compact) 46.dp else 64.dp)
                        .clip(RoundedCornerShape(14.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(if (compact) 46.dp else 64.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(theme.secondary.copy(alpha = 0.35f), theme.surfaceElevated)
                            )
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    AuthenticAppIcon(
                        actionOrKey = if (telemetry.mediaSource.contains("SPOTIFY", ignoreCase = true)) "app.spotify" else "app.media",
                        tint = theme.violet,
                        size = if (compact) 24.dp else 32.dp,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = telemetry.mediaSource,
                    color = theme.violet,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    maxLines = 1,
                )
                Text(
                    text = telemetry.mediaTitle,
                    color = theme.text,
                    fontSize = if (compact) 13.sp else 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Text(
                    text = telemetry.mediaArtist,
                    color = theme.textMuted,
                    fontSize = if (compact) 10.sp else 12.sp,
                    maxLines = 1,
                )
            }
        }

        if (hasTimeline) {
            Spacer(Modifier.height(if (compact) 4.dp else 6.dp))
            LinearProgressIndicator(
                progress = { progressRatio },
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(999.dp)),
                color = theme.primary,
                trackColor = theme.cardBorder,
            )
            if (!compact) {
                Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(fmtSec(telemetry.mediaPositionSec), color = theme.textMuted, fontSize = 9.sp)
                    Text(fmtSec(telemetry.mediaDurationSec), color = theme.textMuted, fontSize = 9.sp)
                }
            }
        }

        Spacer(Modifier.height(if (compact) 4.dp else 8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            IconButton(
                onClick = { client.sendDeckAction("media.prev") },
                modifier = Modifier.size(if (compact) 28.dp else 34.dp),
            ) {
                Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = theme.text, modifier = Modifier.size(if (compact) 18.dp else 22.dp))
            }
            FilledIconButton(
                onClick = { client.sendDeckAction("media.play_pause") },
                modifier = Modifier.size(if (compact) 36.dp else 44.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = theme.secondary,
                    contentColor = Color.White,
                ),
            ) {
                Icon(
                    if (telemetry.mediaPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = "Play/Pause",
                    modifier = Modifier.size(if (compact) 18.dp else 22.dp),
                )
            }
            IconButton(
                onClick = { client.sendDeckAction("media.next") },
                modifier = Modifier.size(if (compact) 28.dp else 34.dp),
            ) {
                Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = theme.text, modifier = Modifier.size(if (compact) 18.dp else 22.dp))
            }
            IconButton(
                onClick = { client.sendDeckAction("system.mute") },
                modifier = Modifier.size(24.dp),
            ) {
                Icon(
                    if (telemetry.mediaMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = "Mute",
                    tint = theme.textMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
            Slider(
                value = volSlider,
                onValueChange = { volSlider = it },
                onValueChangeFinished = {
                    client.sendDeckAction("media.volume", JSONObject().put("level", volSlider.toInt()))
                },
                valueRange = 0f..100f,
                modifier = Modifier.weight(1f).height(if (compact) 28.dp else 34.dp),
                colors = SliderDefaults.colors(
                    thumbColor = theme.primary,
                    activeTrackColor = theme.primary,
                    inactiveTrackColor = theme.cardBorder,
                ),
            )
            Text("${volSlider.toInt()}", color = theme.textMuted, fontSize = 10.sp)
        }
    }
}

@Composable
fun SparklineTelemetryCard(
    label: String,
    bigValue: String,
    unit: String,
    subtitle: String,
    points: List<Float>,
    accent: Color,
    theme: NyxieThemeSpec,
    maxScale: Float = 100f,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    CinemaCard(theme = theme, modifier = modifier, padding = if (compact) 9.dp else 12.dp) {
        Text(label, color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Spacer(Modifier.height(if (compact) 2.dp else 4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(bigValue, color = theme.text, fontSize = if (compact) 20.sp else 24.sp, fontWeight = FontWeight.Normal)
            if (unit.isNotBlank()) {
                Spacer(Modifier.width(3.dp))
                Text(unit, color = theme.textMuted, fontSize = 11.sp, modifier = Modifier.padding(bottom = 2.dp))
            }
        }
        Text(subtitle, color = theme.textMuted, fontSize = 9.sp, maxLines = 1)
        Spacer(Modifier.height(if (compact) 4.dp else 6.dp))
        Canvas(modifier = Modifier.fillMaxWidth().height(if (compact) 26.dp else 38.dp)) {
            val data = if (points.size >= 2) points else listOf(0f, 0f)
            val scaleMax = maxOf(maxScale, data.maxOrNull() ?: 1f, 1f)
            val dx = size.width / (data.size - 1).coerceAtLeast(1)
            val coords = data.mapIndexed { idx, v ->
                Offset(
                    idx * dx,
                    size.height - ((v.coerceAtLeast(0f) / scaleMax) * (size.height - 8f)) - 4f,
                )
            }
            val line = Path()
            val fill = Path()
            coords.forEachIndexed { idx, pt ->
                if (idx == 0) {
                    line.moveTo(pt.x, pt.y)
                    fill.moveTo(pt.x, size.height)
                    fill.lineTo(pt.x, pt.y)
                } else {
                    val prev = coords[idx - 1]
                    val midX = (prev.x + pt.x) / 2f
                    line.cubicTo(midX, prev.y, midX, pt.y, pt.x, pt.y)
                    fill.cubicTo(midX, prev.y, midX, pt.y, pt.x, pt.y)
                }
            }
            fill.lineTo(size.width, size.height)
            fill.close()
            drawPath(fill, Brush.verticalGradient(listOf(accent.copy(alpha = 0.32f), Color.Transparent)))
            drawPath(line, color = accent, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
            coords.lastOrNull()?.let { endPt ->
                drawCircle(color = accent.copy(alpha = 0.28f), radius = 5.dp.toPx(), center = endPt)
                drawCircle(color = Color.White, radius = 2.5.dp.toPx(), center = endPt)
            }
        }
    }
}

@Composable
fun VerticalPillBarChart(
    values: List<Float>,
    accent: Color,
    secondaryAccent: Color,
    theme: NyxieThemeSpec,
    modifier: Modifier = Modifier,
    barHeight: Dp = 54.dp,
    labels: List<String> = emptyList(),
) {
    val safeVals = if (values.isEmpty()) listOf(0f) else values
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        safeVals.forEachIndexed { idx, pct ->
            val ratio = (pct / 100f).coerceIn(0.06f, 1f)
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(10.dp)
                        .height(barHeight)
                        .clip(RoundedCornerShape(999.dp))
                        .background(theme.surfaceElevated),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(ratio)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Brush.verticalGradient(listOf(secondaryAccent, accent))),
                    )
                }
                if (idx < labels.size) {
                    Text(labels[idx], color = theme.textMuted, fontSize = 8.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun CircularRingGauge(
    percent: Float,
    centerText: String,
    centerUnit: String,
    label: String,
    subtitle: String,
    accent: Color,
    theme: NyxieThemeSpec,
    showPaceTick: Boolean = false,
    dialTicks: Boolean = false,
    gradientEnd: Color? = null,
    ringSize: Dp = 84.dp,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = Modifier.size(ringSize), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = if (ringSize >= 100.dp) 9.dp.toPx() else 7.dp.toPx()
                val tickSpace = if (dialTicks) 7.dp.toPx() else 0f
                val inset = stroke / 2 + tickSpace
                val arcSize = Size(size.width - (stroke + tickSpace * 2), size.height - (stroke + tickSpace * 2))
                if (dialTicks) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val rOut = size.minDimension / 2f
                    val rIn = rOut - 4.5.dp.toPx()
                    val activeTicks = ((percent.coerceIn(0f, 100f) / 100f) * 32).toInt()
                    for (t in 0 until 32) {
                        val ang = Math.toRadians((-90f + t * (360f / 32f)).toDouble())
                        drawLine(
                            color = if (t <= activeTicks) accent.copy(alpha = 0.85f) else theme.textMuted.copy(alpha = 0.22f),
                            start = Offset(cx + (cos(ang) * rIn).toFloat(), cy + (sin(ang) * rIn).toFloat()),
                            end = Offset(cx + (cos(ang) * rOut).toFloat(), cy + (sin(ang) * rOut).toFloat()),
                            strokeWidth = 1.6.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
                drawArc(
                    color = theme.textMuted.copy(alpha = 0.16f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                val sweep = 360f * (percent.coerceIn(0f, 100f) / 100f)
                val endCol = gradientEnd ?: accent
                drawArc(
                    brush = Brush.sweepGradient(listOf(accent, endCol, accent)),
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                if (showPaceTick) {
                    val rad = Math.toRadians((-90f + 165f).toDouble())
                    val rOuter = size.minDimension / 2f + 2f
                    val rInner = rOuter - stroke - 6f
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    drawLine(
                        color = theme.text,
                        start = Offset(cx + (cos(rad) * rInner).toFloat(), cy + (sin(rad) * rInner).toFloat()),
                        end = Offset(cx + (cos(rad) * rOuter).toFloat(), cy + (sin(rad) * rOuter).toFloat()),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(centerText, color = theme.text, fontSize = if (ringSize < 65.dp) 14.sp else 20.sp, fontWeight = FontWeight.Normal)
                if (centerUnit.isNotBlank()) {
                    Text(centerUnit, color = theme.textMuted, fontSize = if (ringSize < 65.dp) 9.sp else 11.sp, modifier = Modifier.padding(bottom = 2.dp))
                }
            }
        }
        if (label.isNotBlank()) {
            Spacer(Modifier.height(if (ringSize < 65.dp) 3.dp else 6.dp))
            Text(label, color = accent, fontSize = if (ringSize < 65.dp) 10.sp else 11.sp, fontWeight = FontWeight.Bold)
        }
        if (subtitle.isNotBlank()) {
            Text(subtitle, color = theme.textMuted, fontSize = 9.sp, maxLines = 1)
        }
    }
}

data class DeckButtonSpec(
    val label: String,
    val action: String,
    val icon: ImageVector,
    val tint: Color,
    val group: String = "Apps",
    val sensitive: Boolean = false,
    val customPath: String = "",
    val params: Map<String, Any> = emptyMap(),
)

fun buildControlDeckSpecs(theme: NyxieThemeSpec): List<DeckButtonSpec> = listOf(
    DeckButtonSpec("Terminal", "app.terminal", Icons.Default.Terminal, theme.textMuted, "Apps"),
    DeckButtonSpec("VS Code", "app.vscode", Icons.Default.Code, Color(0xFF3B82F6), "Apps"),
    DeckButtonSpec("Chrome", "app.browser", Icons.Default.Language, Color(0xFF38BDF8), "Apps"),
    DeckButtonSpec("Files", "app.files", Icons.Default.Folder, theme.amber, "Apps"),
    DeckButtonSpec("Spotify", "app.spotify", Icons.Default.Headphones, Color(0xFF22C55E), "Apps"),
    DeckButtonSpec("Discord", "app.discord", Icons.Default.Forum, Color(0xFF6366F1), "Apps"),
    DeckButtonSpec("Snipping", "app.snip", Icons.Default.ContentCut, theme.teal, "Apps"),
    DeckButtonSpec("Task Mgr", "app.taskmgr", Icons.Default.Assessment, Color(0xFF10B981), "Apps"),
    DeckButtonSpec("Vol -", "media.vol_down", Icons.AutoMirrored.Filled.VolumeDown, theme.secondary, "System", params = mapOf("delta" to -8)),
    DeckButtonSpec("Vol +", "media.vol_up", Icons.AutoMirrored.Filled.VolumeUp, theme.secondary, "System", params = mapOf("delta" to 8)),
    DeckButtonSpec("Mute", "system.mute", Icons.AutoMirrored.Filled.VolumeOff, Color(0xFFD97706), "System"),
    DeckButtonSpec("Screen Off", "system.screen_off", Icons.Default.Bedtime, Color(0xFF8B5CF6), "System"),
    DeckButtonSpec("Lock", "system.lock", Icons.Default.Lock, Color(0xFFEF4444), "System"),
    DeckButtonSpec("Settings", "app.settings", Icons.Default.Settings, Color(0xFF64748B), "System"),
    DeckButtonSpec("Sleep", "system.sleep", Icons.Default.NightlightRound, Color(0xFF818CF8), "Power", sensitive = true),
    DeckButtonSpec("Restart", "system.restart", Icons.Default.RestartAlt, Color(0xFFF59E0B), "Power", sensitive = true),
    DeckButtonSpec("Shutdown", "system.shutdown", Icons.Default.PowerSettingsNew, Color(0xFFEF4444), "Power", sensitive = true),
)

@Composable
fun DeckTileButton(
    spec: DeckButtonSpec,
    theme: NyxieThemeSpec,
    large: Boolean = false,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(if (large) 16.dp else 14.dp),
        color = spec.tint.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, spec.tint.copy(alpha = if (theme.isLight) 0.42f else 0.36f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = if (compact) 4.dp else if (large) 8.dp else 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            AuthenticAppIcon(
                actionOrKey = spec.action,
                tint = spec.tint,
                size = if (compact) 18.dp else if (large) 26.dp else 20.dp,
            )
            Spacer(Modifier.height(if (compact) 2.dp else if (large) 5.dp else 3.dp))
            Text(
                spec.label,
                color = theme.text,
                fontSize = if (compact) 9.sp else if (large) 11.sp else 10.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun AnalogClockView(theme: NyxieThemeSpec, modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000L)
        }
    }
    val cal = remember(now) { Calendar.getInstance().apply { timeInMillis = now } }
    val sec = cal.get(Calendar.SECOND)
    val min = cal.get(Calendar.MINUTE)
    val hr = cal.get(Calendar.HOUR)

    Canvas(modifier = modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension / 2f * 0.92f
        drawCircle(color = theme.surface, radius = r, center = c)
        drawCircle(color = theme.cardBorder, radius = r, center = c, style = Stroke(width = 2.dp.toPx()))

        for (i in 0 until 60) {
            val ang = Math.toRadians((i * 6 - 90).toDouble())
            val major = i % 5 == 0
            val r1 = r * (if (major) 0.80f else 0.88f)
            val r2 = r * 0.94f
            drawLine(
                color = if (major) theme.text.copy(alpha = 0.8f) else theme.textMuted.copy(alpha = 0.35f),
                start = Offset(c.x + (cos(ang) * r1).toFloat(), c.y + (sin(ang) * r1).toFloat()),
                end = Offset(c.x + (cos(ang) * r2).toFloat(), c.y + (sin(ang) * r2).toFloat()),
                strokeWidth = (if (major) 2.2f else 1f).dp.toPx(),
                cap = StrokeCap.Round,
            )
        }

        val hrAng = Math.toRadians(((hr + min / 60f) * 30f - 90f).toDouble())
        drawLine(
            color = theme.text,
            start = c,
            end = Offset(c.x + (cos(hrAng) * r * 0.48f).toFloat(), c.y + (sin(hrAng) * r * 0.48f).toFloat()),
            strokeWidth = 5.dp.toPx(),
            cap = StrokeCap.Round,
        )

        val minAng = Math.toRadians(((min + sec / 60f) * 6f - 90f).toDouble())
        drawLine(
            color = theme.text,
            start = c,
            end = Offset(c.x + (cos(minAng) * r * 0.72f).toFloat(), c.y + (sin(minAng) * r * 0.72f).toFloat()),
            strokeWidth = 3.2.dp.toPx(),
            cap = StrokeCap.Round,
        )

        val secAng = Math.toRadians((sec * 6f - 90f).toDouble())
        drawLine(
            color = Color(0xFFD946EF),
            start = c,
            end = Offset(c.x + (cos(secAng) * r * 0.82f).toFloat(), c.y + (sin(secAng) * r * 0.82f).toFloat()),
            strokeWidth = 1.6.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawCircle(color = Color(0xFFD946EF), radius = 4.5.dp.toPx(), center = c)
    }
}

@Composable
fun SunMoonCard(telemetry: DashboardTelemetry, theme: NyxieThemeSpec, modifier: Modifier = Modifier) {
    CinemaCard(theme = theme, modifier = modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("SUN & MOON", color = theme.amber, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text("Daylight", color = theme.textMuted, fontSize = 10.sp)
        }
        Spacer(Modifier.height(8.dp))
        Canvas(modifier = Modifier.fillMaxWidth().height(54.dp)) {
            drawArc(
                color = theme.amber,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(12f, 8f),
                size = Size(size.width - 24f, (size.height - 8f) * 2f),
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
            )
            drawLine(
                color = theme.cardBorder,
                start = Offset(0f, size.height - 2f),
                end = Offset(size.width, size.height - 2f),
                strokeWidth = 1.dp.toPx(),
            )
            drawCircle(color = theme.amber, radius = 5.dp.toPx(), center = Offset(size.width * 0.72f, 18f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("↑ ${telemetry.sunrise}", color = theme.text, fontSize = 11.sp)
            Text("Solar cycle", color = theme.textMuted, fontSize = 10.sp)
            Text("${telemetry.sunset} ↓", color = theme.text, fontSize = 11.sp)
        }
    }
}
