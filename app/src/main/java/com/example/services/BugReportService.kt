package com.example.services

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.os.SystemClock
import android.util.Base64
import androidx.appcompat.app.AppCompatDelegate
import com.example.BuildConfig
import com.example.R
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.roundToInt

enum class BugReportCategory(
    val id: String,
    val englishLabel: String,
    val arabicLabel: String,
    val titleResId: Int
) {
    BUG_UNEXPECTED_BEHAVIOR(
        id = "bug_unexpected_behavior",
        englishLabel = "Bug / Unexpected Behavior",
        arabicLabel = "خطأ برمجي / سلوك غير متوقع",
        titleResId = R.string.bug_cat_unexpected_behavior
    ),
    FEATURE_NOT_WORKING(
        id = "feature_not_working",
        englishLabel = "Feature Not Working",
        arabicLabel = "ميزة لا تعمل",
        titleResId = R.string.bug_cat_feature_not_working
    ),
    APPLICATION_CRASH(
        id = "application_crash",
        englishLabel = "Application Crash",
        arabicLabel = "توقف أو انهيار التطبيق",
        titleResId = R.string.bug_cat_app_crash
    ),
    NOTIFICATION_REMINDER_PROBLEM(
        id = "notification_reminder_problem",
        englishLabel = "Notification or Reminder Problem",
        arabicLabel = "مشكلة في الإشعارات أو التذكيرات",
        titleResId = R.string.bug_cat_notification_problem
    ),
    UI_DISPLAY_PROBLEM(
        id = "ui_display_problem",
        englishLabel = "UI / Display Problem",
        arabicLabel = "مشكلة في واجهة المستخدم أو العرض",
        titleResId = R.string.bug_cat_ui_problem
    ),
    INCORRECT_INFORMATION(
        id = "incorrect_information",
        englishLabel = "Incorrect Information",
        arabicLabel = "معلومات غير صحيحة",
        titleResId = R.string.bug_cat_incorrect_info
    ),
    PERFORMANCE_SLOW(
        id = "performance_slow",
        englishLabel = "Performance / Slow Application",
        arabicLabel = "بطء في الأداء",
        titleResId = R.string.bug_cat_performance_slow
    ),
    OTHER(
        id = "other",
        englishLabel = "Other",
        arabicLabel = "أخرى",
        titleResId = R.string.bug_cat_other
    );
}

/**
 * Privacy-first sanitizer that removes secrets, tokens, credentials, and personal medication
 * details from user-submitted text and local diagnostic logs before storage or transmission.
 */
object DiagnosticSanitizer {
    private val telegramTokenRegex = Regex("""\b\d{8,12}:[A-Za-z0-9_-]{25,}\b""")
    private val googleApiKeyRegex = Regex("""\bAIza[0-9A-Za-z_-]{30,}\b""")
    private val bearerRegex = Regex("""(?i)(bearer\s+)[A-Za-z0-9._~+/-]+=*""")
    private val keyValueSecretRegex = Regex(
        """(?i)\b(api[_-]?key|apikey|password|passwd|secret|token|authorization|webhook[_-]?secret|bot[_-]?token)\s*([:=])\s*([^\s,;"']+)"""
    )
    private val dosageRegex = Regex(
        """(?i)\b\d+(\.\d+)?\s*(mg|mcg|ml|iu|tablets?|capsules?|pills?|drops?|أقراص|قرص|ملغ|كبسولات|كبسولة)\b"""
    )
    private val medicineRecordPattern = Regex(
        """(?i)\b(tradeName|scientificName|prescribedDosage|medicineName|batchNumber)\s*([:=])\s*([^\s,;"'}\]]+)"""
    )

    fun sanitizeUserText(raw: String, maxLength: Int = 2000): String {
        if (raw.isBlank()) return ""
        return raw
            .replace("\u0000", "")
            .replace(Regex("""[\p{Cntrl}&&[^\r\n\t]]"""), "")
            .replace(telegramTokenRegex, "[REDACTED_TOKEN]")
            .replace(googleApiKeyRegex, "[REDACTED_API_KEY]")
            .replace(bearerRegex, "$1[REDACTED_TOKEN]")
            .replace(keyValueSecretRegex, "$1$2[REDACTED_SECRET]")
            .trim()
            .take(maxLength)
    }

    fun sanitizeDiagnosticLog(raw: String, customSensitiveTerms: Collection<String> = emptyList()): String {
        if (raw.isBlank()) return ""
        var cleaned = sanitizeUserText(raw, maxLength = 1500)
            .replace(dosageRegex, "[REDACTED_DOSAGE]")
            .replace(medicineRecordPattern, "$1$2[REDACTED_MEDICINE]")

        for (term in customSensitiveTerms) {
            val trimmed = term.trim()
            if (trimmed.length >= 3) {
                cleaned = cleaned.replace(Regex(Regex.escape(trimmed), RegexOption.IGNORE_CASE), "[REDACTED_MEDICINE]")
            }
        }
        return cleaned
    }

    fun escapeHtml(raw: String): String {
        return raw
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
    }
}

data class DiagnosticLogEntry(
    val timestampMillis: Long,
    val category: String,
    val errorType: String,
    val errorCode: String? = null,
    val message: String,
    val screenRoute: String? = null,
    val stackTraceSnippet: String? = null
)

/**
 * Lightweight rolling local diagnostic logger.
 * - Stores sanitized application errors locally in SharedPreferences.
 * - Enforces a configurable entry limit and retention window.
 * - Never uploads logs automatically; logs are read only when the user explicitly submits a bug report.
 */
object DiagnosticLogManager {
    private const val PREFS_NAME = "hmc_diagnostic_rolling_logs"
    private const val KEY_LOGS_JSON = "rolling_logs_v1"
    const val DEFAULT_MAX_ENTRIES = 50
    const val DEFAULT_RETENTION_MILLIS = 7L * 24L * 60L * 60L * 1000L // 7 days

    @Volatile
    var sessionStartElapsedRealtime: Long = SystemClock.elapsedRealtime()
        private set

    @Volatile
    var currentScreenRoute: String = "home"

    @Volatile
    var maxRetentionEntries: Int = DEFAULT_MAX_ENTRIES

    @Volatile
    var retentionWindowMillis: Long = DEFAULT_RETENTION_MILLIS

    @Volatile
    private var crashHandlerInstalled: Boolean = false

    fun markSessionStart(elapsedRealtime: Long = SystemClock.elapsedRealtime()) {
        sessionStartElapsedRealtime = elapsedRealtime
    }

    fun installCrashHandler(context: Context) {
        if (crashHandlerInstalled) return
        synchronized(this) {
            if (crashHandlerInstalled) return
            val appContext = context.applicationContext
            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    recordException(
                        context = appContext,
                        category = "UNHANDLED_CRASH",
                        throwable = throwable,
                        errorCode = "CRASH_UNCAUGHT",
                        screenRoute = currentScreenRoute
                    )
                } catch (_: Throwable) {
                    // Never allow diagnostic logging to fail or loop during crash handling
                } finally {
                    previousHandler?.uncaughtException(thread, throwable)
                }
            }
            crashHandlerInstalled = true
        }
    }

    fun recordError(
        context: Context,
        category: String,
        errorType: String,
        message: String,
        errorCode: String? = null,
        screenRoute: String? = currentScreenRoute,
        stackTrace: String? = null,
        customSensitiveTerms: Collection<String> = emptyList(),
        nowMillis: Long = System.currentTimeMillis()
    ) {
        try {
            val sanitizedMessage = DiagnosticSanitizer.sanitizeDiagnosticLog(message, customSensitiveTerms)
            val sanitizedStack = stackTrace
                ?.takeIf { it.isNotBlank() }
                ?.let { DiagnosticSanitizer.sanitizeDiagnosticLog(it, customSensitiveTerms).take(600) }

            val entry = DiagnosticLogEntry(
                timestampMillis = nowMillis,
                category = DiagnosticSanitizer.sanitizeUserText(category, 64).ifBlank { "APP_ERROR" },
                errorType = DiagnosticSanitizer.sanitizeUserText(errorType, 120).ifBlank { "Exception" },
                errorCode = errorCode?.let { DiagnosticSanitizer.sanitizeUserText(it, 64).ifBlank { null } },
                message = sanitizedMessage.ifBlank { "Application error recorded" },
                screenRoute = screenRoute?.let { DiagnosticSanitizer.sanitizeUserText(it, 80).ifBlank { null } },
                stackTraceSnippet = sanitizedStack
            )

            val existing = getLogs(context, nowMillis).toMutableList()
            existing.add(entry)
            val trimmed = existing
                .filter { nowMillis - it.timestampMillis <= retentionWindowMillis }
                .takeLast(maxRetentionEntries.coerceAtLeast(1))

            saveLogs(context, trimmed)
        } catch (_: Exception) {
            // Diagnostic logging must never crash or slow down the application
        }
    }

    fun recordException(
        context: Context,
        category: String,
        throwable: Throwable,
        errorCode: String? = null,
        screenRoute: String? = currentScreenRoute,
        customSensitiveTerms: Collection<String> = emptyList(),
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val stackSnippet = throwable.stackTrace
            .take(6)
            .joinToString("\n") { "at ${it.className}.${it.methodName}(${it.fileName ?: "Unknown"}:${it.lineNumber})" }
        recordError(
            context = context,
            category = category,
            errorType = throwable.javaClass.simpleName.ifBlank { "Exception" },
            message = throwable.message ?: throwable.javaClass.name,
            errorCode = errorCode,
            screenRoute = screenRoute,
            stackTrace = stackSnippet,
            customSensitiveTerms = customSensitiveTerms,
            nowMillis = nowMillis
        )
    }

    fun getLogs(
        context: Context,
        nowMillis: Long = System.currentTimeMillis()
    ): List<DiagnosticLogEntry> {
        return try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val rawJson = prefs.getString(KEY_LOGS_JSON, null) ?: return emptyList()
            val array = JSONArray(rawJson)
            val entries = mutableListOf<DiagnosticLogEntry>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val ts = obj.optLong("timestampMillis", 0L)
                if (ts <= 0L || nowMillis - ts > retentionWindowMillis) continue
                entries.add(
                    DiagnosticLogEntry(
                        timestampMillis = ts,
                        category = obj.optString("category", "APP_ERROR"),
                        errorType = obj.optString("errorType", "Exception"),
                        errorCode = obj.optString("errorCode", "").takeIf { it.isNotBlank() },
                        message = obj.optString("message", ""),
                        screenRoute = obj.optString("screenRoute", "").takeIf { it.isNotBlank() },
                        stackTraceSnippet = obj.optString("stackTraceSnippet", "").takeIf { it.isNotBlank() }
                    )
                )
            }
            entries.takeLast(maxRetentionEntries.coerceAtLeast(1))
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun clearLogs(context: Context) {
        try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_LOGS_JSON)
                .commit()
        } catch (_: Exception) {
        }
    }

    private fun saveLogs(context: Context, entries: List<DiagnosticLogEntry>) {
        val array = JSONArray()
        for (entry in entries) {
            val obj = JSONObject().apply {
                put("timestampMillis", entry.timestampMillis)
                put("category", entry.category)
                put("errorType", entry.errorType)
                if (!entry.errorCode.isNullOrBlank()) put("errorCode", entry.errorCode)
                put("message", entry.message)
                if (!entry.screenRoute.isNullOrBlank()) put("screenRoute", entry.screenRoute)
                if (!entry.stackTraceSnippet.isNullOrBlank()) put("stackTraceSnippet", entry.stackTraceSnippet)
            }
            array.put(obj)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LOGS_JSON, array.toString())
            .commit()
    }
}

/**
 * Non-sensitive automatic diagnostic snapshot attached to a bug report.
 * Never includes passwords, tokens, API keys, or personal medicine/health records.
 */
data class BugReportDiagnostics(
    // Application information
    val appName: String,
    val appVersion: String,
    val buildNumber: String,
    val packageId: String,
    val language: String,
    // Device information
    val deviceManufacturer: String,
    val deviceModel: String,
    val osName: String,
    val osVersion: String,
    val screenResolution: String,
    val availableStorage: String?,
    // Application state
    val currentScreen: String?,
    val selectedTheme: String,
    val reportTimestampFormatted: String,
    val sessionDurationFormatted: String?,
    // Technical diagnostics
    val recentErrorType: String? = null,
    val recentErrorCode: String? = null,
    val recentOperation: String? = null,
    val stackTraceSnippet: String? = null,
    val recentLogs: List<DiagnosticLogEntry> = emptyList()
) {
    val deviceSummary: String
        get() {
            val mfg = deviceManufacturer.trim()
            val mdl = deviceModel.trim()
            return if (mdl.startsWith(mfg, ignoreCase = true)) {
                mdl
            } else {
                "$mfg $mdl".trim()
            }.ifBlank { "Android Device" }
        }
}

object DiagnosticCollector {
    fun collect(
        context: Context,
        currentScreen: String? = DiagnosticLogManager.currentScreenRoute,
        nowMillis: Long = System.currentTimeMillis()
    ): BugReportDiagnostics {
        val appName = try {
            context.getString(R.string.app_name)
        } catch (_: Exception) {
            "Home Medicine Cabinet"
        }

        val appCompatLocales = try {
            AppCompatDelegate.getApplicationLocales().toLanguageTags()
        } catch (_: Exception) {
            ""
        }
        val localeTag = if (appCompatLocales.isNotEmpty()) {
            appCompatLocales
        } else {
            context.resources.configuration.locales[0]?.language ?: Locale.getDefault().language
        }
        val languageName = when {
            localeTag.startsWith("ar") -> "Arabic (العربية)"
            localeTag.startsWith("fr") -> "French (Français)"
            localeTag.startsWith("de") -> "German (Deutsch)"
            else -> "English"
        }

        val themeMode = LocalLlmConfig.getThemeMode(context)
        val themeName = when (themeMode) {
            1 -> "Light Mode"
            2 -> "Dark Mode"
            else -> "System Default"
        }

        val displayMetrics = context.resources.displayMetrics
        val resolution = "${displayMetrics.widthPixels}x${displayMetrics.heightPixels}"

        val availableStorage = try {
            val stat = StatFs(context.filesDir.absolutePath)
            val freeMb = (stat.availableBytes) / (1024L * 1024L)
            if (freeMb >= 1024L) {
                String.format(Locale.US, "%.1f GB free", freeMb / 1024.0)
            } else {
                "$freeMb MB free"
            }
        } catch (_: Exception) {
            null
        }

        val elapsedSeconds = try {
            ((SystemClock.elapsedRealtime() - DiagnosticLogManager.sessionStartElapsedRealtime) / 1000L)
                .coerceAtLeast(1L)
        } catch (_: Exception) {
            0L
        }
        val uptimeStr = if (elapsedSeconds > 0L) {
            val mins = elapsedSeconds / 60L
            val secs = elapsedSeconds % 60L
            if (mins > 0L) "${mins}m ${secs}s" else "${secs}s"
        } else {
            null
        }

        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val reportedAtStr = dateFormat.format(Date(nowMillis))

        val logs = DiagnosticLogManager.getLogs(context, nowMillis)
        val latestError = logs.lastOrNull()

        return BugReportDiagnostics(
            appName = appName,
            appVersion = BuildConfig.VERSION_NAME,
            buildNumber = BuildConfig.VERSION_CODE.toString(),
            packageId = BuildConfig.APPLICATION_ID,
            language = languageName,
            deviceManufacturer = (Build.MANUFACTURER ?: "Unknown").replaceFirstChar { it.uppercase() },
            deviceModel = Build.MODEL ?: "Android",
            osName = "Android",
            osVersion = "Android ${Build.VERSION.RELEASE ?: "Unknown"} (API ${Build.VERSION.SDK_INT})",
            screenResolution = resolution,
            availableStorage = availableStorage,
            currentScreen = currentScreen?.takeIf { it.isNotBlank() },
            selectedTheme = themeName,
            reportTimestampFormatted = reportedAtStr,
            sessionDurationFormatted = uptimeStr,
            recentErrorType = latestError?.errorType,
            recentErrorCode = latestError?.errorCode,
            recentOperation = latestError?.category,
            stackTraceSnippet = latestError?.stackTraceSnippet,
            recentLogs = logs
        )
    }
}

class InvalidAttachmentException(message: String) : IllegalArgumentException(message)
class OversizedAttachmentException(message: String) : IllegalArgumentException(message)

data class BugReportScreenshotAttachment(
    val id: String,
    val fileName: String,
    val mimeType: String,
    val compressedBytes: ByteArray,
    val originalSizeBytes: Int,
    val width: Int,
    val height: Int
) {
    val compressedSizeKb: Int
        get() = (compressedBytes.size / 1024).coerceAtLeast(1)
}

/**
 * Validates and compresses user-selected screenshots so text remains legible
 * while enforcing strict size and file-type limits.
 */
object BugReportAttachmentProcessor {
    const val MAX_RAW_ATTACHMENT_BYTES = 10 * 1024 * 1024 // 10 MB max input file
    const val MAX_COMPRESSED_ATTACHMENT_BYTES = 2 * 1024 * 1024 // 2 MB max after compression
    const val MAX_ATTACHMENTS_PER_REPORT = 3
    private const val MAX_IMAGE_DIMENSION_PX = 1280
    private val ALLOWED_MIME_TYPES = setOf("image/jpeg", "image/jpg", "image/png", "image/webp")

    fun processImageBytes(
        rawBytes: ByteArray,
        mimeType: String = "image/png",
        fileName: String = "screenshot.jpg",
        attachmentId: String = "att_${System.currentTimeMillis()}"
    ): Result<BugReportScreenshotAttachment> {
        val cleanMime = mimeType.trim().lowercase(Locale.US)
        if (cleanMime !in ALLOWED_MIME_TYPES) {
            return Result.failure(
                InvalidAttachmentException("Unsupported image format ($mimeType). Only PNG, JPEG, and WebP screenshots are allowed.")
            )
        }
        if (rawBytes.isEmpty()) {
            return Result.failure(InvalidAttachmentException("Selected image file is empty."))
        }
        if (rawBytes.size > MAX_RAW_ATTACHMENT_BYTES) {
            return Result.failure(
                OversizedAttachmentException("Screenshot exceeds the 10 MB maximum file size limit.")
            )
        }

        return try {
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                ?: return Result.failure(InvalidAttachmentException("Unable to decode image data."))

            val srcW = decoded.width.coerceAtLeast(1)
            val srcH = decoded.height.coerceAtLeast(1)
            val longestEdge = max(srcW, srcH)

            var currentBitmap = if (longestEdge > MAX_IMAGE_DIMENSION_PX) {
                val scale = MAX_IMAGE_DIMENSION_PX.toFloat() / longestEdge.toFloat()
                val targetW = (srcW * scale).roundToInt().coerceAtLeast(1)
                val targetH = (srcH * scale).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
            } else {
                decoded
            }

            val out = ByteArrayOutputStream()
            var quality = 84
            currentBitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            while (out.size() > MAX_COMPRESSED_ATTACHMENT_BYTES && quality > 50) {
                out.reset()
                quality -= 10
                currentBitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            }

            var downscaleAttempts = 0
            while (out.size() > MAX_COMPRESSED_ATTACHMENT_BYTES && downscaleAttempts < 5 && currentBitmap.width > 160 && currentBitmap.height > 160) {
                downscaleAttempts++
                val nextW = (currentBitmap.width * 0.65f).roundToInt().coerceAtLeast(120)
                val nextH = (currentBitmap.height * 0.65f).roundToInt().coerceAtLeast(120)
                currentBitmap = Bitmap.createScaledBitmap(currentBitmap, nextW, nextH, true)
                out.reset()
                currentBitmap.compress(Bitmap.CompressFormat.JPEG, 70, out)
            }

            val finalBytes = if (out.size() > 0) out.toByteArray() else rawBytes
            if (finalBytes.size > MAX_COMPRESSED_ATTACHMENT_BYTES) {
                return Result.failure(
                    OversizedAttachmentException("Compressed screenshot still exceeds the 2 MB upload limit.")
                )
            }

            Result.success(
                BugReportScreenshotAttachment(
                    id = attachmentId,
                    fileName = fileName.substringBeforeLast(".") + ".jpg",
                    mimeType = "image/jpeg",
                    compressedBytes = finalBytes,
                    originalSizeBytes = rawBytes.size,
                    width = currentBitmap.width,
                    height = currentBitmap.height
                )
            )
        } catch (e: Exception) {
            Result.failure(InvalidAttachmentException("Failed to process screenshot: ${e.message}"))
        }
    }

    suspend fun processUri(
        context: Context,
        uri: Uri,
        attachmentId: String = "att_${System.currentTimeMillis()}"
    ): Result<BugReportScreenshotAttachment> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri) ?: "image/jpeg"
            val bytes = resolver.openInputStream(uri)?.use { stream ->
                val buffer = ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = stream.read(chunk)
                    if (read == -1) break
                    total += read
                    if (total > MAX_RAW_ATTACHMENT_BYTES + 1024) {
                        return@withContext Result.failure(
                            OversizedAttachmentException("Screenshot exceeds the 10 MB maximum file size limit.")
                        )
                    }
                    buffer.write(chunk, 0, read)
                }
                buffer.toByteArray()
            } ?: return@withContext Result.failure(InvalidAttachmentException("Could not open selected image."))

            processImageBytes(
                rawBytes = bytes,
                mimeType = mimeType,
                fileName = uri.lastPathSegment ?: "screenshot.jpg",
                attachmentId = attachmentId
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

/**
 * Dedicated configuration for the Bug Reporting Telegram Bot.
 * Strictly isolated from `TelegramSupportConfig` (`TELEGRAM_BOT_TOKEN` / `TELEGRAM_SUPPORT_CHAT_ID`).
 */
data class BugReportConfig(
    val botToken: String = BuildConfig.BUG_REPORT_BOT_TOKEN.trim().removeSurrounding("\"").trim(),
    val chatId: Long? = BuildConfig.BUG_REPORT_CHAT_ID.trim().removeSurrounding("\"").trim().toLongOrNull(),
    val webhookSecret: String = BuildConfig.TELEGRAM_WEBHOOK_SECRET.trim().removeSurrounding("\"").trim(),
    private val customerSupportBotToken: String = BuildConfig.TELEGRAM_BOT_TOKEN.trim().removeSurrounding("\"").trim(),
    private val customerSupportChatId: Long? = BuildConfig.TELEGRAM_SUPPORT_CHAT_ID.trim().removeSurrounding("\"").trim().toLongOrNull()
) {

    fun isBotConfigured(): Boolean {
        return botToken.isNotBlank() &&
            botToken != "MY_BUG_REPORT_BOT_TOKEN" &&
            chatId != null &&
            chatId != 0L &&
            chatId != -1009999999999L
    }

    fun isConfigured(): Boolean = isBotConfigured()

    /**
     * Enforces complete separation between the Bug Report bot/group and the Customer Support bot/group.
     */
    fun validateIsolationFromCustomerSupport() {
        if (botToken.isNotBlank() &&
            botToken != "MY_BUG_REPORT_BOT_TOKEN" &&
            customerSupportBotToken.isNotBlank() &&
            customerSupportBotToken != "MY_TELEGRAM_BOT_TOKEN" &&
            botToken == customerSupportBotToken
        ) {
            throw SecurityException("Security Violation: BUG_REPORT_BOT_TOKEN must be completely separate from TELEGRAM_BOT_TOKEN.")
        }
        if (chatId != null &&
            chatId != 0L &&
            chatId != -1009999999999L &&
            customerSupportChatId != null &&
            customerSupportChatId != 0L &&
            customerSupportChatId != -1001234567890L &&
            (chatId == customerSupportChatId ||
                kotlin.math.abs(chatId) == kotlin.math.abs(customerSupportChatId) ||
                "-100${kotlin.math.abs(customerSupportChatId)}".toLongOrNull() == chatId ||
                "-100${kotlin.math.abs(chatId)}".toLongOrNull() == customerSupportChatId)
        ) {
            throw SecurityException("Security Violation: BUG_REPORT_CHAT_ID must be a dedicated group separate from TELEGRAM_SUPPORT_CHAT_ID.")
        }
    }
}

data class BugReportDeliveryResponse(
    val ok: Boolean,
    val messageId: Long? = null,
    val migratedToChatId: Long? = null,
    val errorDescription: String? = null
)

interface BugReportTransport {
    suspend fun sendHtmlMessage(
        botToken: String,
        chatId: Long,
        htmlText: String
    ): BugReportDeliveryResponse

    suspend fun sendPhotoAttachment(
        botToken: String,
        chatId: Long,
        attachment: BugReportScreenshotAttachment,
        captionHtml: String
    ): BugReportDeliveryResponse
}

/**
 * Reuses the existing [TelegramBotTransport] / [OkHttpTelegramBotTransport] infrastructure
 * from [SupportChatService] without introducing duplicate HTTP clients or separate relay servers.
 */
class OkHttpBugReportTransport(
    private val telegramTransport: TelegramBotTransport = OkHttpTelegramBotTransport()
) : BugReportTransport {

    override suspend fun sendHtmlMessage(
        botToken: String,
        chatId: Long,
        htmlText: String
    ): BugReportDeliveryResponse {
        val resp = telegramTransport.sendHtmlMessage(
            botToken = botToken,
            chatId = chatId,
            htmlText = htmlText
        )
        return BugReportDeliveryResponse(
            ok = resp.ok,
            messageId = resp.telegramMessageId,
            migratedToChatId = resp.migratedToChatId,
            errorDescription = resp.errorDescription
        )
    }

    override suspend fun sendPhotoAttachment(
        botToken: String,
        chatId: Long,
        attachment: BugReportScreenshotAttachment,
        captionHtml: String
    ): BugReportDeliveryResponse {
        val resp = telegramTransport.sendPhoto(
            botToken = botToken,
            chatId = chatId,
            fileName = attachment.fileName,
            mimeType = attachment.mimeType,
            photoBytes = attachment.compressedBytes,
            captionHtml = captionHtml
        )
        return BugReportDeliveryResponse(
            ok = resp.ok,
            messageId = resp.telegramMessageId,
            migratedToChatId = resp.migratedToChatId,
            errorDescription = resp.errorDescription
        )
    }
}

data class BugReportSubmissionRequest(
    val category: BugReportCategory,
    val shortDescription: String,
    val detailedDescription: String = "",
    val screenshots: List<BugReportScreenshotAttachment> = emptyList(),
    val diagnostics: BugReportDiagnostics,
    val userConsentConfirmed: Boolean,
    val idempotencyKey: String,
    val customSensitiveTerms: Collection<String> = emptyList()
)

data class BugReportSubmissionResult(
    val reportId: String,
    val deliveredMessageCount: Int,
    val uploadedScreenshotCount: Int,
    val attachmentWarning: String? = null,
    val deduplicated: Boolean = false
)

sealed class BugReportWebhookResult {
    data class Acknowledged(val updateId: Long, val chatId: Long, val detail: String) : BugReportWebhookResult()
    data class RejectedCrossGroupOrUnauthorized(val updateId: Long, val reason: String) : BugReportWebhookResult()
    data class IgnoredNonMessage(val updateId: Long, val reason: String) : BugReportWebhookResult()
}

/**
 * Independent Bug Reporting & Technical Issue Reporting Service.
 * Reuses the existing Telegram Bot API transport infrastructure while remaining strictly isolated
 * from `SupportChatService` (`TELEGRAM_BOT_TOKEN` / `TELEGRAM_SUPPORT_CHAT_ID`).
 */
class BugReportService(
    private val transport: BugReportTransport = OkHttpBugReportTransport(),
    private val configProvider: () -> BugReportConfig = { BugReportConfig() },
    private val backendBaseUrlProvider: () -> String = { BuildConfig.BACKEND_API_BASE_URL },
    private val authTokenProvider: suspend () -> String? = {
        runCatching {
            FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
        }.getOrNull()
    }
) {
    private val submitMutex = Mutex()
    private val submittedResultsByKey = ConcurrentHashMap<String, BugReportSubmissionResult>()
    private val submittedResultsByFingerprint = ConcurrentHashMap<String, Pair<Long, BugReportSubmissionResult>>()
    private val recentSubmissionTimestamps = ConcurrentHashMap.newKeySet<Long>()

    private fun normalizedBackendUrl(): String =
        backendBaseUrlProvider().trim().removeSurrounding("\"").trim().trimEnd('/')

    companion object {
        const val MAX_SHORT_DESCRIPTION_LENGTH = 300
        const val MAX_DETAILED_DESCRIPTION_LENGTH = 2000
        const val TELEGRAM_MAX_MESSAGE_LENGTH = 3900
        const val MAX_SUBMISSIONS_PER_MINUTE = 5
        const val MAX_TOTAL_REQUEST_BYTES = 6 * 1024 * 1024 // 6 MB total request limit
        private const val FINGERPRINT_DEDUP_WINDOW_MS = 60_000L
        private val secureRandom = SecureRandom()
        private val migratedBugSupergroupMap = ConcurrentHashMap<Long, Long>()

        fun registerMigratedBugSupergroup(oldChatId: Long, newSupergroupChatId: Long) {
            migratedBugSupergroupMap[oldChatId] = newSupergroupChatId
            migratedBugSupergroupMap[-kotlin.math.abs(oldChatId)] = newSupergroupChatId
            migratedBugSupergroupMap[kotlin.math.abs(oldChatId)] = newSupergroupChatId
        }

        fun resolveBugTargetChatId(configuredChatId: Long): Long {
            return migratedBugSupergroupMap[configuredChatId] ?: configuredChatId
        }

        fun generateReportId(nowMillis: Long = System.currentTimeMillis()): String {
            val dateFmt = SimpleDateFormat("yyyyMMdd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val datePart = dateFmt.format(Date(nowMillis))
            val hexChars = "0123456789ABCDEF"
            val randomSuffix = (1..4)
                .map { hexChars[secureRandom.nextInt(hexChars.length)] }
                .joinToString("")
            return "BUG-$datePart-$randomSuffix"
        }

        /**
         * Formats the bug report into one or more Telegram HTML messages with proper escaping.
         * Large diagnostic logs are split into follow-up messages carrying the same Report ID.
         */
        fun formatTelegramReportMessages(
            reportId: String,
            category: BugReportCategory,
            shortDescription: String,
            detailedDescription: String,
            diagnostics: BugReportDiagnostics,
            attachmentWarning: String? = null,
            customSensitiveTerms: Collection<String> = emptyList()
        ): List<String> {
            val safeReportId = DiagnosticSanitizer.escapeHtml(reportId.trim())
            val safeCategory = DiagnosticSanitizer.escapeHtml(category.englishLabel)
            val safeShortDesc = DiagnosticSanitizer.escapeHtml(
                DiagnosticSanitizer.sanitizeDiagnosticLog(shortDescription, customSensitiveTerms)
            )
            val safeDetailedDesc = DiagnosticSanitizer.escapeHtml(
                DiagnosticSanitizer.sanitizeDiagnosticLog(detailedDescription, customSensitiveTerms)
            )

            val primaryMessage = buildString {
                appendLine("━━━━━━━━━━━━━━━━━━")
                appendLine("🚨 <b>NEW BUG REPORT</b>")
                appendLine("━━━━━━━━━━━━━━━━━━")
                appendLine()
                appendLine("<b>Report ID:</b> <code>$safeReportId</code>")
                appendLine()
                appendLine("<b>Category:</b> $safeCategory")
                appendLine()
                appendLine("<b>Description:</b>")
                appendLine(safeShortDesc)

                if (safeDetailedDesc.isNotBlank()) {
                    appendLine()
                    appendLine("<b>Additional Details:</b>")
                    appendLine(safeDetailedDesc)
                }

                appendLine()
                appendLine("━━━━━━━━━━━━━━━━━━")
                appendLine("📱 <b>DEVICE INFORMATION</b>")
                appendLine()
                appendLine("<b>Device:</b> ${DiagnosticSanitizer.escapeHtml(diagnostics.deviceSummary)}")
                appendLine("<b>OS:</b> ${DiagnosticSanitizer.escapeHtml(diagnostics.osVersion)}")
                appendLine("<b>App Version:</b> ${DiagnosticSanitizer.escapeHtml(diagnostics.appVersion)}")
                appendLine("<b>Build:</b> ${DiagnosticSanitizer.escapeHtml(diagnostics.buildNumber)}")
                appendLine("<b>Package:</b> <code>${DiagnosticSanitizer.escapeHtml(diagnostics.packageId)}</code>")
                appendLine("<b>Language:</b> ${DiagnosticSanitizer.escapeHtml(diagnostics.language)}")
                appendLine("<b>Resolution:</b> ${DiagnosticSanitizer.escapeHtml(diagnostics.screenResolution)}")
                if (!diagnostics.availableStorage.isNullOrBlank()) {
                    appendLine("<b>Available Storage:</b> ${DiagnosticSanitizer.escapeHtml(diagnostics.availableStorage)}")
                }

                appendLine()
                appendLine("━━━━━━━━━━━━━━━━━━")
                appendLine("🔧 <b>TECHNICAL DIAGNOSTICS</b>")
                appendLine()
                if (!diagnostics.currentScreen.isNullOrBlank()) {
                    appendLine("<b>Screen:</b> ${DiagnosticSanitizer.escapeHtml(diagnostics.currentScreen)}")
                }
                appendLine("<b>Theme:</b> ${DiagnosticSanitizer.escapeHtml(diagnostics.selectedTheme)}")
                if (!diagnostics.sessionDurationFormatted.isNullOrBlank()) {
                    appendLine("<b>Session Uptime:</b> ${DiagnosticSanitizer.escapeHtml(diagnostics.sessionDurationFormatted)}")
                }
                if (!diagnostics.recentOperation.isNullOrBlank()) {
                    appendLine("<b>Operation:</b> ${DiagnosticSanitizer.escapeHtml(diagnostics.recentOperation)}")
                }
                if (!diagnostics.recentErrorType.isNullOrBlank()) {
                    appendLine("<b>Error Type:</b> ${DiagnosticSanitizer.escapeHtml(diagnostics.recentErrorType)}")
                }
                if (!diagnostics.recentErrorCode.isNullOrBlank()) {
                    appendLine("<b>Error Code:</b> ${DiagnosticSanitizer.escapeHtml(diagnostics.recentErrorCode)}")
                }
                if (!diagnostics.stackTraceSnippet.isNullOrBlank()) {
                    val safeStack = DiagnosticSanitizer.escapeHtml(
                        DiagnosticSanitizer.sanitizeDiagnosticLog(diagnostics.stackTraceSnippet, customSensitiveTerms)
                    ).take(700)
                    appendLine()
                    appendLine("<b>Stack Trace:</b>")
                    appendLine("<pre>$safeStack</pre>")
                }
                if (!attachmentWarning.isNullOrBlank()) {
                    appendLine()
                    appendLine("<b>Attachment Note:</b> ${DiagnosticSanitizer.escapeHtml(attachmentWarning)}")
                }

                appendLine()
                appendLine("━━━━━━━━━━━━━━━━━━")
                appendLine("🕒 <b>REPORT INFORMATION</b>")
                appendLine()
                appendLine("<b>Submitted:</b> ${DiagnosticSanitizer.escapeHtml(diagnostics.reportTimestampFormatted)}")
                appendLine("<b>Report ID:</b> <code>$safeReportId</code>")
                append("━━━━━━━━━━━━━━━━━━")
            }

            val messages = mutableListOf<String>()
            messages.add(primaryMessage.take(TELEGRAM_MAX_MESSAGE_LENGTH))

            if (diagnostics.recentLogs.isNotEmpty()) {
                val logLines = diagnostics.recentLogs.takeLast(15).map { log ->
                    val safeMsg = DiagnosticSanitizer.escapeHtml(
                        DiagnosticSanitizer.sanitizeDiagnosticLog(log.message, customSensitiveTerms)
                    )
                    val safeType = DiagnosticSanitizer.escapeHtml(log.errorType)
                    val codePart = log.errorCode?.let { " [${DiagnosticSanitizer.escapeHtml(it)}]" }.orEmpty()
                    "• <b>$safeType</b>$codePart: $safeMsg"
                }

                val currentChunk = StringBuilder()
                currentChunk.appendLine("━━━━━━━━━━━━━━━━━━")
                currentChunk.appendLine("📋 <b>DIAGNOSTIC LOGS</b> (<code>$safeReportId</code>)")
                currentChunk.appendLine("━━━━━━━━━━━━━━━━━━")

                for (line in logLines) {
                    if (currentChunk.length + line.length + 2 > TELEGRAM_MAX_MESSAGE_LENGTH) {
                        messages.add(currentChunk.toString().trimEnd())
                        currentChunk.clear()
                        currentChunk.appendLine("📋 <b>DIAGNOSTIC LOGS CONT.</b> (<code>$safeReportId</code>)")
                    }
                    currentChunk.appendLine(line)
                }
                if (currentChunk.isNotBlank()) {
                    messages.add(currentChunk.toString().trimEnd())
                }
            }

            return messages
        }
    }

    /**
     * Dedicated JSON endpoint handler for submitting bug reports over a serialized JSON payload.
     * Validates request-size limits, parses fields, and delegates to [submitBugReport].
     */
    suspend fun handleBugReportSubmissionEndpoint(
        rawBodyJson: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Result<BugReportSubmissionResult> {
        val rawByteSize = rawBodyJson.toByteArray(Charsets.UTF_8).size
        if (rawByteSize > MAX_TOTAL_REQUEST_BYTES) {
            return Result.failure(
                OversizedAttachmentException("Bug report payload ($rawByteSize bytes) exceeds the maximum request limit of $MAX_TOTAL_REQUEST_BYTES bytes.")
            )
        }
        return try {
            val json = JSONObject(rawBodyJson)
            val categoryKey = json.optString("category", BugReportCategory.BUG_UNEXPECTED_BEHAVIOR.id)
            val category = BugReportCategory.entries.firstOrNull {
                it.id.equals(categoryKey, ignoreCase = true) || it.englishLabel.equals(categoryKey, ignoreCase = true)
            } ?: BugReportCategory.BUG_UNEXPECTED_BEHAVIOR

            val shortDescription = json.optString("shortDescription", "")
            val detailedDescription = json.optString("detailedDescription", "")
            val userConsentConfirmed = json.optBoolean("userConsentConfirmed", false)
            val idempotencyKey = json.optString("idempotencyKey", "")

            val diagObj = json.optJSONObject("diagnostics") ?: JSONObject()
            val diagnostics = BugReportDiagnostics(
                appName = diagObj.optString("appName", "Home Medicine Cabinet"),
                appVersion = diagObj.optString("appVersion", BuildConfig.VERSION_NAME),
                buildNumber = diagObj.optString("buildNumber", BuildConfig.VERSION_CODE.toString()),
                packageId = diagObj.optString("packageId", BuildConfig.APPLICATION_ID),
                language = diagObj.optString("language", "English"),
                deviceManufacturer = diagObj.optString("deviceManufacturer", Build.MANUFACTURER ?: "Android"),
                deviceModel = diagObj.optString("deviceModel", Build.MODEL ?: "Device"),
                osName = "Android",
                osVersion = diagObj.optString("osVersion", "Android ${Build.VERSION.RELEASE ?: ""}"),
                screenResolution = diagObj.optString("screenResolution", "1080x2400"),
                availableStorage = diagObj.optString("availableStorage", "").takeIf { it.isNotBlank() },
                currentScreen = diagObj.optString("currentScreen", "").takeIf { it.isNotBlank() },
                selectedTheme = diagObj.optString("selectedTheme", "System Default"),
                reportTimestampFormatted = diagObj.optString("reportTimestampFormatted", "UTC"),
                sessionDurationFormatted = diagObj.optString("sessionDurationFormatted", "").takeIf { it.isNotBlank() }
            )

            submitBugReport(
                request = BugReportSubmissionRequest(
                    category = category,
                    shortDescription = shortDescription,
                    detailedDescription = detailedDescription,
                    diagnostics = diagnostics,
                    userConsentConfirmed = userConsentConfirmed,
                    idempotencyKey = idempotencyKey
                ),
                nowMillis = nowMillis
            )
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Malformed bug report JSON payload: ${e.message}"))
        }
    }

    /**
     * Independent webhook handler for the dedicated Bug Reporting Telegram Bot (`BUG_REPORT_BOT_TOKEN`).
     *
     * Note: Because Telegram associates a webhook registration (`setWebhook`) with an individual bot token,
     * outbound bug report delivery (`sendMessage` / `sendPhoto`) does NOT require a webhook. However, if a
     * webhook is registered for the bug-reporting bot, this handler verifies `X-Telegram-Bot-Api-Secret-Token`,
     * enforces that updates originate exclusively from `BUG_REPORT_CHAT_ID` (never `TELEGRAM_SUPPORT_CHAT_ID`),
     * and handles supergroup migration events independently of customer support.
     */
    suspend fun handleBugReportWebhookRequest(
        headers: Map<String, String>,
        rawBodyJson: String
    ): BugReportWebhookResult = submitMutex.withLock {
        val config = configProvider()
        config.validateIsolationFromCustomerSupport()

        val expectedSecret = config.webhookSecret.trim()
        val providedSecret = headers.entries
            .firstOrNull { it.key.equals(SupportChatService.HEADER_TELEGRAM_SECRET_TOKEN, ignoreCase = true) }
            ?.value
            ?.trim()

        if (expectedSecret.isBlank() || providedSecret.isNullOrBlank() || providedSecret != expectedSecret) {
            throw WebhookAuthenticationException(
                "Invalid or missing ${SupportChatService.HEADER_TELEGRAM_SECRET_TOKEN} header on bug report webhook."
            )
        }

        val updateJson = try {
            JSONObject(rawBodyJson)
        } catch (e: Exception) {
            throw IllegalArgumentException("Malformed Telegram update JSON payload: ${e.message}")
        }

        val updateId = updateJson.optLong("update_id", -1L)
        val messageObj = updateJson.optJSONObject("message")
            ?: updateJson.optJSONObject("edited_message")
            ?: return@withLock BugReportWebhookResult.IgnoredNonMessage(updateId, "Update contains no message object.")

        val chatId = messageObj.optJSONObject("chat")?.optLong("id")
        val configuredBugChatId = config.chatId
        val resolvedBugChatId = configuredBugChatId?.let { resolveBugTargetChatId(it) }

        val isBugGroupMatch = configuredBugChatId != null && chatId != null && (
            chatId == configuredBugChatId ||
                chatId == -kotlin.math.abs(configuredBugChatId) ||
                kotlin.math.abs(chatId) == kotlin.math.abs(configuredBugChatId) ||
                (resolvedBugChatId != null && chatId == resolvedBugChatId)
            )

        if (!isBugGroupMatch) {
            return@withLock BugReportWebhookResult.RejectedCrossGroupOrUnauthorized(
                updateId = updateId,
                reason = "Update chat_id ($chatId) does not match dedicated BUG_REPORT_CHAT_ID ($configuredBugChatId)."
            )
        }

        val migrateToChatId = messageObj.optLong("migrate_to_chat_id", 0L).takeIf { it != 0L }
        if (migrateToChatId != null) {
            registerMigratedBugSupergroup(configuredBugChatId, migrateToChatId)
        }

        BugReportWebhookResult.Acknowledged(
            updateId = updateId,
            chatId = chatId!!,
            detail = "Processed update for dedicated bug-reporting group."
        )
    }

    suspend fun submitBugReport(
        request: BugReportSubmissionRequest,
        nowMillis: Long = System.currentTimeMillis()
    ): Result<BugReportSubmissionResult> = submitMutex.withLock {
        try {
            // 1. Validate explicit user consent
            if (!request.userConsentConfirmed) {
                return Result.failure(
                    SecurityException("Explicit user consent is required before submitting a bug report.")
                )
            }

            // 2. Validate required fields & sanitize user-provided content
            val cleanShort = DiagnosticSanitizer.sanitizeDiagnosticLog(
                request.shortDescription,
                request.customSensitiveTerms
            ).take(MAX_SHORT_DESCRIPTION_LENGTH)
            if (cleanShort.isBlank()) {
                return Result.failure(
                    IllegalArgumentException("Short description is required.")
                )
            }

            val cleanDetailed = DiagnosticSanitizer.sanitizeDiagnosticLog(
                request.detailedDescription,
                request.customSensitiveTerms
            ).take(MAX_DETAILED_DESCRIPTION_LENGTH)

            // 3. Validate screenshot attachment limits & total request size limit
            if (request.screenshots.size > BugReportAttachmentProcessor.MAX_ATTACHMENTS_PER_REPORT) {
                return Result.failure(
                    IllegalArgumentException("A maximum of ${BugReportAttachmentProcessor.MAX_ATTACHMENTS_PER_REPORT} screenshots can be attached.")
                )
            }
            var totalPayloadBytes = cleanShort.toByteArray(Charsets.UTF_8).size +
                cleanDetailed.toByteArray(Charsets.UTF_8).size
            for (att in request.screenshots) {
                if (att.compressedBytes.isEmpty()) {
                    return Result.failure(InvalidAttachmentException("Attached screenshot '${att.fileName}' is empty."))
                }
                if (att.compressedBytes.size > BugReportAttachmentProcessor.MAX_COMPRESSED_ATTACHMENT_BYTES) {
                    return Result.failure(
                        OversizedAttachmentException("Attached screenshot '${att.fileName}' exceeds the maximum allowed size.")
                    )
                }
                totalPayloadBytes += att.compressedBytes.size
            }
            if (totalPayloadBytes > MAX_TOTAL_REQUEST_BYTES) {
                return Result.failure(
                    OversizedAttachmentException("Total bug report size ($totalPayloadBytes bytes) exceeds the 6 MB maximum request limit.")
                )
            }

            // 4. Idempotency / duplicate submission prevention (by idempotencyKey and content fingerprint)
            val cleanIdempotencyKey = request.idempotencyKey.trim()
            if (cleanIdempotencyKey.isNotBlank()) {
                val existing = submittedResultsByKey[cleanIdempotencyKey]
                if (existing != null) {
                    return Result.success(existing.copy(deduplicated = true))
                }
            }

            submittedResultsByFingerprint.entries.removeIf { nowMillis - it.value.first > FINGERPRINT_DEDUP_WINDOW_MS }
            val contentFingerprint = "${request.category.id}|${cleanShort.lowercase(Locale.US)}|${cleanDetailed.lowercase(Locale.US)}|${request.screenshots.size}"
            val recentDuplicate = submittedResultsByFingerprint[contentFingerprint]
            if (recentDuplicate != null && nowMillis - recentDuplicate.first <= FINGERPRINT_DEDUP_WINDOW_MS) {
                return Result.success(recentDuplicate.second.copy(deduplicated = true))
            }

            // 5. Spam / abuse rate limiting
            recentSubmissionTimestamps.removeIf { nowMillis - it > 60_000L }
            if (recentSubmissionTimestamps.size >= MAX_SUBMISSIONS_PER_MINUTE) {
                return Result.failure(
                    IllegalStateException("Too many bug reports submitted recently. Please wait a moment and try again.")
                )
            }

            // 6. Validate configuration and strict separation from customer support
            val config = configProvider()
            config.validateIsolationFromCustomerSupport()

            val reportId = generateReportId(nowMillis)
            val backendUrl = normalizedBackendUrl()
            if (transport is OkHttpBugReportTransport && backendUrl.isNotBlank()) {
                val formattedMessages = formatTelegramReportMessages(
                    reportId = reportId,
                    category = request.category,
                    shortDescription = cleanShort,
                    detailedDescription = cleanDetailed,
                    diagnostics = request.diagnostics,
                    attachmentWarning = null,
                    customSensitiveTerms = request.customSensitiveTerms
                )
                val idToken = authTokenProvider()
                val relayResp = withContext(Dispatchers.IO) {
                    val payload = JSONObject().apply {
                        put("reportId", reportId)
                        put("category", request.category.id)
                        put("shortDescription", cleanShort)
                        put("detailedDescription", cleanDetailed)
                        put("userConsentConfirmed", true)
                        put("formattedMessages", JSONArray(formattedMessages))
                        val screenshotArr = JSONArray()
                        for (att in request.screenshots) {
                            screenshotArr.put(
                                JSONObject().apply {
                                    put("fileName", att.fileName)
                                    put("mimeType", att.mimeType)
                                    put("base64", Base64.encodeToString(att.compressedBytes, Base64.NO_WRAP))
                                }
                            )
                        }
                        put("screenshots", screenshotArr)
                    }
                    val reqBuilder = Request.Builder()
                        .url("$backendUrl/telegram/bug-reports")
                        .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    if (!idToken.isNullOrBlank()) {
                        reqBuilder.addHeader("Authorization", "Bearer $idToken")
                    }
                    OkHttpTelegramBotTransport.SharedClient.newCall(reqBuilder.build()).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        val json = runCatching { JSONObject(raw) }.getOrNull() ?: JSONObject()
                        if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                            throw IllegalStateException(
                                json.optString("message", "Failed to relay bug report via backend (HTTP ${resp.code}).")
                            )
                        }
                        BugReportSubmissionResult(
                            reportId = json.optString("reportId", reportId),
                            deliveredMessageCount = json.optInt("deliveredMessageCount", formattedMessages.size),
                            uploadedScreenshotCount = json.optInt("uploadedScreenshotCount", 0)
                        )
                    }
                }
                if (cleanIdempotencyKey.isNotBlank()) {
                    submittedResultsByKey[cleanIdempotencyKey] = relayResp
                }
                submittedResultsByFingerprint[contentFingerprint] = nowMillis to relayResp
                recentSubmissionTimestamps.add(nowMillis)
                return Result.success(relayResp)
            }

            if (!config.isConfigured()) {
                return Result.failure(
                    IllegalStateException("Bug report service is not configured. Set BACKEND_API_BASE_URL or Bug Report Telegram Secrets.")
                )
            }

            var uploadedPhotos = 0
            var attachmentWarning: String? = null

            // 7. Forward report exclusively through BUG_REPORT_BOT_TOKEN to BUG_REPORT_CHAT_ID
            val configuredChatId = config.chatId!!
            var targetChatId = resolveBugTargetChatId(configuredChatId)

            // Upload optional screenshots first so any upload failure can be noted in the text report
            if (request.screenshots.isNotEmpty()) {
                val captionHtml = buildString {
                    appendLine("🖼 <b>Bug Report Screenshot</b>")
                    appendLine("<b>Report ID:</b> <code>${DiagnosticSanitizer.escapeHtml(reportId)}</code>")
                    append("<b>Category:</b> ${DiagnosticSanitizer.escapeHtml(request.category.englishLabel)}")
                }
                for (screenshot in request.screenshots) {
                    var photoResp = transport.sendPhotoAttachment(
                        botToken = config.botToken,
                        chatId = targetChatId,
                        attachment = screenshot,
                        captionHtml = captionHtml
                    )
                    if (!photoResp.ok && photoResp.migratedToChatId != null) {
                        val migratedId = photoResp.migratedToChatId
                        registerMigratedBugSupergroup(configuredChatId, migratedId)
                        targetChatId = migratedId
                        photoResp = transport.sendPhotoAttachment(
                            botToken = config.botToken,
                            chatId = targetChatId,
                            attachment = screenshot,
                            captionHtml = captionHtml
                        )
                    }
                    if (!photoResp.ok && configuredChatId > 0) {
                        val supergroupCandidate = "-100$configuredChatId".toLongOrNull() ?: -configuredChatId
                        photoResp = transport.sendPhotoAttachment(
                            botToken = config.botToken,
                            chatId = supergroupCandidate,
                            attachment = screenshot,
                            captionHtml = captionHtml
                        )
                        if (photoResp.ok) {
                            registerMigratedBugSupergroup(configuredChatId, supergroupCandidate)
                            targetChatId = supergroupCandidate
                        }
                    }
                    if (photoResp.ok) {
                        uploadedPhotos++
                    } else {
                        attachmentWarning = "Screenshot attachment (${screenshot.fileName}) could not be uploaded; text report submitted."
                    }
                }
            }

            val formattedMessages = formatTelegramReportMessages(
                reportId = reportId,
                category = request.category,
                shortDescription = cleanShort,
                detailedDescription = cleanDetailed,
                diagnostics = request.diagnostics,
                attachmentWarning = attachmentWarning,
                customSensitiveTerms = request.customSensitiveTerms
            )

            var deliveredCount = 0
            for (htmlMessage in formattedMessages) {
                val (resp, resolvedChatId) = sendWithSupergroupFallback(
                    botToken = config.botToken,
                    configuredChatId = configuredChatId,
                    initialTargetChatId = targetChatId,
                    htmlText = htmlMessage
                )
                targetChatId = resolvedChatId
                if (!resp.ok) {
                    return Result.failure(
                        IllegalStateException(resp.errorDescription ?: "Failed to deliver bug report to Telegram.")
                    )
                }
                deliveredCount++
            }

            val finalResult = BugReportSubmissionResult(
                reportId = reportId,
                deliveredMessageCount = deliveredCount,
                uploadedScreenshotCount = uploadedPhotos,
                attachmentWarning = attachmentWarning
            )
            if (cleanIdempotencyKey.isNotBlank()) {
                submittedResultsByKey[cleanIdempotencyKey] = finalResult
            }
            submittedResultsByFingerprint[contentFingerprint] = nowMillis to finalResult
            recentSubmissionTimestamps.add(nowMillis)
            return Result.success(finalResult)
        } catch (e: SecurityException) {
            return Result.failure(e)
        } catch (e: IllegalArgumentException) {
            return Result.failure(e)
        } catch (e: Exception) {
            return Result.failure(e)
        }
    }

    private suspend fun sendWithSupergroupFallback(
        botToken: String,
        configuredChatId: Long,
        initialTargetChatId: Long,
        htmlText: String
    ): Pair<BugReportDeliveryResponse, Long> {
        var targetChatId = initialTargetChatId
        var resp = transport.sendHtmlMessage(botToken, targetChatId, htmlText)

        if (!resp.ok && resp.migratedToChatId != null) {
            val migratedId = resp.migratedToChatId
            registerMigratedBugSupergroup(configuredChatId, migratedId)
            targetChatId = migratedId
            resp = transport.sendHtmlMessage(botToken, targetChatId, htmlText)
        }
        if (!resp.ok && configuredChatId > 0) {
            val negativeId = -configuredChatId
            resp = transport.sendHtmlMessage(botToken, negativeId, htmlText)
            if (resp.ok) {
                registerMigratedBugSupergroup(configuredChatId, negativeId)
                return resp to negativeId
            }
            if (resp.migratedToChatId != null) {
                val migratedId = resp.migratedToChatId
                registerMigratedBugSupergroup(configuredChatId, migratedId)
                targetChatId = migratedId
                resp = transport.sendHtmlMessage(botToken, targetChatId, htmlText)
                if (resp.ok) return resp to targetChatId
            }
            val supergroupId = "-100$configuredChatId".toLongOrNull()
            if (supergroupId != null) {
                resp = transport.sendHtmlMessage(botToken, supergroupId, htmlText)
                if (resp.ok) {
                    registerMigratedBugSupergroup(configuredChatId, supergroupId)
                    return resp to supergroupId
                }
            }
        }
        return resp to targetChatId
    }
}

