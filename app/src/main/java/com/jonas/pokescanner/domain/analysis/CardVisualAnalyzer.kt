package io.owyr7.pokescanner.domain.analysis

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class CardVisualInsight(
    val holoScore: Int,
    val shinyScore: Int,
    val note: String
)

class CardVisualAnalyzer {
    fun analyze(context: Context, imageUri: Uri): CardVisualInsight {
        val bitmap = decodeBitmap(context, imageUri) ?: return CardVisualInsight(
            holoScore = 0,
            shinyScore = 0,
            note = "Kein Bild fuer visuelle Analyse."
        )

        return try {
            analyzeBitmap(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    private fun analyzeBitmap(bitmap: Bitmap): CardVisualInsight {
        val hsv = FloatArray(3)
        var total = 0
        var sparkleCount = 0
        var rainbowCount = 0
        var saturationSum = 0.0
        var saturationSquaredSum = 0.0

        for (y in 0 until bitmap.height step 3) {
            for (x in 0 until bitmap.width step 3) {
                Color.colorToHSV(bitmap.getPixel(x, y), hsv)
                val hue = hsv[0]
                val saturation = hsv[1].toDouble()
                val value = hsv[2].toDouble()

                total++
                saturationSum += saturation
                saturationSquaredSum += saturation * saturation

                if (value > 0.84 && saturation > 0.35) sparkleCount++
                if (hue in 20f..340f && saturation > 0.62 && value > 0.45) rainbowCount++
            }
        }

        if (total == 0) {
            return CardVisualInsight(
                holoScore = 0,
                shinyScore = 0,
                note = "Zu wenig Bilddaten fuer Analyse."
            )
        }

        val sparkleRatio = sparkleCount.toDouble() / total
        val rainbowRatio = rainbowCount.toDouble() / total
        val saturationMean = saturationSum / total
        val saturationStdDev = sqrt(
            max(0.0, (saturationSquaredSum / total) - (saturationMean * saturationMean))
        )

        val holoScore = ((sparkleRatio * 2200) + (saturationStdDev * 80)).roundToInt().coerceIn(0, 100)
        val shinyScore = ((rainbowRatio * 2600) + (saturationStdDev * 110)).roundToInt().coerceIn(0, 100)

        val note = when {
            shinyScore >= 82 -> "Starke Foil/Shiny-Signatur erkannt."
            holoScore >= 78 -> "Wahrscheinliche Holo-Lichtreflexe erkannt."
            else -> "Keine klare Foil-Signatur erkannt."
        }

        return CardVisualInsight(
            holoScore = holoScore,
            shinyScore = shinyScore,
            note = note
        )
    }

    private fun decodeBitmap(context: Context, imageUri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(imageUri)?.use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
        } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val sampleSize = calculateInSampleSize(
            width = bounds.outWidth,
            height = bounds.outHeight,
            reqWidth = 640,
            reqHeight = 880
        )

        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        return context.contentResolver.openInputStream(imageUri)?.use { input ->
            BitmapFactory.decodeStream(input, null, options)
        }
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
}

