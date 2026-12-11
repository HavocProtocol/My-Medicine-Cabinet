package com.example.boxscan

import com.example.boxscan.models.BoxScanField
import com.example.boxscan.models.CapturedSide
import com.example.boxscan.models.MedForm
import com.example.boxscan.models.OcrSideOutput
import com.example.boxscan.models.PackageSideType
import com.example.boxscan.ocr.OcrEngine
import com.example.boxscan.ocr.PhotoExtractionGrounder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PhotoExtractionGrounderTest {

    private val referenceDate = LocalDate.of(2026, 3, 15)

    @Test
    fun extractsOnlyFieldsPhysicallyPresentInVisibleLines() {
        val json = """
            {
              "visibleLines": [
                "Panadol Extra",
                "500 mg",
                "24 Tablets",
                "LOT A45B",
                "EXP 10/2027"
              ],
              "tradeName": "Panadol Extra",
              "scientificName": null,
              "strength": "500 mg",
              "dosageForm": "Tablets",
              "packQuantity": "24 Tablets",
              "manufacturer": null,
              "batchNumber": "A45B",
              "manufacturingDate": null,
              "expiryDate": "2027-10-31",
              "needsRefrigeration": null
            }
        """.trimIndent()

        val output = PhotoExtractionGrounder.parseAndGroundResponse(
            jsonText = json,
            sideType = PackageSideType.FRONT,
            sideIndex = 0,
            referenceDate = referenceDate
        )

        val side = CapturedSide("s1", PackageSideType.FRONT, "/tmp/uploaded_box.jpg")
        val result = BoxScanService(referenceDate = referenceDate)
            .processOcrOutputs(listOf(side), listOf(output))

        assertEquals("Panadol Extra", result.draft.tradeName)
        assertEquals("500 mg", result.draft.strength)
        assertEquals(MedForm.TABLET, result.draft.form)
        assertEquals("24 Tablets", result.draft.packQuantity)
        assertEquals("A45B", result.draft.batchNumber)
        assertEquals("10/2027", result.draft.expiryDate)

        // Fields absent from the uploaded photo MUST remain null
        assertNull(result.draft.scientificName)
        assertNull(result.draft.manufacturer)
        assertNull(result.draft.manufacturingDate)
        assertNull(result.draft.needsRefrigeration)
    }

    @Test
    fun stripsHallucinatedFieldsNotGroundedInVisibleLines() {
        // Vision JSON claims scientificName, manufacturer, expiryDate, batchNumber, needsRefrigeration
        // that do NOT appear anywhere in visibleLines.
        val jsonWithHallucinations = """
            {
              "visibleLines": [
                "Augmentin",
                "1 g"
              ],
              "tradeName": "Augmentin",
              "scientificName": "Amoxicillin / Clavulanic Acid",
              "strength": "1 g",
              "dosageForm": "Tablets",
              "packQuantity": "14 Tablets",
              "manufacturer": "GSK",
              "batchNumber": "FAKE99",
              "manufacturingDate": "2025-01-01",
              "expiryDate": "2029-12-31",
              "needsRefrigeration": true
            }
        """.trimIndent()

        val output = PhotoExtractionGrounder.parseAndGroundResponse(
            jsonText = jsonWithHallucinations,
            sideType = PackageSideType.FRONT,
            sideIndex = 0,
            referenceDate = referenceDate
        )

        val candidateFields = output.structuredCandidates.map { it.field }.toSet()
        assertTrue(BoxScanField.TRADE_NAME in candidateFields)
        assertTrue(BoxScanField.STRENGTH in candidateFields)

        // All ungrounded hallucinations MUST be stripped
        assertFalse(BoxScanField.SCIENTIFIC_NAME in candidateFields)
        assertFalse(BoxScanField.FORM in candidateFields)
        assertFalse(BoxScanField.PACK_QUANTITY in candidateFields)
        assertFalse(BoxScanField.MANUFACTURER in candidateFields)
        assertFalse(BoxScanField.BATCH_NUMBER in candidateFields)
        assertFalse(BoxScanField.MANUFACTURING_DATE in candidateFields)
        assertFalse(BoxScanField.EXPIRY_DATE in candidateFields)
        assertFalse(BoxScanField.NEEDS_REFRIGERATION in candidateFields)
    }

    @Test
    fun neverPromotesBarcodeOrMedicalAdviceFromPhotoJson() {
        val json = """
            {
              "visibleLines": [
                "6281000123456",
                "(01)06281000123456(17)280131",
                "Indications: Fever and mild pain",
                "Dosage: One tablet every 6 hours",
                "Warning: Keep out of reach of children"
              ],
              "tradeName": "6281000123456",
              "scientificName": null,
              "strength": null,
              "dosageForm": null,
              "packQuantity": null,
              "manufacturer": null,
              "batchNumber": null,
              "manufacturingDate": null,
              "expiryDate": null,
              "needsRefrigeration": null
            }
        """.trimIndent()

        val output = PhotoExtractionGrounder.parseAndGroundResponse(
            jsonText = json,
            sideType = PackageSideType.BACK,
            sideIndex = 0,
            referenceDate = referenceDate
        )

        val side = CapturedSide("s1", PackageSideType.BACK, "/tmp/uploaded_back.jpg")
        val result = BoxScanService(referenceDate = referenceDate)
            .processOcrOutputs(listOf(side), listOf(output))

        assertNull(result.draft.tradeName)
        assertNull(result.draft.barcode)
        assertNull(result.draft.indications)
        assertNull(result.draft.warnings)
        assertNull(result.draft.usageMode)
    }

    @Test
    fun boxScanServicePropagatesExtractionError() = runBlocking {
        val failingEngine = object : OcrEngine {
            override val engineName: String = "FailingTestEngine"
            override val supportsArabicScript: Boolean = true
            override fun prefersSingleColorPass(imagePath: String): Boolean = true

            override suspend fun recognizeSide(
                imagePath: String,
                sideType: PackageSideType,
                sideIndex: Int
            ): OcrSideOutput = OcrSideOutput(
                sideType = sideType,
                sideIndex = sideIndex,
                lines = emptyList(),
                fullText = "",
                errorMessage = "Firebase App Check token is invalid."
            )
        }

        val service = BoxScanService(ocrEngine = failingEngine, referenceDate = referenceDate)
        val result = service.processCapturedSides(
            listOf(CapturedSide("s1", PackageSideType.FRONT, "/tmp/photo.jpg"))
        )

        assertEquals("Firebase App Check token is invalid.", result.extractionError)
        assertNull(result.draft.tradeName)
    }
}
