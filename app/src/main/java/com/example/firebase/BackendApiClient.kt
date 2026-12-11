package com.example.firebase

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class BackendAuthResult(
    val uid: String,
    val email: String?,
    val displayName: String?,
    val emailVerified: Boolean,
    val role: AccountRole,
    val isAdmin: Boolean,
    val permissions: Set<AdminPermission>,
    val customToken: String,
    val requiresPermanentEmailBinding: Boolean = false
)

data class BackendAnalyticsResult(
    val windowDays: Int,
    val registrationsCount: Int,
    val totalUsersCount: Int,
    val premiumBreakdown: Map<String, Int>,
    val bugCategories: Map<String, Int>,
    val supportBreakdown: Map<String, Int>,
    val featureUsageCountsAvailable: Boolean,
    val revenueTotalUsdAvailable: Boolean
)

class BackendNotConfiguredException(
    message: String = "Backend API URL (BACKEND_API_BASE_URL) is not configured. Deploy the Cloudflare Worker from /functions and set BACKEND_API_BASE_URL in Secrets."
) : IllegalStateException(message)

class BackendApiException(
    val statusCode: Int,
    val errorCode: String,
    override val message: String
) : Exception(message)

interface AuthBackendGateway {
    fun isConfigured(): Boolean

    suspend fun signUpWithEmail(
        fullName: String,
        email: String,
        password: String,
        confirmPassword: String,
        preferredLanguage: String
    ): Result<BackendAuthResult>

    suspend fun signInWithEmail(email: String, password: String): Result<BackendAuthResult>

    suspend fun signInTempAdmin(username: String, password: String): Result<BackendAuthResult>

    suspend fun bindPermanentAdminEmail(
        idToken: String,
        email: String,
        newPassword: String?,
        disableTempLogin: Boolean
    ): Result<Unit>

    suspend fun requestPasswordReset(email: String): Result<String>

    suspend fun changeOwnPassword(
        idToken: String,
        currentPassword: String,
        newPassword: String,
        confirmNewPassword: String
    ): Result<Unit>

    suspend fun changeOwnEmail(
        idToken: String,
        currentPassword: String,
        newEmail: String
    ): Result<Unit>

    suspend fun deleteOwnAccount(
        idToken: String,
        currentPassword: String?,
        reauthConfirmed: Boolean
    ): Result<Unit>

    suspend fun verifyPurchase(
        idToken: String,
        planId: String,
        purchaseToken: String
    ): Result<CloudSubscriptionRecord>

    suspend fun restorePurchases(
        idToken: String,
        purchaseToken: String? = null
    ): Result<CloudSubscriptionRecord>

    suspend fun cancelSubscription(idToken: String): Result<CloudSubscriptionRecord>

    suspend fun fetchMySubscription(idToken: String): Result<CloudSubscriptionRecord>

    // Admin actions
    suspend fun setUserDisabledAdmin(
        idToken: String,
        targetUid: String,
        disabled: Boolean,
        reason: String
    ): Result<Unit>

    suspend fun revokeUserSessionsAdmin(idToken: String, targetUid: String): Result<Unit>

    suspend fun deleteUserAdmin(idToken: String, targetUid: String, confirmation: String): Result<Unit>

    suspend fun overrideSubscriptionAdmin(
        idToken: String,
        targetUid: String,
        status: String,
        planId: String?,
        durationDays: Int,
        reason: String
    ): Result<CloudSubscriptionRecord>

    suspend fun reconcileSubscriptionsAdmin(idToken: String): Result<Pair<Int, Int>>

    suspend fun updateBugReportAdmin(
        idToken: String,
        reportId: String,
        status: String?,
        adminNote: String?,
        duplicateOfId: String?
    ): Result<Unit>

    suspend fun updateSupportTicketAdmin(
        idToken: String,
        conversationId: String,
        status: String?,
        internalNote: String?,
        replyText: String?
    ): Result<Unit>

    suspend fun broadcastNotificationAdmin(
        idToken: String,
        title: String,
        message: String,
        category: String,
        targetUid: String?
    ): Result<Unit>

    suspend fun updateAppConfigAdmin(
        idToken: String,
        config: AppRemoteConfigRecord
    ): Result<Unit>

    suspend fun updateAdminRoleAdmin(
        idToken: String,
        targetUid: String,
        role: AccountRole,
        permissions: Set<AdminPermission>,
        active: Boolean
    ): Result<Unit>

    suspend fun fetchAnalyticsAdmin(idToken: String, days: Int): Result<BackendAnalyticsResult>
}

class HttpBackendApiClient(
    private val baseUrlProvider: () -> String = { BuildConfig.BACKEND_API_BASE_URL },
    private val client: OkHttpClient = SharedClient
) : AuthBackendGateway {

    override fun isConfigured(): Boolean = normalizedBaseUrl().isNotBlank()

    private fun normalizedBaseUrl(): String =
        baseUrlProvider().trim().removeSurrounding("\"").trim().trimEnd('/')

    private suspend fun executeJson(
        method: String,
        path: String,
        body: JSONObject? = null,
        idToken: String? = null
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl()
        if (baseUrl.isBlank()) {
            return@withContext Result.failure(BackendNotConfiguredException())
        }
        try {
            val reqBuilder = Request.Builder().url("$baseUrl$path")
            if (!idToken.isNullOrBlank()) {
                reqBuilder.addHeader("Authorization", "Bearer $idToken")
            }
            val mediaType = "application/json; charset=utf-8".toMediaType()
            when (method.uppercase()) {
                "GET" -> reqBuilder.get()
                "POST" -> reqBuilder.post((body ?: JSONObject()).toString().toRequestBody(mediaType))
                "PUT" -> reqBuilder.put((body ?: JSONObject()).toString().toRequestBody(mediaType))
                "PATCH" -> reqBuilder.patch((body ?: JSONObject()).toString().toRequestBody(mediaType))
                "DELETE" -> reqBuilder.delete((body ?: JSONObject()).toString().toRequestBody(mediaType))
                else -> reqBuilder.method(method, body?.toString()?.toRequestBody(mediaType))
            }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val json = if (raw.isNotBlank()) runCatching { JSONObject(raw) }.getOrNull() ?: JSONObject() else JSONObject()
                if (resp.isSuccessful) {
                    Result.success(json)
                } else {
                    Result.failure(
                        BackendApiException(
                            statusCode = resp.code,
                            errorCode = json.optString("error", "HTTP_${resp.code}"),
                            message = json.optString("message", "Server rejected request (HTTP ${resp.code}).")
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseAuthResult(json: JSONObject): BackendAuthResult {
        val permsJson = json.optJSONArray("permissions")
        val perms = buildSet {
            if (permsJson != null) {
                for (i in 0 until permsJson.length()) {
                    AdminPermission.fromKey(permsJson.optString(i))?.let { add(it) }
                }
            }
        }
        return BackendAuthResult(
            uid = json.getString("uid"),
            email = json.optString("email").takeIf { it.isNotBlank() && it != "null" },
            displayName = json.optString("displayName").takeIf { it.isNotBlank() && it != "null" },
            emailVerified = json.optBoolean("emailVerified", false),
            role = AccountRole.fromKey(json.optString("role")),
            isAdmin = json.optBoolean("isAdmin", false),
            permissions = perms,
            customToken = json.getString("customToken"),
            requiresPermanentEmailBinding = json.optBoolean("requiresPermanentEmailBinding", false)
        )
    }

    private fun parseSubscription(json: JSONObject, fallbackUid: String = ""): CloudSubscriptionRecord {
        return CloudSubscriptionRecord(
            userId = json.optString("userId", fallbackUid),
            status = json.optString("status", "FREE"),
            planId = json.optString("planId").takeIf { it.isNotBlank() && it != "null" },
            startedAtMillis = if (json.isNull("startedAtMillis")) null else json.optLong("startedAtMillis"),
            expiresAtMillis = if (json.isNull("expiresAtMillis")) null else json.optLong("expiresAtMillis"),
            autoRenewEnabled = json.optBoolean("autoRenewEnabled", false),
            isRestored = json.optBoolean("isRestored", false),
            provider = json.optString("provider").takeIf { it.isNotBlank() && it != "null" },
            source = json.optString("source", "server")
        )
    }

    override suspend fun signUpWithEmail(
        fullName: String,
        email: String,
        password: String,
        confirmPassword: String,
        preferredLanguage: String
    ): Result<BackendAuthResult> {
        val body = JSONObject().apply {
            put("fullName", fullName)
            put("email", email)
            put("password", password)
            put("confirmPassword", confirmPassword)
            put("preferredLanguage", preferredLanguage)
        }
        return executeJson("POST", "/auth/signup", body).map { parseAuthResult(it) }
    }

    override suspend fun signInWithEmail(email: String, password: String): Result<BackendAuthResult> {
        val body = JSONObject().apply {
            put("email", email)
            put("password", password)
        }
        return executeJson("POST", "/auth/signin", body).map { parseAuthResult(it) }
    }

    override suspend fun signInTempAdmin(username: String, password: String): Result<BackendAuthResult> {
        val body = JSONObject().apply {
            put("username", username)
            put("password", password)
        }
        return executeJson("POST", "/auth/admin-signin", body).map { parseAuthResult(it) }
    }

    override suspend fun bindPermanentAdminEmail(
        idToken: String,
        email: String,
        newPassword: String?,
        disableTempLogin: Boolean
    ): Result<Unit> {
        val body = JSONObject().apply {
            put("email", email)
            if (!newPassword.isNullOrBlank()) put("newPassword", newPassword)
            put("disableTempLogin", disableTempLogin)
        }
        return executeJson("POST", "/auth/bind-admin-email", body, idToken).map { }
    }

    override suspend fun requestPasswordReset(email: String): Result<String> {
        val body = JSONObject().apply { put("email", email) }
        return executeJson("POST", "/auth/password-reset", body).map {
            it.optString("message", "If an account exists for that email, a password reset link has been sent.")
        }
    }

    override suspend fun changeOwnPassword(
        idToken: String,
        currentPassword: String,
        newPassword: String,
        confirmNewPassword: String
    ): Result<Unit> {
        val body = JSONObject().apply {
            put("currentPassword", currentPassword)
            put("newPassword", newPassword)
            put("confirmNewPassword", confirmNewPassword)
        }
        return executeJson("POST", "/account/change-password", body, idToken).map { }
    }

    override suspend fun changeOwnEmail(
        idToken: String,
        currentPassword: String,
        newEmail: String
    ): Result<Unit> {
        val body = JSONObject().apply {
            put("currentPassword", currentPassword)
            put("newEmail", newEmail)
        }
        return executeJson("POST", "/account/change-email", body, idToken).map { }
    }

    override suspend fun deleteOwnAccount(
        idToken: String,
        currentPassword: String?,
        reauthConfirmed: Boolean
    ): Result<Unit> {
        val body = JSONObject().apply {
            if (!currentPassword.isNullOrBlank()) put("currentPassword", currentPassword)
            put("reauthConfirmed", reauthConfirmed)
        }
        return executeJson("DELETE", "/account", body, idToken).map { }
    }

    override suspend fun verifyPurchase(
        idToken: String,
        planId: String,
        purchaseToken: String
    ): Result<CloudSubscriptionRecord> {
        val body = JSONObject().apply {
            put("planId", planId)
            put("purchaseToken", purchaseToken)
            put("provider", "google_play")
        }
        return executeJson("POST", "/subscriptions/verify", body, idToken).map { parseSubscription(it) }
    }

    override suspend fun restorePurchases(idToken: String, purchaseToken: String?): Result<CloudSubscriptionRecord> {
        val body = JSONObject().apply {
            if (!purchaseToken.isNullOrBlank()) put("purchaseToken", purchaseToken)
        }
        return executeJson("POST", "/subscriptions/restore", body, idToken).map { parseSubscription(it) }
    }

    override suspend fun cancelSubscription(idToken: String): Result<CloudSubscriptionRecord> {
        return executeJson("POST", "/subscriptions/cancel", JSONObject(), idToken).map { parseSubscription(it) }
    }

    override suspend fun fetchMySubscription(idToken: String): Result<CloudSubscriptionRecord> {
        return executeJson("GET", "/subscriptions/me", null, idToken).map { parseSubscription(it) }
    }

    override suspend fun setUserDisabledAdmin(
        idToken: String,
        targetUid: String,
        disabled: Boolean,
        reason: String
    ): Result<Unit> {
        val body = JSONObject().apply {
            put("disabled", disabled)
            put("reason", reason)
        }
        return executeJson("POST", "/admin/users/${encodePath(targetUid)}/status", body, idToken).map { }
    }

    override suspend fun revokeUserSessionsAdmin(idToken: String, targetUid: String): Result<Unit> {
        return executeJson("POST", "/admin/users/${encodePath(targetUid)}/revoke-sessions", JSONObject(), idToken).map { }
    }

    override suspend fun deleteUserAdmin(idToken: String, targetUid: String, confirmation: String): Result<Unit> {
        val body = JSONObject().apply { put("confirmation", confirmation) }
        return executeJson("DELETE", "/admin/users/${encodePath(targetUid)}", body, idToken).map { }
    }

    override suspend fun overrideSubscriptionAdmin(
        idToken: String,
        targetUid: String,
        status: String,
        planId: String?,
        durationDays: Int,
        reason: String
    ): Result<CloudSubscriptionRecord> {
        val body = JSONObject().apply {
            put("status", status)
            if (planId != null) put("planId", planId)
            put("durationDays", durationDays)
            put("reason", reason)
        }
        return executeJson("POST", "/admin/subscriptions/${encodePath(targetUid)}/override", body, idToken)
            .map { parseSubscription(it, targetUid) }
    }

    override suspend fun reconcileSubscriptionsAdmin(idToken: String): Result<Pair<Int, Int>> {
        return executeJson("POST", "/admin/subscriptions/reconcile", JSONObject(), idToken).map {
            it.optInt("checked", 0) to it.optInt("transitioned", 0)
        }
    }

    override suspend fun updateBugReportAdmin(
        idToken: String,
        reportId: String,
        status: String?,
        adminNote: String?,
        duplicateOfId: String?
    ): Result<Unit> {
        val body = JSONObject().apply {
            if (status != null) put("status", status)
            if (adminNote != null) put("adminNote", adminNote)
            if (duplicateOfId != null) put("duplicateOfId", duplicateOfId)
        }
        return executeJson("PATCH", "/admin/bug-reports/${encodePath(reportId)}", body, idToken).map { }
    }

    override suspend fun updateSupportTicketAdmin(
        idToken: String,
        conversationId: String,
        status: String?,
        internalNote: String?,
        replyText: String?
    ): Result<Unit> {
        val body = JSONObject().apply {
            if (status != null) put("status", status)
            if (internalNote != null) put("internalNote", internalNote)
            if (replyText != null) put("replyText", replyText)
        }
        return executeJson("PATCH", "/admin/support-tickets/${encodePath(conversationId)}", body, idToken).map { }
    }

    override suspend fun broadcastNotificationAdmin(
        idToken: String,
        title: String,
        message: String,
        category: String,
        targetUid: String?
    ): Result<Unit> {
        val body = JSONObject().apply {
            put("title", title)
            put("message", message)
            put("category", category)
            if (!targetUid.isNullOrBlank()) put("targetUid", targetUid)
        }
        return executeJson("POST", "/admin/notifications/broadcast", body, idToken).map { }
    }

    override suspend fun updateAppConfigAdmin(idToken: String, config: AppRemoteConfigRecord): Result<Unit> {
        val body = JSONObject().apply {
            put("maintenanceMode", config.maintenanceMode)
            put("maintenanceMessage", config.maintenanceMessage)
            put("minimumSupportedVersion", config.minimumSupportedVersion)
            put("latestVersion", config.latestVersion)
            put("announcementBanner", config.announcementBanner)
            put("featureFlags", JSONObject(config.featureFlags))
        }
        return executeJson("PUT", "/admin/config", body, idToken).map { }
    }

    override suspend fun updateAdminRoleAdmin(
        idToken: String,
        targetUid: String,
        role: AccountRole,
        permissions: Set<AdminPermission>,
        active: Boolean
    ): Result<Unit> {
        val body = JSONObject().apply {
            put("role", role.key)
            put("permissions", permissions.map { it.key })
            put("active", active)
        }
        return executeJson("PUT", "/admin/roles/${encodePath(targetUid)}", body, idToken).map { }
    }

    override suspend fun fetchAnalyticsAdmin(idToken: String, days: Int): Result<BackendAnalyticsResult> {
        return executeJson("GET", "/admin/analytics?days=$days", null, idToken).map { json ->
            fun objToIntMap(name: String): Map<String, Int> {
                val obj = json.optJSONObject(name) ?: return emptyMap()
                val out = linkedMapOf<String, Int>()
                obj.keys().forEach { k -> out[k] = obj.optInt(k, 0) }
                return out
            }
            BackendAnalyticsResult(
                windowDays = json.optInt("windowDays", days),
                registrationsCount = json.optInt("registrationsCount", 0),
                totalUsersCount = json.optInt("totalUsersCount", 0),
                premiumBreakdown = objToIntMap("premiumStatusBreakdown"),
                bugCategories = objToIntMap("bugCategoryBreakdown"),
                supportBreakdown = objToIntMap("supportStatusBreakdown"),
                featureUsageCountsAvailable = json.optBoolean("featureUsageCountsAvailable", false),
                revenueTotalUsdAvailable = json.optBoolean("revenueTotalUsdAvailable", false)
            )
        }
    }

    private fun encodePath(raw: String): String = URLEncoder.encode(raw, "UTF-8")

    companion object {
        val SharedClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
