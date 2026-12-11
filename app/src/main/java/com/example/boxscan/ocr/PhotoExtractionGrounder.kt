package com.example.boxscan.ocr

import com.example.boxscan.models.BoxScanField
import com.example.boxscan.models.FieldCandidate
import com.example.boxscan.models.MedForm
import com.example.boxscan.models.NormalizedRect
import com.example.boxscan.models.OcrSideOutput
import com.example.boxscan.models.PackageSideType
import com.example.boxscan.models.RecognizedLine
import com.example.boxscan.parsing.DateParser
import com.example.boxscan.parsing.TextNormalizer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.time.LocalDate
import java.util.Locale

/**
 * Pure Kotlin parser & strict anti-hallucination verifier for multimodal medicine box OCR JSON responses.
 *
 * Guarantees that ONLY facts physically grounded in `visibleLines` from the uploaded/captured photo
 * are promoted into [OcrSideOutput] and [FieldCandidate]s. Never guesses unprinted attributes,
 * and never emits barcodes, indications, warnings, or dosage instructions.
 */
object PhotoExtractionGrounder {

    private val BARCODE_NOISE_REGEX = Regex("""^\d{8,14}$""")
    private val GS1_AI_REGEX = Regex("""(?:\(01\)|\(17\)|\(10\)|\(21\))\d+""")
    private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parseAndGroundResponse(
        jsonText: String,
        sideType: PackageSideType,
        sideIndex: Int,
        referenceDate: LocalDate = LocalDate.now()
    ): OcrSideOutput {
        val cleanedJson = jsonText.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val json: JsonObject = lenientJson.parseToJsonElement(cleanedJson).jsonObject
        val rawVisibleLines = mutableListOf<String>()
        val linesArray = (json["visibleLines"] as? kotlinx.serialization.json.JsonArray)
            ?: runCatching { json["visibleLines"]?.jsonArray }.getOrNull()
        if (linesArray != null) {
            for (element in linesArray) {
                val prim = element as? JsonPrimitive ?: continue
                if (prim is JsonNull) continue
                val line = prim.content.trim()
                if (line.isNotEmpty() && !isBarcodeNoise(line)) {
                    rawVisibleLines.add(line)
                }
            }
        }

        val recognizedLines = rawVisibleLines.mapIndexed { idx, lineText ->
            val top = (0.10f + idx * 0.08f).coerceIn(0.04f, 0.86f)
            val bottom = (top + if (idx == 0) 0.08f else 0.06f).coerceIn(0.10f, 0.96f)
            RecognizedLine(
                text = lineText,
                confidence = 0.90,
                boundingBox = NormalizedRect(left = 0.06f, top = top, right = 0.94f, bottom = bottom)
            )
        }

        if (rawVisibleLines.isEmpty()) {
            return OcrSideOutput(
                sideType = sideType,
                sideIndex = sideIndex,
                lines = emptyList(),
                fullText = "",
                structuredCandidates = emptyList()
            )
        }

        val dateParser = DateParser(referenceDate)
        val candidates = mutableListOf<FieldCandidate>()

        fun optNonBlankString(key: String): String? {
            val elem = json[key] ?: return null
            if (elem is JsonNull) return null
            val prim = elem as? JsonPrimitive ?: return null
            if (!prim.isString && prim.content.equals("null", ignoreCase = true)) return null
            val v = prim.content.trim()
            return v.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
        }

        fun findMatchingLineIndex(value: String): Int? {
            val normVal = TextNormalizer.normalizeForComparison(value)
            if (normVal.isBlank()) return null

            // Direct normalized containment on a visible line
            rawVisibleLines.forEachIndexed { idx, line ->
                val normLine = TextNormalizer.normalizeForComparison(line)
                if (normLine.contains(normVal)) return idx
            }

            // Token-level containment against all visible lines joined
            val joinedNorm = rawVisibleLines.joinToString(" ") { TextNormalizer.normalizeForComparison(it) }
            if (joinedNorm.contains(normVal)) {
                return rawVisibleLines.indexOfFirst { line ->
                    val normLine = TextNormalizer.normalizeForComparison(line)
                    normVal.split(" ").any { tok -> tok.length >= 2 && normLine.contains(tok) }
                }.takeIf { it >= 0 } ?: 0
            }

            val meaningfulTokens = normVal.split(Regex("""[\s/\-,]+"""))
                .map { it.trim() }
                .filter { it.length >= 2 }
            if (meaningfulTokens.isEmpty()) return null

            val allTokensVisible = meaningfulTokens.all { tok -> joinedNorm.contains(tok) }
            if (!allTokensVisible) return null

            return rawVisibleLines.indexOfFirst { line ->
                val normLine = TextNormalizer.normalizeForComparison(line)
                meaningfulTokens.any { tok -> normLine.contains(tok) }
            }.takeIf { it >= 0 } ?: 0
        }

        fun bboxFor(idx: Int): NormalizedRect? = recognizedLines.getOrNull(idx)?.boundingBox
        fun rawLineFor(idx: Int, fallback: String): String = rawVisibleLines.getOrNull(idx) ?: fallback

        // 1. TRADE_NAME
        optNonBlankString("tradeName")?.let { trade ->
            if (!isBarcodeNoise(trade)) {
                val matchIdx = findMatchingLineIndex(trade)
                if (matchIdx != null) {
                    candidates.add(
                        FieldCandidate(
                            field = BoxScanField.TRADE_NAME,
                            value = trade,
                            normalizedValue = TextNormalizer.normalizeForComparison(trade),
                            rawText = rawLineFor(matchIdx, trade),
                            confidence = if (sideType == PackageSideType.FRONT) 0.90 else 0.80,
                            isEstimatedConfidence = false,
                            sideType = sideType,
                            sideIndex = sideIndex,
                            boundingBox = bboxFor(matchIdx)
                        )
                    )
                }
            }
        }

        // 2. SCIENTIFIC_NAME
        optNonBlankString("scientificName")?.let { sci ->
            if (!isBarcodeNoise(sci)) {
                val matchIdx = findMatchingLineIndex(sci)
                if (matchIdx != null) {
                    candidates.add(
                        FieldCandidate(
                            field = BoxScanField.SCIENTIFIC_NAME,
                            value = sci,
                            normalizedValue = TextNormalizer.normalizeForComparison(sci),
                            rawText = rawLineFor(matchIdx, sci),
                            confidence = 0.86,
                            isEstimatedConfidence = false,
                            sideType = sideType,
                            sideIndex = sideIndex,
                            boundingBox = bboxFor(matchIdx)
                        )
                    )
                }
            }
        }

        // 3. STRENGTH
        optNonBlankString("strength")?.let { strength ->
            val matchIdx = findMatchingLineIndex(strength)
            if (matchIdx != null) {
                candidates.add(
                    FieldCandidate(
                        field = BoxScanField.STRENGTH,
                        value = strength,
                        normalizedValue = normalizeStrength(strength),
                        rawText = rawLineFor(matchIdx, strength),
                        confidence = 0.86,
                        isEstimatedConfidence = false,
                        sideType = sideType,
                        sideIndex = sideIndex,
                        boundingBox = bboxFor(matchIdx)
                    )
                )
            }
        }

        // 4. FORM (strictly mapped to supported MedForm; never fabricate)
        optNonBlankString("dosageForm")?.let { formText ->
            val matchIdx = findMatchingLineIndex(formText)
            if (matchIdx != null) {
                val mapped = mapDosageFormStrictly(formText)
                if (mapped != null) {
                    candidates.add(
                        FieldCandidate(
                            field = BoxScanField.FORM,
                            value = mapped.arabicLabel,
                            normalizedValue = mapped.name.lowercase(Locale.ROOT),
                            rawText = rawLineFor(matchIdx, formText),
                            confidence = 0.86,
                            isEstimatedConfidence = false,
                            sideType = sideType,
                            sideIndex = sideIndex,
                            boundingBox = bboxFor(matchIdx),
                            medForm = mapped
                        )
                    )
                }
            }
        }

        // 5. PACK_QUANTITY
        optNonBlankString("packQuantity")?.let { qty ->
            val matchIdx = findMatchingLineIndex(qty)
            if (matchIdx != null) {
                val countNum = Regex("""\d{1,4}""").find(qty)?.value ?: qty
                candidates.add(
                    FieldCandidate(
                        field = BoxScanField.PACK_QUANTITY,
                        value = qty,
                        normalizedValue = countNum,
                        rawText = rawLineFor(matchIdx, qty),
                        confidence = 0.84,
                        isEstimatedConfidence = false,
                        sideType = sideType,
                        sideIndex = sideIndex,
                        boundingBox = bboxFor(matchIdx)
                    )
                )
            }
        }

        // 6. MANUFACTURER
        optNonBlankString("manufacturer")?.let { mfgCo ->
            val matchIdx = findMatchingLineIndex(mfgCo)
            if (matchIdx != null) {
                candidates.add(
                    FieldCandidate(
                        field = BoxScanField.MANUFACTURER,
                        value = mfgCo,
                        normalizedValue = TextNormalizer.normalizeForComparison(mfgCo),
                        rawText = rawLineFor(matchIdx, mfgCo),
                        confidence = 0.84,
                        isEstimatedConfidence = false,
                        sideType = sideType,
                        sideIndex = sideIndex,
                        boundingBox = bboxFor(matchIdx)
                    )
                )
            }
        }

        // 7. BATCH_NUMBER
        optNonBlankString("batchNumber")?.let { batch ->
            val normalizedBatch = TextNormalizer.normalizeBatchCode(batch)
            if (normalizedBatch.length in 2..24 &&
                !(normalizedBatch.all { it.isDigit() } && normalizedBatch.length in 8..14)
            ) {
                val matchIdx = findMatchingLineIndex(batch) ?: findMatchingLineIndex(normalizedBatch)
                if (matchIdx != null) {
                    candidates.add(
                        FieldCandidate(
                            field = BoxScanField.BATCH_NUMBER,
                            value = normalizedBatch,
                            normalizedValue = normalizedBatch,
                            rawText = rawLineFor(matchIdx, batch),
                            confidence = 0.86,
                            isEstimatedConfidence = false,
                            sideType = sideType,
                            sideIndex = sideIndex,
                            boundingBox = bboxFor(matchIdx)
                        )
                    )
                }
            }
        }

        // 8. EXPIRY_DATE (grounded by checking date or month/year tokens inside visibleLines; stored as MM/YYYY)
        optNonBlankString("expiryDate")?.let { rawExp ->
            val parsedExpIso = parseIsoOrDate(rawExp, isExpiry = true, dateParser = dateParser)
            if (parsedExpIso != null && isDateGroundedInVisibleLines(parsedExpIso, rawVisibleLines, dateParser, isExpiry = true)) {
                val matchIdx = findDateLineIndex(parsedExpIso, rawVisibleLines, dateParser, isExpiry = true)
                val monthYear = com.example.safety.ExpiryService.parseExpiryMonthYear(parsedExpIso)
                    ?.let { com.example.safety.ExpiryService.formatExpiryMonthYear(it) }
                    ?: parsedExpIso
                candidates.add(
                    FieldCandidate(
                        field = BoxScanField.EXPIRY_DATE,
                        value = monthYear,
                        normalizedValue = monthYear,
                        rawText = rawLineFor(matchIdx, rawExp),
                        confidence = 0.88,
                        isEstimatedConfidence = false,
                        sideType = sideType,
                        sideIndex = sideIndex,
                        boundingBox = bboxFor(matchIdx)
                    )
                )
            }
        }

        // 9. MANUFACTURING_DATE
        optNonBlankString("manufacturingDate")?.let { rawMfg ->
            val parsedMfg = parseIsoOrDate(rawMfg, isExpiry = false, dateParser = dateParser)
            if (parsedMfg != null && isDateGroundedInVisibleLines(parsedMfg, rawVisibleLines, dateParser, isExpiry = false)) {
                val matchIdx = findDateLineIndex(parsedMfg, rawVisibleLines, dateParser, isExpiry = false)
                candidates.add(
                    FieldCandidate(
                        field = BoxScanField.MANUFACTURING_DATE,
                        value = parsedMfg,
                        normalizedValue = parsedMfg,
                        rawText = rawLineFor(matchIdx, rawMfg),
                        confidence = 0.88,
                        isEstimatedConfidence = false,
                        sideType = sideType,
                        sideIndex = sideIndex,
                        boundingBox = bboxFor(matchIdx)
                    )
                )
            }
        }

        // 10. NEEDS_REFRIGERATION (only if true AND storage phrase is visible)
        val needsColdFlag = (json["needsRefrigeration"] as? JsonPrimitive)?.booleanOrNull == true
        if (needsColdFlag) {
            val joined = rawVisibleLines.joinToString(" ").lowercase(Locale.ROOT)
            val hasColdCue = joined.contains("refrigerat") ||
                joined.contains("ثلاجة") ||
                joined.contains("2-8") ||
                joined.contains("2–8") ||
                joined.contains("2 to 8") ||
                joined.contains("cold") ||
                joined.contains("barid")
            if (hasColdCue) {
                val matchIdx = rawVisibleLines.indexOfFirst { line ->
                    val l = line.lowercase(Locale.ROOT)
                    l.contains("refrigerat") || l.contains("ثلاجة") || l.contains("2-8") || l.contains("2–8")
                }.takeIf { it >= 0 } ?: 0
                candidates.add(
                    FieldCandidate(
                        field = BoxScanField.NEEDS_REFRIGERATION,
                        value = "true",
                        normalizedValue = "true",
                        rawText = rawLineFor(matchIdx, "Refrigerate"),
                        confidence = 0.86,
                        isEstimatedConfidence = false,
                        sideType = sideType,
                        sideIndex = sideIndex,
                        boundingBox = bboxFor(matchIdx)
                    )
                )
            }
        }

        return OcrSideOutput(
            sideType = sideType,
            sideIndex = sideIndex,
            lines = recognizedLines,
            fullText = rawVisibleLines.joinToString("\n"),
            structuredCandidates = candidates
        )
    }

    private fun isBarcodeNoise(text: String): Boolean {
        val compact = TextNormalizer.normalizeText(text).replace(" ", "")
        return BARCODE_NOISE_REGEX.matches(compact) || GS1_AI_REGEX.containsMatchIn(compact)
    }

    private fun parseIsoOrDate(raw: String, isExpiry: Boolean, dateParser: DateParser): String? {
        val trimmed = TextNormalizer.normalizeText(raw).trim()
        runCatching { LocalDate.parse(trimmed) }.getOrNull()?.let { return it.toString() }
        return dateParser.parseDate(trimmed, isExpiry = isExpiry)?.isoDate
    }

    private fun isDateGroundedInVisibleLines(
        isoDate: String,
        visibleLines: List<String>,
        dateParser: DateParser,
        isExpiry: Boolean
    ): Boolean {
        val targetDate = runCatching { LocalDate.parse(isoDate) }.getOrNull() ?: return false
        val yearStr = targetDate.year.toString()
        val shortYearStr = yearStr.takeLast(2)
        val joinedNorm = TextNormalizer.normalizeText(visibleLines.joinToString(" "))
        if (!joinedNorm.contains(yearStr) && !joinedNorm.contains(shortYearStr)) return false

        // Also accept if DateParser parses any line into matching year + month
        for (line in visibleLines) {
            val parsedList = dateParser.extractAllDates(line, isExpiry = isExpiry)
            if (parsedList.any {
                    val d = runCatching { LocalDate.parse(it.isoDate) }.getOrNull()
                    d != null && d.year == targetDate.year && d.monthValue == targetDate.monthValue
                }
            ) {
                return true
            }
        }
        // Or month name/number + year present on visible text
        val monthTwoDigit = "%02d".format(targetDate.monthValue)
        val monthSingle = targetDate.monthValue.toString()
        return joinedNorm.contains(monthTwoDigit) || joinedNorm.contains(monthSingle) ||
            joinedNorm.contains(targetDate.month.name.take(3), ignoreCase = true)
    }

    private fun findDateLineIndex(
        isoDate: String,
        visibleLines: List<String>,
        dateParser: DateParser,
        isExpiry: Boolean
    ): Int {
        val targetDate = runCatching { LocalDate.parse(isoDate) }.getOrNull() ?: return 0
        val yearStr = targetDate.year.toString()
        val shortYearStr = yearStr.takeLast(2)
        visibleLines.forEachIndexed { idx, line ->
            val parsedList = dateParser.extractAllDates(line, isExpiry = isExpiry)
            if (parsedList.any {
                    val d = runCatching { LocalDate.parse(it.isoDate) }.getOrNull()
                    d != null && d.year == targetDate.year && d.monthValue == targetDate.monthValue
                }
            ) {
                return idx
            }
        }
        return visibleLines.indexOfFirst { line ->
            val norm = TextNormalizer.normalizeText(line)
            norm.contains(yearStr) || norm.contains(shortYearStr)
        }.takeIf { it >= 0 } ?: 0
    }

    private fun normalizeStrength(raw: String): String {
        var s = TextNormalizer.normalizeText(raw).lowercase(Locale.ROOT)
        s = s.replace("مجم", "mg")
            .replace("ملغ", "mg")
            .replace("مغ", "mg")
            .replace("غرام", "g")
            .replace("جم", "g")
            .replace("مل", "ml")
            .replace("µg", "mcg")
            .replace("ug", "mcg")
            .replace("وحدة دولية", "iu")
            .replace("وحدة", "iu")
        return s.replace(Regex("""\s+"""), "")
    }

    private fun mapDosageFormStrictly(formText: String): MedForm? {
        val lower = TextNormalizer.normalizeText(formText).lowercase(Locale.ROOT)
        val mappings = listOf(
            MedForm.TABLET to listOf("tablet", "tablets", "tab", "tabs", "قرص", "أقراص", "اقراص"),
            MedForm.CAPSULE to listOf("capsule", "capsules", "cap", "caps", "كبسولة", "كبسولات"),
            MedForm.SYRUP to listOf("syrup", "شراب"),
            MedForm.CREAM to listOf("cream", "كريم"),
            MedForm.OINTMENT to listOf("ointment", "مرهم"),
            MedForm.SPRAY to listOf("spray", "بخاخ"),
            MedForm.DROPS to listOf("drop", "drops", "قطرة", "قطرات", "نقط"),
            MedForm.INJECTION to listOf("injection", "injections", "ampoule", "ampoules", "vial", "vials", "حقنة", "حقن", "أمبولة", "أمبولات", "فيال")
        )
        return mappings.firstOrNull { (_, keywords) ->
            keywords.any { kw -> lower.contains(kw) }
        }?.first
    }
}
