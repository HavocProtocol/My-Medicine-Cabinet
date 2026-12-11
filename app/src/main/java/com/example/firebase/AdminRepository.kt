package com.example.firebase

import android.content.Context
import com.example.R
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * Admin-only Firestore query and direct triage repository paired with [AuthBackendGateway].
 * All writes to sensitive collections (subscriptions, admins, audit logs) remain enforced
 * strictly on the backend and rejected from client SDK by firestore.rules.
 */
class AdminRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        auth = FirebaseAuth.getInstance()
    )

    suspend fun fetchAllUsersAdmin(): Result<List<UserAccountProfile>> = runCatching {
        val snap = db.collection("users").get().await()
        snap.documents.map { FirebaseAccountRepository.parseUserProfile(it.id, it.data.orEmpty()) }
            .sortedByDescending { it.createdAtMillis ?: 0L }
    }.recoverCatching { e ->
        if (e is CancellationException) throw e
        handleFirestoreError(e, OperationType.LIST, "users", auth)
        throw e
    }

    suspend fun fetchAllSubscriptionsAdmin(): Result<List<CloudSubscriptionRecord>> = runCatching {
        val snap = db.collection("subscriptions").get().await()
        snap.documents.map { FirebaseAccountRepository.parseSubscriptionRecord(it.id, it.data.orEmpty()) }
            .sortedByDescending { it.updatedAtMillis }
    }.recoverCatching { e ->
        if (e is CancellationException) throw e
        handleFirestoreError(e, OperationType.LIST, "subscriptions", auth)
        throw e
    }

    suspend fun fetchBugReportsAdmin(): Result<List<CloudBugReportRecord>> = runCatching {
        val snap = db.collection("bugReports").get().await()
        snap.documents.map { doc ->
            val d = doc.data.orEmpty()
            CloudBugReportRecord(
                reportId = d["reportId"] as? String ?: doc.id,
                userId = d["userId"] as? String ?: "",
                userEmail = d["userEmail"] as? String,
                category = d["category"] as? String ?: "other",
                shortDescription = d["shortDescription"] as? String ?: "",
                detailedDescription = d["detailedDescription"] as? String,
                status = d["status"] as? String ?: "NEW",
                appVersion = d["appVersion"] as? String,
                deviceInfo = d["deviceInfo"] as? String,
                screenshotCount = (d["screenshotCount"] as? Number)?.toInt() ?: 0,
                adminNote = d["adminNote"] as? String,
                assignedAdminUid = d["assignedAdminUid"] as? String,
                duplicateOfId = d["duplicateOfId"] as? String,
                createdAtMillis = (d["createdAtMillis"] as? Number)?.toLong() ?: 0L,
                updatedAtMillis = (d["updatedAtMillis"] as? Number)?.toLong() ?: 0L
            )
        }.sortedByDescending { it.createdAtMillis }
    }.recoverCatching { e ->
        if (e is CancellationException) throw e
        handleFirestoreError(e, OperationType.LIST, "bugReports", auth)
        throw e
    }

    suspend fun updateBugReportDirectAdmin(
        reportId: String,
        status: String,
        adminNote: String?,
        duplicateOfId: String?
    ): Result<Unit> = runCatching {
        val patch = buildMap<String, Any> {
            put("status", status)
            put("updatedAtMillis", System.currentTimeMillis())
            if (adminNote != null) put("adminNote", adminNote.take(1500))
            if (duplicateOfId != null) put("duplicateOfId", duplicateOfId)
            auth.currentUser?.uid?.let { put("assignedAdminUid", it) }
        }
        db.collection("bugReports").document(reportId).update(patch).await()
        Unit
    }

    suspend fun fetchSupportConversationsAdmin(): Result<List<CloudSupportConversationRecord>> = runCatching {
        val snap = db.collection("supportConversations").get().await()
        snap.documents.map { doc ->
            val d = doc.data.orEmpty()
            CloudSupportConversationRecord(
                conversationId = d["conversationId"] as? String ?: doc.id,
                userId = d["userId"] as? String ?: "",
                userReference = d["userReference"] as? String,
                status = d["status"] as? String ?: "OPEN",
                lastMessagePreview = d["lastMessagePreview"] as? String,
                internalNote = d["internalNote"] as? String,
                createdAtMillis = (d["createdAtMillis"] as? Number)?.toLong() ?: 0L,
                updatedAtMillis = (d["updatedAtMillis"] as? Number)?.toLong() ?: 0L
            )
        }.sortedByDescending { it.updatedAtMillis }
    }.recoverCatching { e ->
        if (e is CancellationException) throw e
        handleFirestoreError(e, OperationType.LIST, "supportConversations", auth)
        throw e
    }

    suspend fun fetchSupportMessagesAdmin(conversationId: String): Result<List<CloudSupportMessageRecord>> = runCatching {
        val snap = db.collection("supportConversations").document(conversationId)
            .collection("messages").get().await()
        snap.documents.map { doc ->
            val d = doc.data.orEmpty()
            CloudSupportMessageRecord(
                messageId = d["messageId"] as? String ?: doc.id,
                conversationId = d["conversationId"] as? String ?: conversationId,
                senderType = d["senderType"] as? String ?: "USER",
                senderName = d["senderName"] as? String,
                messageText = d["messageText"] as? String ?: "",
                createdAtMillis = (d["createdAtMillis"] as? Number)?.toLong() ?: 0L
            )
        }.sortedBy { it.createdAtMillis }
    }

    suspend fun updateSupportConversationDirectAdmin(
        conversationId: String,
        status: String,
        internalNote: String?,
        replyText: String?
    ): Result<Unit> = runCatching {
        val now = System.currentTimeMillis()
        val ref = db.collection("supportConversations").document(conversationId)
        val patch = buildMap<String, Any> {
            put("status", status)
            put("updatedAtMillis", now)
            if (internalNote != null) put("internalNote", internalNote.take(1500))
            if (!replyText.isNullOrBlank()) put("lastMessagePreview", replyText.trim().take(120))
        }
        ref.update(patch).await()
        if (!replyText.isNullOrBlank()) {
            val msgId = "msg_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            ref.collection("messages").document(msgId).set(
                mapOf(
                    "messageId" to msgId,
                    "conversationId" to conversationId,
                    "senderType" to "SUPPORT_AGENT",
                    "senderName" to (auth.currentUser?.email ?: "Support Admin"),
                    "messageText" to replyText.trim().take(2000),
                    "createdAtMillis" to now
                )
            ).await()
        }
        Unit
    }

    suspend fun fetchNotificationsAdmin(): Result<List<AdminNotificationRecord>> = runCatching {
        val snap = db.collection("adminNotifications").get().await()
        snap.documents.map { doc ->
            val d = doc.data.orEmpty()
            AdminNotificationRecord(
                notificationId = d["notificationId"] as? String ?: doc.id,
                title = d["title"] as? String ?: "",
                message = d["message"] as? String ?: "",
                category = d["category"] as? String ?: "SYSTEM",
                targetUid = d["targetUid"] as? String,
                read = d["read"] as? Boolean ?: false,
                createdAtMillis = (d["createdAtMillis"] as? Number)?.toLong() ?: 0L
            )
        }.sortedByDescending { it.createdAtMillis }
    }

    suspend fun broadcastNotificationDirectAdmin(
        title: String,
        message: String,
        category: String,
        targetUid: String?
    ): Result<Unit> = runCatching {
        val id = "notif_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val payload = buildMap<String, Any> {
            put("notificationId", id)
            put("title", title.trim().take(120))
            put("message", message.trim().take(1000))
            put("category", category)
            if (!targetUid.isNullOrBlank()) put("targetUid", targetUid.trim())
            put("read", false)
            put("createdAtMillis", System.currentTimeMillis())
        }
        db.collection("adminNotifications").document(id).set(payload).await()
        Unit
    }

    suspend fun markNotificationReadDirectAdmin(notificationId: String): Result<Unit> = runCatching {
        db.collection("adminNotifications").document(notificationId).update("read", true).await()
        Unit
    }

    suspend fun updateAppConfigDirectAdmin(config: AppRemoteConfigRecord): Result<Unit> = runCatching {
        val payload = buildMap<String, Any> {
            put("maintenanceMode", config.maintenanceMode)
            put("maintenanceMessage", config.maintenanceMessage.take(500))
            put("minimumSupportedVersion", config.minimumSupportedVersion.take(32))
            put("latestVersion", config.latestVersion.take(32))
            put("announcementBanner", config.announcementBanner.take(300))
            put("featureFlags", config.featureFlags)
            put("updatedAtMillis", System.currentTimeMillis())
            auth.currentUser?.uid?.let { put("updatedByUid", it) }
        }
        db.collection("appConfig").document("global").set(payload).await()
        Unit
    }

    suspend fun fetchAuditLogsAdmin(): Result<List<AdminAuditLogRecord>> = runCatching {
        val snap = db.collection("adminAuditLogs").get().await()
        snap.documents.map { doc ->
            val d = doc.data.orEmpty()
            val detailsStr = (d["details"] as? Map<*, *>)?.entries
                ?.joinToString(", ") { "${it.key}=${it.value}" }
                .orEmpty()
            AdminAuditLogRecord(
                logId = d["logId"] as? String ?: doc.id,
                actorUid = d["actorUid"] as? String ?: "",
                actorEmail = d["actorEmail"] as? String,
                actionType = d["actionType"] as? String ?: "",
                targetType = d["targetType"] as? String ?: "",
                targetId = d["targetId"] as? String ?: "",
                detailsSummary = detailsStr,
                createdAtMillis = (d["createdAtMillis"] as? Number)?.toLong() ?: 0L
            )
        }.sortedByDescending { it.createdAtMillis }
    }

    suspend fun fetchAdminDirectory(): Result<List<AdminDirectoryRecord>> = runCatching {
        val snap = db.collection("admins").get().await()
        snap.documents.map { FirebaseAccountRepository.parseAdminRecord(it.id, it.data.orEmpty()) }
    }
}
