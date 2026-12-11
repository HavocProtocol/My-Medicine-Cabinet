package com.example

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.ui.screens.TutorialScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.tutorial.TutorialActionDestination
import com.example.ui.tutorial.TutorialContentCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class TutorialScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    private val expectedSectionIds = listOf(
        "getting_started",
        "managing_medicines",
        "expiry_tracking",
        "schedules_reminders",
        "refill_management",
        "scanning_identification",
        "search_organization",
        "settings_personalization",
        "premium_features",
        "help_customer_support",
        "privacy_data_management",
        "troubleshooting_faq"
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("tutorial_progress_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun test01_catalogContainsAll12ComprehensiveCategoriesInEnglishAndArabic() {
        val enSections = TutorialContentCatalog.getSections(context, forceArabic = false)
        val arSections = TutorialContentCatalog.getSections(context, forceArabic = true)

        assertEquals(12, enSections.size)
        assertEquals(12, arSections.size)
        assertEquals(expectedSectionIds, enSections.map { it.id })
        assertEquals(expectedSectionIds, arSections.map { it.id })

        enSections.forEach { section ->
            assertTrue("Title must not be blank for ${section.id}", section.title.isNotBlank())
            assertTrue("Short description must not be blank for ${section.id}", section.shortDescription.isNotBlank())
            assertTrue("Introduction must not be blank for ${section.id}", section.introduction.isNotBlank())
            assertTrue("Workflow steps must not be empty for ${section.id}", section.visualWorkflowSteps.isNotEmpty())
            assertTrue("Steps must not be empty for ${section.id}", section.steps.isNotEmpty())
            assertTrue("Action shortcuts must not be empty for ${section.id}", section.actionShortcuts.isNotEmpty())
        }

        arSections.forEach { section ->
            assertTrue("Arabic title must not be blank for ${section.id}", section.title.isNotBlank())
            assertTrue("Arabic short description must not be blank for ${section.id}", section.shortDescription.isNotBlank())
            assertTrue("Arabic introduction must not be blank for ${section.id}", section.introduction.isNotBlank())
            assertTrue("Arabic workflow steps must not be empty for ${section.id}", section.visualWorkflowSteps.isNotEmpty())
            assertTrue("Arabic steps must not be empty for ${section.id}", section.steps.isNotEmpty())
            assertTrue("Arabic action shortcuts must not be empty for ${section.id}", section.actionShortcuts.isNotEmpty())
        }

        // Verify ARB localization bundles also load cleanly
        val enArb = TutorialContentCatalog.loadArbBundle(context, isArabic = false)
        val arArb = TutorialContentCatalog.loadArbBundle(context, isArabic = true)
        assertTrue(enArb["tutorial_welcome_headline"]?.contains("Home Medicine Cabinet") == true)
        assertTrue(arArb["tutorial_welcome_headline"]?.contains("دوائي المنزلي") == true)
    }

    @Test
    fun test02_expandCollapseMultipleSectionsIndependentlyAndTrackProgress() {
        composeRule.setContent {
            MyApplicationTheme(themeMode = 1) {
                TutorialScreen(
                    onBack = {},
                    onNavigateToRoute = {},
                    forceArabic = false
                )
            }
        }

        // Initially collapsed
        composeRule.onNodeWithTag("tutorial_welcome_card").assertIsDisplayed()
        composeRule.onNodeWithTag("tutorial_section_header_getting_started").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("tutorial_section_body_getting_started").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("tutorial_section_body_managing_medicines").fetchSemanticsNodes().size)

        // Expand "Getting Started"
        composeRule.onNodeWithTag("tutorial_section_header_getting_started").performClick()
        composeRule.waitForIdle()
        assertTrue(
            composeRule.onAllNodesWithTag("tutorial_section_body_getting_started")
                .fetchSemanticsNodes().isNotEmpty()
        )

        // Expand "Managing Medicines" while "Getting Started" stays expanded
        composeRule.onNodeWithTag("tutorial_sections_list")
            .performScrollToNode(hasTestTag("tutorial_section_header_managing_medicines"))
        composeRule.onNodeWithTag("tutorial_section_header_managing_medicines").performClick()
        composeRule.waitForIdle()

        assertTrue(
            composeRule.onAllNodesWithTag("tutorial_section_body_managing_medicines")
                .fetchSemanticsNodes().isNotEmpty()
        )

        // Verify progress tracking persisted both explored sections
        val explored = TutorialContentCatalog.getExploredSectionIds(context)
        assertTrue(explored.contains("getting_started"))
        assertTrue(explored.contains("managing_medicines"))

        // Scroll back to "Getting Started" and verify it is still expanded, then collapse it
        composeRule.onNodeWithTag("tutorial_sections_list").performScrollToIndex(2)
        composeRule.waitForIdle()
        assertTrue(
            composeRule.onAllNodesWithTag("tutorial_section_body_getting_started")
                .fetchSemanticsNodes().isNotEmpty()
        )

        composeRule.onNodeWithTag("tutorial_section_header_getting_started").performClick()
        composeRule.waitForIdle()

        assertEquals(0, composeRule.onAllNodesWithTag("tutorial_section_body_getting_started").fetchSemanticsNodes().size)
    }

    @Test
    fun test03_searchFiltersSectionsAndHandlesEmptyState() {
        composeRule.setContent {
            MyApplicationTheme(themeMode = 1) {
                TutorialScreen(
                    onBack = {},
                    onNavigateToRoute = {},
                    forceArabic = false
                )
            }
        }

        // Search for "OCR" -> should match Medicine Scanning and Identification
        composeRule.onNodeWithTag("tutorial_search_input").performTextInput("OCR")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tutorial_section_card_scanning_identification").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("tutorial_section_card_refill_management").fetchSemanticsNodes().size)

        // Clear search
        composeRule.onNodeWithTag("tutorial_search_clear_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tutorial_section_card_getting_started").assertIsDisplayed()

        // Search for nonexistent keyword -> shows friendly empty state
        composeRule.onNodeWithTag("tutorial_search_input").performTextInput("xyznonexistentkeyword999")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tutorial_empty_search_state").assertIsDisplayed()
        composeRule.onNodeWithTag("tutorial_reset_search_button")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tutorial_section_card_getting_started").assertIsDisplayed()
    }

    @Test
    fun test04_interactiveNavigationShortcutsAndFaqActionsTriggerCorrectRoutes() {
        val navigatedRoutes = mutableListOf<String>()

        composeRule.setContent {
            MyApplicationTheme(themeMode = 1) {
                TutorialScreen(
                    onBack = {},
                    onNavigateToRoute = { route -> navigatedRoutes.add(route) },
                    forceArabic = false
                )
            }
        }

        // Expand "Managing Medicines" and trigger "Open Add Medicine"
        composeRule.onNodeWithTag("tutorial_sections_list")
            .performScrollToNode(hasTestTag("tutorial_section_header_managing_medicines"))
        composeRule.onNodeWithTag("tutorial_section_header_managing_medicines").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tutorial_action_shortcut_add_medicine")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertTrue(navigatedRoutes.contains(TutorialActionDestination.ADD_MEDICINE.route))

        // Scroll to "Troubleshooting & FAQ" and trigger an FAQ action shortcut
        composeRule.onNodeWithTag("tutorial_sections_list")
            .performScrollToNode(hasTestTag("tutorial_section_header_troubleshooting_faq"))
        composeRule.onNodeWithTag("tutorial_section_header_troubleshooting_faq").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tutorial_faq_action_faq_reminders_not_appearing")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertTrue(navigatedRoutes.contains(TutorialActionDestination.MEDICATION_SCHEDULES.route))
    }

    @Test
    fun test05_arabicRtlLocalizationAndDarkThemeCompatibility() {
        val navigatedRoutes = mutableListOf<String>()

        composeRule.setContent {
            MyApplicationTheme(themeMode = 2) {
                TutorialScreen(
                    onBack = {},
                    onNavigateToRoute = { route -> navigatedRoutes.add(route) },
                    forceArabic = true
                )
            }
        }

        // Verify Arabic welcome card & first section render properly in Dark Theme + RTL
        composeRule.onNodeWithTag("tutorial_welcome_card").assertIsDisplayed()
        composeRule.onNodeWithText("البداية والتعرّف على التطبيق").assertIsDisplayed()

        // Search in Arabic for "صلاحية" (Expiry)
        composeRule.onNodeWithTag("tutorial_search_input").performTextInput("صلاحية")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tutorial_sections_list")
            .performScrollToNode(hasTestTag("tutorial_section_card_expiry_tracking"))
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tutorial_section_card_expiry_tracking").assertIsDisplayed()
        assertFalse(
            composeRule.onAllNodesWithTag("tutorial_section_body_expiry_tracking")
                .fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun test06_frenchAndGermanTranslationsWithoutLanguageSpilloverAndSecretsConfigured() {
        val frSections = TutorialContentCatalog.getSections(context, forceLanguageCode = "fr")
        val deSections = TutorialContentCatalog.getSections(context, forceLanguageCode = "de")

        assertEquals(12, frSections.size)
        assertEquals(12, deSections.size)
        assertEquals(expectedSectionIds, frSections.map { it.id })
        assertEquals(expectedSectionIds, deSections.map { it.id })

        // Verify French and German titles are translated and distinct from English/Arabic
        assertEquals("Premiers pas", frSections.first().title)
        assertEquals("Erste Schritte", deSections.first().title)

        val arabicCharRegex = Regex("[\\u0600-\\u06FF]")
        frSections.forEach { section ->
            assertFalse("French section ${section.id} must not contain Arabic characters", arabicCharRegex.containsMatchIn(section.title))
            assertFalse("French description ${section.id} must not contain Arabic characters", arabicCharRegex.containsMatchIn(section.shortDescription))
        }
        deSections.forEach { section ->
            assertFalse("German section ${section.id} must not contain Arabic characters", arabicCharRegex.containsMatchIn(section.title))
            assertFalse("German description ${section.id} must not contain Arabic characters", arabicCharRegex.containsMatchIn(section.shortDescription))
        }

        // Verify default Telegram Support and Bug Report configs have valid secrets and isolation
        val supportConfig = com.example.services.TelegramSupportConfig()
        val bugConfig = com.example.services.BugReportConfig()
        assertTrue("Default TelegramSupportConfig must be configured", supportConfig.isConfigured())
        assertTrue("Default BugReportConfig must be configured", bugConfig.isBotConfigured())
        bugConfig.validateIsolationFromCustomerSupport()
    }
}
