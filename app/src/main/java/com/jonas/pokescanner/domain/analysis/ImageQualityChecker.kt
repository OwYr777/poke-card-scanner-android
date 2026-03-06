package io.owyr7.pokescanner.domain.analysis

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlin.math.max

data class ImageQualityReport(
    val sharpness: Double,
    val brightness: Double,
    val isBlurry: Boolean,
    val isTooDark: Boolean,
    val isOverExposed: Boolean
) {
    fun userHint(): String? {
        return when {
            isBlurry && isTooDark ->
                "Scan ist zu dunkel und unscharf. Mehr Licht und Handy ruhiger halten."

            isBlurry ->
                "Scan ist unscharf/verwackelt. Karte ruhig halten und erneut scannen."

            isTooDark ->
                "Scan ist zu dunkel. Bitte besseres Licht nutzen."

            isOverExposed ->
                "Scan ist ueberbelichtet. Blendung reduzieren und erneut scannen."

            else -> null
        }
    }
}

class ImageQualityChecker {
    fun evaluate(context: Context, imageUri: Uri): ImageQualityReport {
        val bitmap = decodeBitmap(context, imageUri) ?: return ImageQualityReport(
            sharpness = 0.0,
            brightness = 0.0,
            isBlurry = true,
            isTooDark = false,
            isOverExposed = false
        )

        return try {
            evaluateBitmap(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    private fun evaluateBitmap(bitmap: Bitmap): ImageQualityReport {
        var pixelCount = 0
        var luminanceSum = 0.0
        var laplaceSum = 0.0
        var laplaceSquaredSum = 0.0

        for (y in 1 until bitmap.height - 1 step 2) {
            for (x in 1 until bitmap.width - 1 step 2) {
                val center = luminance(bitmap.getPixel(x, y))
                val left = luminance(bitmap.getPixel(x - 1, y))
                val right = luminance(bitmap.getPixel(x + 1, y))
                val up = luminance(bitmap.getPixel(x, y - 1))
                val down = luminance(bitmap.getPixel(x, y + 1))

                val laplacian = (4 * center - left - right - up - down).toDouble()

                pixelCount++
                luminanceSum += center
                laplaceSum += laplacian
                laplaceSquaredSum += laplacian * laplacian
            }
        }

        if (pixelCount == 0) {
            return ImageQualityReport(
                sharpness = 0.0,
                brightness = 0.0,
                isBlurry = true,
                isTooDark = false,
                isOverExposed = false
            )
        }

        val brightness = luminanceSum / pixelCount
        val laplaceMean = laplaceSum / pixelCount
        val sharpnessVariance = max(0.0, (laplaceSquaredSum / pixelCount) - (laplaceMean * laplaceMean))

        val isTooDark = brightness < 42
        val isOverExposed = brightness > 218
        val isBlurry = sharpnessVariance < 110

        return ImageQualityReport(
            sharpness = sharpnessVariance,
            brightness = brightness,
            isBlurry = isBlurry,
            isTooDark = isTooDark,
            isOverExposed = isOverExposed
        )
    }

    private fun luminance(pixel: Int): Int {
        val red = (pixel shr 16) and 0xFF
        val green = (pixel shr 8) and 0xFF
        val blue = pixel and 0xFF
        return (0.299 * red + 0.587 * green + 0.114 * blue).toInt()
    }

    private fun decodeBitmap(context: Context, imageUri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(imageUri)?.use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
        } ?: return null

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val options = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(
                width = bounds.outWidth,
                height = bounds.outHeight,
                reqWidth = 720,
                reqHeight = 1000
            )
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


