package io.owyr7.pokescanner.ui.screens

import android.Manifest
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.ImageNotSupported
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import io.owyr7.pokescanner.domain.model.CardInfo
import io.owyr7.pokescanner.ui.ScannerUiState
import java.io.File
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.max

@Composable
fun ScannerScreen(
    uiState: ScannerUiState,
    innerPadding: PaddingValues,
    onCapture: (List<Uri>) -> Unit,
    onDismissError: () -> Unit
) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Pokemon Card Scanner",
            style = MaterialTheme.typography.headlineSmall,
            color = Color(0xFFE5E7EB)
        )
        Text(
            text = "Scanne die Karte mit der Kamera, erkenne Sprache, Serie, Holo/Shiny und Preis.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFFCBD5E1)
        )

        if (hasCameraPermission) {
            CameraScannerCard(
                isScanning = uiState.isScanning,
                onCapture = onCapture
            )
        } else {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Kamerazugriff fehlt",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Aktiviere die Kamera-Berechtigung, damit Karten gescannt werden koennen.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                        Text("Berechtigung anfragen")
                    }
                }
            }
        }

        if (uiState.errorMessage != null) {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = uiState.errorMessage,
                        color = Color(0xFFFCA5A5),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    IconButton(onClick = onDismissError) {
                        Icon(Icons.Default.Close, contentDescription = "Fehler schliessen")
                    }
                }
            }
        }

        uiState.latestCard?.let { card ->
            ScannerResultCard(
                card = card,
                recognizedText = uiState.recognizedText
            )
        }
    }
}

@Composable
private fun CameraScannerCard(
    isScanning: Boolean,
    onCapture: (List<Uri>) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    val cameraProviderFuture = remember { ProcessCameraProvider.getInstance(context) }
    var imageCapture: ImageCapture? by remember { mutableStateOf(null) }
    var camera: Camera? by remember { mutableStateOf(null) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val listener = Runnable {
            val cameraProvider = cameraProviderFuture.get()
            val preview = Preview.Builder().build()
            preview.setSurfaceProvider(previewView.surfaceProvider)
            val imageCaptureUseCase = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .setJpegQuality(88)
                .build()
            imageCaptureUseCase.flashMode = ImageCapture.FLASH_MODE_AUTO

            try {
                cameraProvider.unbindAll()
                val boundCamera = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageCaptureUseCase
                )
                camera = boundCamera
                hasFlashUnit = boundCamera.cameraInfo.hasFlashUnit()
                if (!hasFlashUnit) {
                    torchEnabled = false
                } else {
                    boundCamera.cameraControl.enableTorch(torchEnabled)
                }
                imageCapture = imageCaptureUseCase
            } catch (_: Exception) {
            }
        }

        cameraProviderFuture.addListener(listener, mainExecutor)

        onDispose {
            runCatching { camera?.cameraControl?.enableTorch(false) }
            torchEnabled = false
            camera = null
            runCatching { cameraProviderFuture.get().unbindAll() }
        }
    }

    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black)
            ) {
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize()
                )

                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp),
                    color = Color(0xAA020617),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Cameraswitch,
                            contentDescription = null,
                            tint = Color(0xFFE2E8F0),
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(
                            text = "Live Scanner",
                            color = Color(0xFFE2E8F0),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
                if (hasFlashUnit) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp),
                        color = Color(0xAA020617),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        IconButton(
                            onClick = {
                                val next = !torchEnabled
                                torchEnabled = next
                                camera?.cameraControl?.enableTorch(next)
                            }
                        ) {
                            Icon(
                                imageVector = if (torchEnabled) {
                                    Icons.Default.FlashOn
                                } else {
                                    Icons.Default.FlashOff
                                },
                                contentDescription = "Blitz",
                                tint = Color(0xFFE2E8F0)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth(0.7f)
                        .aspectRatio(0.715f)
                        .border(
                            width = 2.dp,
                            color = Color(0x99E2E8F0),
                            shape = RoundedCornerShape(14.dp)
                        )
                )

                if (isScanning) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0xB3000000), Color(0x66000000))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = Color.White)
                    }
                }
            }

            Button(
                onClick = {
                    val capture = imageCapture ?: return@Button
                    isCapturing = true
                    captureFrameBatch(
                        context = context,
                        imageCapture = capture,
                        shotsRemaining = 4,
                        captured = mutableListOf()
                    ) { bestFrames ->
                        isCapturing = false
                        if (bestFrames.isEmpty()) {
                            Toast.makeText(
                                context,
                                "Kein gueltiges Bild aufgenommen. Bitte erneut scannen.",
                                Toast.LENGTH_SHORT
                            ).show()
                            return@captureFrameBatch
                        }

                        val bestFrame = bestFrames.first()
                        val isLikelyBlurry = bestFrame.sharpness < 80
                        val isLikelyDark = bestFrame.brightness < 38
                        if (isLikelyBlurry || isLikelyDark) {
                            val hint = if (isLikelyDark && hasFlashUnit && !torchEnabled) {
                                "Bild dunkel. Tipp: Blitz oben rechts aktivieren."
                            } else {
                                "Bild nicht perfekt, ich pruefe mehrere Frames gegen das Internet."
                            }
                            Toast.makeText(
                                context,
                                hint,
                                Toast.LENGTH_SHORT
                            ).show()
                        }

                        onCapture(bestFrames.map { Uri.fromFile(it.file) })
                    }
                },
                enabled = !isScanning && !isCapturing && imageCapture != null,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(vertical = 12.dp)
            ) {
                Icon(Icons.Default.DocumentScanner, contentDescription = null)
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    when {
                        isScanning -> "Analysiere..."
                        isCapturing -> "Schnellscan..."
                        else -> "Karte Scannen"
                    }
                )
            }
        }
    }
}

@Composable
private fun ScannerResultCard(
    card: CardInfo,
    recognizedText: String
) {
    val eurFormat = remember {
        NumberFormat.getCurrencyInstance(Locale.GERMANY)
    }
    val usdFormat = remember {
        NumberFormat.getCurrencyInstance(Locale.US)
    }

    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val onlineImage = resolveCardPreviewUrl(
                    rawUrl = card.imageSmall ?: card.imageLarge,
                    apiId = card.apiId,
                    languageGuess = card.languageGuess,
                    preferHigh = false
                )
                if (onlineImage != null) {
                    AsyncImage(
                        model = onlineImage,
                        contentDescription = card.name,
                        modifier = Modifier
                            .size(110.dp, 150.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(110.dp, 150.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF1F2937)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.ImageNotSupported,
                                contentDescription = null,
                                tint = Color(0xFF94A3B8)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = "Kein Online-Bild",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF94A3B8)
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = card.name,
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "Set: ${card.setName ?: "Unbekannt"}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Serie: ${card.series ?: "Unbekannt"}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Block: ${card.eraBlock ?: "Unbekannt"} | Jahr: ${card.releaseYear ?: "-"}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Nummer: ${card.number ?: "-"} | KP: ${card.hitPoints ?: "-"} | Sprache: ${card.languageGuess}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Typ: ${formatCardType(card.supertype, card.evolutionStage, card.specialClass)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Rarity: ${card.rarity ?: "-"}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Holo: ${yesNo(card.isHolo)} | Shiny: ${yesNo(card.isShiny)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "AI Foil-Score: Holo ${card.aiHoloScore}% | Shiny ${card.aiShinyScore}%",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            val eurLabel = card.marketPriceEur?.let(eurFormat::format) ?: "-"
            val usdLabel = card.marketPriceUsd?.let(usdFormat::format) ?: "-"
            val aiLabel = card.aiPriceEstimateEur?.let(eurFormat::format) ?: "-"

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF111827)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Preisquelle: ${card.priceSource ?: "-"}",
                        color = Color(0xFFE2E8F0),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = "Live EUR: $eurLabel",
                        color = Color(0xFFBFDBFE),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Live USD: $usdLabel",
                        color = Color(0xFFBFDBFE),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "KI-Schaetzung EUR: $aiLabel (${card.aiConfidence}% Confidence)",
                        color = Color(0xFFFDE68A),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            Text(
                text = "Match: ${card.matchReason}",
                style = MaterialTheme.typography.labelLarge
            )
            Text(
                text = "Vision: ${card.visualNote}",
                style = MaterialTheme.typography.bodySmall
            )

            if (recognizedText.isNotBlank()) {
                Text(
                    text = "OCR-Extrakt: ${recognizedText.take(220)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF94A3B8)
                )
            }
        }
    }
}

private fun yesNo(value: Boolean): String = if (value) "Ja" else "Nein"

private fun formatCardType(
    supertype: String?,
    evolutionStage: String?,
    specialClass: String?
): String {
    val parts = listOfNotNull(supertype?.takeIf { it.isNotBlank() }, evolutionStage, specialClass)
    return if (parts.isEmpty()) "Unbekannt" else parts.joinToString(" | ")
}

private fun resolveCardPreviewUrl(
    rawUrl: String?,
    apiId: String?,
    languageGuess: String?,
    preferHigh: Boolean
): String? {
    val cleaned = rawUrl?.trim().orEmpty()
    if (cleaned.isNotBlank()) {
        if (cleaned.endsWith(".webp", ignoreCase = true)) {
            return cleaned.replace(Regex("(?i)\\.webp$"), ".png")
        }
        if (cleaned.endsWith(".png", ignoreCase = true) ||
            cleaned.endsWith(".jpg", ignoreCase = true) ||
            cleaned.endsWith(".jpeg", ignoreCase = true) ||
            cleaned.endsWith(".webp", ignoreCase = true)
        ) {
            return cleaned
        }

        val normalized = cleaned.trimEnd('/')
        val suffix = if (preferHigh) "high.png" else "low.png"
        return "$normalized/$suffix"
    }

    val id = apiId?.trim().orEmpty()
    if (!id.contains("-")) return null

    val setId = id.substringBeforeLast("-").trim()
    val localId = id.substringAfterLast("-").trim()
    if (setId.isBlank() || localId.isBlank()) return null

    val series = setId.takeWhile { it.isLetter() }
    if (series.isBlank()) return null

    val languageCode = when (languageGuess.orEmpty().lowercase()) {
        "deutsch" -> "de"
        "englisch", "lateinisch" -> "en"
        "franzoesisch" -> "fr"
        "spanisch" -> "es"
        "italienisch" -> "it"
        "portugiesisch" -> "pt"
        "japanisch" -> "ja"
        "koreanisch" -> "ko"
        else -> "en"
    }

    val suffix = if (preferHigh) "high.png" else "low.png"
    return "https://assets.tcgdex.net/$languageCode/$series/$setId/$localId/$suffix"
}

private data class FrameEvaluation(
    val file: File,
    val sharpness: Double,
    val brightness: Double
) {
    val score: Double get() = sharpness + (brightness * 0.35)
}

private fun captureFrameBatch(
    context: android.content.Context,
    imageCapture: ImageCapture,
    shotsRemaining: Int,
    captured: MutableList<FrameEvaluation>,
    onComplete: (List<FrameEvaluation>) -> Unit
) {
    if (shotsRemaining <= 0) {
        val sorted = captured.sortedByDescending { it.score }
        val keep = sorted.take(2)
        val keepPaths = keep.map { it.file.absolutePath }.toSet()
        captured
            .filter { it.file.absolutePath !in keepPaths }
            .forEach { it.file.delete() }
        onComplete(keep)
        return
    }

    val imageFile = File(
        context.cacheDir,
        "scan_${System.currentTimeMillis()}_${shotsRemaining}.jpg"
    )
    val output = ImageCapture.OutputFileOptions.Builder(imageFile).build()

    imageCapture.takePicture(
        output,
        ContextCompat.getMainExecutor(context),
        object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                evaluateFrame(imageFile)?.let { captured += it } ?: imageFile.delete()
                Handler(Looper.getMainLooper()).postDelayed(
                    {
                        captureFrameBatch(
                            context = context,
                            imageCapture = imageCapture,
                            shotsRemaining = shotsRemaining - 1,
                            captured = captured,
                            onComplete = onComplete
                        )
                    },
                    10L
                )
            }

            override fun onError(exception: ImageCaptureException) {
                imageFile.delete()
                Handler(Looper.getMainLooper()).postDelayed(
                    {
                        captureFrameBatch(
                            context = context,
                            imageCapture = imageCapture,
                            shotsRemaining = shotsRemaining - 1,
                            captured = captured,
                            onComplete = onComplete
                        )
                    },
                    10L
                )
            }
        }
    )
}

private fun evaluateFrame(file: File): FrameEvaluation? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val options = BitmapFactory.Options().apply {
        inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, 640, 900)
        inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
    }

    val bitmap = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null
    return try {
        var pixels = 0
        var brightnessSum = 0.0
        var laplaceSum = 0.0
        var laplaceSquaredSum = 0.0

        for (y in 1 until bitmap.height - 1 step 2) {
            for (x in 1 until bitmap.width - 1 step 2) {
                val center = luma(bitmap.getPixel(x, y))
                val left = luma(bitmap.getPixel(x - 1, y))
                val right = luma(bitmap.getPixel(x + 1, y))
                val up = luma(bitmap.getPixel(x, y - 1))
                val down = luma(bitmap.getPixel(x, y + 1))
                val lap = (4 * center - left - right - up - down).toDouble()

                pixels++
                brightnessSum += center
                laplaceSum += lap
                laplaceSquaredSum += lap * lap
            }
        }

        if (pixels == 0) return null

        val brightness = brightnessSum / pixels
        val lapMean = laplaceSum / pixels
        val sharpness = max(0.0, (laplaceSquaredSum / pixels) - (lapMean * lapMean))

        FrameEvaluation(
            file = file,
            sharpness = sharpness,
            brightness = brightness
        )
    } finally {
        bitmap.recycle()
    }
}

private fun luma(pixel: Int): Int {
    val red = (pixel shr 16) and 0xFF
    val green = (pixel shr 8) and 0xFF
    val blue = pixel and 0xFF
    return (0.299 * red + 0.587 * green + 0.114 * blue).toInt()
}

private fun calculateInSampleSize(
    width: Int,
    height: Int,
    reqWidth: Int,
    reqHeight: Int
): Int {
    var sampleSize = 1
    var halfWidth = width / 2
    var halfHeight = height / 2

    while ((halfWidth / sampleSize) >= reqWidth && (halfHeight / sampleSize) >= reqHeight) {
        sampleSize *= 2
    }

    return sampleSize.coerceAtLeast(1)
}

