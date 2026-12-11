package com.example.ui.tutorial

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.QuestionAnswer
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.ui.graphics.vector.ImageVector
import org.json.JSONObject
import java.util.Locale

/**
 * Real application destinations that interactive tutorial shortcuts can open.
 */
enum class TutorialActionDestination(val route: String) {
    HOME_DASHBOARD("home"),
    ADD_MEDICINE("add_medicine"),
    SCAN_BOX("scan_box"),
    MEDICINE_LIST_ALL("medicine_list/total"),
    MEDICINE_LIST_EXPIRING("medicine_list/expiring"),
    MEDICINE_LIST_EXPIRED("medicine_list/expired"),
    MEDICATION_SCHEDULES("medication_schedule"),
    REFILL_NEEDED("refill_needed"),
    ONE_TIME_MEDICATIONS("one_time_medications"),
    CATEGORIES("categories"),
    PRINT_EXPORT("print"),
    NOTIFICATIONS("notifications"),
    SETTINGS("settings"),
    PREMIUM_SUBSCRIPTION("premium_subscription"),
    AI_SEARCH("aisearch"),
    AI_VOICE_SEARCH("voice"),
    HELP_CENTER("help_center"),
    BUG_REPORT("bug_report")
}

data class TutorialStepItem(
    val stepNumber: Int,
    val title: String,
    val description: String
)

enum class TutorialCalloutType {
    TIP,
    IMPORTANT_NOTE
}

data class TutorialCallout(
    val type: TutorialCalloutType,
    val title: String,
    val descriptionOrBody: String
) {
    val body: String
        get() = descriptionOrBody
}

data class TutorialFaqItem(
    val id: String,
    val question: String,
    val answer: String,
    val actionDestination: TutorialActionDestination? = null,
    val actionLabel: String? = null
)

data class TutorialActionShortcut(
    val id: String,
    val destination: TutorialActionDestination,
    val label: String,
    val icon: ImageVector
)

data class TutorialSectionModel(
    val id: String,
    val icon: ImageVector,
    val title: String,
    val shortDescription: String,
    val introduction: String,
    val visualWorkflowSteps: List<String>,
    val steps: List<TutorialStepItem>,
    val tips: List<TutorialCallout>,
    val importantNotes: List<TutorialCallout>,
    val faqItems: List<TutorialFaqItem> = emptyList(),
    val actionShortcuts: List<TutorialActionShortcut> = emptyList(),
    val relatedSectionIds: List<String> = emptyList(),
    val searchKeywords: List<String> = emptyList()
) {
    val topicCount: Int
        get() = if (faqItems.isNotEmpty()) faqItems.size else steps.size

    fun matchesSearch(rawQuery: String): Boolean {
        val q = rawQuery.trim().lowercase(Locale.ROOT)
        if (q.isBlank()) return true
        val terms = q.split(Regex("\\s+")).filter { it.isNotBlank() }
        val searchableBlob = buildString {
            append(title).append(' ')
            append(shortDescription).append(' ')
            append(introduction).append(' ')
            visualWorkflowSteps.forEach { append(it).append(' ') }
            steps.forEach {
                append(it.title).append(' ')
                append(it.description).append(' ')
            }
            tips.forEach {
                append(it.title).append(' ')
                append(it.body).append(' ')
            }
            importantNotes.forEach {
                append(it.title).append(' ')
                append(it.body).append(' ')
            }
            faqItems.forEach {
                append(it.question).append(' ')
                append(it.answer).append(' ')
            }
            searchKeywords.forEach { append(it).append(' ') }
        }.lowercase(Locale.ROOT)

        return terms.all { term -> searchableBlob.contains(term) }
    }
}

/**
 * Centralized, localizable catalog of tutorial sections and ARB string resolver.
 * Supports full English (LTR) and Arabic (RTL) user guides covering all implemented features.
 */
object TutorialContentCatalog {

    private const val PREFS_NAME = "tutorial_progress_prefs"
    private const val KEY_EXPLORED_IDS = "explored_section_ids"

    fun getActiveLanguageCode(context: Context): String {
        val appCompatTag = try {
            AppCompatDelegate.getApplicationLocales().toLanguageTags()
        } catch (_: Exception) {
            ""
        }
        val activeLang = if (appCompatTag.isNotBlank()) {
            appCompatTag
        } else {
            context.resources.configuration.locales[0]?.language ?: Locale.getDefault().language
        }
        val lower = activeLang.lowercase(Locale.ROOT)
        return when {
            lower.startsWith("ar") -> "ar"
            lower.startsWith("fr") -> "fr"
            lower.startsWith("de") -> "de"
            else -> "en"
        }
    }

    fun isArabicLocale(context: Context): Boolean {
        return getActiveLanguageCode(context) == "ar"
    }

    fun loadArbBundle(context: Context, isArabic: Boolean): Map<String, String> {
        val assetPath = if (isArabic) "l10n/app_ar.arb" else "l10n/app_en.arb"
        return try {
            val jsonText = context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(jsonText)
            val map = mutableMapOf<String, String>()
            val keys = json.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                if (!k.startsWith("@")) {
                    map[k] = json.optString(k, "")
                }
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun getExploredSectionIds(context: Context): Set<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_EXPLORED_IDS, emptySet())?.toSet() ?: emptySet()
    }

    fun markSectionExplored(context: Context, sectionId: String): Set<String> {
        val current = getExploredSectionIds(context).toMutableSet()
        current.add(sectionId)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_EXPLORED_IDS, current)
            .apply()
        return current
    }

    fun getSections(
        context: Context,
        forceArabic: Boolean? = null,
        forceLanguageCode: String? = null
    ): List<TutorialSectionModel> {
        val langCode = when {
            !forceLanguageCode.isNullOrBlank() -> forceLanguageCode.lowercase(Locale.ROOT)
            forceArabic == true -> "ar"
            forceArabic == false -> "en"
            else -> getActiveLanguageCode(context)
        }
        return when {
            langCode.startsWith("ar") -> buildArabicSections()
            langCode.startsWith("fr") -> TutorialContentCatalogFrDe.buildFrenchSections()
            langCode.startsWith("de") -> TutorialContentCatalogFrDe.buildGermanSections()
            else -> buildEnglishSections()
        }
    }

    private fun buildEnglishSections(): List<TutorialSectionModel> = listOf(
        // A. Getting Started
        TutorialSectionModel(
            id = "getting_started",
            icon = Icons.Default.Home,
            title = "Getting Started",
            shortDescription = "Understand the Home Dashboard, main navigation menu, and how your cabinet is organized.",
            introduction = "Home Medicine Cabinet helps you organize household medications, monitor expiration dates, schedule daily dose reminders, track refills, and scan medicine packaging—all from an offline-first interface.",
            visualWorkflowSteps = listOf(
                "Home Dashboard",
                "Status Cards",
                "Main Menu",
                "Quick Actions"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Explore the Home Dashboard",
                    description = "The top of the Home Dashboard displays three summary cards—Total Medicines, Expiring Soon, and Expired. Tap any card to open a filtered list of those medicines."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Monitor Refill & One-Time Banners",
                    description = "Directly below the summary cards, dedicated banners let you view Refill Needed medicines (depleted refillable items) and One-Time Medications."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Use the Main Navigation Menu",
                    description = "Tap the menu button in the top-right corner of the Dashboard to open the navigation drawer. From there you can access Add Medicine, Multi-Side Box Scanner, Medication Schedule, Categories, Export & Print, Settings, Tutorial, Report a Bug, and Pro features."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "Check Alerts & Settings",
                    description = "Tap the bell icon on the Dashboard to inspect expiration notifications, or open Settings from the Menu to customize your theme, language, and expiry warning window."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "First-Time Setup Tip",
                    descriptionOrBody = "Start by registering 2–3 medicines you use regularly, then configure your preferred Near-Expiration Warning Period in Settings."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Informational & Organizational Tool",
                    descriptionOrBody = "Home Medicine Cabinet organizes the records you enter; it does not replace professional medical advice from your doctor or pharmacist."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_open_dashboard",
                    destination = TutorialActionDestination.HOME_DASHBOARD,
                    label = "Open Home Dashboard",
                    icon = Icons.Default.Home
                ),
                TutorialActionShortcut(
                    id = "shortcut_open_settings_from_start",
                    destination = TutorialActionDestination.SETTINGS,
                    label = "Open Settings",
                    icon = Icons.Default.Settings
                )
            ),
            relatedSectionIds = listOf("managing_medicines", "expiry_tracking", "settings_personalization"),
            searchKeywords = listOf(
                "getting started", "home", "dashboard", "menu", "navigation", "beginner", "overview",
                "البداية", "الرئيسية", "القائمة", "التنقل"
            )
        ),

        // B. Managing Medicines
        TutorialSectionModel(
            id = "managing_medicines",
            icon = Icons.Default.Medication,
            title = "Managing Medicines",
            shortDescription = "Add new medicines, understand required vs. optional fields, edit quantities, and manage details.",
            introduction = "Every medicine in your cabinet stores both general drug information (trade name, scientific name, form, strength) and package inventory details (remaining quantity, batch number, expiry date, and storage location).",
            visualWorkflowSteps = listOf(
                "Tap Add Medicine",
                "Enter Required Fields",
                "Choose Refill Type",
                "Save to Cabinet"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Open Add Medicine",
                    description = "Tap 'Add Medicine' on the Home Dashboard or inside the Main Menu to open the registration form."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Complete Required Fields",
                    description = "Enter the Trade Name, Remaining Quantity (1 or more), a future Expiration Date, Refill Classification (Refillable vs. One-Time), Prescribed Dosage, and Administration Route."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Fill Optional Clinical & Storage Fields",
                    description = "Optionally record the Scientific/Active Ingredient Name, Strength (e.g., 500mg), Dosage Form (Tablets, Capsules, Syrup, Cream, Spray, Drops, Injections), Manufacturer, Batch Number, Storage Location, Refrigeration toggle, Therapeutic Categories, and Personal Notes."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "View, Edit, or Delete a Medicine",
                    description = "Tap any medicine card on the Dashboard or Medicine List to open Medicine Details. From there you can adjust remaining quantity, edit medicine attributes, schedule reminders, view online drug info, or delete the record."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Refrigeration Auto-Fill",
                    descriptionOrBody = "Turning on 'Needs Refrigeration' automatically sets the storage location to Refrigerator if you haven't typed a custom location."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Future Expiry Validation",
                    descriptionOrBody = "When adding a brand-new medicine, the app requires a future expiration date so already-expired packages are not accidentally added to active stock."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_add_medicine",
                    destination = TutorialActionDestination.ADD_MEDICINE,
                    label = "Open Add Medicine",
                    icon = Icons.Default.AddCircleOutline
                ),
                TutorialActionShortcut(
                    id = "shortcut_view_all_medicines",
                    destination = TutorialActionDestination.MEDICINE_LIST_ALL,
                    label = "View All Medicines",
                    icon = Icons.Default.Medication
                )
            ),
            relatedSectionIds = listOf("scanning_identification", "expiry_tracking", "refill_management"),
            searchKeywords = listOf(
                "add medicine", "edit", "delete", "trade name", "scientific name", "active ingredient",
                "strength", "form", "batch", "quantity", "storage", "refrigeration", "إضافة دواء", "تعديل", "حذف"
            )
        ),

        // C. Medicine Expiry Tracking
        TutorialSectionModel(
            id = "expiry_tracking",
            icon = Icons.Default.AccessTime,
            title = "Medicine Expiry Tracking",
            shortDescription = "Track expiration dates, understand status badges, and customize your warning period.",
            introduction = "Home Medicine Cabinet continuously evaluates recorded expiration dates to warn you before medicines expire and automatically blocks expired medicines from active dosing schedules.",
            visualWorkflowSteps = listOf(
                "Valid (Green)",
                "Expiring Soon (Orange)",
                "Expired (Red)",
                "Safety Block Active"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Recognize Expiry Status Indicators",
                    description = "Medicines are color-coded across the Dashboard and lists: Green (Available/Valid), Orange (Expiring Soon within your configured warning window), and Red (Expired on or after the expiration date)."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Filter Expiring or Expired Items",
                    description = "Tap the 'Expiring Soon' or 'Expired' summary card on the Home Dashboard to inspect only the medicines that need attention."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Customize the Warning Window",
                    description = "Open Settings -> Near-Expiration Warning Period to choose a preset (3, 7, 14, or 30 days) or enter any custom number of days between 1 and 365."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "Review Expiration Alerts",
                    description = "Tap the Notifications bell icon on the Dashboard to view generated expiration alerts and safety warnings."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Automatic Refresh on Resume",
                    descriptionOrBody = "Whenever you open or return to the app, expiration statuses and dashboard counts refresh automatically."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Expired Medicine Safety Protections",
                    descriptionOrBody = "When a medicine reaches its expiration date, the app suspends future reminders for that medicine and prevents marking doses as taken. Safely dispose of expired medicines according to local pharmacy guidelines."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_expiring_soon",
                    destination = TutorialActionDestination.MEDICINE_LIST_EXPIRING,
                    label = "View Expiring Soon",
                    icon = Icons.Default.AccessTime
                ),
                TutorialActionShortcut(
                    id = "shortcut_notifications",
                    destination = TutorialActionDestination.NOTIFICATIONS,
                    label = "Open Alerts",
                    icon = Icons.Default.NotificationsActive
                )
            ),
            relatedSectionIds = listOf("settings_personalization", "schedules_reminders"),
            searchKeywords = listOf(
                "expiry", "expiration", "expired", "expiring soon", "warning period", "days", "alert",
                "الصلاحية", "منتهي", "قريب الانتهاء", "تنبيهات"
            )
        ),

        // D. Medicine Schedules and Reminders
        TutorialSectionModel(
            id = "schedules_reminders",
            icon = Icons.Default.EventRepeat,
            title = "Medicine Schedules & Reminders",
            shortDescription = "Create daily or interval routines, configure reminder times, and log taken or skipped doses.",
            introduction = "Build structured medication routines for medicines already registered in your cabinet, with native Android notifications, daily timelines, calendar views, and dose history logs.",
            visualWorkflowSteps = listOf(
                "Select Medicine",
                "Set Frequency & Times",
                "Receive Notification",
                "Mark Taken / Skip"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Create a New Schedule",
                    description = "Open Medication Schedule from the Dashboard or Menu and tap the '+' button (or tap 'Schedule Reminder' inside a Medicine Detail page). Select an unexpired medicine with available stock."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Configure Frequency & Time Slots",
                    description = "Choose Daily, Specific Days of the Week, or an Interval (Every N Days). Add one or more reminder times per day and specify the prescribed dosage and instructions for each slot."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Track Daily Timeline, Calendar & History",
                    description = "Use the tabs in Medication Schedule to view Today's Timeline, browse upcoming or past dates on the Calendar, manage active/paused Routines, or inspect your Dose History."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "Respond to Reminders & Deduct Stock",
                    description = "When a reminder notification arrives (or from the Daily Timeline), mark the dose as Taken, Skipped, or Snoozed. Marking a dose as Taken can automatically deduct the dose from your remaining package quantity."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Inventory Sufficiency Warnings",
                    descriptionOrBody = "The Schedule screen calculates whether your remaining stock is sufficient to cover upcoming scheduled doses and warns you when supplies run low."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Follow Your Prescription",
                    descriptionOrBody = "The app records the schedule and dosage you enter; it does not calculate or recommend medical dosages. If reminders do not appear, verify that Android notification permissions are granted."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_open_schedules",
                    destination = TutorialActionDestination.MEDICATION_SCHEDULES,
                    label = "Open Medication Schedules",
                    icon = Icons.Default.EventRepeat
                )
            ),
            relatedSectionIds = listOf("expiry_tracking", "refill_management", "troubleshooting_faq"),
            searchKeywords = listOf(
                "schedule", "reminder", "alarm", "notification", "dose", "taken", "skip", "snooze", "calendar", "routine",
                "جدول", "تذكير", "جرعة", "مواعيد", "منبه"
            )
        ),

        // E. Refill Management
        TutorialSectionModel(
            id = "refill_management",
            icon = Icons.Default.Autorenew,
            title = "Refill Management",
            shortDescription = "Understand Refillable vs. One-Time medicines and restock depleted packages.",
            introduction = "Home Medicine Cabinet distinguishes between ongoing medications that need regular restocking (Refillable) and short-course treatments that are only taken once (One-Time).",
            visualWorkflowSteps = listOf(
                "Choose Classification",
                "Quantity Reaches 0",
                "Routed to Refill / One-Time",
                "Restock with New Expiry"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Classify When Adding a Medicine",
                    description = "In Add Medicine, select 'Refillable Medication' for ongoing or chronic treatments, or 'One-Time Medication' for temporary courses (such as a short antibiotic course)."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "What Happens When Quantity Reaches Zero",
                    description = "When a medicine's remaining quantity drops to 0, it is removed from active available stock and routed based on its classification."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Refill Depleted Refillable Medicines",
                    description = "Depleted Refillable medicines appear in the 'Refill Needed' screen on the Dashboard. Tap 'Refill' on any item, enter the new package quantity and new expiration date, and it immediately returns to active stock."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "Review One-Time Medications",
                    description = "Depleted One-Time medicines are archived in the 'One-Time Medications' screen so they don't clutter your refill alerts, while still allowing you to restock them if prescribed again."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Update Expiry Date When Refilling",
                    descriptionOrBody = "Always check the newly purchased package and enter its updated expiration date in the Refill dialog."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Zero-Quantity Protection",
                    descriptionOrBody = "Medicines with 0 remaining quantity cannot be marked as taken until you refill or update their quantity."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_refill_needed",
                    destination = TutorialActionDestination.REFILL_NEEDED,
                    label = "Open Refill Needed",
                    icon = Icons.Default.Autorenew
                ),
                TutorialActionShortcut(
                    id = "shortcut_one_time_meds",
                    destination = TutorialActionDestination.ONE_TIME_MEDICATIONS,
                    label = "Open One-Time Medications",
                    icon = Icons.Default.Medication
                )
            ),
            relatedSectionIds = listOf("managing_medicines", "schedules_reminders"),
            searchKeywords = listOf(
                "refill", "refillable", "one-time", "depleted", "out of stock", "zero quantity", "restock",
                "إعادة التعبئة", "تعبئة", "لمرة واحدة", "نفاد الكمية"
            )
        ),

        // F. Medicine Scanning and Identification
        TutorialSectionModel(
            id = "scanning_identification",
            icon = Icons.Default.DocumentScanner,
            title = "Medicine Scanning & Identification",
            shortDescription = "Capture medicine packaging with the Multi-Side Box Scanner and review extracted OCR fields.",
            introduction = "Instead of typing every detail by hand, use the on-device Multi-Side Medicine Box Scanner to extract text from the front, back, and side flaps of a medicine box.",
            visualWorkflowSteps = listOf(
                "Open Box Scanner",
                "Capture Front / Back / Side",
                "Review Extracted Draft",
                "Confirm Expiry & Save"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Launch the Multi-Side Box Scanner",
                    description = "Tap 'Scan Medicine Box' on the Dashboard, in the Main Menu, or inside the Add Medicine screen, and grant camera permission when prompted."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Capture Up to Three Package Sides",
                    description = "Photograph the Front (trade name and strength), Back (active ingredient and manufacturer), and Side/Flap (batch number and expiration date) under good lighting."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Understand Automatically Extracted Information",
                    description = "The scanner uses on-device OCR to identify potential Trade Name, Scientific Name, Strength, Dosage Form, Manufacturer, Batch Number, Storage Instructions, and Expiration Date in both English and Arabic."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "Review, Correct, and Confirm Before Saving",
                    description = "Inspect the extracted draft and confidence indicators. Correct any misread text and explicitly confirm the extracted expiration date before saving the medicine."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Better OCR Accuracy",
                    descriptionOrBody = "Hold the box steady in bright, even light and avoid glare on glossy foil or embossed expiry stamps."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Manual Verification Is Mandatory",
                    descriptionOrBody = "OCR scanning is a data-entry assistant, not a substitute for reading the physical box. Always verify the medicine name, strength, and expiration date against the actual package."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_scan_box",
                    destination = TutorialActionDestination.SCAN_BOX,
                    label = "Open Box Scanner",
                    icon = Icons.Default.DocumentScanner
                )
            ),
            relatedSectionIds = listOf("managing_medicines", "expiry_tracking"),
            searchKeywords = listOf(
                "scan", "scanner", "camera", "ocr", "box", "packaging", "extract", "identify",
                "مسح", "الماسح", "كاميرا", "علبة الدواء"
            )
        ),

        // G. Search and Organization
        TutorialSectionModel(
            id = "search_organization",
            icon = Icons.Default.Category,
            title = "Search, Categories & Export",
            shortDescription = "Search by name, filter by expiry status, organize with categories, and export CSV/PDF reports.",
            introduction = "Keep your medicine cabinet easy to browse as your inventory grows using instant search, status filters, therapeutic categories, and printable exports.",
            visualWorkflowSteps = listOf(
                "Instant Search Bar",
                "Status Card Filters",
                "Therapeutic Categories",
                "Export CSV / PDF"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Search by Trade or Scientific Name",
                    description = "Use the search bar on the Home Dashboard or Medicine List screen to filter medicines immediately by trade name or active ingredient."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Filter by Inventory Status",
                    description = "Tap Total, Expiring Soon, or Expired on the Dashboard to view dedicated lists filtered by expiration status."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Organize with Therapeutic Categories",
                    description = "Open Categories from the Menu to browse default therapeutic groups or create custom categories with your own names and colors."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "Export & Print Inventory Reports",
                    description = "Open Export & Print from the Menu to generate and share a CSV spreadsheet or a formatted PDF summary of your medicine cabinet."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Take a PDF Summary to Appointments",
                    descriptionOrBody = "Exporting a PDF report before a doctor's visit gives your healthcare provider a clear list of the medicines and strengths you currently have at home."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Check Active Search Filters",
                    descriptionOrBody = "If a medicine seems missing from the Dashboard list, clear any text in the search bar or check the Refill Needed and One-Time Medications lists."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_categories",
                    destination = TutorialActionDestination.CATEGORIES,
                    label = "Open Categories",
                    icon = Icons.Default.Category
                ),
                TutorialActionShortcut(
                    id = "shortcut_print_export",
                    destination = TutorialActionDestination.PRINT_EXPORT,
                    label = "Open Export & Print",
                    icon = Icons.Default.PictureAsPdf
                )
            ),
            relatedSectionIds = listOf("getting_started", "managing_medicines", "privacy_data_management"),
            searchKeywords = listOf(
                "search", "filter", "category", "categories", "organize", "export", "print", "pdf", "csv",
                "بحث", "تصنيف", "الفئات", "تصدير", "طباعة"
            )
        ),

        // H. Settings and Personalization
        TutorialSectionModel(
            id = "settings_personalization",
            icon = Icons.Default.Settings,
            title = "Settings & Personalization",
            shortDescription = "Customize your theme mode, language (RTL/LTR), expiry warning days, and sync options.",
            introduction = "Personalize how Home Medicine Cabinet looks and behaves from the centralized Settings screen.",
            visualWorkflowSteps = listOf(
                "Open Settings",
                "Set Warning Days",
                "Choose Theme Mode",
                "Switch Language"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Change Application Theme in Settings",
                    description = "Open Settings -> Theme Mode to switch between System Default, Light Mode, and Dark Mode. Theme customization is located exclusively in Settings and updates the app immediately without losing your current page state."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Switch Application Language",
                    description = "In Settings -> Language, choose between English, العربية (Arabic), Français (French), and Deutsch (German). Selecting Arabic automatically switches the interface to Right-to-Left (RTL) layout."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Configure Near-Expiration Warning Period",
                    description = "Select a quick preset chip (3, 7, 14, or 30 days) or type a custom number of days (1–365) and tap Save to control when medicines are flagged as Expiring Soon."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "Check Offline Status & Cloud Sync",
                    description = "Review your local offline-first storage status or trigger Cloud Sync from the bottom of the Settings screen."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Instant Theme Switching",
                    descriptionOrBody = "Changing between Light, Dark, and System themes in Settings preserves your navigation history and never forces a redirect."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Theme Changer Location",
                    descriptionOrBody = "The theme selector is located only inside Settings so the main navigation menu stays focused on core actions."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_open_settings",
                    destination = TutorialActionDestination.SETTINGS,
                    label = "Open Settings",
                    icon = Icons.Default.Settings
                )
            ),
            relatedSectionIds = listOf("expiry_tracking", "getting_started"),
            searchKeywords = listOf(
                "settings", "theme", "dark mode", "light mode", "language", "arabic", "english", "rtl", "warning period",
                "الإعدادات", "المظهر", "الوضع الداكن", "اللغة", "العربية"
            )
        ),

        // I. Premium Features
        TutorialSectionModel(
            id = "premium_features",
            icon = Icons.Default.WorkspacePremium,
            title = "Premium (Pro) Features",
            shortDescription = "Learn what is included in Pro—AI Search, AI Voice Search, and Live Chat—and how billing works.",
            introduction = "All core cabinet features (inventory, box scanning, schedules, reminders, refills, categories, and exports) are free. Upgrading to a unified Premium (Pro) plan unlocks online AI and live human support capabilities.",
            visualWorkflowSteps = listOf(
                "Choose Monthly / Annual",
                "Unlock AI & Voice Search",
                "Unlock Human Live Chat",
                "Manage or Restore Plan"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Explore Included Pro Features",
                    description = "A single Premium subscription unlocks three Pro features across the app: (1) AI Search for online medicine info & health guidance, (2) AI Voice Search for spoken queries, and (3) Online Help Center & Human Live Chat Support."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Subscribe or Switch Plans",
                    description = "Open Premium Subscription from the Menu (or tap any item marked with a lock icon and PRO badge) to compare Monthly and Annual plans."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Restore Existing Purchases",
                    description = "If you previously subscribed, tap 'Restore Purchases' on the Premium Subscription screen to re-activate your Pro entitlements."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "Cancel Subscription Without Losing Paid Time",
                    description = "If you cancel your subscription, automatic renewal is turned off and your status updates to 'Cancels at the end of the billing period'. You keep full access to all Pro features until the displayed expiration date."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Recognizing Pro Features in the Menu",
                    descriptionOrBody = "Pro items in the Menu display a 'PRO' badge (and a lock icon when you are on the Free plan) so you always know which features require a subscription."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "No Immediate Access Termination on Cancel",
                    descriptionOrBody = "Canceling a subscription never cuts off your access early—your Pro benefits remain active until the end of your current paid billing period."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_open_premium",
                    destination = TutorialActionDestination.PREMIUM_SUBSCRIPTION,
                    label = "Open Premium Subscription",
                    icon = Icons.Default.WorkspacePremium
                ),
                TutorialActionShortcut(
                    id = "shortcut_open_ai_search",
                    destination = TutorialActionDestination.AI_SEARCH,
                    label = "Open AI Search",
                    icon = Icons.Default.Search
                )
            ),
            relatedSectionIds = listOf("help_customer_support", "privacy_data_management"),
            searchKeywords = listOf(
                "premium", "pro", "subscription", "ai search", "voice search", "live chat", "restore", "cancel",
                "بريميوم", "اشتراك", "البحث الذكي", "البحث الصوتي", "إلغاء الاشتراك"
            )
        ),

        // J. Help Center and Customer Support
        TutorialSectionModel(
            id = "help_customer_support",
            icon = Icons.Default.SupportAgent,
            title = "Help Center, Live Chat & Bug Reports",
            shortDescription = "Chat with human support agents or submit technical bug reports with diagnostics.",
            introduction = "Home Medicine Cabinet provides two separate channels depending on what you need: Human Live Chat Support for Pro customer assistance, and a dedicated Bug Reporting system for technical issues.",
            visualWorkflowSteps = listOf(
                "Customer Support -> Live Chat",
                "Dedicated Telegram Ticket",
                "Technical Issue -> Report a Bug",
                "Receive Report ID"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Open Online Help Center & Live Chat (Pro)",
                    description = "Open Help Center from the Menu or Settings. Pro subscribers can start a two-way Live Chat session that creates an isolated support ticket topic with our human support team."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Send Messages & End Chat Sessions",
                    description = "Type your question in Live Chat and receive replies directly inside the conversation view. When your issue is resolved, tap 'End Chat' to close the ticket cleanly."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Report a Technical Bug (All Users)",
                    description = "If you encounter a crash, broken button, reminder problem, or UI glitch, open 'Report a Bug' (الإبلاغ عن مشكلة) from Settings, Help Center, or the Menu."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "Attach Screenshots & Review Diagnostics",
                    description = "Select an issue category, enter a short description, optionally attach up to 3 screenshots, preview the sanitized technical diagnostics, check the consent box, and tap Submit Report to receive a unique tracking ID (e.g., BUG-20261112-4A9F)."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Which Channel Should I Use?",
                    descriptionOrBody = "Use Live Chat for account, billing, or general usage help. Use Report a Bug whenever a screen, reminder, or feature is not working as expected."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Separate & Private Channels",
                    descriptionOrBody = "Technical bug reports are routed to a dedicated engineering tracker separate from Customer Support, and automatic log sanitization removes personal medicine names and dosages."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_open_help_center",
                    destination = TutorialActionDestination.HELP_CENTER,
                    label = "Open Help Center",
                    icon = Icons.Default.SupportAgent
                ),
                TutorialActionShortcut(
                    id = "shortcut_open_bug_report",
                    destination = TutorialActionDestination.BUG_REPORT,
                    label = "Open Report a Bug",
                    icon = Icons.Outlined.BugReport
                )
            ),
            relatedSectionIds = listOf("premium_features", "troubleshooting_faq", "privacy_data_management"),
            searchKeywords = listOf(
                "help center", "support", "live chat", "telegram", "ticket", "bug report", "crash", "issue",
                "مركز المساعدة", "الدعم", "المحادثة المباشرة", "الإبلاغ عن مشكلة", "بلاغ"
            )
        ),

        // K. Privacy and Data Management
        TutorialSectionModel(
            id = "privacy_data_management",
            icon = Icons.Outlined.Shield,
            title = "Privacy & Data Management",
            shortDescription = "Understand offline-first local storage, online features, and how your data is handled.",
            introduction = "Your medicine inventory, schedules, and dose history are stored locally on your device in an SQLite (Room) database so core features work even without an internet connection.",
            visualWorkflowSteps = listOf(
                "On-Device Room DB",
                "Offline Core Features",
                "Opt-In Online Lookups",
                "Sanitized Diagnostics"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Offline-First Local Storage",
                    description = "Medicine records, package quantities, expiration dates, categories, and medication schedules are stored locally on your device and remain accessible offline."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Features That Require Internet Access",
                    description = "An internet connection is only required when using Online Medicine Info (OpenFDA, NIH RxNorm, Wikipedia), Cloud AI Search & Voice Search, Live Chat Support, Cloud Sync, or submitting a Bug Report."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Exporting Your Records",
                    description = "Use Export & Print to save a CSV or PDF copy of your inventory for personal backup or sharing with your healthcare provider."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "Diagnostic Privacy Protection",
                    description = "When you submit a Bug Report, you can preview all collected technical diagnostics beforehand. Sensitive tokens, personal medicine names, and dosages are automatically redacted."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Keep Exported Files Secure",
                    descriptionOrBody = "Exported CSV and PDF files contain your medicine list—store or share them only with trusted recipients."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Device Security",
                    descriptionOrBody = "Because your inventory is stored locally on your phone, keep your device protected with a screen lock."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_privacy_export",
                    destination = TutorialActionDestination.PRINT_EXPORT,
                    label = "Open Export & Print",
                    icon = Icons.Default.PictureAsPdf
                ),
                TutorialActionShortcut(
                    id = "shortcut_privacy_settings",
                    destination = TutorialActionDestination.SETTINGS,
                    label = "Open Settings",
                    icon = Icons.Default.Settings
                )
            ),
            relatedSectionIds = listOf("search_organization", "help_customer_support"),
            searchKeywords = listOf(
                "privacy", "data", "offline", "local", "database", "internet", "backup", "export", "security",
                "الخصوصية", "البيانات", "بدون إنترنت", "تخزين", "أمان"
            )
        ),

        // L. Troubleshooting and Frequently Asked Questions
        TutorialSectionModel(
            id = "troubleshooting_faq",
            icon = Icons.Outlined.QuestionAnswer,
            title = "Troubleshooting & FAQ",
            shortDescription = "Quick answers and actionable solutions for common questions about reminders, expiry, and scanning.",
            introduction = "Find fast, practical solutions to the most common questions about using Home Medicine Cabinet.",
            visualWorkflowSteps = listOf(
                "Identify Symptom",
                "Check Status / Permission",
                "Use Quick Shortcut",
                "Report Bug if Needed"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Check Permissions & Medicine Status First",
                    description = "Most reminder or scheduling issues happen because Android notification permissions are disabled, the medicine has reached its expiration date, or its remaining quantity is 0."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Browse the Common Questions Below",
                    description = "Review the step-by-step answers below and tap any shortcut button to jump directly to the relevant screen."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Still Need Help?",
                    descriptionOrBody = "If a problem persists, tap 'Open Report a Bug' below to send sanitized technical diagnostics to the engineering team."
                )
            ),
            importantNotes = emptyList(),
            faqItems = listOf(
                TutorialFaqItem(
                    id = "faq_reminders_not_appearing",
                    question = "Why am I not receiving medicine reminders?",
                    answer = "1. Open Medication Schedule and check if the notification permission banner is shown—grant Android notification permission if prompted.\n2. Verify the schedule status is Active (not Paused).\n3. Confirm the scheduled medicine has not expired, as reminders for expired medicines are automatically suspended.",
                    actionDestination = TutorialActionDestination.MEDICATION_SCHEDULES,
                    actionLabel = "Open Schedules"
                ),
                TutorialFaqItem(
                    id = "faq_marked_expired",
                    question = "Why is a medicine marked as Expired or Expiring Soon?",
                    answer = "A medicine is marked Expired (Red) when today's date reaches or passes its recorded expiration date. It is marked Expiring Soon (Orange) when its expiration date falls within your configured Near-Expiration Warning Period in Settings.",
                    actionDestination = TutorialActionDestination.SETTINGS,
                    actionLabel = "Check Warning Period"
                ),
                TutorialFaqItem(
                    id = "faq_cannot_create_schedule",
                    question = "Why can't I create a schedule or mark a dose as taken?",
                    answer = "For your safety, the app blocks scheduling and dose logging for any medicine that is Expired or has a remaining quantity of 0. Refill or update the medicine record first.",
                    actionDestination = TutorialActionDestination.REFILL_NEEDED,
                    actionLabel = "Open Refill Needed"
                ),
                TutorialFaqItem(
                    id = "faq_medicine_missing",
                    question = "Why is a medicine missing from my available list?",
                    answer = "Clear any active text in the Dashboard search bar. If the medicine's quantity reached 0, check the 'Refill Needed' screen (for Refillable medicines) or 'One-Time Medications' screen (for One-Time courses).",
                    actionDestination = TutorialActionDestination.MEDICINE_LIST_ALL,
                    actionLabel = "View All Medicines"
                ),
                TutorialFaqItem(
                    id = "faq_scanner_not_recognizing",
                    question = "Why didn't the Box Scanner recognize the expiration date or name?",
                    answer = "Embossed dates without ink or glare on glossy packaging can reduce OCR accuracy. Retake the photo in even lighting, or manually edit the fields and pick the expiration date in the Add Medicine review screen.",
                    actionDestination = TutorialActionDestination.SCAN_BOX,
                    actionLabel = "Open Box Scanner"
                ),
                TutorialFaqItem(
                    id = "faq_premium_unavailable",
                    question = "Why is AI Search, Voice Search, or Live Chat locked?",
                    answer = "Those three online features require an active Premium (Pro) subscription. Open the Premium Subscription screen to subscribe or tap 'Restore Purchases' if you already have a plan.",
                    actionDestination = TutorialActionDestination.PREMIUM_SUBSCRIPTION,
                    actionLabel = "Open Premium Plans"
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_faq_bug_report",
                    destination = TutorialActionDestination.BUG_REPORT,
                    label = "Open Report a Bug",
                    icon = Icons.Outlined.BugReport
                )
            ),
            relatedSectionIds = listOf("schedules_reminders", "expiry_tracking", "help_customer_support"),
            searchKeywords = listOf(
                "troubleshooting", "faq", "question", "problem", "not working", "missing", "why", "fix",
                "الأسئلة الشائعة", "حل المشاكل", "لماذا", "مشكلة"
            )
        )
    )

    private fun buildArabicSections(): List<TutorialSectionModel> = listOf(
        // A. Getting Started (Arabic)
        TutorialSectionModel(
            id = "getting_started",
            icon = Icons.Default.Home,
            title = "البداية والتعرّف على التطبيق",
            shortDescription = "تعرّف على الشاشة الرئيسية، والقائمة الجانبية، وكيفية تنظيم خزانة أدويتك.",
            introduction = "يساعدك تطبيق دوائي المنزلي (Home Medicine Cabinet) على تنظيم أدوية الأسرة، ومتابعة تواريخ الصلاحية، وجدولة تذكيرات الجرعات اليومية، وإدارة إعادة التعبئة، ومسح علب الأدوية ضوئياً بواجهة تعمل بدون إنترنت.",
            visualWorkflowSteps = listOf(
                "الشاشة الرئيسية",
                "بطاقات الحالة",
                "القائمة الرئيسية",
                "الاختصارات السريعة"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "استكشاف الشاشة الرئيسية (Dashboard)",
                    description = "تعرض الشاشة الرئيسية ثلاث بطاقات ملخصة في الأعلى: إجمالي الأدوية، قريب الانتهاء، ومنتهي الصلاحية. اضغط على أي بطاقة لعرض القائمة المفلترة الخاصة بها فوراً."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "متابعة لافتات إعادة التعبئة وأدوية المرة الواحدة",
                    description = "أسفل بطاقات الملخص مباشرةً، توجد اختصارات مخصصة لعرض الأدوية التي تحتاج إلى إعادة تعبئة (Refill Needed) والأدوية المخصصة لمرة واحدة (One-Time Medications)."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "استخدام القائمة الرئيسية (Menu)",
                    description = "اضغط على زر القائمة في أعلى الشاشة الرئيسية للوصول السريع إلى: إضافة دواء، مسح علبة الدواء، جداول الأدوية، التصنيفات، التصدير والطباعة، الإعدادات، دليل الاستخدام، الإبلاغ عن مشكلة، ومميزات Pro."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "مراجعة التنبيهات والإعدادات",
                    description = "اضغط على أيقونة الجرس في الشاشة الرئيسية لمراجعة تنبيهات الصلاحية، أو افتح الإعدادات لتخصيص المظهر واللغة وفترة التحذير قبل انتهاء الصلاحية."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "نصيحة للمستخدم الجديد",
                    descriptionOrBody = "ابدأ بإضافة دواءين أو ثلاثة من الأدوية المتوفرة لديك، ثم اضبط فترة التنبيه قبل انتهاء الصلاحية من شاشة الإعدادات."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "أداة تنظيمية ومعلوماتية",
                    descriptionOrBody = "يقوم التطبيق بتنظيم البيانات التي تدخلها ولا يُغني عن استشارة الطبيب أو الصيدلي المختص."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_open_dashboard",
                    destination = TutorialActionDestination.HOME_DASHBOARD,
                    label = "فتح الشاشة الرئيسية",
                    icon = Icons.Default.Home
                ),
                TutorialActionShortcut(
                    id = "shortcut_open_settings_from_start",
                    destination = TutorialActionDestination.SETTINGS,
                    label = "فتح الإعدادات",
                    icon = Icons.Default.Settings
                )
            ),
            relatedSectionIds = listOf("managing_medicines", "expiry_tracking", "settings_personalization"),
            searchKeywords = listOf(
                "getting started", "home", "dashboard", "menu", "navigation",
                "البداية", "الرئيسية", "القائمة", "التنقل", "شرح"
            )
        ),

        // B. Managing Medicines (Arabic)
        TutorialSectionModel(
            id = "managing_medicines",
            icon = Icons.Default.Medication,
            title = "إدارة الأدوية والمخزون",
            shortDescription = "إضافة أدوية جديدة، ومعرفة الحقول المطلوبة والاختيارية، وتعديل الكميات والتفاصيل.",
            introduction = "يحفظ كل سجل دواء في خزانتك البيانات العلمية (الاسم التجاري، المادة الفعالة، الشكل الصيدلاني، التركيز) وبيانات العبوة (الكمية المتبقية، رقم التشغيلة، تاريخ الصلاحية، ومكان التخزين).",
            visualWorkflowSteps = listOf(
                "إضافة دواء",
                "إدخال الحقول المطلوبة",
                "تحديد نوع التعبئة",
                "حفظ في الخزانة"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "فتح شاشة إضافة دواء",
                    description = "اضغط على زر «إضافة دواء» من الشاشة الرئيسية أو من القائمة الجانبية لفتح نموذج التسجيل."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "إكمال الحقول الأساسية المطلوبة",
                    description = "أدخل الاسم التجاري للدواء، الكمية المتبقية (1 أو أكثر)، تاريخ انتهاء صلاحية مستقبلي، تصنيف إعادة التعبئة (قابل لإعادة التعبئة أو لمرة واحدة)، الجرعة الموصوفة، وطريقة الاستخدام."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "إدخال الحقول الإضافية والاختيارية",
                    description = "يمكنك اختيارياً إضافة الاسم العلمي/المادة الفعالة، التركيز (مثل 500mg)، الشكل الصيدلاني (أقراص، كبسولات، شراب، كريم، بخاخ، قطرات، حقن)، الشركة المصنعة، رقم التشغيلة، مكان التخزين، خيار الحفظ في الثلاجة، التصنيفات العلاجية، والملاحظات."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "عرض التفاصيل أو التعديل أو الحذف",
                    description = "اضغط على أي دواء في القائمة لفتح صفحة تفاصيل الدواء، حيث يمكنك تعديل الكمية، تحديث البيانات، إنشاء جدول تذكير، عرض المعلومات الدوائية عبر الإنترنت، أو حذف الدواء."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "تحديد مكان التخزين تلقائياً للثلاجة",
                    descriptionOrBody = "عند تفعيل خيار «يحتاج إلى تبريد (ثلاجة)»، يقوم التطبيق تلقائياً بتعيين مكان التخزين إلى «الثلاجة» إذا لم تكن قد كتبت مكاناً مخصصاً."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "التحقق من تاريخ الصلاحية عند الإضافة",
                    descriptionOrBody = "يشترط التطبيق اختيار تاريخ صلاحية مستقبلي عند تسجيل دواء جديد لمنع إضافة عبوات منتهية الصلاحية عن طريق الخطأ."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_add_medicine",
                    destination = TutorialActionDestination.ADD_MEDICINE,
                    label = "فتح إضافة دواء",
                    icon = Icons.Default.AddCircleOutline
                ),
                TutorialActionShortcut(
                    id = "shortcut_view_all_medicines",
                    destination = TutorialActionDestination.MEDICINE_LIST_ALL,
                    label = "عرض جميع الأدوية",
                    icon = Icons.Default.Medication
                )
            ),
            relatedSectionIds = listOf("scanning_identification", "expiry_tracking", "refill_management"),
            searchKeywords = listOf(
                "add medicine", "edit", "delete", "trade name", "scientific name",
                "إضافة دواء", "تعديل", "حذف", "الاسم التجاري", "المادة الفعالة", "الكمية", "التخزين"
            )
        ),

        // C. Medicine Expiry Tracking (Arabic)
        TutorialSectionModel(
            id = "expiry_tracking",
            icon = Icons.Default.AccessTime,
            title = "متابعة تواريخ الصلاحية والتنبيهات",
            shortDescription = "تعرّف على حالات الصلاحية الملونة، وتنبيهات قرب الانتهاء، وإجراءات الأمان للأدوية المنتهية.",
            introduction = "يراقب التطبيق تواريخ الصلاحية المسجلة تلقائياً لتنبيهك قبل انتهاء صلاحية الأدوية، ويمنع جدولة أو تناول الجرعات من العبوات منتهية الصلاحية.",
            visualWorkflowSteps = listOf(
                "صالح (أخضر)",
                "قريب الانتهاء (برتقالي)",
                "منتهي الصلاحية (أحمر)",
                "حماية تلقائية"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "تمييز حالات الصلاحية الثلاث",
                    description = "تظهر الأدوية بثلاثة ألوان واضحة: الأخضر (متوفر وصالح)، البرتقالي (قريب الانتهاء ضمن فترة التحذير المحددة)، والأحمر (منتهي الصلاحية)."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "فرز الأدوية قريبة الانتهاء أو المنتهية",
                    description = "اضغط على بطاقة «قريب الانتهاء» أو «منتهي الصلاحية» في الشاشة الرئيسية لاستعراض الأدوية التي تتطلب انتباهك فوراً."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "تخصيص فترة التحذير قبل انتهاء الصلاحية",
                    description = "انتقل إلى الإعدادات -> فترة التنبيه قبل انتهاء الصلاحية لاختيار مدة جاهزة (3 أو 7 أو 14 أو 30 يوماً) أو إدخال أي عدد أيام مخصص من 1 إلى 365 يوماً."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "مراجعة شاشة التنبيهات",
                    description = "اضغط على أيقونة الجرس في أعلى الشاشة الرئيسية للاطلاع على جميع إشعارات وتحذيرات الصلاحية."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "تحديث تلقائي لحالة الصلاحية",
                    descriptionOrBody = "يتم تحديث حالة الصلاحية والعدادات تلقائياً في كل مرة تفتح فيها التطبيق."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "إجراءات الأمان عند انتهاء الصلاحية",
                    descriptionOrBody = "عند وصول الدواء إلى تاريخ انتهاء صلاحيته، يقوم التطبيق بإيقاف تذكيراته المستقبلية ويمنع تسجيل جرعاته كمأخوذة. تخلّص من الأدوية المنتهية بطريقة آمنة."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_expiring_soon",
                    destination = TutorialActionDestination.MEDICINE_LIST_EXPIRING,
                    label = "عرض قريب الانتهاء",
                    icon = Icons.Default.AccessTime
                ),
                TutorialActionShortcut(
                    id = "shortcut_notifications",
                    destination = TutorialActionDestination.NOTIFICATIONS,
                    label = "فتح التنبيهات",
                    icon = Icons.Default.NotificationsActive
                )
            ),
            relatedSectionIds = listOf("settings_personalization", "schedules_reminders"),
            searchKeywords = listOf(
                "expiry", "expired", "expiring soon", "warning",
                "الصلاحية", "تاريخ الانتهاء", "منتهي", "قريب الانتهاء", "تنبيه"
            )
        ),

        // D. Medicine Schedules and Reminders (Arabic)
        TutorialSectionModel(
            id = "schedules_reminders",
            icon = Icons.Default.EventRepeat,
            title = "جداول الأدوية والتذكيرات الذكية",
            shortDescription = "إنشاء جداول الجرعات اليومية أو الدورية، وضبط أوقات المنبه، وتسجيل تناول الجرعات.",
            introduction = "أنشئ جداول منتظمة لأدويتك المسجلة في الخزانة مع إشعارات أندرويد أصلية، وجدول زمني يومي، وتقويم، وسجل كامل للجرعات.",
            visualWorkflowSteps = listOf(
                "اختيار الدواء",
                "تحديد التكرار والأوقات",
                "استلام الإشعار",
                "تسجيل تم التناول / تخطي"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "إنشاء جدول دواء جديد",
                    description = "افتح شاشة «جدول الأدوية» من الشاشة الرئيسية أو القائمة واضغط على زر الإضافة (+)، ثم اختر دواءً غير منتهي الصلاحية ومتوفراً في مخزونك."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "ضبط التكرار وأوقات التذكير والجرعة",
                    description = "حدد تاريخ البدء والانتهاء، ونوع التكرار (يومياً، أيام محددة من الأسبوع، أو كل عدد معين من الأيام)، وأضف أوقات التذكير والجرعة الموصوفة لكل موعد."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "متابعة الجدول اليومي والتقويم والسجل",
                    description = "تنقّل بين تبويبات شاشة الجداول لعرض جرعات اليوم، أو استعراض التواريخ في التقويم، أو إيقاف/استئناف/تعديل الجداول، أو مراجعة سجل التزامك بالجرعات."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "التفاعل مع الإشعارات وخصم المخزون",
                    description = "عند وصول التذكير يمكنك تحديد الجرعة كـ «تم التناول» أو «تخطي» أو «تأجيل (غفوة)». عند تسجيل الجرعة كمأخوذة يتم خصمها تلقائياً من الكمية المتبقية."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "تنبيهات كفاية المخزون",
                    descriptionOrBody = "يحسب التطبيق ما إذا كانت الكمية المتبقية من الدواء تكفي لتغطية الجرعات المجدولة القادمة وينبّهك عند انخفاض المخزون."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "التزم بتعليمات الطبيب",
                    descriptionOrBody = "يسجّل التطبيق الجرعات والمواعيد التي تدخلها ولا يحدد أو يقترح جرعات طبية. تأكد من منح إذن الإشعارات للتطبيق حتى تصلك التذكيرات في وقتها."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_open_schedules",
                    destination = TutorialActionDestination.MEDICATION_SCHEDULES,
                    label = "فتح جداول الأدوية",
                    icon = Icons.Default.EventRepeat
                )
            ),
            relatedSectionIds = listOf("expiry_tracking", "refill_management", "troubleshooting_faq"),
            searchKeywords = listOf(
                "schedule", "reminder", "dose", "notification",
                "جدول", "تذكير", "منبه", "جرعة", "مواعيد", "تم التناول"
            )
        ),

        // E. Refill Management (Arabic)
        TutorialSectionModel(
            id = "refill_management",
            icon = Icons.Default.Autorenew,
            title = "إدارة إعادة التعبئة والأدوية المؤقتة",
            shortDescription = "الفرق بين الأدوية القابلة لإعادة التعبئة وأدوية المرة الواحدة وكيفية تجديد المخزون عند نفاده.",
            introduction = "يميّز التطبيق بوضوح بين الأدوية المستمرة أو المزمنة التي تحتاج إلى شراء عبوة جديدة عند نفادها (قابلة لإعادة التعبئة) وبين الأدوية المؤقتة التي تُستخدم لفترة علاجية واحدة فقط (لمرة واحدة).",
            visualWorkflowSteps = listOf(
                "اختيار نوع التعبئة",
                "وصول الكمية إلى 0",
                "نقل لقائمة التعبئة أو المؤقتة",
                "إعادة التعبئة بتاريخ جديد"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "تحديد نوع الدواء عند التسجيل",
                    description = "أثناء إضافة الدواء، اختر «دواء قابل لإعادة التعبئة» للأدوية المستمرة، أو «دواء لمرة واحدة» للعلاجات المؤقتة (مثل كورس مضاد حيوي قصير)."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "ماذا يحدث عندما تصل الكمية إلى صفر؟",
                    description = "عندما تنفد كمية الدواء وتصل إلى (0)، ينتقل الدواء تلقائياً من قائمة الأدوية المتوفرة إلى القائمة المناسبة حسب تصنيفه."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "إعادة تعبئة الأدوية المستمرة (Refill Needed)",
                    description = "تظهر الأدوية القابلة لإعادة التعبئة التي نفدت كميتها في شاشة «بحاجة لإعادة تعبئة». اضغط على زر إعادة التعبئة، وأدخل الكمية الجديدة وتاريخ الصلاحية الجديد ليعود الدواء فوراً إلى المخزون النشط."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "مراجعة أدوية المرة الواحدة (One-Time Medications)",
                    description = "تُحفظ أدوية المرة الواحدة بعد انتهاء كميتها في شاشة «أدوية لمرة واحدة» حتى لا تزعجك بتنبيهات تعبئة غير ضرورية، مع إمكانية إعادة تعبئتها في أي وقت إذا وُصفت لك مجدداً."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "تحديث تاريخ الصلاحية عند شراء عبوة جديدة",
                    descriptionOrBody = "تأكد دائماً من إدخال تاريخ انتهاء الصلاحية المطبوع على العبوة الجديدة عند إعادة التعبئة."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "حماية الأدوية نافدة الكمية",
                    descriptionOrBody = "لا يمكن تسجيل جرعة كمأخوذة لدواء كميته (0) حتى تقوم بإعادة تعبئته أولاً."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_refill_needed",
                    destination = TutorialActionDestination.REFILL_NEEDED,
                    label = "فتح بحاجة لإعادة تعبئة",
                    icon = Icons.Default.Autorenew
                ),
                TutorialActionShortcut(
                    id = "shortcut_one_time_meds",
                    destination = TutorialActionDestination.ONE_TIME_MEDICATIONS,
                    label = "فتح أدوية لمرة واحدة",
                    icon = Icons.Default.Medication
                )
            ),
            relatedSectionIds = listOf("managing_medicines", "schedules_reminders"),
            searchKeywords = listOf(
                "refill", "one-time", "quantity", "zero",
                "إعادة التعبئة", "تعبئة", "لمرة واحدة", "نفاد", "كمية صفر"
            )
        ),

        // F. Medicine Scanning and Identification (Arabic)
        TutorialSectionModel(
            id = "scanning_identification",
            icon = Icons.Default.DocumentScanner,
            title = "مسح علب الأدوية والتعرّف الضوئي",
            shortDescription = "تصوير جوانب علبة الدواء لاستخراج الاسم والتركيز وتاريخ الصلاحية تلقائياً ومراجعتها.",
            introduction = "بدلاً من كتابة جميع البيانات يدوياً، يتيح لك الماسح الضوئي متعدد الجوانب تصوير الوجه الأمامي والخلفي والجانبي لعلبة الدواء لاستخراج النصوص تلقائياً.",
            visualWorkflowSteps = listOf(
                "فتح ماسح العلبة",
                "تصوير الأمام / الخلف / الجانب",
                "مراجعة البيانات المستخرجة",
                "تأكيد الصلاحية والحفظ"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "فتح ماسح علبة الدواء",
                    description = "اضغط على «مسح علبة الدواء» من الشاشة الرئيسية أو القائمة أو من داخل شاشة إضافة دواء، وامنح إذن الكاميرا عند الطلب."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "تصوير جوانب العلبة الثلاثة",
                    description = "التقط صوراً واضحة للوجه الأمامي (الاسم التجاري والتركيز)، والوجه الخلفي (المادة الفعالة والشركة المصنعة)، والجانب أو الغطاء (رقم التشغيلة وتاريخ الصلاحية)."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "البيانات المستخرجة تلقائياً مقابل الإدخال اليدوي",
                    description = "يستخرج النظام الاسم التجاري، الاسم العلمي، التركيز، الشكل الصيدلاني، الشركة المصنعة، رقم التشغيلة، وتاريخ الصلاحية باللغتين العربية والإنجليزية مع مؤشرات لمستوى الدقة."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "مراجعة المسودة وتأكيد تاريخ الصلاحية",
                    description = "راجع الحقول المستخرجة وعدّل أي نص غير دقيق، ثم أكّد تاريخ انتهاء الصلاحية قبل حفظ الدواء في خزانتك."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "إضاءة واضحة لنتائج أدق",
                    descriptionOrBody = "صوّر العلبة في إضاءة جيدة وتجنب الانعكاس الضوئي على الأسطح اللامعة أو التواريخ المحفورة."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "المراجعة اليدوية ضرورية دائماً",
                    descriptionOrBody = "الماسح الضوئي أداة مساعدة لتسهيل الإدخال وليس بديلاً عن قراءة العبوة الفعلية. تحقّق دائماً من الاسم والتركيز وتاريخ الصلاحية."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_scan_box",
                    destination = TutorialActionDestination.SCAN_BOX,
                    label = "فتح ماسح علبة الدواء",
                    icon = Icons.Default.DocumentScanner
                )
            ),
            relatedSectionIds = listOf("managing_medicines", "expiry_tracking"),
            searchKeywords = listOf(
                "scan", "ocr", "camera", "box",
                "مسح", "كاميرا", "علبة الدواء", "التعرف الضوئي"
            )
        ),

        // G. Search and Organization (Arabic)
        TutorialSectionModel(
            id = "search_organization",
            icon = Icons.Default.Category,
            title = "البحث والتصنيفات والتصدير",
            shortDescription = "البحث الفوري عن الأدوية، والفرز حسب الحالة، وإدارة التصنيفات العلاجية، وتصدير تقارير PDF وCSV.",
            introduction = "حافظ على تنظيم خزانة أدويتك وسهولة الوصول إلى أي دواء باستخدام البحث الفوري، ومرشحات الصلاحية، والتصنيفات العلاجية، وتقارير التصدير.",
            visualWorkflowSteps = listOf(
                "شريط البحث الفوري",
                "بطاقات فرز الحالة",
                "التصنيفات العلاجية",
                "تصدير PDF وCSV"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "البحث بالاسم التجاري أو العلمي",
                    description = "اكتب اسم الدواء أو المادة الفعالة في شريط البحث أعلى الشاشة الرئيسية أو شاشة قائمة الأدوية لتصفية النتائج فوراً."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "تصفية الأدوية حسب حالة الصلاحية",
                    description = "اضغط على بطاقة الإجمالي أو قريب الانتهاء أو منتهي الصلاحية في الشاشة الرئيسية لفتح القائمة المخصصة لكل فئة."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "تنظيم الأدوية عبر التصنيفات العلاجية",
                    description = "افتح شاشة «التصنيفات» من القائمة لاستعراض التصنيفات الافتراضية أو إنشاء تصنيفات مخصصة جديدة."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "تصدير وطباعة قائمة الأدوية",
                    description = "افتح شاشة «التصدير والطباعة» لإنشاء ومشاركة ملف جدول بيانات (CSV) أو تقرير (PDF) جاهز للطباعة."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "مشاركة تقرير PDF مع طبيبك",
                    descriptionOrBody = "تصدير تقرير PDF قبل زيارة الطبيب يمنحك قائمة مرتبة بجميع الأدوية والتراكيز المتوفرة في منزلك."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "التحقق من شريط البحث عند عدم ظهور دواء",
                    descriptionOrBody = "إذا لم يظهر دواء معين في القائمة، تأكد من مسح أي نص مكتوب في شريط البحث أو راجع شاشة إعادة التعبئة."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_categories",
                    destination = TutorialActionDestination.CATEGORIES,
                    label = "فتح التصنيفات",
                    icon = Icons.Default.Category
                ),
                TutorialActionShortcut(
                    id = "shortcut_print_export",
                    destination = TutorialActionDestination.PRINT_EXPORT,
                    label = "فتح التصدير والطباعة",
                    icon = Icons.Default.PictureAsPdf
                )
            ),
            relatedSectionIds = listOf("getting_started", "managing_medicines", "privacy_data_management"),
            searchKeywords = listOf(
                "search", "filter", "category", "export", "pdf", "csv",
                "بحث", "فرز", "تصنيفات", "تصدير", "طباعة"
            )
        ),

        // H. Settings and Personalization (Arabic)
        TutorialSectionModel(
            id = "settings_personalization",
            icon = Icons.Default.Settings,
            title = "الإعدادات والتخصيص",
            shortDescription = "تغيير المظهر (فاتح/داكن)، وتغيير لغة التطبيق، وضبط فترة تنبيه الصلاحية.",
            introduction = "خصص مظهر التطبيق ولغته وإعدادات التنبيهات من خلال شاشة الإعدادات المركزية.",
            visualWorkflowSteps = listOf(
                "فتح الإعدادات",
                "ضبط أيام التنبيه",
                "اختيار المظهر",
                "تغيير اللغة"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "تغيير المظهر حصرياً من الإعدادات",
                    description = "افتح الإعدادات -> وضع المظهر للاختيار بين النظام الافتراضي، الوضع الفاتح، أو الوضع الداكن. يتغير المظهر فوراً في جميع الشاشات دون إعادةوجيهك أو فقدان حالتك الحالية."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "تغيير لغة التطبيق (العربية، الإنجليزية، الفرنسية، الألمانية)",
                    description = "من بطاقة اللغة في الإعدادات، اختر لغتك المفضلة. عند اختيار اللغة العربية يتحول اتجاه الواجهة بالكامل إلى اليمين لليسار (RTL) تلقائياً."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "ضبط فترة التنبيه قبل انتهاء الصلاحية",
                    description = "اختر إحدى المدد الجاهزة (3، 7، 14، أو 30 يوماً) أو أدخل عدداً مخصصاً من الأيام بين 1 و365 يوماً ثم اضغط «حفظ»."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "حالة العمل بدون إنترنت والمزامنة السحابية",
                    description = "اطّلع على حالة التخزين المحلي بدون إنترنت أو ابدأ المزامنة السحابية من أسفل شاشة الإعدادات."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "حفظ تلقائي لتفضيلاتك",
                    descriptionOrBody = "يتم حفظ اختيارك للمظهر واللغة وفترة التنبيه تلقائياً ليبقى مفعّلاً عند إعادة فتح التطبيق."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "موقع تغيير المظهر",
                    descriptionOrBody = "يتوفر خيار تغيير المظهر داخل شاشة الإعدادات فقط للحفاظ على بساطة القائمة الرئيسية."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_open_settings",
                    destination = TutorialActionDestination.SETTINGS,
                    label = "فتح الإعدادات",
                    icon = Icons.Default.Settings
                )
            ),
            relatedSectionIds = listOf("expiry_tracking", "getting_started"),
            searchKeywords = listOf(
                "settings", "theme", "dark", "light", "language", "arabic",
                "الإعدادات", "المظهر", "الوضع الداكن", "الوضع الفاتح", "اللغة"
            )
        ),

        // I. Premium Features (Arabic)
        TutorialSectionModel(
            id = "premium_features",
            icon = Icons.Default.WorkspacePremium,
            title = "مميزات بريميوم (Pro) وإدارة الاشتراك",
            shortDescription = "تعرّف على مزايا الاشتراك الموحد (البحث الذكي، البحث الصوتي، والمحادثة المباشرة) وكيفية إدارته.",
            introduction = "جميع الميزات الأساسية لإدارة الأدوية، ومسح العلب، والجداول، والتنبيهات، وإعادة التعبئة، والتصدير مجانية بالكامل. يتيح لك اشتراك بريميوم (Pro) الموحد فتح ميزات الذكاء الاصطناعي السحابي والدعم المباشر.",
            visualWorkflowSteps = listOf(
                "اختيار باقة شهرية / سنوية",
                "فتح البحث الذكي والصوتي",
                "فتح المحادثة المباشرة",
                "إدارة أو استعادة الاشتراك"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "ما الذي يتضمنه اشتراك Pro؟",
                    description = "يفتح اشتراك بريميوم ثلاث ميزات متقدمة: (1) البحث الذكي بالذكاء الاصطناعي للمعلومات الدوائية، (2) البحث الصوتي الذكي، و(3) مركز المساعدة والمحادثة المباشرة مع فريق الدعم."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "الاشتراك أو التبديل بين الباقات",
                    description = "افتح شاشة اشتراك بريميوم من القائمة (أو بالضغط على أي ميزة تحمل شارة PRO وأيقونة القفل) للاختيار بين الباقة الشهرية والسنوية."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "استعادة المشتريات السابقة",
                    description = "إذا كان لديك اشتراك سابق، اضغط على «استعادة المشتريات» في شاشة بريميوم لإعادة تفعيل مزاياك فوراً."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "إلغاء الاشتراك مع الاحتفاظ بكامل المدة المدفوعة",
                    description = "عند إلغاء اشتراكك، يتم إيقاف التجديد التلقائي وتظهر الحالة «يُلغى في نهاية فترة الفوترة»، وتبقى جميع مزايا Pro فعّالة لديك حتى تاريخ الانتهاء المعروض."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "تمييز ميزات Pro في القائمة",
                    descriptionOrBody = "تظهر ميزات بريميوم في القائمة مع شارة PRO وأيقونة قفل للمستخدم المجاني لتمييزها بوضوح عن الميزات المجانية."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "لا يتم إنهاء الصلاحية فوراً عند الإلغاء",
                    descriptionOrBody = "إلغاء الاشتراك لا يقطع وصولك للميزات فوراً؛ بل تستمر بالاستفادة من بريميوم حتى انتهاء الفترة المدفوعة الحالية."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_open_premium",
                    destination = TutorialActionDestination.PREMIUM_SUBSCRIPTION,
                    label = "فتح اشتراك بريميوم",
                    icon = Icons.Default.WorkspacePremium
                ),
                TutorialActionShortcut(
                    id = "shortcut_open_ai_search",
                    destination = TutorialActionDestination.AI_SEARCH,
                    label = "فتح البحث الذكي",
                    icon = Icons.Default.Search
                )
            ),
            relatedSectionIds = listOf("help_customer_support", "privacy_data_management"),
            searchKeywords = listOf(
                "premium", "pro", "subscription", "ai", "voice", "cancel", "restore",
                "بريميوم", "اشتراك", "البحث الذكي", "البحث الصوتي", "إلغاء", "استعادة"
            )
        ),

        // J. Help Center and Customer Support (Arabic)
        TutorialSectionModel(
            id = "help_customer_support",
            icon = Icons.Default.SupportAgent,
            title = "مركز المساعدة والدعم والإبلاغ عن المشاكل",
            shortDescription = "التواصل مع خدمة العملاء عبر المحادثة المباشرة، أو إرسال بلاغ تقني لفريق التطوير.",
            introduction = "يوفر التطبيق قناتين مستقلتين: المحادثة المباشرة لخدمة العملاء (لمشتركي Pro)، ونظام «الإبلاغ عن مشكلة» المتاح لجميع المستخدمين لإرسال البلاغات التقنية لفريق الهندسة.",
            visualWorkflowSteps = listOf(
                "استفسار عام -> محادثة مباشرة",
                "تذكرة دعم مستقلة",
                "عطل تقني -> الإبلاغ عن مشكلة",
                "الحصول على رقم البلاغ"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "الوصول إلى مركز المساعدة والمحادثة المباشرة (Pro)",
                    description = "افتح مركز المساعدة من القائمة أو الإعدادات لبدء محادثة فورية ثنائية الاتجاه مع ممثلي الدعم عبر تذكرة مخصصة."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "إرسال الرسائل وإنهاء المحادثة",
                    description = "اكتب استفسارك واستقبل ردود فريق الدعم مباشرةً داخل التطبيق. وعند انتهاء الاستفسار اضغط «إنهاء المحادثة» لإغلاق التذكرة."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "الإبلاغ عن مشكلة تقنية (متاح لجميع المستخدمين)",
                    description = "إذا واجهت توقفاً في التطبيق أو زراً لا يعمل أو مشكلة في التذكيرات أو العرض، افتح «الإبلاغ عن مشكلة» من الإعدادات أو مركز المساعدة أو القائمة."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "إرفاق لقطات الشاشة ومعاينة التشخيص",
                    description = "اختر فئة المشكلة، واكتب وصفاً مختصراً، وأرفق حتى 3 لقطات شاشة اختيارية، وعاين البيانات التشخيصية المنقّحة، ثم وافق وأرسل البلاغ لتحصل على رقم مرجعي فريد (مثل BUG-20261112-4A9F)."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "متى أستخدم المحادثة المباشرة ومتى أستخدم الإبلاغ عن مشكلة؟",
                    descriptionOrBody = "استخدم المحادثة المباشرة لاستفسارات الحساب والاشتراك، واستخدم «الإبلاغ عن مشكلة» عند مواجهة أي خطأ برمجي أو عطل تقني."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "فصل تام وحماية للخصوصية",
                    descriptionOrBody = "تُرسل بلاغات الأخطاء التقنية إلى قناة هندسية مستقلة تماماً عن خدمة العملاء، ويتم تلقائياً حذف أي أسماء أدوية أو جرعات من السجلات التشخيصية."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_open_help_center",
                    destination = TutorialActionDestination.HELP_CENTER,
                    label = "فتح مركز المساعدة",
                    icon = Icons.Default.SupportAgent
                ),
                TutorialActionShortcut(
                    id = "shortcut_open_bug_report",
                    destination = TutorialActionDestination.BUG_REPORT,
                    label = "فتح الإبلاغ عن مشكلة",
                    icon = Icons.Outlined.BugReport
                )
            ),
            relatedSectionIds = listOf("premium_features", "troubleshooting_faq", "privacy_data_management"),
            searchKeywords = listOf(
                "help", "support", "live chat", "bug report",
                "مساعدة", "دعم", "محادثة", "الإبلاغ عن مشكلة", "عطل"
            )
        ),

        // K. Privacy and Data Management (Arabic)
        TutorialSectionModel(
            id = "privacy_data_management",
            icon = Icons.Outlined.Shield,
            title = "الخصوصية وإدارة البيانات",
            shortDescription = "تعرّف على كيفية حفظ بيانات أدويتك محلياً على جهازك والميزات التي تتطلب اتصالاً بالإنترنت.",
            introduction = "صُمم تطبيق دوائي المنزلي ليعمل أولاً بدون إنترنت (Offline-First)، حيث تُحفظ بيانات أدويتك وجداولك وسجلات الجرعات محلياً داخل قاعدة بيانات جهازك.",
            visualWorkflowSteps = listOf(
                "قاعدة بيانات محلية",
                "عمل كامل بدون إنترنت",
                "اتصال اختياري للبحث السحابي",
                "تنقيح تلقائي للتشخيص"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "تخزين محلي على جهازك",
                    description = "تُحفظ سجلات الأدوية والكميات وتواريخ الصلاحية والجداول محلياً عبر قاعدة بيانات Room SQLite، وتبقى متاحة في أي وقت حتى بدون اتصال بالإنترنت."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "الميزات التي تحتاج إلى اتصال بالإنترنت",
                    description = "يُستخدم الإنترنت فقط عند طلب معلومات الدواء عبر الإنترنت (OpenFDA وRxNorm وWikipedia)، أو البحث الذكي والصوتي، أو المحادثة المباشرة، أو المزامنة السحابية، أو إرسال بلاغ مشكلة."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "تصدير نسخة من بياناتك",
                    description = "يمكنك في أي وقت استخدام شاشة «التصدير والطباعة» لحفظ نسخة من قائمة أدويتك بصيغة CSV أو PDF."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "حماية الخصوصية في البلاغات التقنية",
                    description = "قبل إرسال أي بلاغ مشكلة، يمكنك معاينة البيانات التشخيصية بالكامل، حيث يقوم النظام تلقائياً بحجب أي مفاتيح سرية أو أسماء أدوية أو جرعات."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "حافظ على أمان الملفات المصدّرة",
                    descriptionOrBody = "تحتوي ملفات PDF وCSV المصدّرة على قائمة أدويتك، لذا احفظها في مكان آمن أو شاركها فقط مع طبيبك."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "حماية الجهاز",
                    descriptionOrBody = "نظراً لأن البيانات محفوظة محلياً على هاتفك، يُنصح دائماً بتفعيل قفل الشاشة على جهازك."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_privacy_export",
                    destination = TutorialActionDestination.PRINT_EXPORT,
                    label = "فتح التصدير والطباعة",
                    icon = Icons.Default.PictureAsPdf
                ),
                TutorialActionShortcut(
                    id = "shortcut_privacy_settings",
                    destination = TutorialActionDestination.SETTINGS,
                    label = "فتح الإعدادات",
                    icon = Icons.Default.Settings
                )
            ),
            relatedSectionIds = listOf("search_organization", "help_customer_support"),
            searchKeywords = listOf(
                "privacy", "offline", "data", "security",
                "الخصوصية", "البيانات", "بدون إنترنت", "أمان"
            )
        ),

        // L. Troubleshooting and Frequently Asked Questions (Arabic)
        TutorialSectionModel(
            id = "troubleshooting_faq",
            icon = Icons.Outlined.QuestionAnswer,
            title = "حل المشاكل والأسئلة الشائعة",
            shortDescription = "إجابات وحلول عملية سريعة لأبرز التساؤلات حول التذكيرات، الصلاحية، المسح الضوئي، والاشتراك.",
            introduction = "اعثر بسرعة على الحلول العملية للأسئلة الأكثر شيوعاً أثناء استخدام دوائي المنزلي.",
            visualWorkflowSteps = listOf(
                "تحديد المشكلة",
                "فحص الأذونات والحالة",
                "استخدام الاختصار المباشر",
                "إرسال بلاغ عند الحاجة"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "تحقّق أولاً من الأذونات وحالة الدواء",
                    description = "أغلب مشاكل عدم ظهور التذكيرات أو عدم إمكانية الجدولة تعود إلى تعطيل إذن الإشعارات في أندرويد، أو انتهاء صلاحية الدواء، أو وصول كميته إلى صفر."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "استعرض الأسئلة الشائعة والاختصارات أدناه",
                    description = "اقرأ الحلول المختصرة بالأسفل واضغط على زر الاختصار المرفق بكل سؤال للانتقال مباشرةً إلى الشاشة المعنية."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "هل ما زلت تواجه مشكلة؟",
                    descriptionOrBody = "إذا استمرت المشكلة، اضغط على زر «فتح الإبلاغ عن مشكلة» بالأسفل لإرسال تفاصيل العطل لفريق التطوير."
                )
            ),
            importantNotes = emptyList(),
            faqItems = listOf(
                TutorialFaqItem(
                    id = "faq_reminders_not_appearing",
                    question = "لماذا لا تصلني إشعارات تذكير الأدوية؟",
                    answer = "1. افتح شاشة «جدول الأدوية» وتأكد من منح إذن الإشعارات إذا ظهرت لافتة التنبيه.\n2. تأكد أن حالة الجدول «نشط» وليس «متوقف مؤقتاً».\n3. تحقق من أن الدواء غير منتهي الصلاحية، حيث يتم إيقاف تذكيرات الأدوية المنتهية تلقائياً.",
                    actionDestination = TutorialActionDestination.MEDICATION_SCHEDULES,
                    actionLabel = "فتح جداول الأدوية"
                ),
                TutorialFaqItem(
                    id = "faq_marked_expired",
                    question = "لماذا يظهر الدواء كمنتهي الصلاحية أو قريب الانتهاء؟",
                    answer = "يظهر الدواء باللون الأحمر (منتهي) إذا حلّ أو مضى تاريخ انتهاء صلاحيته المسجل، وباللون البرتقالي (قريب الانتهاء) إذا كان تاريخ انتهائه يقع ضمن «فترة التنبيه قبل انتهاء الصلاحية» المحددة في الإعدادات.",
                    actionDestination = TutorialActionDestination.SETTINGS,
                    actionLabel = "فحص فترة التنبيه"
                ),
                TutorialFaqItem(
                    id = "faq_cannot_create_schedule",
                    question = "لماذا لا يمكنني إنشاء جدول أو تسجيل جرعة لدواء معين؟",
                    answer = "لضمان سلامتك، يمنع التطبيق جدولة أو تسجيل جرعات لأي دواء منتهي الصلاحية أو وصلت كميته المتبقية إلى صفر (0). قم بإعادة تعبئة الدواء أو تحديث تاريخ صلاحيته أولاً.",
                    actionDestination = TutorialActionDestination.REFILL_NEEDED,
                    actionLabel = "فتح إعادة التعبئة"
                ),
                TutorialFaqItem(
                    id = "faq_medicine_missing",
                    question = "لماذا اختفى دواء من قائمة الأدوية المتوفرة؟",
                    answer = "تأكد أولاً من مسح أي نص في شريط البحث. وإذا كانت كمية الدواء قد وصلت إلى صفر، ستجده في شاشة «بحاجة لإعادة تعبئة» أو شاشة «أدوية لمرة واحدة».",
                    actionDestination = TutorialActionDestination.MEDICINE_LIST_ALL,
                    actionLabel = "عرض جميع الأدوية"
                ),
                TutorialFaqItem(
                    id = "faq_scanner_not_recognizing",
                    question = "لماذا لم يتعرف الماسح الضوئي على تاريخ الصلاحية أو الاسم؟",
                    answer = "التواريخ المحفورة بدون حبر أو الإضاءة المنعكسة قد تقلل دقة القراءة الضوئية. أعد التصوير في إضاءة واضحة، أو عدّل الحقول واختر تاريخ الصلاحية يدوياً في شاشة المراجعة.",
                    actionDestination = TutorialActionDestination.SCAN_BOX,
                    actionLabel = "فتح ماسح العلبة"
                ),
                TutorialFaqItem(
                    id = "faq_premium_unavailable",
                    question = "لماذا تظهر ميزة البحث الذكي أو المحادثة المباشرة مقفلة؟",
                    answer = "تتطلب هذه الميزات اشتراك بريميوم (Pro) نشطاً. افتح شاشة اشتراك بريميوم للاشتراك أو اضغط «استعادة المشتريات» إذا كان لديك اشتراك سابق.",
                    actionDestination = TutorialActionDestination.PREMIUM_SUBSCRIPTION,
                    actionLabel = "فتح اشتراك بريميوم"
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_faq_bug_report",
                    destination = TutorialActionDestination.BUG_REPORT,
                    label = "فتح الإبلاغ عن مشكلة",
                    icon = Icons.Outlined.BugReport
                )
            ),
            relatedSectionIds = listOf("schedules_reminders", "expiry_tracking", "help_customer_support"),
            searchKeywords = listOf(
                "troubleshooting", "faq", "problem", "why",
                "الأسئلة الشائعة", "حل المشاكل", "لماذا", "مشكلة"
            )
        )
    )
}
