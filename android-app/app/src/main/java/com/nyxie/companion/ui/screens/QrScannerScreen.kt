package com.nyxie.companion.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.view.HapticFeedbackConstants
import android.view.Surface
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.nyxie.companion.model.NyxieThemeSpec
import com.nyxie.companion.model.ParsedQrPairing
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

fun parseNyxieQrPayload(raw: String): Result<ParsedQrPairing> {
    return try {
        val obj = JSONObject(raw.trim())
        val pin = obj.optString("pin", "")
        if (pin.length != 6) {
            return Result.failure(IllegalArgumentException("QR code does not contain a valid NYXIE 6-digit PIN"))
        }
        val exp = obj.optLong("exp", 0L)
        if (exp > 0L && (System.currentTimeMillis() / 1000L) > exp) {
            return Result.failure(IllegalArgumentException("Pairing QR code expired — click Refresh on your PC"))
        }

        val pcId = obj.optString("id", obj.optString("pc_id", ""))
        val pcName = obj.optString("name", obj.optString("pc_name", "Windows PC"))
        val lanIp = obj.optString("ip", obj.optString("lan_host", obj.optString("host", "")))
        val lanPort = obj.optInt("port", obj.optInt("lan_port", 8765))
        val tlsRaw = obj.opt("tls")
        val tls = when (tlsRaw) {
            is Boolean -> tlsRaw
            is Number -> tlsRaw.toInt() != 0
            else -> true
        }
        val fp = obj.optString("fp", obj.optString("cert_sha256", obj.optString("lan_cert_sha256", "")))
        val tsIp = obj.optString("ts", obj.optString("tailscale_ip", ""))
        val tsDns = obj.optString("tsd", obj.optString("tailscale_dns", ""))
        val cfUrl = obj.optString("cf", obj.optString("tunnel_url", ""))
        val nonce = obj.optString("n", obj.optString("nonce", ""))

        // Prefer LAN first when both exist, else Tailscale, else Cloudflare
        val initialHost = obj.optString("host", "").ifBlank { lanIp.ifBlank { tsDns.ifBlank { tsIp.ifBlank { cfUrl } } } }
        val initialPort = if (initialHost == cfUrl && cfUrl.isNotBlank()) 443 else lanPort

        Result.success(
            ParsedQrPairing(
                pcId = pcId,
                pcName = pcName,
                host = initialHost,
                port = initialPort,
                tls = tls,
                certSha256 = fp,
                pin = pin,
                nonce = nonce,
                exp = exp,
                lanHost = lanIp,
                lanPort = lanPort,
                lanTls = tls,
                tailscaleIp = tsIp,
                tailscaleDns = tsDns,
                cloudflareUrl = cfUrl,
            )
        )
    } catch (_: Exception) {
        Result.failure(IllegalArgumentException("Invalid QR code — scan the NYXIE PC Pairing QR"))
    }
}

@Composable
fun QrScannerScreen(
    theme: NyxieThemeSpec,
    onResult: (ParsedQrPairing) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var torchOn by remember { mutableStateOf(false) }
    var hasFlash by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    val detectedLock = remember { AtomicBoolean(false) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPerm = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPerm) {
            permLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                ProcessCameraProvider.getInstance(context).get().unbindAll()
            } catch (_: Exception) {
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (!hasCameraPerm) {
            Column(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Camera permission is required to scan the NYXIE PC QR code.", color = Color.White, fontSize = 14.sp)
                Button(onClick = { permLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text("Grant Camera Permission")
                }
                TextButton(onClick = onClose) { Text("Back", color = Color.White) }
            }
        } else {
            val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
            DisposableEffect(Unit) {
                onDispose { analysisExecutor.shutdown() }
            }

            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(boundCamera, previewViewRef) {
                        detectTapGestures { tap ->
                            val pv = previewViewRef ?: return@detectTapGestures
                            val cam = boundCamera ?: return@detectTapGestures
                            try {
                                val pt = pv.meteringPointFactory.createPoint(tap.x, tap.y)
                                cam.cameraControl.startFocusAndMetering(
                                    FocusMeteringAction.Builder(pt).build()
                                )
                            } catch (_: Exception) {
                            }
                        }
                    },
                factory = { ctx ->
                    val pv = PreviewView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }
                    previewViewRef = pv

                    val providerFuture = ProcessCameraProvider.getInstance(ctx)
                    providerFuture.addListener({
                        try {
                            val provider = providerFuture.get()
                            val rotation = pv.display?.rotation ?: Surface.ROTATION_0
                            val preview = Preview.Builder()
                                .setTargetRotation(rotation)
                                .build()
                                .also { it.surfaceProvider = pv.surfaceProvider }

                            val scanner = BarcodeScanning.getClient(
                                BarcodeScannerOptions.Builder()
                                    .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                                    .build()
                            )

                            val analysis = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .setTargetRotation(rotation)
                                .build()

                            analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                                @OptIn(ExperimentalGetImage::class)
                                val mediaImage = imageProxy.image
                                if (mediaImage == null || detectedLock.get()) {
                                    imageProxy.close()
                                    return@setAnalyzer
                                }
                                val input = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                                scanner.process(input)
                                    .addOnSuccessListener { barcodes ->
                                        val raw = barcodes.firstOrNull()?.rawValue
                                        if (!raw.isNullOrBlank() && detectedLock.compareAndSet(false, true)) {
                                            parseNyxieQrPayload(raw).fold(
                                                onSuccess = { parsed ->
                                                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                                    provider.unbindAll()
                                                    onResult(parsed)
                                                },
                                                onFailure = { err ->
                                                    scanError = err.message ?: "Invalid QR code"
                                                    detectedLock.set(false)
                                                },
                                            )
                                        }
                                    }
                                    .addOnCompleteListener {
                                        imageProxy.close()
                                    }
                            }

                            provider.unbindAll()
                            val cam = provider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                analysis,
                            )
                            boundCamera = cam
                            hasFlash = cam.cameraInfo.hasFlashUnit()
                        } catch (e: Exception) {
                            scanError = "Camera initialization failed: ${e.message}"
                        }
                    }, ContextCompat.getMainExecutor(ctx))

                    pv
                },
            )

            // Reticle overlay
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen),
            ) {
                val frameSize = (size.minDimension * 0.62f).coerceIn(220.dp.toPx(), 320.dp.toPx())
                val left = (size.width - frameSize) / 2f
                val top = (size.height - frameSize) / 2f
                drawRect(color = Color.Black.copy(alpha = 0.52f))
                drawRoundRect(
                    color = Color.Transparent,
                    topLeft = Offset(left, top),
                    size = Size(frameSize, frameSize),
                    cornerRadius = CornerRadius(20.dp.toPx(), 20.dp.toPx()),
                    blendMode = BlendMode.Clear,
                )
                drawRoundRect(
                    color = theme.secondary,
                    topLeft = Offset(left, top),
                    size = Size(frameSize, frameSize),
                    cornerRadius = CornerRadius(20.dp.toPx(), 20.dp.toPx()),
                    style = Stroke(width = 3.dp.toPx()),
                )
            }

            // Top controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .displayCutoutPadding()
                    .padding(16.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.Black.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                ) {
                    Text(
                        "Point camera at NYXIE PC QR",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (hasFlash) {
                        FilledIconButton(
                            onClick = {
                                torchOn = !torchOn
                                boundCamera?.cameraControl?.enableTorch(torchOn)
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.Black.copy(alpha = 0.65f)),
                        ) {
                            Icon(if (torchOn) Icons.Default.FlashOn else Icons.Default.FlashOff, "Flashlight", tint = Color.White)
                        }
                    }
                    FilledIconButton(
                        onClick = onClose,
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.Black.copy(alpha = 0.65f)),
                    ) {
                        Icon(Icons.Default.Close, "Close Scanner", tint = Color.White)
                    }
                }
            }

            scanError?.let { msg ->
                Surface(
                    color = Color(0xFF7F1D1D),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp),
                ) {
                    Text(msg, color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
                }
            }
        }
    }
}
