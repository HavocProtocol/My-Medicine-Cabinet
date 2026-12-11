package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.room.Room
import com.example.data.AppDatabase
import com.example.services.BugReportAttachmentProcessor
import com.example.services.BugReportCategory
import com.example.services.BugReportConfig
import com.example.services.BugReportDeliveryResponse
import com.example.services.BugReportScreenshotAttachment
import com.example.services.BugReportService
import com.example.services.BugReportSubmissionRequest
import com.example.services.BugReportTransport
import com.example.services.BugReportWebhookResult
import com.example.services.DiagnosticCollector
import com.example.services.DiagnosticLogManager
import com.example.services.DiagnosticSanitizer
import com.example.services.InboundUpdateResult
import com.example.services.InvalidAttachmentException
import com.example.services.OversizedAttachmentException
import com.example.services.PremiumEntitlementManager
import com.example.services.SupportChatService
import com.example.services.TelegramSupportConfig
import com.example.ui.screens.BugReportScreen
import com.example.ui.screens.HelpCenterScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File

class FakeBugReportTransport : BugReportTransport {
    data class SentHtmlCall(val botToken: String, val chatId: Long, val htmlText: String)
    data class SentPhotoCall(
        val botToken: String,
        val chatId: Long,
        val attachment: BugReportScreenshotAttachment,
        val captionHtml: String
    )

    val sentHtmlCalls = mutableListOf<SentHtmlCall>()
    val sentPhotoCalls = mutableListOf<SentPhotoCall>()

    var shouldFailHtmlSend: Boolean = false
    var shouldFailPhotoSend: Boolean = false
    private var nextMsgId = 9001L

    override suspend fun sendHtmlMessage(
        botToken: String,
        chatId: Long,
        htmlText: String
    ): BugReportDeliveryResponse {
        if (shouldFailHtmlSend) {
            return BugReportDeliveryResponse(ok = false, errorDescription = "Simulated Telegram API 503 Unavailable")
        }
        sentHtmlCalls.add(SentHtmlCall(botToken, chatId, htmlText))
        return BugReportDeliveryResponse(ok = true, messageId = nextMsgId++)
    }

    override suspend fun sendPhotoAttachment(
        botToken: String,
        chatId: Long,
        attachment: BugReportScreenshotAttachment,
        captionHtml: String
    ): BugReportDeliveryResponse {
        if (shouldFailPhotoSend) {
            return BugReportDeliveryResponse(ok = false, errorDescription = "Simulated Photo Upload Failure")
        }
        sentPhotoCalls.add(SentPhotoCall(botToken, chatId, attachment, captionHtml))
        return BugReportDeliveryResponse(ok = true, messageId = nextMsgId++)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BugReportSystemTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var fakeTransport: FakeBugReportTransport
    private lateinit var bugReportConfig: BugReportConfig
    private lateinit var bugReportService: BugReportService

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        DiagnosticLogManager.clearLogs(context)
        DiagnosticLogManager.maxRetentionEntries = DiagnosticLogManager.DEFAULT_MAX_ENTRIES
        DiagnosticLogManager.currentScreenRoute = "medicine_list"

        fakeTransport = FakeBugReportTransport()
        bugReportConfig = BugReportConfig(
            botToken = "8888888888:AAFakeDedicatedBugBotToken_XYZ987654",
            chatId = -1007776665554L,
            webhookSecret = "shared_webhook_secret_token_999",
            customerSupportBotToken = "1111111111:AACustomerSupportBotToken_ABC123456",
            customerSupportChatId = -1001112223334L
        )
        bugReportService = BugReportService(
            transport = fakeTransport,
            configProvider = { bugReportConfig }
        )
    }

    @After
    fun tearDown() {
        DiagnosticLogManager.clearLogs(context)
    }

    private fun createSamplePngBytes(width: Int = 300, height: Int = 200): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(2, 132, 199))
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    // =========================================================================
    // 1. DIAGNOSTIC COLLECTION, LOG RETENTION & SANITIZATION TESTS
    // =========================================================================

    @Test
    fun test01_diagnosticsCollectionSanitizationAndRollingLogRetention() {
        DiagnosticLogManager.maxRetentionEntries = 3

        // Record 4 errors containing sensitive tokens, passwords, dosages, and medicine names
        DiagnosticLogManager.recordError(
            context = context,
            category = "API_FAILURE",
            errorType = "HttpException",
            errorCode = "ERR_401",
            message = "Failed call with bot_token=9223504184:AAHtP4g5EUTJLAnaBtI_8nt06zL6tr6vzrI and password=superSecret123",
            customSensitiveTerms = listOf("Panadol", "Amoxicillin")
        )
        DiagnosticLogManager.recordError(
            context = context,
            category = "DATABASE_ERROR",
            errorType = "SQLiteConstraintException",
            errorCode = "DB_002",
            message = "Failed saving tradeName=Panadol with dosage 500 mg and 2 tablets",
            customSensitiveTerms = listOf("Panadol", "Amoxicillin")
        )
        DiagnosticLogManager.recordError(
            context = context,
            category = "NOTIFICATION_ERROR",
            errorType = "SecurityException",
            errorCode = "ALARM_003",
            message = "Exact alarm failed for Amoxicillin 250mg with api_key: AIzaSyBu2o3EjcXjpI3L8vDcdFEIA08po1n5qD8",
            customSensitiveTerms = listOf("Panadol", "Amoxicillin")
        )
        DiagnosticLogManager.recordError(
            context = context,
            category = "UI_GLITCH",
            errorType = "IllegalStateException",
            errorCode = "UI_004",
            message = "Layout overflow on medicine_list screen",
            stackTrace = "at com.example.ui.MedicineListScreen(MedicineListScreen.kt:88)\nBearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9",
            customSensitiveTerms = listOf("Panadol", "Amoxicillin")
        )

        // Rolling log enforces maxRetentionEntries = 3 (oldest entry dropped)
        val logs = DiagnosticLogManager.getLogs(context)
        assertEquals(3, logs.size)

        // Verify all sensitive tokens, API keys, dosages, and medicine names were scrubbed
        val combinedLogs = logs.joinToString("\n") { "${it.message} ${it.stackTraceSnippet.orEmpty()}" }
        assertFalse(combinedLogs.contains("Panadol", ignoreCase = true))
        assertFalse(combinedLogs.contains("Amoxicillin", ignoreCase = true))
        assertFalse(combinedLogs.contains("500 mg", ignoreCase = true))
        assertFalse(combinedLogs.contains("250mg", ignoreCase = true))
        assertFalse(combinedLogs.contains("AIzaSyBu2o3EjcXjpI3L8vDcdFEIA08po1n5qD8"))
        assertFalse(combinedLogs.contains("eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9"))
        assertTrue(combinedLogs.contains("[REDACTED_MEDICINE]"))
        assertTrue(combinedLogs.contains("[REDACTED_DOSAGE]"))

        // Verify DiagnosticCollector populates app, device, state, and latest error fields
        val diagnostics = DiagnosticCollector.collect(context, currentScreen = "medicine_list")
        assertEquals(BuildConfig.VERSION_NAME, diagnostics.appVersion)
        assertEquals(BuildConfig.VERSION_CODE.toString(), diagnostics.buildNumber)
        assertEquals(BuildConfig.APPLICATION_ID, diagnostics.packageId)
        assertEquals("medicine_list", diagnostics.currentScreen)
        assertEquals("IllegalStateException", diagnostics.recentErrorType)
        assertEquals("UI_004", diagnostics.recentErrorCode)
        assertEquals(3, diagnostics.recentLogs.size)
    }

    // =========================================================================
    // 2. SCREENSHOT VALIDATION & IMAGE COMPRESSION TESTS
    // =========================================================================

    @Test
    fun test02_screenshotValidationAndCompression() {
        // 1. Valid oversized resolution image (1600x1200) is compressed down to <= 1280px longest edge and <= 2 MB
        val largePng = createSamplePngBytes(width = 1600, height = 1200)
        val processed = BugReportAttachmentProcessor.processImageBytes(
            rawBytes = largePng,
            mimeType = "image/png",
            fileName = "glitch_capture.png"
        )
        assertTrue("Expected success but got: ${processed.exceptionOrNull()}", processed.isSuccess)
        val attachment = processed.getOrThrow()
        assertEquals("image/jpeg", attachment.mimeType)
        assertTrue(attachment.width <= 1280 && attachment.height <= 1280)
        assertTrue(attachment.compressedBytes.isNotEmpty())
        assertTrue(attachment.compressedBytes.size <= BugReportAttachmentProcessor.MAX_COMPRESSED_ATTACHMENT_BYTES)

        // 2. Unsupported file type (e.g. application/pdf) is rejected
        val invalidMime = BugReportAttachmentProcessor.processImageBytes(
            rawBytes = largePng,
            mimeType = "application/pdf",
            fileName = "document.pdf"
        )
        assertTrue(invalidMime.isFailure)
        assertTrue(invalidMime.exceptionOrNull() is InvalidAttachmentException)

        // 3. Oversized raw payload (> 10 MB) is rejected with OversizedAttachmentException
        val hugeBytes = ByteArray(BugReportAttachmentProcessor.MAX_RAW_ATTACHMENT_BYTES + 1024)
        val oversized = BugReportAttachmentProcessor.processImageBytes(
            rawBytes = hugeBytes,
            mimeType = "image/jpeg",
            fileName = "huge.jpg"
        )
        assertTrue(oversized.isFailure)
        assertTrue(oversized.exceptionOrNull() is OversizedAttachmentException)
    }

    // =========================================================================
    // 3. SECURITY, ISOLATION FROM CUSTOMER SUPPORT, AND BACKEND DELIVERY TESTS
    // =========================================================================

    @Test
    fun test03_securityIsolationConsentIdempotencyAndTelegramFormatting() = runBlocking {
        val diagnostics = DiagnosticCollector.collect(context, currentScreen = "settings")

        // 1. Submitting without explicit user consent is rejected with SecurityException
        val noConsentReq = BugReportSubmissionRequest(
            category = BugReportCategory.APPLICATION_CRASH,
            shortDescription = "App crashes when opening medicine list",
            diagnostics = diagnostics,
            userConsentConfirmed = false,
            idempotencyKey = "idem_no_consent"
        )
        val noConsentResult = bugReportService.submitBugReport(noConsentReq)
        assertTrue(noConsentResult.isFailure)
        assertTrue(noConsentResult.exceptionOrNull() is SecurityException)
        assertEquals(0, fakeTransport.sentHtmlCalls.size)

        // 2. Attempting to reuse Customer Support bot token or group ID is blocked with SecurityException
        val collidingBotService = BugReportService(
            transport = fakeTransport,
            configProvider = {
                BugReportConfig(
                    botToken = "1111111111:AACustomerSupportBotToken_ABC123456",
                    chatId = -1007776665554L,
                    customerSupportBotToken = "1111111111:AACustomerSupportBotToken_ABC123456",
                    customerSupportChatId = -1001112223334L
                )
            }
        )
        val collidingBotAttempt = collidingBotService.submitBugReport(
            noConsentReq.copy(userConsentConfirmed = true, idempotencyKey = "idem_collision_1")
        )
        assertTrue(collidingBotAttempt.isFailure)
        assertTrue(collidingBotAttempt.exceptionOrNull() is SecurityException)

        val collidingGroupService = BugReportService(
            transport = fakeTransport,
            configProvider = {
                BugReportConfig(
                    botToken = "8888888888:AAFakeDedicatedBugBotToken_XYZ987654",
                    chatId = -1001112223334L,
                    customerSupportBotToken = "1111111111:AACustomerSupportBotToken_ABC123456",
                    customerSupportChatId = -1001112223334L
                )
            }
        )
        val collidingGroupAttempt = collidingGroupService.submitBugReport(
            noConsentReq.copy(userConsentConfirmed = true, idempotencyKey = "idem_collision_2")
        )
        assertTrue(collidingGroupAttempt.isFailure)
        assertTrue(collidingGroupAttempt.exceptionOrNull() is SecurityException)

        // 3. Valid report with HTML special chars, sensitive tokens, and screenshot attachment is sanitized, escaped, and delivered
        val screenshot = BugReportAttachmentProcessor.processImageBytes(
            rawBytes = createSamplePngBytes(400, 300),
            mimeType = "image/png",
            fileName = "ui_issue.png"
        ).getOrThrow()

        val validReq = BugReportSubmissionRequest(
            category = BugReportCategory.UI_DISPLAY_PROBLEM,
            shortDescription = "Button <Submit & Save> overlaps header when token=my_secret_123",
            detailedDescription = "Steps: 1. Open Settings -> 2. Switch language while taking 500 mg Panadol",
            screenshots = listOf(screenshot),
            diagnostics = diagnostics,
            userConsentConfirmed = true,
            idempotencyKey = "idem_valid_001",
            customSensitiveTerms = listOf("Panadol")
        )

        val submitResult = bugReportService.submitBugReport(validReq)
        assertTrue(submitResult.isSuccess)
        val response = submitResult.getOrThrow()
        assertTrue(response.reportId.matches(Regex("""^BUG-\d{8}-[0-9A-F]{4}$""")))
        assertEquals(1, response.uploadedScreenshotCount)
        assertFalse(response.deduplicated)

        // Verify photo and HTML message were sent to the dedicated bug report group (-1007776665554L)
        assertEquals(1, fakeTransport.sentPhotoCalls.size)
        assertEquals(-1007776665554L, fakeTransport.sentPhotoCalls.first().chatId)
        assertTrue(fakeTransport.sentPhotoCalls.first().captionHtml.contains(response.reportId))

        assertTrue(fakeTransport.sentHtmlCalls.isNotEmpty())
        val primaryHtml = fakeTransport.sentHtmlCalls.first().htmlText
        assertTrue(primaryHtml.contains("🚨 <b>NEW BUG REPORT</b>"))
        assertTrue(primaryHtml.contains(response.reportId))
        assertTrue(primaryHtml.contains("UI / Display Problem"))
        assertTrue(primaryHtml.contains("&lt;Submit &amp; Save&gt;"))
        assertFalse(primaryHtml.contains("my_secret_123"))
        assertFalse(primaryHtml.contains("Panadol"))
        assertFalse(primaryHtml.contains("500 mg"))

        // 4. Duplicate submission with same idempotencyKey returns deduplicated result without sending another Telegram message
        val callCountBeforeDup = fakeTransport.sentHtmlCalls.size
        val dupResult = bugReportService.submitBugReport(validReq)
        assertTrue(dupResult.isSuccess)
        assertTrue(dupResult.getOrThrow().deduplicated)
        assertEquals(response.reportId, dupResult.getOrThrow().reportId)
        assertEquals(callCountBeforeDup, fakeTransport.sentHtmlCalls.size)

        // 5. If screenshot upload fails, text report is still submitted with an attachment failure note
        fakeTransport.shouldFailPhotoSend = true
        val photoFailReq = validReq.copy(
            idempotencyKey = "idem_photo_fail_002",
            shortDescription = "Distinct report testing graceful fallback when photo upload fails"
        )
        val photoFailResult = bugReportService.submitBugReport(photoFailReq)
        assertTrue(photoFailResult.isSuccess)
        assertEquals(0, photoFailResult.getOrThrow().uploadedScreenshotCount)
        assertNotNull(photoFailResult.getOrThrow().attachmentWarning)
        assertTrue(fakeTransport.sentHtmlCalls.last().htmlText.contains("Attachment Note:"))
    }

    // =========================================================================
    // 4. UI TESTS (NAVIGATION, VALIDATION, CATEGORIES, SCREENSHOTS, RETRY & SUCCESS)
    // =========================================================================

    @Test
    fun test04_bugReportScreenUiValidationRetryAndSuccessFlow() {
        val sampleScreenshot = BugReportAttachmentProcessor.processImageBytes(
            rawBytes = createSamplePngBytes(320, 240),
            mimeType = "image/png",
            fileName = "preview_bug.png"
        ).getOrThrow()

        // Simulate initial network failure to verify retry preserves user input
        fakeTransport.shouldFailHtmlSend = true

        composeTestRule.setContent {
            MyApplicationTheme {
                BugReportScreen(
                    onBack = {},
                    originScreen = "settings",
                    customBugReportService = bugReportService,
                    initialScreenshots = listOf(sampleScreenshot)
                )
            }
        }
        composeTestRule.waitForIdle()

        // 1. Verify screen & initial screenshot attachment preview are displayed
        composeTestRule.onNodeWithTag("bug_report_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bug_report_screenshot_item_0").performScrollTo().assertIsDisplayed()

        // 2. Remove attached screenshot and verify it is removed
        composeTestRule.onNodeWithTag("bug_report_remove_screenshot_0").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("bug_report_screenshot_item_0").assertDoesNotExist()

        // 3. Clicking Submit without description and without consent shows validation errors
        composeTestRule.onNodeWithTag("bug_report_submit_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("bug_report_short_description_error").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("bug_report_consent_error").performScrollTo().assertIsDisplayed()

        // 4. Select 'Application Crash' category, enter descriptions, and check consent
        composeTestRule.onNodeWithTag("bug_category_chip_application_crash").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("bug_report_short_description_input")
            .performScrollTo()
            .performTextInput("App freezes when tapping reminder notification")
        composeTestRule.onNodeWithTag("bug_report_detailed_description_input")
            .performScrollTo()
            .performTextInput("Expected schedule screen to open, but screen stayed blank.")
        composeTestRule.onNodeWithTag("bug_report_consent_checkbox").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        // 5. Submit while transport is failing -> friendly error banner appears and preserves report contents
        composeTestRule.onNodeWithTag("bug_report_submit_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("bug_report_submission_error_banner").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("bug_report_short_description_input")
            .assertTextContains("App freezes when tapping reminder notification")

        // 6. Restore network and click Retry -> report succeeds and displays confirmation + Report ID
        fakeTransport.shouldFailHtmlSend = false
        composeTestRule.onNodeWithTag("bug_report_retry_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("bug_report_success_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("bug_report_submitted_id_text").performScrollTo().assertIsDisplayed()
        assertEquals(1, fakeTransport.sentHtmlCalls.size)
        assertTrue(fakeTransport.sentHtmlCalls.first().htmlText.contains("Application Crash"))
    }

    @Test
    fun test05_settingsAndHelpCenterEntryPointsNavigateToBugReport() {
        var bugReportOpenedFromSettings = 0
        var bugReportOpenedFromHelpCenter = 0
        val showHelpCenter = androidx.compose.runtime.mutableStateOf(false)

        composeTestRule.setContent {
            MyApplicationTheme {
                if (!showHelpCenter.value) {
                    SettingsScreen(
                        onBack = {},
                        onNavigateToTutorial = {},
                        onNavigateToBugReport = { bugReportOpenedFromSettings++ }
                    )
                } else {
                    HelpCenterScreen(
                        onBack = {},
                        onNavigateToLiveChat = {},
                        onNavigateToPremiumSubscription = {},
                        onNavigateToBugReport = { bugReportOpenedFromHelpCenter++ }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_report_bug_button").performScrollTo().performClick()
        assertEquals(1, bugReportOpenedFromSettings)

        showHelpCenter.value = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("help_center_report_bug_button").performScrollTo().performClick()
        assertEquals(1, bugReportOpenedFromHelpCenter)
    }

    // =========================================================================
    // 5. INDEPENDENT CUSTOMER SUPPORT + BUG REPORT COEXISTENCE, WEBHOOK ISOLATION & SOURCE SCAN
    // =========================================================================

    @Test
    fun test06_independentCustomerSupportAndBugReportWebhookAndSourceCodeVerification() = runBlocking {
        // 1. Verify Customer Support integration still works independently
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.appDao()
            PremiumEntitlementManager.subscribeToPlan(context, PremiumEntitlementManager.PLAN_ANNUAL_ID)

            val supportTransport = FakeTelegramBotTransport()
            val supportConfig = TelegramSupportConfig(
                botToken = "1111111111:AACustomerSupportBotToken_ABC123456",
                supportChatId = -1001112223334L,
                webhookSecret = "shared_webhook_secret_token_999",
                authorizedUserIds = setOf(777001L)
            )
            val supportService = SupportChatService(
                dao = dao,
                transport = supportTransport,
                configProvider = { supportConfig }
            )

            // Send Customer Support message -> reaches ONLY customer support group (-1001112223334L), never bug group (-1007776665554L)
            val supportMsgResult = supportService.sendUserMessage(
                context = context,
                userId = "user_support_01",
                rawMessageText = "Need help with my prescription schedule",
                clientIdempotencyKey = "sup_idem_01"
            )
            assertTrue(supportMsgResult.isSuccess)
            assertTrue(supportTransport.sentCalls.isNotEmpty())
            assertTrue(supportTransport.sentCalls.all { it.chatId == -1001112223334L })
            assertTrue(supportTransport.sentCalls.all { it.botToken == "1111111111:AACustomerSupportBotToken_ABC123456" })
            assertEquals(0, fakeTransport.sentHtmlCalls.size)

            // 2. Submit Bug Report via JSON endpoint handler -> reaches ONLY bug report group (-1007776665554L), never support group
            val endpointPayload = JSONObject().apply {
                put("category", BugReportCategory.NOTIFICATION_REMINDER_PROBLEM.id)
                put("shortDescription", "Reminder alarm delayed by 10 minutes")
                put("detailedDescription", "Occurred on Android 13 when battery saver is active")
                put("userConsentConfirmed", true)
                put("idempotencyKey", "endpoint_idem_01")
                put(
                    "diagnostics",
                    JSONObject().apply {
                        put("appName", "Home Medicine Cabinet")
                        put("appVersion", "1.0")
                        put("buildNumber", "1")
                        put("packageId", BuildConfig.APPLICATION_ID)
                    }
                )
            }.toString()

            val endpointResult = bugReportService.handleBugReportSubmissionEndpoint(endpointPayload)
            assertTrue(endpointResult.isSuccess)
            assertEquals(1, fakeTransport.sentHtmlCalls.size)
            assertEquals(-1007776665554L, fakeTransport.sentHtmlCalls.first().chatId)
            assertEquals("8888888888:AAFakeDedicatedBugBotToken_XYZ987654", fakeTransport.sentHtmlCalls.first().botToken)

            // 3. Cross-group webhook isolation:
            //    a) Bug-group update sent to Customer Support webhook is REJECTED
            val headers = mapOf(SupportChatService.HEADER_TELEGRAM_SECRET_TOKEN to "shared_webhook_secret_token_999")
            val bugGroupUpdateJson = JSONObject().apply {
                put("update_id", 50001L)
                put(
                    "message",
                    JSONObject().apply {
                        put("message_id", 9101L)
                        put("chat", JSONObject().put("id", -1007776665554L))
                        put("from", JSONObject().put("id", 777001L).put("is_bot", false))
                        put("text", "Engineering note inside bug group")
                    }
                )
            }.toString()

            val supportWebhookWithBugGroup = supportService.handleWebhookRequest(headers, bugGroupUpdateJson)
            assertTrue(supportWebhookWithBugGroup is InboundUpdateResult.RejectedUnauthorized)

            //    b) Customer-support group update sent to Bug Report webhook is REJECTED
            val supportGroupUpdateJson = JSONObject().apply {
                put("update_id", 50002L)
                put(
                    "message",
                    JSONObject().apply {
                        put("message_id", 9102L)
                        put("chat", JSONObject().put("id", -1001112223334L))
                        put("from", JSONObject().put("id", 777001L).put("is_bot", false))
                        put("text", "Support agent reply inside customer support group")
                    }
                )
            }.toString()

            val bugWebhookWithSupportGroup = bugReportService.handleBugReportWebhookRequest(headers, supportGroupUpdateJson)
            assertTrue(bugWebhookWithSupportGroup is BugReportWebhookResult.RejectedCrossGroupOrUnauthorized)

            //    c) Valid Bug-group update sent to Bug Report webhook is ACKNOWLEDGED
            val bugWebhookWithBugGroup = bugReportService.handleBugReportWebhookRequest(headers, bugGroupUpdateJson)
            assertTrue(bugWebhookWithBugGroup is BugReportWebhookResult.Acknowledged)

            // 4. Verify bot credentials never appear hardcoded in production source files
            val productionFiles = listOf(
                File("src/main/java/com/example/ui/screens/BugReportScreen.kt"),
                File("src/main/java/com/example/services/BugReportService.kt"),
                File("src/main/java/com/example/services/SupportChatService.kt")
            )
            val hardcodedBotTokenRegex = Regex("""\b\d{8,10}:AA[A-Za-z0-9_-]{30,}\b""")
            for (file in productionFiles) {
                assertTrue("Expected source file ${file.path} to exist", file.exists())
                val sourceText = file.readText()
                assertFalse(
                    "Hardcoded Telegram bot token found in ${file.path}",
                    hardcodedBotTokenRegex.containsMatchIn(sourceText)
                )
            }
        } finally {
            db.close()
        }
    }
}

