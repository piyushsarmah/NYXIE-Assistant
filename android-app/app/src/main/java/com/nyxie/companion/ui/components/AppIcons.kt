package com.nyxie.companion.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Vector/Canvas authentic application & AI brand icons that preserve aspect ratio
 * cleanly on low-density screens without external raster bitmaps or emojis.
 */
@Composable
fun AuthenticAppIcon(
    actionOrKey: String,
    tint: Color = Color(0xFFA78BFA),
    size: Dp = 24.dp,
) {
    Box(
        modifier = Modifier.size(size).aspectRatio(1f),
        contentAlignment = Alignment.Center,
    ) {
        when (actionOrKey.lowercase()) {
            "app.browser", "chrome", "google" -> Canvas(Modifier.fillMaxSize()) {
                val c = Offset(this.size.width / 2f, this.size.height / 2f)
                val rOuter = this.size.minDimension * 0.45f
                val rInner = this.size.minDimension * 0.19f
                // Chrome tri-color ring + blue core
                drawArc(Color(0xFFEA4335), startAngle = 210f, sweepAngle = 120f, useCenter = true, topLeft = Offset(c.x - rOuter, c.y - rOuter), size = Size(rOuter * 2f, rOuter * 2f))
                drawArc(Color(0xFFFBBC05), startAngle = 330f, sweepAngle = 120f, useCenter = true, topLeft = Offset(c.x - rOuter, c.y - rOuter), size = Size(rOuter * 2f, rOuter * 2f))
                drawArc(Color(0xFF34A853), startAngle = 90f, sweepAngle = 120f, useCenter = true, topLeft = Offset(c.x - rOuter, c.y - rOuter), size = Size(rOuter * 2f, rOuter * 2f))
                drawCircle(Color.White, radius = rInner * 1.24f, center = c)
                drawCircle(Color(0xFF4285F4), radius = rInner, center = c)
            }

            "app.vscode", "vscode" -> Canvas(Modifier.fillMaxSize()) {
                val w = this.size.width
                val h = this.size.height
                val p = Path().apply {
                    moveTo(w * 0.76f, h * 0.12f)
                    lineTo(w * 0.90f, h * 0.20f)
                    lineTo(w * 0.90f, h * 0.80f)
                    lineTo(w * 0.76f, h * 0.88f)
                    lineTo(w * 0.18f, h * 0.34f)
                    lineTo(w * 0.12f, h * 0.41f)
                    lineTo(w * 0.76f, h * 0.88f)
                }
                drawPath(p, Color(0xFF007ACC))
                drawLine(Color(0xFF22A7F2), Offset(w * 0.16f, h * 0.68f), Offset(w * 0.76f, h * 0.18f), strokeWidth = w * 0.14f, cap = StrokeCap.Round)
                drawLine(Color(0xFF007ACC), Offset(w * 0.16f, h * 0.32f), Offset(w * 0.76f, h * 0.82f), strokeWidth = w * 0.14f, cap = StrokeCap.Round)
                drawLine(Color(0xFF38BDF8), Offset(w * 0.82f, h * 0.18f), Offset(w * 0.82f, h * 0.82f), strokeWidth = w * 0.16f, cap = StrokeCap.Round)
            }

            "app.spotify", "spotify" -> Canvas(Modifier.fillMaxSize()) {
                val c = Offset(this.size.width / 2f, this.size.height / 2f)
                val r = this.size.minDimension * 0.46f
                drawCircle(Color(0xFF1DB954), radius = r, center = c)
                val w = this.size.width
                val h = this.size.height
                listOf(
                    Triple(0.36f, 0.24f, 2.2f),
                    Triple(0.50f, 0.28f, 1.9f),
                    Triple(0.64f, 0.32f, 1.6f),
                ).forEach { (yPct, padPct, sw) ->
                    val path = Path().apply {
                        moveTo(w * padPct, h * yPct)
                        quadraticTo(w * 0.50f, h * (yPct - 0.08f), w * (1f - padPct), h * (yPct + 0.03f))
                    }
                    drawPath(path, Color(0xFF0A0F0D), style = Stroke(width = sw.dp.toPx(), cap = StrokeCap.Round))
                }
            }

            "app.terminal", "terminal" -> Canvas(Modifier.fillMaxSize()) {
                val w = this.size.width
                val h = this.size.height
                drawRoundRect(Color(0xFF1F242D), topLeft = Offset(w * 0.06f, h * 0.14f), size = Size(w * 0.88f, h * 0.72f), cornerRadius = CornerRadius(4.dp.toPx()))
                drawRoundRect(Color(0xFF334155), topLeft = Offset(w * 0.06f, h * 0.14f), size = Size(w * 0.88f, h * 0.17f), cornerRadius = CornerRadius(3.dp.toPx()))
                val chevron = Path().apply {
                    moveTo(w * 0.22f, h * 0.44f)
                    lineTo(w * 0.38f, h * 0.56f)
                    lineTo(w * 0.22f, h * 0.68f)
                }
                drawPath(chevron, Color(0xFFE2E8F0), style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawLine(Color(0xFF38BDF8), Offset(w * 0.46f, h * 0.68f), Offset(w * 0.72f, h * 0.68f), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
            }

            "app.files", "files" -> Canvas(Modifier.fillMaxSize()) {
                val w = this.size.width
                val h = this.size.height
                drawRoundRect(Color(0xFFD97706), topLeft = Offset(w * 0.08f, h * 0.18f), size = Size(w * 0.38f, h * 0.20f), cornerRadius = CornerRadius(3.dp.toPx()))
                drawRoundRect(Color(0xFFFBBF24), topLeft = Offset(w * 0.08f, h * 0.28f), size = Size(w * 0.84f, h * 0.54f), cornerRadius = CornerRadius(4.dp.toPx()))
                drawRect(Color(0xFF2563EB), topLeft = Offset(w * 0.36f, h * 0.74f), size = Size(w * 0.28f, h * 0.12f))
            }

            "app.discord", "discord" -> Box(
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)).background(Color(0xFF5865F2)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Forum, contentDescription = "Discord", tint = Color.White, modifier = Modifier.size(size * 0.64f))
            }

            "app.snip", "snip" -> Box(
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)).background(Color(0xFF0EA5E9).copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.ContentCut, contentDescription = "Snipping Tool", tint = Color(0xFF38BDF8), modifier = Modifier.size(size * 0.68f))
            }

            "app.taskmgr", "taskmgr" -> Canvas(Modifier.fillMaxSize()) {
                val w = this.size.width
                val h = this.size.height
                drawRoundRect(Color(0xFF064E3B), topLeft = Offset(w * 0.08f, h * 0.16f), size = Size(w * 0.84f, h * 0.68f), cornerRadius = CornerRadius(4.dp.toPx()))
                val p = Path().apply {
                    moveTo(w * 0.14f, h * 0.62f)
                    lineTo(w * 0.32f, h * 0.62f)
                    lineTo(w * 0.44f, h * 0.32f)
                    lineTo(w * 0.58f, h * 0.70f)
                    lineTo(w * 0.70f, h * 0.46f)
                    lineTo(w * 0.86f, h * 0.46f)
                }
                drawPath(p, Color(0xFF34D399), style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }

            "claude", "ai.claude" -> Canvas(Modifier.fillMaxSize()) {
                val c = Offset(this.size.width / 2f, this.size.height / 2f)
                val r = this.size.minDimension * 0.40f
                for (i in 0 until 8) {
                    val a = i * (PI / 4.0)
                    drawLine(
                        color = Color(0xFFD97757),
                        start = Offset(c.x + cos(a).toFloat() * r * 0.22f, c.y + sin(a).toFloat() * r * 0.22f),
                        end = Offset(c.x + cos(a).toFloat() * r, c.y + sin(a).toFloat() * r),
                        strokeWidth = 2.4.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }

            "gemini", "ai.gemini" -> Canvas(Modifier.fillMaxSize()) {
                val w = this.size.width
                val h = this.size.height
                val star = Path().apply {
                    moveTo(w * 0.5f, h * 0.08f)
                    quadraticTo(w * 0.52f, h * 0.48f, w * 0.92f, h * 0.5f)
                    quadraticTo(w * 0.52f, h * 0.52f, w * 0.5f, h * 0.92f)
                    quadraticTo(w * 0.48f, h * 0.52f, w * 0.08f, h * 0.5f)
                    quadraticTo(w * 0.48f, h * 0.48f, w * 0.5f, h * 0.08f)
                    close()
                }
                drawPath(
                    star,
                    brush = Brush.linearGradient(listOf(Color(0xFF4285F4), Color(0xFF9B72CB), Color(0xFFD96570))),
                )
            }

            "codex", "openai", "chatgpt", "ai.codex" -> Canvas(Modifier.fillMaxSize()) {
                val c = Offset(this.size.width / 2f, this.size.height / 2f)
                val r = this.size.minDimension * 0.36f
                drawCircle(Color(0xFF10A37F), radius = r, center = c, style = Stroke(width = 2.2.dp.toPx()))
                for (i in 0 until 6) {
                    val a = i * (PI / 3.0)
                    drawCircle(
                        Color(0xFF10A37F),
                        radius = this.size.minDimension * 0.14f,
                        center = Offset(c.x + cos(a).toFloat() * r * 0.52f, c.y + sin(a).toFloat() * r * 0.52f),
                        style = Stroke(width = 1.6.dp.toPx()),
                    )
                }
            }

            "system.mute" -> Icon(Icons.AutoMirrored.Filled.VolumeOff, null, tint = tint, modifier = Modifier.fillMaxSize().padding(2.dp))
            "media.vol_up" -> Icon(Icons.AutoMirrored.Filled.VolumeUp, null, tint = tint, modifier = Modifier.fillMaxSize().padding(2.dp))
            "media.vol_down" -> Icon(Icons.AutoMirrored.Filled.VolumeDown, null, tint = tint, modifier = Modifier.fillMaxSize().padding(2.dp))
            "system.screen_off" -> Icon(Icons.Default.Bedtime, null, tint = tint, modifier = Modifier.fillMaxSize().padding(2.dp))
            "system.lock" -> Icon(Icons.Default.Lock, null, tint = tint, modifier = Modifier.fillMaxSize().padding(2.dp))
            "system.sleep" -> Icon(Icons.Default.NightlightRound, null, tint = tint, modifier = Modifier.fillMaxSize().padding(2.dp))
            "system.restart" -> Icon(Icons.Default.RestartAlt, null, tint = tint, modifier = Modifier.fillMaxSize().padding(2.dp))
            "system.shutdown" -> Icon(Icons.Default.PowerSettingsNew, null, tint = tint, modifier = Modifier.fillMaxSize().padding(2.dp))
            "app.settings" -> Icon(Icons.Default.Settings, null, tint = tint, modifier = Modifier.fillMaxSize().padding(2.dp))
            "app.media", "media" -> Icon(Icons.Default.PlayCircleFilled, null, tint = Color(0xFF0EA5E9), modifier = Modifier.fillMaxSize().padding(2.dp))
            else -> Icon(Icons.Default.Bolt, null, tint = tint, modifier = Modifier.fillMaxSize().padding(2.dp))
        }
    }
}
