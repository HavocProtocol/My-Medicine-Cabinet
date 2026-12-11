package com.example.firebase

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

enum class AccountRole(val key: String, val displayLabel: String) {
    USER("USER", "Standard User"),
    SUPER_ADMIN("SUPER_ADMIN", "Super Admin"),
    USER_MANAGER("USER_MANAGER", "User Manager"),
    SUPPORT_MANAGER("SUPPORT_MANAGER", "Support Manager"),
    BUG_REPORT_MANAGER("BUG_REPORT_MANAGER", "Bug Report Manager");

    companion object {
        fun fromKey(key: String?): AccountRole =
            entries.find { it.key.equals(key, ignoreCase = true) } ?: USER
    }
}

enum class AdminPermission(val key: String) {
    VIEW_OVERVIEW("VIEW_OVERVIEW"),
    MANAGE_USERS("MANAGE_USERS"),
    MANAGE_PREMIUM("MANAGE_PREMIUM"),
    MANAGE_BUGS("MANAGE_BUGS"),
    MANAGE_SUPPORT("MANAGE_SUPPORT"),
    VIEW_ANALYTICS("VIEW_ANALYTICS"),
    MANAGE_NOTIFICATIONS("MANAGE_NOTIFICATIONS"),
    MANAGE_CONFIG("MANAGE_CONFIG"),
    VIEW_AUDIT_LOGS("VIEW_AUDIT_LOGS"),
    MANAGE_ROLES("MANAGE_ROLES");

    companion object {
        fun fromKey(key: String?): AdminPermission? =
            entries.find { it.key.equals(key, ignoreCase = true) }

        fun defaultForRole(role: AccountRole): Set<AdminPermission> = when (role) {
            AccountRole.USER -> emptySet()
            AccountRole.SUPER_ADMIN -> entries.toSet()
            AccountRole.USER_MANAGER -> setOf(VIEW_OVERVIEW, MANAGE_USERS, MANAGE_NOTIFICATIONS, VIEW_AUDIT_LOGS)
            AccountRole.SUPPORT_MANAGER -> setOf(VIEW_OVERVIEW, MANAGE_SUPPORT, MANAGE_NOTIFICATIONS, VIEW_ANALYTICS)
            AccountRole.BUG_REPORT_MANAGER -> setOf(VIEW_OVERVIEW, MANAGE_BUGS, VIEW_ANALYTICS, VIEW_AUDIT_LOGS)
        }
    }
}

sealed interface FirebaseAccountSessionState {
    data object Unauthenticated : FirebaseAccountSessionState
    data object Loading : FirebaseAccountSessionState
    data class Authenticated(
        val uid: String,
        val displayName: String?,
        val email: String?,
        val photoUrl: String? = null,
        val emailVerified: Boolean = false,
        val role: AccountRole = AccountRole.USER,
        val isAdmin: Boolean = false,
        val permissions: Set<AdminPermission> = emptySet(),
        val accountStatus: String = "ACTIVE",
        val requiresPermanentEmailBinding: Boolean = false,
        val tempLoginDisabled: Boolean = false,
        val createdAtMillis: Long? = null
    ) : FirebaseAccountSessionState {
        fun hasPermission(permission: AdminPermission): Boolean {
            if (!isAdmin) return false
            return role == AccountRole.SUPER_ADMIN || permissions.contains(permission)
        }
    }

    data class Error(val message: String) : FirebaseAccountSessionState
}

/**
 * Firestore user account profile model for `/users/{userId}`.
 */
data class UserAccountProfile(
    val userId: String,
    val displayName: String,
    val email: String? = null,
    val emailVerified: Boolean = false,
    val photoUrl: String? = null,
    val preferredLanguage: String = "en",
    val expiryWarningDays: Int = 7,
    val role: AccountRole = AccountRole.USER,
    val accountStatus: String = "ACTIVE",
    val subscriptionStatus: String = "FREE",
    val activePlanId: String? = null,
    val subscriptionExpiresAtMillis: Long? = null,
    val createdAtMillis: Long? = null,
    val lastLoginAtMillis: Long? = null
) {
    fun toCreateMap(): Map<String, Any> = buildMap<String, Any?> {
        put("userId", userId)
        put("displayName", displayName.trim().take(100).ifBlank { "User" })
        put("email", email?.trim()?.takeIf { it.isNotEmpty() }?.take(254))
        put("emailVerified", emailVerified)
        put("photoUrl", photoUrl?.trim()?.takeIf { it.isNotEmpty() }?.take(500))
        put("preferredLanguage", preferredLanguage.takeIf { it in SUPPORTED_LANGUAGES } ?: "en")
        put("expiryWarningDays", expiryWarningDays.coerceIn(1, 365))
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }.filterValues { it != null }.mapValues { it.value!! }

    fun toUpdateMap(): Map<String, Any> = buildMap<String, Any?> {
        put("displayName", displayName.trim().take(100).ifBlank { "User" })
        put("email", email?.trim()?.takeIf { it.isNotEmpty() }?.take(254))
        put("emailVerified", emailVerified)
        put("photoUrl", photoUrl?.trim()?.takeIf { it.isNotEmpty() }?.take(500))
        put("preferredLanguage", preferredLanguage.takeIf { it in SUPPORTED_LANGUAGES } ?: "en")
        put("expiryWarningDays", expiryWarningDays.coerceIn(1, 365))
        put("updatedAt", FieldValue.serverTimestamp())
    }.filterValues { it != null }.mapValues { it.value!! }

    companion object {
        val SUPPORTED_LANGUAGES = setOf("ar", "en", "fr", "de")
    }
}

data class CloudMedicineRecord(
    val medicineId: String,
    val userId: String,
    val tradeName: String,
    val scientificName: String? = null,
    val form: String,
    val strength: String? = null,
    val manufacturer: String? = null,
    val expiryDateMillis: Long? = null,
    val needsRefrigeration: Boolean = false
) {
    fun toCreateMap(): Map<String, Any> = buildMap<String, Any?> {
        put("medicineId", medicineId)
        put("userId", userId)
        put("tradeName", tradeName.trim().take(150))
        put("scientificName", scientificName?.trim()?.takeIf { it.isNotEmpty() }?.take(150))
        put("form", form.trim().take(40).ifBlank { "tablets" })
        put("strength", strength?.trim()?.takeIf { it.isNotEmpty() }?.take(60))
        put("manufacturer", manufacturer?.trim()?.takeIf { it.isNotEmpty() }?.take(120))
        put("expiryDateMillis", expiryDateMillis?.takeIf { it > 0L })
        put("needsRefrigeration", needsRefrigeration)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }.filterValues { it != null }.mapValues { it.value!! }

    fun toUpdateMap(): Map<String, Any> = buildMap<String, Any?> {
        put("tradeName", tradeName.trim().take(150))
        put("scientificName", scientificName?.trim()?.takeIf { it.isNotEmpty() }?.take(150))
        put("form", form.trim().take(40).ifBlank { "tablets" })
        put("strength", strength?.trim()?.takeIf { it.isNotEmpty() }?.take(60))
        put("manufacturer", manufacturer?.trim()?.takeIf { it.isNotEmpty() }?.take(120))
        put("expiryDateMillis", expiryDateMillis?.takeIf { it > 0L })
        put("needsRefrigeration", needsRefrigeration)
        put("updatedAt", FieldValue.serverTimestamp())
    }.filterValues { it != null }.mapValues { it.value!! }
}

data class CloudSubscriptionRecord(
    val userId: String,
    val status: String = "FREE",
    val planId: String? = null,
    val startedAtMillis: Long? = null,
    val expiresAtMillis: Long? = null,
    val autoRenewEnabled: Boolean = false,
    val isRestored: Boolean = false,
    val provider: String? = null,
    val source: String = "server",
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class AdminDirectoryRecord(
    val uid: String,
    val username: String? = null,
    val email: String? = null,
    val displayName: String? = null,
    val role: AccountRole = AccountRole.SUPER_ADMIN,
    val permissions: Set<AdminPermission> = AdminPermission.defaultForRole(AccountRole.SUPER_ADMIN),
    val active: Boolean = true,
    val permanentEmailBound: Boolean = false,
    val tempLoginDisabled: Boolean = false,
    val updatedAtMillis: Long = 0L
)

data class CloudBugReportRecord(
    val reportId: String,
    val userId: String,
    val userEmail: String? = null,
    val category: String,
    val shortDescription: String,
    val detailedDescription: String? = null,
    val status: String = "NEW",
    val appVersion: String? = null,
    val deviceInfo: String? = null,
    val screenshotCount: Int = 0,
    val adminNote: String? = null,
    val assignedAdminUid: String? = null,
    val duplicateOfId: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class CloudSupportConversationRecord(
    val conversationId: String,
    val userId: String,
    val userReference: String? = null,
    val status: String = "OPEN",
    val lastMessagePreview: String? = null,
    val internalNote: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class CloudSupportMessageRecord(
    val messageId: String,
    val conversationId: String,
    val senderType: String,
    val senderName: String? = null,
    val messageText: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

data class AppRemoteConfigRecord(
    val maintenanceMode: Boolean = false,
    val maintenanceMessage: String = "",
    val minimumSupportedVersion: String = "1.0",
    val latestVersion: String = "1.0",
    val announcementBanner: String = "",
    val featureFlags: Map<String, Boolean> = mapOf(
        "aiVoiceSearchEnabled" to true,
        "aiOnlineSearchEnabled" to true,
        "liveChatSupportEnabled" to true,
        "bugReportingEnabled" to true
    ),
    val updatedAtMillis: Long = 0L
)

data class AdminNotificationRecord(
    val notificationId: String,
    val title: String,
    val message: String,
    val category: String = "SYSTEM",
    val targetUid: String? = null,
    val read: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
)

data class AdminAuditLogRecord(
    val logId: String,
    val actorUid: String,
    val actorEmail: String? = null,
    val actionType: String,
    val targetType: String,
    val targetId: String,
    val detailsSummary: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

data class AdminOverviewKpis(
    val totalUsers: Int = 0,
    val activeUsers: Int = 0,
    val disabledUsers: Int = 0,
    val activePremiumSubscribers: Int = 0,
    val freeUsers: Int = 0,
    val newSignupsLast7Days: Int = 0,
    val openBugReports: Int = 0,
    val totalBugReports: Int = 0,
    val openSupportConversations: Int = 0,
    val totalSupportConversations: Int = 0,
    val unreadAdminNotifications: Int = 0,
    val recentAuditEventsCount: Int = 0
)

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?,
    auth: FirebaseAuth = FirebaseAuth.getInstance()
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = runCatching { auth.currentUser }.getOrNull()

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}
