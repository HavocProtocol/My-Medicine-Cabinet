package com.example.boxscan

import android.graphics.Bitmap
import android.graphics.Color
import com.example.boxscan.models.CapturedSide
import com.example.boxscan.models.NormalizedRect
import com.example.boxscan.models.OcrSideOutput
import com.example.boxscan.models.PackageSideType
import com.example.boxscan.models.RecognizedLine
import com.example.boxscan.ocr.OcrEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class BoxScanFallbackTest {

    private val referenceDate = LocalDate.of(2026, 3, 15)

    @Test
    fun boxScanServiceRecoversRotatedAndHighContrastStampsAndClearsTransientError() = runBlocking {
        val tempDir = Files.createTempDirectory("boxscan_fallback_test").toFile()
        try {
            val flapPhoto = File(tempDir, "box_flap.jpg")
            val bmp = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.WHITE)
            FileOutputStream(flapPhoto).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            bmp.recycle()

            val invokedPaths = mutableListOf<String>()
            val simulatedHybridEngine = object : OcrEngine {
                override val engineName: String = "SimulatedHybridMlKitEngine"
                override val supportsArabicScript: Boolean = true

                override suspend fun recognizeSide(
                    imagePath: String,
                    sideType: PackageSideType,
                    sideIndex: Int
                ): OcrSideOutput {
                    invokedPaths.add(File(imagePath).name)
                    return when {
                        imagePath.endsWith("_rot90.jpg") -> OcrSideOutput(
                            sideType = sideType,
                            sideIndex = sideIndex,
                            lines = listOf(
                                RecognizedLine(
                                    text = "LOT: ZX91B",
                                    confidence = 0.89,
                                    boundingBox = NormalizedRect(0.10f, 0.20f, 0.50f, 0.30f)
                                ),
                                RecognizedLine(
                                    text = "EXP: 10/2028",
                                    confidence = 0.92,
                                    boundingBox = NormalizedRect(0.10f, 0.40f, 0.50f, 0.50f)
                                )
                            ),
                            fullText = "LOT: ZX91B\nEXP: 10/2028"
                        )
                        imagePath.endsWith("box_flap.jpg") -> OcrSideOutput(
                            sideType = sideType,
                            sideIndex = sideIndex,
                            lines = emptyList(),
                            fullText = "",
                            errorMessage = "Firebase App Check token is invalid."
                        )
                        else -> OcrSideOutput(
                            sideType = sideType,
                            sideIndex = sideIndex,
                            lines = emptyList(),
                            fullText = ""
                        )
                    }
                }
            }

            val service = BoxScanService(
                ocrEngine = simulatedHybridEngine,
                referenceDate = referenceDate
            )
            val result = service.processCapturedSides(
                listOf(CapturedSide("s1", PackageSideType.FLAP, flapPhoto.absolutePath))
            )

            assertTrue(invokedPaths.any { it.endsWith("_prep_hc.jpg") })
            assertTrue(invokedPaths.any { it.endsWith("_rot90.jpg") })
            assertEquals("ZX91B", result.draft.batchNumber)
            assertEquals("10/2028", result.draft.expiryDate)
            // Once on-device local OCR passes recovered valid text, no blocking error is shown
            assertNull(result.extractionError)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
