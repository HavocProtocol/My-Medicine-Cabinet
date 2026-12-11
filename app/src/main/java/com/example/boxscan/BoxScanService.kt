package com.example.boxscan

import android.content.Context
import com.example.boxscan.merge.MultiSideMerger
import com.example.boxscan.models.BoxScanResult
import com.example.boxscan.models.CapturedSide
import com.example.boxscan.models.FieldCandidate
import com.example.boxscan.models.OcrSideOutput
import com.example.boxscan.models.PackageSideType
import com.example.boxscan.ocr.ImagePreprocessor
import com.example.boxscan.ocr.LocalMultilingualOcrEngine
import com.example.boxscan.ocr.OcrEngine
import com.example.boxscan.parsing.FieldExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/**
 * Orchestrates the multi-side medicine box scan pipeline:
 * 1. Runs primary OCR pass on each captured package side (hybrid on-device ML Kit + Vision AI).
 * 2. When primary extraction relies on local OCR without structured cloud output (or text is sparse
 *    on stamps/flaps), automatically runs high-contrast stamp enhancement and 90°/180°/270°
 *    rotation retries so rotated or embossed LOT / MFG / EXP stamps are still captured.
 * 3. Merges candidates across sides via [MultiSideMerger] without fabricating missing data.
 */
class BoxScanService(
    private val context: Context? = null,
    private val ocrEngine: OcrEngine = LocalMultilingualOcrEngine(context),
    private val referenceDate: LocalDate = LocalDate.now()
) {
    private val fieldExtractor = FieldExtractor(referenceDate)
    private val multiSideMerger = MultiSideMerger(referenceDate)

    /**
     * Processes 1..6 captured package sides sequentially and returns a [BoxScanResult].
     *
     * @param sides List of captured package sides (1 to 6)
     * @param onProgress Callback invoked with `(currentSide1Based, totalSides)` as each side is processed
     */
    suspend fun processCapturedSides(
        sides: List<CapturedSide>,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): BoxScanResult = withContext(Dispatchers.Default) {
        val boundedSides = sides.take(6)
        val total = boundedSides.size
        val sideOutputs = mutableListOf<OcrSideOutput>()
        val allCandidates = mutableListOf<FieldCandidate>()
        val tempFilesToCleanup = mutableListOf<File>()
        val extractionErrors = mutableListOf<String>()

        val cacheDir = context?.cacheDir ?: File(System.getProperty("java.io.tmpdir") ?: ".")

        try {
            for ((idx, side) in boundedSides.withIndex()) {
                onProgress(idx + 1, total)
                val sideIndex = idx

                // 1. Primary pass on original upright image
                var sideOutput = ocrEngine.recognizeSide(
                    imagePath = side.imagePath,
                    sideType = side.sideType,
                    sideIndex = sideIndex
                )

                val hasSidecar = ImagePreprocessor.getSidecarFile(File(side.imagePath)).exists()
                val needsLocalFallbacks = !ocrEngine.prefersSingleColorPass(side.imagePath) &&
                    !hasSidecar &&
                    sideOutput.structuredCandidates.isEmpty() &&
                    (side.sideType == PackageSideType.FLAP ||
                        side.sideType == PackageSideType.SIDE_1 ||
                        side.sideType == PackageSideType.SIDE_2 ||
                        sideOutput.fullText.trim().length < 15)

                if (needsLocalFallbacks) {
                    val prep = ImagePreprocessor.preprocessImage(side.imagePath, cacheDir)
                    if (prep != null) {
                        tempFilesToCleanup.add(prep.standardFile)
                        tempFilesToCleanup.add(prep.highContrastFile)

                        // Standard grayscale pass if primary produced little or no text
                        if (sideOutput.fullText.trim().length < 15) {
                            val stdOutput = ocrEngine.recognizeSide(
                                imagePath = prep.standardFile.absolutePath,
                                sideType = side.sideType,
                                sideIndex = sideIndex
                            )
                            sideOutput = combineSideOutputs(sideOutput, stdOutput)
                        }

                        // High-contrast pass for faint or dot-matrix embossed EXP / LOT stamps
                        val hcOutput = ocrEngine.recognizeSide(
                            imagePath = prep.highContrastFile.absolutePath,
                            sideType = side.sideType,
                            sideIndex = sideIndex
                        )
                        sideOutput = combineSideOutputs(sideOutput, hcOutput)

                        // Rotation retry (90°, 180°, 270°) if text is still sparse
                        if (sideOutput.fullText.trim().length < 10) {
                            for (deg in listOf(90, 180, 270)) {
                                val rotFile = File(cacheDir, "${prep.standardFile.nameWithoutExtension}_rot$deg.jpg")
                                tempFilesToCleanup.add(rotFile)
                                if (ImagePreprocessor.createRotatedVariant(prep.standardFile, deg, rotFile)) {
                                    val rotOutput = ocrEngine.recognizeSide(
                                        imagePath = rotFile.absolutePath,
                                        sideType = side.sideType,
                                        sideIndex = sideIndex
                                    )
                                    if (rotOutput.fullText.trim().length > sideOutput.fullText.trim().length) {
                                        val mappedLines = rotOutput.lines.map { line ->
                                            line.copy(
                                                boundingBox = line.boundingBox?.let {
                                                    ImagePreprocessor.mapBoundingBoxFromRotatedFrame(it, deg)
                                                }
                                            )
                                        }
                                        sideOutput = combineSideOutputs(
                                            sideOutput,
                                            rotOutput.copy(lines = mappedLines)
                                        )
                                    }
                                }
                            }
                        }

                        // If local retries recovered readable text, clear any earlier transient error
                        if (sideOutput.lines.isNotEmpty() && sideOutput.errorMessage != null) {
                            sideOutput = sideOutput.copy(errorMessage = null)
                        }
                    }
                }

                // Only record an extraction error if this side still produced zero lines
                if (sideOutput.lines.isEmpty()) {
                    sideOutput.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                        extractionErrors.add(err)
                    }
                }

                sideOutputs.add(sideOutput)
                val ruleCandidates = fieldExtractor.extractFromSide(sideOutput)
                val mergedSideCandidates = combineSideCandidates(
                    structured = sideOutput.structuredCandidates,
                    ruleBased = ruleCandidates
                )
                allCandidates.addAll(mergedSideCandidates)
            }
        } finally {
            for (tempFile in tempFilesToCleanup) {
                runCatching { if (tempFile.exists()) tempFile.delete() }
            }
        }

        val result = multiSideMerger.merge(
            capturedSides = boundedSides,
            sideOutputs = sideOutputs,
            rawCandidates = allCandidates
        )
        result.copy(
            extractionError = extractionErrors.distinct().takeIf { it.isNotEmpty() }?.joinToString("\n")
        )
    }

    /**
     * Processes pre-extracted [OcrSideOutput]s directly (used in unit tests or when re-evaluating).
     */
    fun processOcrOutputs(
        capturedSides: List<CapturedSide>,
        sideOutputs: List<OcrSideOutput>
    ): BoxScanResult {
        val allCandidates = sideOutputs.flatMap { sideOut ->
            combineSideCandidates(
                structured = sideOut.structuredCandidates,
                ruleBased = fieldExtractor.extractFromSide(sideOut)
            )
        }
        return multiSideMerger.merge(
            capturedSides = capturedSides,
            sideOutputs = sideOutputs,
            rawCandidates = allCandidates
        )
    }

    /**
     * Combines structured grounded candidates with rule-based [FieldExtractor] candidates
     * on the same side, avoiding double-counting identical normalized values within the same side
     * while letting the stronger grounded candidate represent that side cleanly.
     */
    private fun combineSideCandidates(
        structured: List<FieldCandidate>,
        ruleBased: List<FieldCandidate>
    ): List<FieldCandidate> {
        if (structured.isEmpty()) return ruleBased
        if (ruleBased.isEmpty()) return structured

        val combined = LinkedHashMap<Pair<com.example.boxscan.models.BoxScanField, String>, FieldCandidate>()
        for (cand in structured + ruleBased) {
            val key = cand.field to cand.normalizedValue
            val existing = combined[key]
            if (existing == null || cand.confidence > existing.confidence) {
                combined[key] = cand
            }
        }
        return combined.values.toList()
    }

    private fun combineSideOutputs(primary: OcrSideOutput, secondary: OcrSideOutput): OcrSideOutput {
        val existingTexts = primary.lines.map { it.text.trim() }.toSet()
        val additionalLines = secondary.lines.filter { it.text.trim().isNotEmpty() && it.text.trim() !in existingTexts }
        val mergedCandidates = combineSideCandidates(primary.structuredCandidates, secondary.structuredCandidates)
        val mergedLines = if (additionalLines.isEmpty()) primary.lines else primary.lines + additionalLines
        return primary.copy(
            lines = mergedLines,
            fullText = mergedLines.joinToString("\n") { it.text },
            structuredCandidates = mergedCandidates,
            errorMessage = if (mergedLines.isNotEmpty()) null else (primary.errorMessage ?: secondary.errorMessage)
        )
    }

    companion object {
        /**
         * Deletes a single captured side image and its companion OCR sidecar file if present.
         */
        fun deleteSideFile(side: CapturedSide) {
            runCatching {
                val file = File(side.imagePath)
                val sidecar = ImagePreprocessor.getSidecarFile(file)
                if (sidecar.exists()) sidecar.delete()
                if (file.exists()) file.delete()
            }
        }

        /**
         * Deletes all temporary captured side images and sidecar files for a scan session.
         */
        fun cleanupSessionFiles(sides: List<CapturedSide>) {
            sides.forEach { deleteSideFile(it) }
        }
    }
}
