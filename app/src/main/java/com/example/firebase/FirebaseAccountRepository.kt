package com.example.firebase

import android.content.Context
import androidx.credentials.GetCredentialRequest
import com.example.R
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * Auth-gated Firebase Auth + Cloud Firestore repository on project `my-medicine-cabinet-eg`.
 *
 * Uses the named database ID from `R.string.firestore_database_id`, Credential Manager Google Sign-In,
 * and backend-signed custom tokens for email/password & temporary admin authentication.
 */
class FirebaseAccountRepository(
    internal val db: FirebaseFirestore,
    internal val auth: FirebaseAuth
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        auth = FirebaseAuth.getInstance()
    )

    fun authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser)
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    fun buildGoogleCredentialRequest(context: Context): GetCredentialRequest {
        val signInOption = GetSignInWithGoogleOption.Builder(
            context.applicationContext.getString(R.string.default_web_client_id)
        ).build()
        return GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()
    }

    suspend fun signInWithGoogleIdToken(idToken: String): Result<FirebaseUser> {
        return try {
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            val result = auth.signInWithCredential(credential).await()
            val user = result.user
                ?: return Result.failure(IllegalStateException("Google Sign-In returned null FirebaseUser"))
            Result.success(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun signInWithBackendCustomToken(customToken: String): Result<FirebaseUser> {
        return try {
            val result = auth.signInWithCustomToken(customToken).await()
            val user = result.user
                ?: return Result.failure(IllegalStateException("Custom token authentication returned null user"))
            Result.success(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getFreshIdToken(forceRefresh: Boolean = false): String? {
        val user = auth.currentUser ?: return null
        return runCatching { user.getIdToken(forceRefresh).await().token }.getOrNull()
    }

    suspend fun sendEmailVerification(): Result<Unit> {
        return try {
            val user = auth.currentUser ?: return Result.failure(SecurityException("Not signed in"))
            user.sendEmailVerification().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun reloadCurrentUser(): Result<FirebaseUser?> {
        return try {
            val user = auth.currentUser ?: return Result.success(null)
            user.reload().await()
            Result.success(auth.currentUser)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateAuthDisplayName(newName: String): Result<Unit> {
        return try {
            val user = auth.currentUser ?: return Result.failure(SecurityException("Not signed in"))
            val request = UserProfileChangeRequest.Builder()
                .setDisplayName(newName.trim().take(100))
                .build()
            user.updateProfile(request).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun resolveSessionState(
        user: FirebaseUser?,
        forceRefreshClaims: Boolean = false
    ): FirebaseAccountSessionState {
        if (user == null) return FirebaseAccountSessionState.Unauthenticated

        val tokenResult = runCatching { user.getIdToken(forceRefreshClaims).await() }.getOrNull()
        val claims = tokenResult?.claims.orEmpty()
        val claimAdmin = claims["admin"] == true
        val claimRole = (claims["role"] as? String)?.let { AccountRole.fromKey(it) }
        val claimPerms = (claims["permissions"] as? List<*>)
            ?.mapNotNull { AdminPermission.fromKey(it?.toString()) }
            ?.toSet()
            .orEmpty()

        val profileResult = getUserProfile(user.uid)
        val profile = profileResult.getOrNull()

        val adminRecord = getAdminRecord(user.uid).getOrNull()
        val effectiveAdmin = (claimAdmin && (adminRecord?.active != false)) || (adminRecord?.active == true)
        val effectiveRole = when {
            effectiveAdmin && adminRecord != null -> adminRecord.role
            effectiveAdmin && claimRole != null && claimRole != AccountRole.USER -> claimRole
            effectiveAdmin -> AccountRole.SUPER_ADMIN
            else -> profile?.role ?: AccountRole.USER
        }
        val effectivePerms = when {
            !effectiveAdmin -> emptySet()
            adminRecord != null && adminRecord.permissions.isNotEmpty() -> adminRecord.permissions
            claimPerms.isNotEmpty() -> claimPerms
            else -> AdminPermission.defaultForRole(effectiveRole)
        }

        return FirebaseAccountSessionState.Authenticated(
            uid = user.uid,
            displayName = profile?.displayName?.takeIf { it.isNotBlank() } ?: user.displayName,
            email = profile?.email ?: user.email,
            photoUrl = profile?.photoUrl ?: user.photoUrl?.toString(),
            emailVerified = user.isEmailVerified,
            role = effectiveRole,
            isAdmin = effectiveAdmin,
            permissions = effectivePerms,
            accountStatus = profile?.accountStatus ?: "ACTIVE",
            requiresPermanentEmailBinding = adminRecord != null && !adminRecord.permanentEmailBound && !adminRecord.tempLoginDisabled,
            tempLoginDisabled = adminRecord?.tempLoginDisabled ?: false,
            createdAtMillis = profile?.createdAtMillis
        )
    }

    fun signOut() {
        auth.signOut()
    }

    private fun requireSignedInUserId(): String {
        return auth.currentUser?.uid
            ?: throw SecurityException("User must be signed in before accessing cloud account data.")
    }

    suspend fun createUserProfile(profile: UserAccountProfile): Result<Unit> {
        val docPath = "users/${profile.userId}"
        return try {
            requireSignedInUserId()
            db.collection("users").document(profile.userId).set(profile.toCreateMap()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath, auth)
            Result.failure(e)
        }
    }

    suspend fun updateUserProfile(profile: UserAccountProfile): Result<Unit> {
        val docPath = "users/${profile.userId}"
        return try {
            requireSignedInUserId()
            db.collection("users").document(profile.userId).update(profile.toUpdateMap()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath, auth)
            Result.failure(e)
        }
    }

    suspend fun upsertUserProfile(profile: UserAccountProfile): Result<Unit> {
        val docPath = "users/${profile.userId}"
        return try {
            requireSignedInUserId()
            val ref = db.collection("users").document(profile.userId)
            val snapshot = ref.get().await()
            if (snapshot.exists()) {
                ref.update(profile.toUpdateMap()).await()
            } else {
                ref.set(profile.toCreateMap()).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath, auth)
            Result.failure(e)
        }
    }

    suspend fun getUserProfile(userId: String): Result<UserAccountProfile?> {
        val docPath = "users/$userId"
        return try {
            val snapshot = db.collection("users").document(userId).get().await()
            if (!snapshot.exists()) return Result.success(null)
            Result.success(parseUserProfile(snapshot.id, snapshot.data.orEmpty()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath, auth)
            Result.failure(e)
        }
    }

    suspend fun getAdminRecord(userId: String): Result<AdminDirectoryRecord?> {
        val docPath = "admins/$userId"
        return try {
            val snapshot = db.collection("admins").document(userId).get().await()
            if (!snapshot.exists()) return Result.success(null)
            Result.success(parseAdminRecord(snapshot.id, snapshot.data.orEmpty()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getSubscription(userId: String): Result<CloudSubscriptionRecord?> {
        val docPath = "subscriptions/$userId"
        return try {
            val snapshot = db.collection("subscriptions").document(userId).get().await()
            if (!snapshot.exists()) return Result.success(null)
            Result.success(parseSubscriptionRecord(userId, snapshot.data.orEmpty()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath, auth)
            Result.failure(e)
        }
    }

    fun observeSubscription(userId: String): Flow<CloudSubscriptionRecord?> = callbackFlow {
        val docPath = "subscriptions/$userId"
        val listener = db.collection("subscriptions")
            .document(userId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.GET, docPath, auth)
                    trySend(null)
                    return@addSnapshotListener
                }
                if (snapshot == null || !snapshot.exists()) {
                    trySend(null)
                } else {
                    trySend(parseSubscriptionRecord(userId, snapshot.data.orEmpty()))
                }
            }
        awaitClose { listener.remove() }
    }

    fun observeAppRemoteConfig(): Flow<AppRemoteConfigRecord> = callbackFlow {
        val listener = db.collection("appConfig")
            .document("global")
            .addSnapshotListener { snapshot, _ ->
                if (snapshot != null && snapshot.exists()) {
                    val data = snapshot.data.orEmpty()
                    val rawFlags = (data["featureFlags"] as? Map<*, *>)
                        ?.entries
                        ?.mapNotNull { (k, v) -> if (k is String && v is Boolean) k to v else null }
                        ?.toMap()
                        ?: emptyMap()
                    trySend(
                        AppRemoteConfigRecord(
                            maintenanceMode = data["maintenanceMode"] as? Boolean ?: false,
                            maintenanceMessage = data["maintenanceMessage"] as? String ?: "",
                            minimumSupportedVersion = data["minimumSupportedVersion"] as? String ?: "1.0",
                            latestVersion = data["latestVersion"] as? String ?: "1.0",
                            announcementBanner = data["announcementBanner"] as? String ?: "",
                            featureFlags = AppRemoteConfigRecord().featureFlags + rawFlags,
                            updatedAtMillis = (data["updatedAtMillis"] as? Number)?.toLong() ?: 0L
                        )
                    )
                } else {
                    trySend(AppRemoteConfigRecord())
                }
            }
        awaitClose { listener.remove() }
    }

    suspend fun submitCloudBugReport(report: CloudBugReportRecord): Result<Unit> {
        val docPath = "bugReports/${report.reportId}"
        return try {
            val uid = auth.currentUser?.uid ?: return Result.success(Unit)
            val payload = buildMap<String, Any> {
                put("reportId", report.reportId)
                put("userId", uid)
                report.userEmail?.takeIf { it.isNotBlank() }?.let { put("userEmail", it) }
                put("category", report.category)
                put("shortDescription", report.shortDescription.take(500))
                report.detailedDescription?.takeIf { it.isNotBlank() }?.let { put("detailedDescription", it.take(2000)) }
                put("status", "NEW")
                report.appVersion?.let { put("appVersion", it) }
                report.deviceInfo?.let { put("deviceInfo", it) }
                put("screenshotCount", report.screenshotCount)
                put("createdAtMillis", report.createdAtMillis)
                put("updatedAtMillis", report.updatedAtMillis)
            }
            db.collection("bugReports").document(report.reportId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath, auth)
            Result.failure(e)
        }
    }

    suspend fun upsertCloudSupportConversation(conv: CloudSupportConversationRecord): Result<Unit> {
        val docPath = "supportConversations/${conv.conversationId}"
        return try {
            val uid = auth.currentUser?.uid ?: return Result.success(Unit)
            val ref = db.collection("supportConversations").document(conv.conversationId)
            val snap = ref.get().await()
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "status" to conv.status,
                        "lastMessagePreview" to (conv.lastMessagePreview ?: ""),
                        "updatedAtMillis" to conv.updatedAtMillis
                    )
                ).await()
            } else {
                ref.set(
                    buildMap<String, Any> {
                        put("conversationId", conv.conversationId)
                        put("userId", uid)
                        conv.userReference?.let { put("userReference", it) }
                        put("status", conv.status)
                        conv.lastMessagePreview?.let { put("lastMessagePreview", it) }
                        put("createdAtMillis", conv.createdAtMillis)
                        put("updatedAtMillis", conv.updatedAtMillis)
                    }
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath, auth)
            Result.failure(e)
        }
    }

    suspend fun submitCloudSupportMessage(
        conversationId: String,
        messageId: String,
        senderName: String?,
        messageText: String,
        createdAtMillis: Long = System.currentTimeMillis()
    ): Result<Unit> {
        val docPath = "supportConversations/$conversationId/messages/$messageId"
        return try {
            val uid = auth.currentUser?.uid ?: return Result.success(Unit)
            val payload = mapOf(
                "messageId" to messageId,
                "conversationId" to conversationId,
                "userId" to uid,
                "senderType" to "USER",
                "senderName" to (senderName ?: auth.currentUser?.displayName ?: "User"),
                "messageText" to messageText.trim().take(2000),
                "createdAtMillis" to createdAtMillis
            )
            db.collection("supportConversations").document(conversationId)
                .collection("messages").document(messageId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath, auth)
            Result.failure(e)
        }
    }

    suspend fun saveMedicineRecord(record: CloudMedicineRecord): Result<String> {
        val id = record.medicineId.ifBlank { UUID.randomUUID().toString() }
        val normalized = record.copy(medicineId = id)
        val docPath = "users/${normalized.userId}/medicines/$id"
        return try {
            db.collection("users").document(normalized.userId).collection("medicines")
                .document(id).set(normalized.toCreateMap()).await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath, auth)
            Result.failure(e)
        }
    }

    suspend fun updateMedicineRecord(record: CloudMedicineRecord): Result<Unit> {
        val docPath = "users/${record.userId}/medicines/${record.medicineId}"
        return try {
            db.collection("users").document(record.userId).collection("medicines")
                .document(record.medicineId).update(record.toUpdateMap()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath, auth)
            Result.failure(e)
        }
    }

    suspend fun getMedicineRecord(userId: String, medicineId: String): Result<CloudMedicineRecord?> {
        val docPath = "users/$userId/medicines/$medicineId"
        return try {
            val snapshot = db.collection("users").document(userId).collection("medicines")
                .document(medicineId).get().await()
            if (!snapshot.exists()) return Result.success(null)
            Result.success(
                CloudMedicineRecord(
                    medicineId = snapshot.getString("medicineId") ?: medicineId,
                    userId = snapshot.getString("userId") ?: userId,
                    tradeName = snapshot.getString("tradeName") ?: "",
                    scientificName = snapshot.getString("scientificName"),
                    form = snapshot.getString("form") ?: "tablets",
                    strength = snapshot.getString("strength"),
                    manufacturer = snapshot.getString("manufacturer"),
                    expiryDateMillis = snapshot.getLong("expiryDateMillis"),
                    needsRefrigeration = snapshot.getBoolean("needsRefrigeration") ?: false
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath, auth)
            Result.failure(e)
        }
    }

    fun observeMedicineRecords(userId: String): Flow<List<CloudMedicineRecord>> = callbackFlow {
        val colPath = "users/$userId/medicines"
        val listener = db.collection("users").document(userId).collection("medicines")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, colPath, auth)
                    close(error)
                    return@addSnapshotListener
                }
                val records = snapshot?.documents.orEmpty().map { doc ->
                    CloudMedicineRecord(
                        medicineId = doc.getString("medicineId") ?: doc.id,
                        userId = doc.getString("userId") ?: userId,
                        tradeName = doc.getString("tradeName") ?: "",
                        scientificName = doc.getString("scientificName"),
                        form = doc.getString("form") ?: "tablets",
                        strength = doc.getString("strength"),
                        manufacturer = doc.getString("manufacturer"),
                        expiryDateMillis = doc.getLong("expiryDateMillis"),
                        needsRefrigeration = doc.getBoolean("needsRefrigeration") ?: false
                    )
                }
                trySend(records)
            }
        awaitClose { listener.remove() }
    }

    suspend fun deleteMedicineRecord(userId: String, medicineId: String): Result<Unit> {
        val docPath = "users/$userId/medicines/$medicineId"
        return try {
            db.collection("users").document(userId).collection("medicines")
                .document(medicineId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath, auth)
            Result.failure(e)
        }
    }

    internal companion object {
        fun parseUserProfile(docId: String, data: Map<String, Any?>): UserAccountProfile {
            return UserAccountProfile(
                userId = data["userId"] as? String ?: docId,
                displayName = data["displayName"] as? String ?: "",
                email = data["email"] as? String,
                emailVerified = data["emailVerified"] as? Boolean ?: false,
                photoUrl = data["photoUrl"] as? String,
                preferredLanguage = data["preferredLanguage"] as? String ?: "en",
                expiryWarningDays = (data["expiryWarningDays"] as? Number)?.toInt() ?: 7,
                role = AccountRole.fromKey(data["role"] as? String),
                accountStatus = data["accountStatus"] as? String ?: "ACTIVE",
                subscriptionStatus = data["subscriptionStatus"] as? String ?: "FREE",
                activePlanId = data["activePlanId"] as? String,
                subscriptionExpiresAtMillis = (data["subscriptionExpiresAtMillis"] as? Number)?.toLong(),
                createdAtMillis = (data["createdAtMillis"] as? Number)?.toLong()
                    ?: (data["createdAt"] as? com.google.firebase.Timestamp)?.toDate()?.time,
                lastLoginAtMillis = (data["lastLoginAtMillis"] as? Number)?.toLong()
            )
        }

        fun parseAdminRecord(docId: String, data: Map<String, Any?>): AdminDirectoryRecord {
            val role = AccountRole.fromKey(data["role"] as? String ?: "SUPER_ADMIN")
            val rawPerms = (data["permissions"] as? List<*>)
                ?.mapNotNull { AdminPermission.fromKey(it?.toString()) }
                ?.toSet()
                ?: emptySet()
            return AdminDirectoryRecord(
                uid = data["uid"] as? String ?: docId,
                username = data["username"] as? String,
                email = data["email"] as? String,
                displayName = data["displayName"] as? String,
                role = role,
                permissions = if (rawPerms.isNotEmpty()) rawPerms else AdminPermission.defaultForRole(role),
                active = data["active"] as? Boolean ?: true,
                permanentEmailBound = data["permanentEmailBound"] as? Boolean ?: false,
                tempLoginDisabled = data["tempLoginDisabled"] as? Boolean ?: false,
                updatedAtMillis = (data["updatedAtMillis"] as? Number)?.toLong() ?: 0L
            )
        }

        fun parseSubscriptionRecord(userId: String, data: Map<String, Any?>): CloudSubscriptionRecord {
            return CloudSubscriptionRecord(
                userId = data["userId"] as? String ?: userId,
                status = data["status"] as? String ?: "FREE",
                planId = data["planId"] as? String,
                startedAtMillis = (data["startedAtMillis"] as? Number)?.toLong(),
                expiresAtMillis = (data["expiresAtMillis"] as? Number)?.toLong(),
                autoRenewEnabled = data["autoRenewEnabled"] as? Boolean ?: false,
                isRestored = data["isRestored"] as? Boolean ?: false,
                provider = data["provider"] as? String,
                source = data["source"] as? String ?: "server",
                updatedAtMillis = (data["updatedAtMillis"] as? Number)?.toLong() ?: 0L
            )
        }
    }
}
