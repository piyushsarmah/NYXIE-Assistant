package com.nyxie.companion.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyxie.companion.model.NyxieThemeSpec
import com.nyxie.companion.network.NyxieClient
import org.json.JSONObject

@Composable
fun LiveDesktopScreen(
    client: NyxieClient,
    theme: NyxieThemeSpec,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
) {
    val frame by client.screenFrame.collectAsState()
    val fps by client.fpsActual.collectAsState()
    val pcClip by client.pcClipboard.collectAsState()
    val clipboardManager = LocalClipboardManager.current

    var zoomMode by remember { mutableStateOf(false) }
    var showKeyboard by remember { mutableStateOf(false) }
    var showClipboard by remember { mutableStateOf(false) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    var typedText by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        client.startScreenStream(fps = 18, quality = 62, maxWidth = 1280)
        onDispose { client.stopScreenStream() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        // Top stream bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(theme.surface.copy(alpha = 0.85f))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "LIVE DESKTOP • $fps FPS",
                color = theme.primary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = zoomMode,
                    onClick = { zoomMode = !zoomMode },
                    label = { Text(if (zoomMode) "Zoom/Pan" else "Touch Mouse", fontSize = 10.sp) },
                )
                IconButton(onClick = { showKeyboard = !showKeyboard }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Keyboard, contentDescription = "Keyboard", tint = theme.primary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = {
                    client.fetchPcClipboard()
                    showClipboard = !showClipboard
                }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.ContentPaste, contentDescription = "Clipboard", tint = theme.text, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = {
                    scale = 1f; offsetX = 0f; offsetY = 0f
                    onToggleFullscreen()
                }, modifier = Modifier.size(32.dp)) {
                    Icon(
                        if (fullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        contentDescription = "Fullscreen",
                        tint = theme.text,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        // Live Screen Canvas
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .onSizeChanged { canvasSize = it }
                .then(
                    if (zoomMode) {
                        Modifier.pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                scale = (scale * zoom).coerceIn(1f, 4f)
                                offsetX = (offsetX + pan.x).coerceIn(-600f, 600f)
                                offsetY = (offsetY + pan.y).coerceIn(-600f, 600f)
                            }
                        }
                    } else {
                        Modifier
                            .pointerInput(canvasSize) {
                                detectTapGestures(
                                    onTap = { pos ->
                                        val nx = (pos.x / canvasSize.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        val ny = (pos.y / canvasSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        client.sendMouse("click", JSONObject().put("nx", nx).put("ny", ny).put("button", "left"))
                                    },
                                    onDoubleTap = { pos ->
                                        val nx = (pos.x / canvasSize.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        val ny = (pos.y / canvasSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        client.sendMouse("click", JSONObject().put("nx", nx).put("ny", ny).put("button", "left").put("double", true))
                                    },
                                    onLongPress = { pos ->
                                        val nx = (pos.x / canvasSize.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        val ny = (pos.y / canvasSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        client.sendMouse("click", JSONObject().put("nx", nx).put("ny", ny).put("button", "right"))
                                    },
                                )
                            }
                            .pointerInput(canvasSize) {
                                detectDragGestures { change, _ ->
                                    change.consume()
                                    val nx = (change.position.x / canvasSize.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    val ny = (change.position.y / canvasSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    client.sendMouse("move_norm", JSONObject().put("nx", nx).put("ny", ny))
                                }
                            }
                    }
                ),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = frame
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = "Windows Desktop Stream",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offsetX
                            translationY = offsetY
                        },
                )
            } else {
                Text("Waiting for Windows desktop stream...", color = theme.text.copy(alpha = 0.65f), fontSize = 13.sp)
            }
        }

        // Scroll & Mouse Quick Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(theme.surface.copy(alpha = 0.9f))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            TextButton(onClick = { client.sendMouse("click", JSONObject().put("button", "left")) }) { Text("L-Click", color = theme.primary, fontSize = 11.sp) }
            TextButton(onClick = { client.sendMouse("click", JSONObject().put("button", "right")) }) { Text("R-Click", color = theme.primary, fontSize = 11.sp) }
            TextButton(onClick = { client.sendMouse("scroll", JSONObject().put("dy", 240)) }) { Text("Scroll ▲", color = theme.text, fontSize = 11.sp) }
            TextButton(onClick = { client.sendMouse("scroll", JSONObject().put("dy", -240)) }) { Text("Scroll ▼", color = theme.text, fontSize = 11.sp) }
            TextButton(onClick = { client.sendHotkey(listOf("alt", "tab")) }) { Text("Alt+Tab", color = theme.text, fontSize = 11.sp) }
        }

        if (showKeyboard) {
            Surface(
                color = theme.surface,
                border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = typedText,
                            onValueChange = { typedText = it },
                            placeholder = { Text("Type to Windows...", fontSize = 12.sp) },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                        )
                        Button(onClick = {
                            client.typeText(typedText)
                            typedText = ""
                        }) { Text("Send") }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        listOf(
                            "Enter" to listOf("enter"),
                            "Bksp" to listOf("backspace"),
                            "Esc" to listOf("esc"),
                            "Ctrl+C" to listOf("ctrl", "c"),
                            "Ctrl+V" to listOf("ctrl", "v"),
                            "Win+D" to listOf("win", "d"),
                        ).forEach { (label, keys) ->
                            OutlinedButton(
                                onClick = { client.sendHotkey(keys) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(8.dp),
                            ) { Text(label, fontSize = 10.sp, color = theme.text) }
                        }
                    }
                }
            }
        }

        if (showClipboard) {
            Surface(color = theme.surface, modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("PC Clipboard: ${pcClip.ifBlank { "(empty)" }}", color = theme.text, fontSize = 12.sp, maxLines = 2)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            if (pcClip.isNotEmpty()) clipboardManager.setText(AnnotatedString(pcClip))
                        }, modifier = Modifier.weight(1f)) { Text("Copy to Phone", fontSize = 11.sp) }
                        Button(onClick = {
                            val txt = clipboardManager.getText()?.text ?: ""
                            if (txt.isNotEmpty()) client.pushPcClipboard(txt)
                        }, modifier = Modifier.weight(1f)) { Text("Send Phone -> PC", fontSize = 11.sp) }
                    }
                }
            }
        }
    }
}
