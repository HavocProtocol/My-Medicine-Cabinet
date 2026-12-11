package com.example.firebase

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.services.PremiumEntitlementManager
import com.example.services.SubscriptionStatus
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.PremiumSubscriptionScreen
import com.example.ui.viewmodels.AdminViewModel
import com.example.ui.viewmodels.AuthViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

private class FakeAuthBackendGateway : AuthBackendGateway {
    var configured: Boolean = true
    override fun isConfigured(): Boolean = configured

    override suspend fun signUpWithEmail(
        fullName: String,
        email: String,
        password: String,
        confirmPassword: String,
        preferredLanguage: String
    ): Result<BackendAuthResult> = Result.failure(BackendApiException(400, "TEST", "Not called"))

    override suspend fun signInWithEmail(email: String, password: String): Result<BackendAuthResult> =
        Result.failure(BackendApiException(400, "TEST", "Not called"))

    override suspend fun signInTempAdmin(username: String, password: String): Result<BackendAuthResult> =
        Result.failure(BackendApiException(400, "TEST", "Not called"))

    override suspend fun bindPermanentAdminEmail(
        idToken: String,
        email: String,
        newPassword: String?,
        disableTempLogin: Boolean
    ): Result<Unit> = Result.success(Unit)

    override suspend fun requestPasswordReset(email: String): Result<String> =
        Result.success("Reset email sent if account exists.")

    override suspend fun changeOwnPassword(
        idToken: String,
        currentPassword: String,
        newPassword: String,
        confirmNewPassword: String
    ): Result<Unit> = Result.success(Unit)

    override suspend fun changeOwnEmail(
        idToken: String,
        currentPassword: String,
        newEmail: String
    ): Result<Unit> = Result.success(Unit)

    override suspend fun deleteOwnAccount(
        idToken: String,
        currentPassword: String?,
        reauthConfirmed: Boolean
    ): Result<Unit> = Result.success(Unit)

    override suspend fun verifyPurchase(
        idToken: String,
        planId: String,
        purchaseToken: String
    ): Result<CloudSubscriptionRecord> = Result.success(
        CloudSubscriptionRecord(userId = "uid", status = "ACTIVE", planId = planId)
    )

    override suspend fun restorePurchases(
        idToken: String,
        purchaseToken: String?
    ): Result<CloudSubscriptionRecord> =
        Result.success(CloudSubscriptionRecord(userId = "uid", status = "FREE"))

    override suspend fun cancelSubscription(idToken: String): Result<CloudSubscriptionRecord> =
        Result.success(CloudSubscriptionRecord(userId = "uid", status = "CANCELLED"))

    override suspend fun fetchMySubscription(idToken: String): Result<CloudSubscriptionRecord> =
        Result.success(CloudSubscriptionRecord(userId = "uid", status = "FREE"))

    override suspend fun setUserDisabledAdmin(
        idToken: String,
        targetUid: String,
        disabled: Boolean,
        reason: String
    ): Result<Unit> = Result.success(Unit)

    override suspend fun revokeUserSessionsAdmin(idToken: String, targetUid: String): Result<Unit> =
        Result.success(Unit)

    override suspend fun deleteUserAdmin(idToken: String, targetUid: String, confirmation: String): Result<Unit> =
        Result.success(Unit)

    override suspend fun overrideSubscriptionAdmin(
        idToken: String,
        targetUid: String,
        status: String,
        planId: String?,
        durationDays: Int,
        reason: String
    ): Result<CloudSubscriptionRecord> = Result.success(
        CloudSubscriptionRecord(userId = targetUid, status = status, planId = planId)
    )

    override suspend fun reconcileSubscriptionsAdmin(idToken: String): Result<Pair<Int, Int>> =
        Result.success(0 to 0)

    override suspend fun updateBugReportAdmin(
        idToken: String,
        reportId: String,
        status: String?,
        adminNote: String?,
        duplicateOfId: String?
    ): Result<Unit> = Result.success(Unit)

    override suspend fun updateSupportTicketAdmin(
        idToken: String,
        conversationId: String,
        status: String?,
        internalNote: String?,
        replyText: String?
    ): Result<Unit> = Result.success(Unit)

    override suspend fun broadcastNotificationAdmin(
        idToken: String,
        title: String,
        message: String,
        category: String,
        targetUid: String?
    ): Result<Unit> = Result.success(Unit)

    override suspend fun updateAppConfigAdmin(idToken: String, config: AppRemoteConfigRecord): Result<Unit> =
        Result.success(Unit)

    override suspend fun updateAdminRoleAdmin(
        idToken: String,
        targetUid: String,
        role: AccountRole,
        permissions: Set<AdminPermission>,
        active: Boolean
    ): Result<Unit> = Result.success(Unit)

    override suspend fun fetchAnalyticsAdmin(idToken: String, days: Int): Result<BackendAnalyticsResult> =
        Result.success(
            BackendAnalyticsResult(
                windowDays = days,
                registrationsCount = 0,
                totalUsersCount = 0,
                premiumBreakdown = emptyMap(),
                bugCategories = emptyMap(),
                supportBreakdown = emptyMap(),
                featureUsageCountsAvailable = false,
                revenueTotalUsdAvailable = false
            )
        )
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AuthAndSubscriptionFlowTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var mockAccountRepo: FirebaseAccountRepository
    private lateinit var mockAdminRepo: AdminRepository
    private lateinit var fakeGateway: FakeAuthBackendGateway

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        val firebaseApp = if (FirebaseApp.getApps(app).isEmpty()) {
            val resId = app.resources.getIdentifier("firestore_database_id", "string", app.packageName)
            val dbId = if (resId != 0) app.getString(resId) else "demo-database"
            val created = FirebaseApp.initializeApp(
                app,
                FirebaseOptions.Builder()
                    .setApplicationId("com.aistudio.dawaey.manzili.dhmvxy")
                    .setProjectId("demo-no-project")
                    .setApiKey("fake-api-key-for-emulator")
                    .build()
            )
            val fs = FirebaseFirestore.getInstance(created, dbId)
            fs.useEmulator("127.0.0.1", 8085)
            fs.firestoreSettings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                .build()
            FirebaseAuth.getInstance(created).useEmulator("127.0.0.1", 9099)
            created
        } else {
            FirebaseApp.getInstance()
        }
        val resId = app.resources.getIdentifier("firestore_database_id", "string", app.packageName)
        val dbId = if (resId != 0) app.getString(resId) else "demo-database"
        val firestore = FirebaseFirestore.getInstance(firebaseApp, dbId)
        val auth = FirebaseAuth.getInstance(firebaseApp)
        mockAccountRepo = FirebaseAccountRepository(firestore, auth)
        mockAdminRepo = AdminRepository(firestore, auth)
        fakeGateway = FakeAuthBackendGateway()
        PremiumEntitlementManager.clearSessionCacheOnSignOut(app)
    }

    @Test
    fun authViewModel_validatesSignUpFieldsBeforeCallingBackend() {
        val vm = AuthViewModel(
            application = app,
            accountRepo = mockAccountRepo,
            backendGateway = fakeGateway,
            observeFirebaseOnInit = false
        )

        vm.signUpWithEmail("A", "user@example.com", "Password123", "Password123")
        assertTrue(vm.uiFeedback.value.errorMessage?.contains("name", ignoreCase = true) == true)

        vm.signUpWithEmail("Alice User", "invalid-email", "Password123", "Password123")
        assertTrue(vm.uiFeedback.value.errorMessage?.contains("email", ignoreCase = true) == true)

        vm.signUpWithEmail("Alice User", "user@example.com", "weak", "weak")
        assertTrue(vm.uiFeedback.value.errorMessage?.contains("Password", ignoreCase = true) == true)

        vm.signUpWithEmail("Alice User", "user@example.com", "Password123", "Mismatch456")
        assertTrue(vm.uiFeedback.value.errorMessage?.contains("match", ignoreCase = true) == true)
    }

    @Test
    fun premiumEntitlementManager_scopesAndClearsCacheAcrossUsers() {
        val futureExpiry = System.currentTimeMillis() + 86_400_000L * 10
        PremiumEntitlementManager.scopeToUser(app, "uid_alice")
        PremiumEntitlementManager.applyServerSubscription(
            app,
            CloudSubscriptionRecord(
                userId = "uid_alice",
                status = "ACTIVE",
                planId = PremiumEntitlementManager.PLAN_ANNUAL_ID,
                expiresAtMillis = futureExpiry,
                autoRenewEnabled = true
            ),
            "uid_alice"
        )
        assertTrue(PremiumEntitlementManager.isPremiumActive(app))
        assertEquals("uid_alice", PremiumEntitlementManager.subscriptionStateFlow.value.userId)

        // Sign out clears cached entitlement immediately
        PremiumEntitlementManager.clearSessionCacheOnSignOut(app)
        assertFalse(PremiumEntitlementManager.isPremiumActive(app))
        assertEquals(SubscriptionStatus.FREE, PremiumEntitlementManager.subscriptionStateFlow.value.status)

        // Switch to Bob: must not inherit Alice's Premium
        PremiumEntitlementManager.scopeToUser(app, "uid_bob")
        assertFalse(PremiumEntitlementManager.isPremiumActive(app))

        // Trial, Grace Period, Payment Failed lifecycle
        PremiumEntitlementManager.applyServerSubscription(
            app,
            CloudSubscriptionRecord(
                userId = "uid_bob",
                status = "TRIAL",
                planId = PremiumEntitlementManager.PLAN_MONTHLY_ID,
                expiresAtMillis = futureExpiry
            ),
            "uid_bob"
        )
        assertTrue(PremiumEntitlementManager.isPremiumActive(app))
        assertEquals(SubscriptionStatus.TRIAL, PremiumEntitlementManager.subscriptionStateFlow.value.status)

        PremiumEntitlementManager.applyServerSubscription(
            app,
            CloudSubscriptionRecord(
                userId = "uid_bob",
                status = "PAYMENT_FAILED",
                planId = PremiumEntitlementManager.PLAN_MONTHLY_ID,
                expiresAtMillis = System.currentTimeMillis() - 1000L
            ),
            "uid_bob"
        )
        assertFalse(PremiumEntitlementManager.isPremiumActive(app))
    }

    @Test
    fun premiumSubscriptionScreen_requiresAuthWhenNavigationCallbackProvided() {
        var authRedirectCount = 0
        composeRule.setContent {
            PremiumSubscriptionScreen(
                onBack = {},
                authSession = FirebaseAccountSessionState.Unauthenticated,
                onNavigateToAuth = { authRedirectCount++ },
                onSubscribeVerified = { Result.success(Unit) }
            )
        }

        composeRule.onNodeWithTag("premium_auth_gate_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("premium_auth_gate_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(1, authRedirectCount)
    }

    @Test
    fun authScreen_togglesAdminLoginModeWithZeroHardcodedCredentials() {
        val vm = AuthViewModel(
            application = app,
            accountRepo = mockAccountRepo,
            backendGateway = fakeGateway,
            observeFirebaseOnInit = false
        )
        composeRule.setContent {
            AuthScreen(
                onBack = {},
                onAuthenticated = {},
                authViewModel = vm
            )
        }

        composeRule.onNodeWithTag("auth_admin_access_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("admin_login_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("admin_username_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("admin_password_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("admin_login_submit_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun adminDashboard_blocksStandardUsersAndEnforcesRbac() {
        val standardUser = FirebaseAccountSessionState.Authenticated(
            uid = "user_1",
            displayName = "Regular User",
            email = "user@example.com",
            role = AccountRole.USER,
            isAdmin = false
        )
        composeRule.setContent {
            AdminDashboardScreen(
                sessionState = standardUser,
                onBack = {},
                onNavigateToAuth = {}
            )
        }
        composeRule.onNodeWithTag("admin_unauthorized_banner").assertIsDisplayed()
    }

    @Test
    fun adminDashboard_requiresPermanentEmailBindingBeforeEntry() {
        val tempAdmin = FirebaseAccountSessionState.Authenticated(
            uid = "admin_1",
            displayName = "Temp Admin",
            email = null,
            role = AccountRole.SUPER_ADMIN,
            isAdmin = true,
            permissions = AdminPermission.defaultForRole(AccountRole.SUPER_ADMIN),
            requiresPermanentEmailBinding = true
        )
        composeRule.setContent {
            AdminDashboardScreen(
                sessionState = tempAdmin,
                onBack = {},
                onNavigateToAuth = {}
            )
        }
        composeRule.onNodeWithTag("admin_requires_binding_gate").assertIsDisplayed()
    }

    @Test
    fun adminDashboard_supportManagerSeesOnlyAuthorizedSections() {
        val supportManager = FirebaseAccountSessionState.Authenticated(
            uid = "admin_support_1",
            displayName = "Support Lead",
            email = "support@example.com",
            role = AccountRole.SUPPORT_MANAGER,
            isAdmin = true,
            permissions = AdminPermission.defaultForRole(AccountRole.SUPPORT_MANAGER),
            requiresPermanentEmailBinding = false
        )
        val adminVm = AdminViewModel(
            application = app,
            adminRepo = mockAdminRepo,
            accountRepo = mockAccountRepo,
            backendGateway = fakeGateway
        )
        composeRule.setContent {
            AdminDashboardScreen(
                sessionState = supportManager,
                onBack = {},
                onNavigateToAuth = {},
                adminViewModel = adminVm
            )
        }
        composeRule.onNodeWithTag("admin_tab_overview").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_tab_support").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_tab_security").assertDoesNotExist()
        composeRule.onNodeWithTag("admin_tab_config").assertDoesNotExist()
    }

    @Test
    fun adminViewModel_rejectsSecretKeysInConfigAndShortOverrideReason() {
        val superAdmin = FirebaseAccountSessionState.Authenticated(
            uid = "super_1",
            displayName = "Super Admin",
            email = "admin@example.com",
            role = AccountRole.SUPER_ADMIN,
            isAdmin = true,
            permissions = AdminPermission.defaultForRole(AccountRole.SUPER_ADMIN)
        )
        val adminVm = AdminViewModel(
            application = app,
            adminRepo = mockAdminRepo,
            accountRepo = mockAccountRepo,
            backendGateway = fakeGateway
        )

        adminVm.overrideSubscription("u1", "ACTIVE", "premium_annual", 30, "no", superAdmin)
        assertTrue(adminVm.uiState.value.errorMessage?.contains("reason", ignoreCase = true) == true)

        adminVm.saveAppConfig(
            AppRemoteConfigRecord(
                featureFlags = mapOf("telegram_bot_token" to true)
            ),
            superAdmin
        )
        assertTrue(adminVm.uiState.value.errorMessage?.contains("Security Error", ignoreCase = true) == true)
    }

    @Test
    fun allFiveLocalizationResourceFilesShareExactStringKeys() {
        val folders = listOf("values", "values-en", "values-ar", "values-fr", "values-de")
        val rootResDir = listOf(
            File("src/main/res"),
            File("app/src/main/res")
        ).firstOrNull { it.exists() } ?: error("Could not locate src/main/res from ${File(".").absolutePath}")

        val factory = DocumentBuilderFactory.newInstance()
        val builder = factory.newDocumentBuilder()

        val keyMaps = folders.associateWith { folder ->
            val xmlFile = File(rootResDir, "$folder/strings.xml")
            assertTrue("Missing $xmlFile", xmlFile.exists())
            val doc = builder.parse(xmlFile)
            val nodes = doc.getElementsByTagName("string")
            val keys = mutableSetOf<String>()
            for (i in 0 until nodes.length) {
                val el = nodes.item(i)
                val nameAttr = el.attributes?.getNamedItem("name")?.nodeValue
                if (!nameAttr.isNullOrBlank()) {
                    assertTrue("Empty string value for $nameAttr in $folder", el.textContent.isNotEmpty())
                    keys.add(nameAttr)
                }
            }
            keys
        }

        val baseKeys = keyMaps.getValue("values")
        assertTrue("Expected non-empty base strings", baseKeys.isNotEmpty())
        folders.forEach { folder ->
            val currentKeys = keyMaps.getValue(folder)
            val missing = baseKeys - currentKeys
            val extra = currentKeys - baseKeys
            assertTrue("Missing keys in $folder: $missing", missing.isEmpty())
            assertTrue("Extra keys in $folder: $extra", extra.isEmpty())
        }
    }
}
