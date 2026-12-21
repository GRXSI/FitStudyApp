package com.fitstudy.app.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import com.fitstudy.shared.domain.nutrition.EuNutritionLabelParser
import com.fitstudy.shared.domain.nutrition.ParsedNutritionPer100
import com.fitstudy.shared.ports.AiVisionPort
import com.fitstudy.shared.ports.RecognizedFoodCandidate
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private data class DecodedImage(
    val bitmap: Bitmap,
    val rotationDegrees: Int
)

class MlKitVisionAdapter(
    private val context: Context
) : AiVisionPort {

    override fun isAvailable(): Boolean = try {
        GoogleApiAvailability.getInstance()
            .isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
    } catch (_: Throwable) {
        false
    }

    override suspend fun recognizeFoods(imageBytes: ByteArray): List<RecognizedFoodCandidate> {
        val decoded = decodeBitmapWithRotation(imageBytes) ?: return emptyList()
        return try {
            val inputImage = InputImage.fromBitmap(decoded.bitmap, decoded.rotationDegrees)
            val candidates = mutableListOf<RecognizedFoodCandidate>()

            for (code in scanBarcodes(inputImage)) {
                candidates.add(
                    RecognizedFoodCandidate(
                        name = "barcode:$code",
                        estimatedGrams = null,
                        confidence = BARCODE_CONFIDENCE
                    )
                )
            }

            val rawText = recognizeText(inputImage)
            val parsed = EuNutritionLabelParser.parse(rawText)
            val hasNutritionValue = parsed.kcal != null ||
                parsed.proteinGrams != null ||
                parsed.carbsGrams != null ||
                parsed.fatGrams != null

            if (hasNutritionValue) {
                candidates.add(
                    RecognizedFoodCandidate(
                        name = formatParsedNutrition(parsed),
                        estimatedGrams = 100.0,
                        confidence = NUTRITION_OCR_CONFIDENCE
                    )
                )
            } else if (candidates.isEmpty() && rawText.isNotBlank()) {
                rawText.lineSequence()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .take(MAX_FALLBACK_TEXT_CANDIDATES)
                    .forEach { line ->
                        candidates.add(
                            RecognizedFoodCandidate(
                                name = line,
                                estimatedGrams = null,
                                confidence = TEXT_FALLBACK_CONFIDENCE
                            )
                        )
                    }
            }

            candidates
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
    }

    override suspend fun extractRawText(imageBytes: ByteArray): String? =
        recognizeText(imageBytes).takeIf { it.isNotBlank() }

    suspend fun scanBarcode(imageBytes: ByteArray): String? {
        val decoded = decodeBitmapWithRotation(imageBytes) ?: return null
        return try {
            scanBarcodes(InputImage.fromBitmap(decoded.bitmap, decoded.rotationDegrees)).firstOrNull()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun recognizeText(imageBytes: ByteArray): String {
        val decoded = decodeBitmapWithRotation(imageBytes) ?: return ""
        return try {
            recognizeText(InputImage.fromBitmap(decoded.bitmap, decoded.rotationDegrees))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            ""
        }
    }

    suspend fun parseNutritionLabel(imageBytes: ByteArray): ParsedNutritionPer100 =
        EuNutritionLabelParser.parse(recognizeText(imageBytes))

    private suspend fun scanBarcodes(inputImage: InputImage): List<String> {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A,
                Barcode.FORMAT_UPC_E,
                Barcode.FORMAT_CODE_128
            )
            .build()
        val scanner = BarcodeScanning.getClient(options)
        return try {
            scanner.process(inputImage).awaitResult()
                .mapNotNull { it.rawValue?.trim()?.takeIf(String::isNotEmpty) }
                .distinct()
        } finally {
            scanner.close()
        }
    }

    private suspend fun recognizeText(inputImage: InputImage): String {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            recognizer.process(inputImage).awaitResult().text
        } finally {
            recognizer.close()
        }
    }

    private suspend fun decodeBitmapWithRotation(imageBytes: ByteArray): DecodedImage? =
        withContext(Dispatchers.IO) {
            if (imageBytes.isEmpty()) return@withContext null
            try {
                val rotationDegrees = readExifRotationDegrees(imageBytes)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    return@withContext null
                }
                val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_DECODE_DIMENSION_PX)
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, decodeOpts)
                    ?: return@withContext null
                DecodedImage(bitmap = bitmap, rotationDegrees = rotationDegrees)
            } catch (_: Throwable) {
                null
            }
        }

    private fun readExifRotationDegrees(imageBytes: ByteArray): Int = try {
        val exif = ExifInterface(ByteArrayInputStream(imageBytes))
        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    } catch (_: Throwable) {
        0
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
        var sampleSize = 1
        val maxSide = maxOf(width, height)
        while (maxSide / (sampleSize * 2) >= maxDimension) {
            sampleSize *= 2
        }
        return sampleSize
    }

    private fun formatParsedNutrition(parsed: ParsedNutritionPer100): String =
        "nutrition:${parsed.kcal ?: "?"}kcal/P${parsed.proteinGrams ?: "?"}/C${parsed.carbsGrams ?: "?"}/F${parsed.fatGrams ?: "?"}"

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { result ->
            if (continuation.isActive) {
                continuation.resume(result)
            }
        }
        addOnFailureListener { exception ->
            if (continuation.isActive) {
                continuation.resumeWithException(exception)
            }
        }
        addOnCanceledListener {
            continuation.cancel()
        }
    }

    private companion object {
        const val BARCODE_CONFIDENCE = 0.95
        const val NUTRITION_OCR_CONFIDENCE = 0.75
        const val TEXT_FALLBACK_CONFIDENCE = 0.4
        const val MAX_FALLBACK_TEXT_CANDIDATES = 5
        const val MAX_DECODE_DIMENSION_PX = 2048
    }
}
