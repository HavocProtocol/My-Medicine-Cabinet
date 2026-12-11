package com.example.ui.viewmodels

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.firebase.AccountRole
import com.example.firebase.AdminAuditLogRecord
import com.example.firebase.AdminDirectoryRecord
import com.example.firebase.AdminNotificationRecord
import com.example.firebase.AdminOverviewKpis
import com.example.firebase.AdminPermission
import com.example.firebase.AdminRepository
import com.example.firebase.AppRemoteConfigRecord
import com.example.firebase.AuthBackendGateway
import com.example.firebase.BackendAnalyticsResult
import com.example.firebase.CloudBugReportRecord
import com.example.firebase.CloudSubscriptionRecord
import com.example.firebase.CloudSupportConversationRecord
import com.example.firebase.CloudSupportMessageRecord
import com.example.firebase.FirebaseAccountRepository
import com.example.firebase.FirebaseAccountSessionState
import com.example.firebase.HttpBackendApiClient
import com.example.firebase.UserAccountProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AdminSection {
    OVERVIEW,
    USERS,
    SUBSCRIPTIONS,
    BUG_REPORTS,
    SUPPORT,
    ANALYTICS,
    NOTIFICATIONS,
    CONFIG,
    AUDIT_LOGS,
    SECURITY
}

data class AdminDashboardUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val kpis: AdminOverviewKpis = AdminOverviewKpis(),
    val users: List<UserAccountProfile> = emptyList(),
    val subscriptions: List<CloudSubscriptionRecord> = emptyList(),
    val bugReports: List<CloudBugReportRecord> = emptyList(),
    val supportConversations: List<CloudSupportConversationRecord> = emptyList(),
    val supportMessages: Map<String, List<CloudSupportMessageRecord>> = emptyMap(),
    val analytics: BackendAnalyticsResult? = null,
    val notifications: List<AdminNotificationRecord> = emptyList(),
    val appConfig: AppRemoteConfigRecord = AppRemoteConfigRecord(),
    val auditLogs: List<AdminAuditLogRecord> = emptyList(),
    val adminDirectory: List<AdminDirectoryRecord> = emptyList()
)

class AdminViewModel @JvmOverloads constructor(
    application: Application,
    private val adminRepo: AdminRepository = AdminRepository(application),
    private val accountRepo: FirebaseAccountRepository = FirebaseAccountRepository(application),
    private val backendGateway: AuthBackendGateway = HttpBackendApiClient()
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(AdminDashboardUiState())
    val uiState: StateFlow<AdminDashboardUiState> = _uiState.asStateFlow()

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
    }

    fun loadDashboardData(session: FirebaseAccountSessionState.Authenticated) {
        if (!session.isAdmin) {
            _uiState.update { it.copy(errorMessage = "Administrator authorization required.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val users = if (session.hasPermission(AdminPermission.MANAGE_USERS) || session.hasPermission(AdminPermission.VIEW_OVERVIEW)) {
                adminRepo.fetchAllUsersAdmin().getOrElse { emptyList() }
            } else emptyList()

            val subs = if (session.hasPermission(AdminPermission.MANAGE_PREMIUM) || session.hasPermission(AdminPermission.VIEW_OVERVIEW)) {
                adminRepo.fetchAllSubscriptionsAdmin().getOrElse { emptyList() }
            } else emptyList()

            val bugs = if (session.hasPermission(AdminPermission.MANAGE_BUGS) || session.hasPermission(AdminPermission.VIEW_OVERVIEW)) {
                adminRepo.fetchBugReportsAdmin().getOrElse { emptyList() }
            } else emptyList()

            val tickets = if (session.hasPermission(AdminPermission.MANAGE_SUPPORT) || session.hasPermission(AdminPermission.VIEW_OVERVIEW)) {
                adminRepo.fetchSupportConversationsAdmin().getOrElse { emptyList() }
            } else emptyList()

            val notifications = adminRepo.fetchNotificationsAdmin().getOrElse { emptyList() }

            val logs = if (session.hasPermission(AdminPermission.VIEW_AUDIT_LOGS) || session.hasPermission(AdminPermission.VIEW_OVERVIEW)) {
                adminRepo.fetchAuditLogsAdmin().getOrElse { emptyList() }
            } else emptyList()

            val admins = if (session.hasPermission(AdminPermission.MANAGE_ROLES)) {
                adminRepo.fetchAdminDirectory().getOrElse { emptyList() }
            } else emptyList()

            val weekCutoff = System.currentTimeMillis() - 7L * 24L * 60L * 60L * 1000L
            val activeSubsCount = subs.count { it.status in setOf("ACTIVE", "TRIAL", "GRACE_PERIOD") }
            val kpis = AdminOverviewKpis(
                totalUsers = users.size,
                activeUsers = users.count { it.accountStatus != "DISABLED" },
                disabledUsers = users.count { it.accountStatus == "DISABLED" },
                activePremiumSubscribers = activeSubsCount,
                freeUsers = (users.size - activeSubsCount).coerceAtLeast(0),
                newSignupsLast7Days = users.count { (it.createdAtMillis ?: 0L) >= weekCutoff },
                openBugReports = bugs.count { it.status in setOf("NEW", "UNDER_REVIEW", "IN_PROGRESS") },
                totalBugReports = bugs.size,
                openSupportConversations = tickets.count { it.status != "CLOSED" },
                totalSupportConversations = tickets.size,
                unreadAdminNotifications = notifications.count { !it.read },
                recentAuditEventsCount = logs.size
            )

            val analytics = computeLocalAnalytics(users, subs, bugs, tickets, windowDays = 30)

            _uiState.update { state ->
                state.copy(
                    isLoading = false,
                    kpis = kpis,
                    users = users,
                    subscriptions = subs,
                    bugReports = bugs,
                    supportConversations = tickets,
                    notifications = notifications,
                    analytics = state.analytics ?: analytics,
                    auditLogs = logs,
                    adminDirectory = admins
                )
            }
        }
    }

    fun loadAnalytics(days: Int) {
        viewModelScope.launch {
            val token = accountRepo.getFreshIdToken()
            if (backendGateway.isConfigured() && !token.isNullOrBlank()) {
                backendGateway.fetchAnalyticsAdmin(token, days).onSuccess { res ->
                    _uiState.update { it.copy(analytics = res) }
                    return@launch
                }
            }
            val current = _uiState.value
            val computed = computeLocalAnalytics(
                current.users,
                current.subscriptions,
                current.bugReports,
                current.supportConversations,
                windowDays = days
            )
            _uiState.update { it.copy(analytics = computed) }
        }
    }

    fun setUserDisabled(targetUid: String, disabled: Boolean, reason: String, session: FirebaseAccountSessionState.Authenticated) {
        if (!session.hasPermission(AdminPermission.MANAGE_USERS)) {
            _uiState.update { it.copy(errorMessage = "Missing MANAGE_USERS permission.") }
            return
        }
        viewModelScope.launch {
            val token = accountRepo.getFreshIdToken(forceRefresh = true)
            if (token.isNullOrBlank()) {
                _uiState.update { it.copy(errorMessage = "Session token unavailable.") }
                return@launch
            }
            backendGateway.setUserDisabledAdmin(token, targetUid, disabled, reason).fold(
                onSuccess = {
                    _uiState.update { it.copy(statusMessage = if (disabled) "User account disabled." else "User account enabled.") }
                    loadDashboardData(session)
                },
                onFailure = { err -> _uiState.update { it.copy(errorMessage = err.message ?: "Action failed.") } }
            )
        }
    }

    fun revokeUserSessions(targetUid: String, session: FirebaseAccountSessionState.Authenticated) {
        if (!session.hasPermission(AdminPermission.MANAGE_USERS)) {
            _uiState.update { it.copy(errorMessage = "Missing MANAGE_USERS permission.") }
            return
        }
        viewModelScope.launch {
            val token = accountRepo.getFreshIdToken(forceRefresh = true) ?: return@launch
            backendGateway.revokeUserSessionsAdmin(token, targetUid).fold(
                onSuccess = { _uiState.update { it.copy(statusMessage = "Refresh tokens revoked.") } },
                onFailure = { err -> _uiState.update { it.copy(errorMessage = err.message ?: "Revoke failed.") } }
            )
        }
    }

    fun deleteUser(targetUid: String, confirmation: String, session: FirebaseAccountSessionState.Authenticated) {
        if (!session.hasPermission(AdminPermission.MANAGE_USERS)) {
            _uiState.update { it.copy(errorMessage = "Missing MANAGE_USERS permission.") }
            return
        }
        viewModelScope.launch {
            val token = accountRepo.getFreshIdToken(forceRefresh = true) ?: return@launch
            backendGateway.deleteUserAdmin(token, targetUid, confirmation).fold(
                onSuccess = {
                    _uiState.update { it.copy(statusMessage = "User account deleted.") }
                    loadDashboardData(session)
                },
                onFailure = { err -> _uiState.update { it.copy(errorMessage = err.message ?: "Delete failed.") } }
            )
        }
    }

    fun overrideSubscription(
        targetUid: String,
        status: String,
        planId: String?,
        durationDays: Int,
        reason: String,
        session: FirebaseAccountSessionState.Authenticated
    ) {
        if (!session.hasPermission(AdminPermission.MANAGE_PREMIUM)) {
            _uiState.update { it.copy(errorMessage = "Missing MANAGE_PREMIUM permission.") }
            return
        }
        if (reason.trim().length < 4) {
            _uiState.update { it.copy(errorMessage = "An audit reason (at least 4 characters) is required for overrides.") }
            return
        }
        viewModelScope.launch {
            val token = accountRepo.getFreshIdToken(forceRefresh = true) ?: return@launch
            backendGateway.overrideSubscriptionAdmin(token, targetUid, status, planId, durationDays, reason.trim()).fold(
                onSuccess = {
                    _uiState.update { it.copy(statusMessage = "Subscription override applied and logged.") }
                    loadDashboardData(session)
                },
                onFailure = { err -> _uiState.update { it.copy(errorMessage = err.message ?: "Override failed.") } }
            )
        }
    }

    fun reconcileSubscriptions(session: FirebaseAccountSessionState.Authenticated) {
        if (!session.hasPermission(AdminPermission.MANAGE_PREMIUM)) return
        viewModelScope.launch {
            val token = accountRepo.getFreshIdToken(forceRefresh = true) ?: return@launch
            backendGateway.reconcileSubscriptionsAdmin(token).fold(
                onSuccess = { (checked, transitioned) ->
                    _uiState.update { it.copy(statusMessage = "Reconciled $checked subscriptions ($transitioned expired).") }
                    loadDashboardData(session)
                },
                onFailure = { err -> _uiState.update { it.copy(errorMessage = err.message ?: "Reconciliation failed.") } }
            )
        }
    }

    fun updateBugReport(
        reportId: String,
        status: String,
        adminNote: String?,
        duplicateOfId: String?,
        session: FirebaseAccountSessionState.Authenticated
    ) {
        if (!session.hasPermission(AdminPermission.MANAGE_BUGS)) {
            _uiState.update { it.copy(errorMessage = "Missing MANAGE_BUGS permission.") }
            return
        }
        viewModelScope.launch {
            val token = accountRepo.getFreshIdToken()
            val res = if (backendGateway.isConfigured() && !token.isNullOrBlank()) {
                backendGateway.updateBugReportAdmin(token, reportId, status, adminNote, duplicateOfId)
            } else {
                adminRepo.updateBugReportDirectAdmin(reportId, status, adminNote, duplicateOfId)
            }
            res.fold(
                onSuccess = {
                    _uiState.update { it.copy(statusMessage = "Bug report $reportId updated.") }
                    loadDashboardData(session)
                },
                onFailure = { err -> _uiState.update { it.copy(errorMessage = err.message ?: "Failed to update bug report.") } }
            )
        }
    }

    fun loadSupportMessages(conversationId: String) {
        viewModelScope.launch {
            adminRepo.fetchSupportMessagesAdmin(conversationId).onSuccess { msgs ->
                _uiState.update { state ->
                    state.copy(supportMessages = state.supportMessages + (conversationId to msgs))
                }
            }
        }
    }

    fun updateSupportTicket(
        conversationId: String,
        status: String,
        internalNote: String?,
        replyText: String?,
        session: FirebaseAccountSessionState.Authenticated
    ) {
        if (!session.hasPermission(AdminPermission.MANAGE_SUPPORT)) {
            _uiState.update { it.copy(errorMessage = "Missing MANAGE_SUPPORT permission.") }
            return
        }
        viewModelScope.launch {
            val token = accountRepo.getFreshIdToken()
            val res = if (backendGateway.isConfigured() && !token.isNullOrBlank()) {
                backendGateway.updateSupportTicketAdmin(token, conversationId, status, internalNote, replyText)
            } else {
                adminRepo.updateSupportConversationDirectAdmin(conversationId, status, internalNote, replyText)
            }
            res.fold(
                onSuccess = {
                    _uiState.update { it.copy(statusMessage = "Support ticket updated.") }
                    loadSupportMessages(conversationId)
                    loadDashboardData(session)
                },
                onFailure = { err -> _uiState.update { it.copy(errorMessage = err.message ?: "Failed to update ticket.") } }
            )
        }
    }

    fun broadcastNotification(
        title: String,
        message: String,
        category: String,
        targetUid: String?,
        session: FirebaseAccountSessionState.Authenticated
    ) {
        if (!session.hasPermission(AdminPermission.MANAGE_NOTIFICATIONS)) {
            _uiState.update { it.copy(errorMessage = "Missing MANAGE_NOTIFICATIONS permission.") }
            return
        }
        if (title.isBlank() || message.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Notification title and message are required.") }
            return
        }
        viewModelScope.launch {
            val token = accountRepo.getFreshIdToken()
            val res = if (backendGateway.isConfigured() && !token.isNullOrBlank()) {
                backendGateway.broadcastNotificationAdmin(token, title.trim(), message.trim(), category, targetUid?.takeIf { it.isNotBlank() })
            } else {
                adminRepo.broadcastNotificationDirectAdmin(title.trim(), message.trim(), category, targetUid?.takeIf { it.isNotBlank() })
            }
            res.fold(
                onSuccess = {
                    _uiState.update { it.copy(statusMessage = "Notification dispatched.") }
                    loadDashboardData(session)
                },
                onFailure = { err -> _uiState.update { it.copy(errorMessage = err.message ?: "Broadcast failed.") } }
            )
        }
    }

    fun markNotificationRead(notificationId: String, session: FirebaseAccountSessionState.Authenticated) {
        viewModelScope.launch {
            adminRepo.markNotificationReadDirectAdmin(notificationId).onSuccess {
                loadDashboardData(session)
            }
        }
    }

    fun saveAppConfig(config: AppRemoteConfigRecord, session: FirebaseAccountSessionState.Authenticated) {
        if (!session.hasPermission(AdminPermission.MANAGE_CONFIG)) {
            _uiState.update { it.copy(errorMessage = "Missing MANAGE_CONFIG permission.") }
            return
        }
        val forbiddenKeys = setOf("secret", "token", "password", "apikey", "bot_token")
        if (config.featureFlags.keys.any { k -> forbiddenKeys.any { k.contains(it, ignoreCase = true) } }) {
            _uiState.update { it.copy(errorMessage = "Security Error: Secret or credential keys cannot be stored in App Configuration.") }
            return
        }
        viewModelScope.launch {
            val token = accountRepo.getFreshIdToken()
            val res = if (backendGateway.isConfigured() && !token.isNullOrBlank()) {
                backendGateway.updateAppConfigAdmin(token, config)
            } else {
                adminRepo.updateAppConfigDirectAdmin(config)
            }
            res.fold(
                onSuccess = {
                    _uiState.update { it.copy(appConfig = config, statusMessage = "App configuration updated.") }
                    loadDashboardData(session)
                },
                onFailure = { err -> _uiState.update { it.copy(errorMessage = err.message ?: "Failed to save configuration.") } }
            )
        }
    }

    fun updateAdminRole(
        targetUid: String,
        role: AccountRole,
        permissions: Set<AdminPermission>,
        active: Boolean,
        session: FirebaseAccountSessionState.Authenticated
    ) {
        if (!session.hasPermission(AdminPermission.MANAGE_ROLES)) {
            _uiState.update { it.copy(errorMessage = "Missing MANAGE_ROLES permission.") }
            return
        }
        val activeSuperAdmins = _uiState.value.adminDirectory.filter { it.active && it.role == AccountRole.SUPER_ADMIN }
        if (activeSuperAdmins.size == 1 && activeSuperAdmins.first().uid == targetUid && (!active || role != AccountRole.SUPER_ADMIN)) {
            _uiState.update { it.copy(errorMessage = "Cannot remove or demote the last active Super Admin.") }
            return
        }
        viewModelScope.launch {
            val token = accountRepo.getFreshIdToken(forceRefresh = true) ?: return@launch
            backendGateway.updateAdminRoleAdmin(token, targetUid, role, permissions, active).fold(
                onSuccess = {
                    _uiState.update { it.copy(statusMessage = "Admin permissions updated.") }
                    loadDashboardData(session)
                },
                onFailure = { err -> _uiState.update { it.copy(errorMessage = err.message ?: "Role update failed.") } }
            )
        }
    }

    private fun computeLocalAnalytics(
        users: List<UserAccountProfile>,
        subs: List<CloudSubscriptionRecord>,
        bugs: List<CloudBugReportRecord>,
        tickets: List<CloudSupportConversationRecord>,
        windowDays: Int
    ): BackendAnalyticsResult {
        val cutoff = System.currentTimeMillis() - windowDays * 24L * 60L * 60L * 1000L
        return BackendAnalyticsResult(
            windowDays = windowDays,
            registrationsCount = users.count { (it.createdAtMillis ?: 0L) >= cutoff },
            totalUsersCount = users.size,
            premiumBreakdown = subs.groupingBy { it.status }.eachCount(),
            bugCategories = bugs.groupingBy { it.category }.eachCount(),
            supportBreakdown = tickets.groupingBy { it.status }.eachCount(),
            featureUsageCountsAvailable = false,
            revenueTotalUsdAvailable = false
        )
    }
}
