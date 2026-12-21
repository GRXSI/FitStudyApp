package com.fitstudy.app.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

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
        val bitmap = decodeBitmap(imageBytes) ?: return emptyList()
        return try {
            val inputImage = InputImage.fromBitmap(bitmap, 0)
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
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun scanBarcode(imageBytes: ByteArray): String? {
        val bitmap = decodeBitmap(imageBytes) ?: return null
        return try {
            scanBarcodes(InputImage.fromBitmap(bitmap, 0)).firstOrNull()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun recognizeText(imageBytes: ByteArray): String {
        val bitmap = decodeBitmap(imageBytes) ?: return ""
        return try {
            recognizeText(InputImage.fromBitmap(bitmap, 0))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            ""
        } finally {
            bitmap.recycle()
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

    private suspend fun decodeBitmap(imageBytes: ByteArray): Bitmap? = withContext(Dispatchers.IO) {
        if (imageBytes.isEmpty()) return@withContext null
        try {
            BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
        } catch (_: Throwable) {
            null
        }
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
    }
}
