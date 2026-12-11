package com.example.boxscan.ocr

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.boxscan.models.NormalizedRect
import com.example.boxscan.models.OcrSideOutput
import com.example.boxscan.models.PackageSideType
import com.example.boxscan.models.RecognizedLine
import com.google.android.gms.tasks.Task
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.time.LocalDate
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Modular OCR abstraction for medication box scanning.
 */
interface OcrEngine {
    val engineName: String
    val supportsArabicScript: Boolean

    fun prefersSingleColorPass(imagePath: String): Boolean = false

    suspend fun recognizeSide(
        imagePath: String,
        sideType: PackageSideType,
        sideIndex: Int
    ): OcrSideOutput
}

/**
 * Hybrid on-device + cloud multilingual OCR engine for medication package sides:
 * 1. If a synthetic `.ocr.txt` sidecar exists (offline sample presets / unit tests),
 *    returns those lines deterministically offline.
 * 2. Runs bundled Google ML Kit on-device Text Recognition (`com.google.mlkit:text-recognition`)
 *    on every real camera photo and preprocessed variant — 100% offline, fast (~100ms),
 *    with real bounding boxes and zero dependency on Firebase App Check or network.
 * 3. On primary camera photos (not preprocessed `_prep_*` / `_rot*` variants), also attempts
 *    Firebase AI Vision (`gemini-3.8-flash`) with strict [PhotoExtractionGrounder] verification
 *    to capture Arabic script and structured grounded fields when online/authenticated.
 *    If Vision AI is unavailable (offline, timeout, or USB-debugging App Check rejection),
 *    seamlessly uses on-device ML Kit results without blocking the scan.
 */
class LocalMultilingualOcrEngine(
    private val context: Context? = null,
    private val referenceDate: LocalDate = LocalDate.now()
) : OcrEngine {

    override val engineName: String = "HybridMlKitVisionOcr"
    override val supportsArabicScript: Boolean = true

    private val mlKitRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val boxExtractionSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "visibleLines" to Schema.array(
                    items = Schema.string(),
                    description = "All printed or stamped lines literally visible in this photo in reading order. Never guess unreadable words."
                ),
                "tradeName" to Schema.string(
                    description = "Brand/trade name ONLY if literally visible in this photo, else null.",
                    nullable = true
                ),
                "scientificName" to Schema.string(
                    description = "Active ingredient / scientific name ONLY if literally visible in this photo, else null.",
                    nullable = true
                ),
                "strength" to Schema.string(
                    description = "Strength/concentration (e.g. '500 mg', '250mg/5ml') ONLY if literally visible in this photo, else null.",
                    nullable = true
                ),
                "dosageForm" to Schema.string(
                    description = "Dosage form word printed in this photo (e.g. 'Tablets', 'Capsules', 'Syrup', 'Cream', 'Ointment', 'Spray', 'Drops', 'Injections', or Arabic equivalent) ONLY if literally visible, else null.",
                    nullable = true
                ),
                "packQuantity" to Schema.string(
                    description = "Pack count/volume (e.g. '24 Tablets', '100 ml') ONLY if literally visible in this photo, else null.",
                    nullable = true
                ),
                "manufacturer" to Schema.string(
                    description = "Manufacturer/company name ONLY if literally visible in this photo, else null.",
                    nullable = true
                ),
                "batchNumber" to Schema.string(
                    description = "LOT / Batch code ONLY if explicitly printed in this photo, else null.",
                    nullable = true
                ),
                "manufacturingDate" to Schema.string(
                    description = "Manufacturing date (MFG/PROD/تاريخ الإنتاج) ONLY if explicitly printed in this photo (prefer YYYY-MM-DD or MM/YYYY), else null.",
                    nullable = true
                ),
                "expiryDate" to Schema.string(
                    description = "Expiry date (EXP/تاريخ الانتهاء) ONLY if explicitly printed in this photo (format as MM/YYYY), else null.",
                    nullable = true
                ),
                "needsRefrigeration" to Schema.boolean(
                    description = "true ONLY if this photo explicitly prints store in refrigerator / 2-8°C / يحفظ في الثلاجة; false ONLY if it explicitly prints room temp below 25°C/30°C; null if storage temp is not printed.",
                    nullable = true
                )
            ),
            optionalProperties = listOf(
                "tradeName",
                "scientificName",
                "strength",
                "dosageForm",
                "packQuantity",
                "manufacturer",
                "batchNumber",
                "manufacturingDate",
                "expiryDate",
                "needsRefrigeration"
            )
        )
    }

    private val visionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = boxExtractionSchema
                temperature = 0.0f
            }
        )
    }

    override suspend fun recognizeSide(
        imagePath: String,
        sideType: PackageSideType,
        sideIndex: Int
    ): OcrSideOutput {
        val imageFile = File(imagePath)
        val sidecarText = resolveSidecarText(imageFile)

        if (!sidecarText.isNullOrBlank()) {
            val rawLines = sidecarText.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val recognizedLines = rawLines.mapIndexed { idx, lineText ->
                val top = (0.20f + idx * 0.11f).coerceIn(0.05f, 0.85f)
                val bottom = (top + if (idx == 0) 0.09f else 0.07f).coerceIn(0.10f, 0.95f)
                RecognizedLine(
                    text = lineText,
                    confidence = null,
                    boundingBox = NormalizedRect(
                        left = 0.05f,
                        top = top,
                        right = 0.92f,
                        bottom = bottom
                    )
                )
            }
            return OcrSideOutput(
                sideType = sideType,
                sideIndex = sideIndex,
                lines = recognizedLines,
                fullText = rawLines.joinToString("\n")
            )
        }

        if (!imageFile.exists()) {
            return OcrSideOutput(
                sideType = sideType,
                sideIndex = sideIndex,
                lines = emptyList(),
                fullText = "",
                errorMessage = "Image file is missing or unreadable."
            )
        }

        return extractFromRealPhoto(imageFile, sideType, sideIndex)
    }

    private suspend fun extractFromRealPhoto(
        imageFile: File,
        sideType: PackageSideType,
        sideIndex: Int
    ): OcrSideOutput = withContext(Dispatchers.IO) {
        val bitmap = ImagePreprocessor.decodeUprightBitmap(imageFile.absolutePath, maxEdge = 1600)
            ?: return@withContext OcrSideOutput(
                sideType = sideType,
                sideIndex = sideIndex,
                lines = emptyList(),
                fullText = "",
                errorMessage = "Could not decode image photo."
            )

        try {
            // 1. Always run fast on-device ML Kit OCR first (works offline and via USB debugging)
            val (mlKitOutput, mlKitError) = runMlKitOcr(bitmap, sideType, sideIndex)

            // Preprocessed grayscale / high-contrast / rotated variants only need fast local ML Kit
            if (isPreprocessedVariant(imageFile)) {
                return@withContext if (mlKitOutput.lines.isNotEmpty()) {
                    mlKitOutput
                } else {
                    mlKitOutput.copy(errorMessage = mlKitError)
                }
            }

            // 2. For primary camera capture, also attempt Firebase AI Vision for Arabic + structured extraction
            val (visionOutput, visionError) = tryExtractWithVisionAi(bitmap, sideType, sideIndex)

            if (visionOutput != null && visionOutput.lines.isNotEmpty()) {
                val existingNormalized = visionOutput.lines
                    .map { com.example.boxscan.parsing.TextNormalizer.normalizeForComparison(it.text) }
                    .toSet()
                val extraMlLines = mlKitOutput.lines.filter { line ->
                    val norm = com.example.boxscan.parsing.TextNormalizer.normalizeForComparison(line.text)
                    norm.isNotBlank() && existingNormalized.none { existing ->
                        existing == norm || existing.contains(norm)
                    }
                }
                val combinedLines = visionOutput.lines + extraMlLines
                return@withContext visionOutput.copy(
                    lines = combinedLines,
                    fullText = combinedLines.joinToString("\n") { it.text },
                    errorMessage = null
                )
            }

            if (mlKitOutput.lines.isNotEmpty()) {
                // On-device OCR succeeded; do not fail or block the user if cloud Vision/App Check failed
                return@withContext mlKitOutput.copy(errorMessage = null)
            }

            // Both ML Kit and Vision AI found nothing on this pass
            OcrSideOutput(
                sideType = sideType,
                sideIndex = sideIndex,
                lines = emptyList(),
                fullText = "",
                errorMessage = mlKitError ?: visionError
            )
        } finally {
            bitmap.recycle()
        }
    }

    private suspend fun runMlKitOcr(
        bitmap: Bitmap,
        sideType: PackageSideType,
        sideIndex: Int
    ): Pair<OcrSideOutput, String?> {
        return try {
            val inputImage = InputImage.fromBitmap(bitmap, 0)
            val visionText = mlKitRecognizer.process(inputImage).awaitResult()
            val width = bitmap.width.coerceAtLeast(1).toFloat()
            val height = bitmap.height.coerceAtLeast(1).toFloat()

            val lines = visionText.textBlocks.flatMap { block ->
                block.lines.mapNotNull { line ->
                    val cleaned = line.text.trim()
                    if (cleaned.isEmpty()) return@mapNotNull null
                    val box = line.boundingBox?.let { r ->
                        NormalizedRect(
                            left = (r.left / width).coerceIn(0f, 1f),
                            top = (r.top / height).coerceIn(0f, 1f),
                            right = (r.right / width).coerceIn(0f, 1f),
                            bottom = (r.bottom / height).coerceIn(0f, 1f)
                        )
                    }
                    val conf = line.confidence.toDouble().takeIf { it in 0.01..1.0 }
                    RecognizedLine(
                        text = cleaned,
                        confidence = conf,
                        boundingBox = box
                    )
                }
            }

            OcrSideOutput(
                sideType = sideType,
                sideIndex = sideIndex,
                lines = lines,
                fullText = lines.joinToString("\n") { it.text }
            ) to null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "On-device ML Kit text recognition failed", e)
            OcrSideOutput(
                sideType = sideType,
                sideIndex = sideIndex,
                lines = emptyList(),
                fullText = ""
            ) to (e.localizedMessage ?: "On-device OCR failed.")
        }
    }

    private suspend fun tryExtractWithVisionAi(
        bitmap: Bitmap,
        sideType: PackageSideType,
        sideIndex: Int
    ): Pair<OcrSideOutput?, String?> {
        val prompt = """
            You are performing strict optical text transcription and structured extraction on one medicine box photo (labeled side hint: ${sideType.englishLabel}).
            RULES (CRITICAL):
            1. Transcribe ONLY text that is physically visible and legible in this photo into visibleLines (Arabic, English, French, or German as printed).
            2. NEVER use outside medical knowledge to guess, infer, translate, or autocomplete any field that is not explicitly printed in this specific photo.
            3. If a field is not legible on this side of the box, you MUST return null for that field.
            4. NEVER include barcodes, GTIN/EAN numbers, medical uses/indications, dosage instructions, or clinical warnings in any structured field.
            5. Read text cleanly even if the box side is rotated or stamped/embossed (LOT, MFG, EXP).
        """.trimIndent()

        return try {
            val response = withTimeout(20_000L) {
                visionModel.generateContent(
                    content {
                        image(bitmap)
                        text(prompt)
                    }
                )
            }
            val jsonText = response.text?.trim()
            if (jsonText.isNullOrBlank()) {
                null to "Empty response returned from vision OCR service."
            } else {
                val grounded = PhotoExtractionGrounder.parseAndGroundResponse(
                    jsonText = jsonText,
                    sideType = sideType,
                    sideIndex = sideIndex,
                    referenceDate = referenceDate
                )
                grounded to null
            }
        } catch (e: TimeoutCancellationException) {
            Log.w(TAG, "Vision AI box OCR timed out; using on-device ML Kit output", e)
            null to "Photo analysis timed out."
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Vision AI box OCR unavailable (${e.localizedMessage}); using on-device ML Kit output")
            null to (e.localizedMessage ?: "Cloud vision analysis unavailable.")
        }
    }

    private fun isPreprocessedVariant(imageFile: File): Boolean {
        val name = imageFile.nameWithoutExtension
        return name.endsWith("_prep_std") ||
            name.endsWith("_prep_hc") ||
            name.endsWith("_rot90") ||
            name.endsWith("_rot180") ||
            name.endsWith("_rot270")
    }

    private fun resolveSidecarText(imageFile: File): String? {
        val directSidecar = ImagePreprocessor.getSidecarFile(imageFile)
        val baseName = imageFile.nameWithoutExtension
            .removeSuffix("_prep_std")
            .removeSuffix("_prep_hc")
            .removeSuffix("_rot90")
            .removeSuffix("_rot180")
            .removeSuffix("_rot270")
        val baseSidecar = imageFile.parentFile?.let { File(it, "$baseName.ocr.txt") }

        return when {
            directSidecar.exists() -> directSidecar.readText()
            baseSidecar != null && baseSidecar.exists() -> baseSidecar.readText()
            else -> null
        }
    }

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { e ->
            if (cont.isActive) cont.resumeWithException(e)
        }
        addOnCanceledListener {
            cont.cancel()
        }
    }

    private companion object {
        const val TAG = "BoxScanOcrEngine"
    }
}
