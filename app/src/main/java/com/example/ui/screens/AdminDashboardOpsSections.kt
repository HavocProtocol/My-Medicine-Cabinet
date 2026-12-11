package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.firebase.AccountRole
import com.example.firebase.AdminPermission
import com.example.firebase.AppRemoteConfigRecord
import com.example.firebase.FirebaseAccountSessionState
import com.example.ui.viewmodels.AdminDashboardUiState
import com.example.ui.viewmodels.AdminViewModel

@Composable
internal fun AdminAnalyticsSection(
    uiState: AdminDashboardUiState,
    adminViewModel: AdminViewModel
) {
    var selectedWindow by rememberSaveable { mutableStateOf(30) }
    val analytics = uiState.analytics

    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.testTag("admin_analytics_section")) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                7 to stringResource(R.string.admin_analytics_window_7d),
                30 to stringResource(R.string.admin_analytics_window_30d),
                90 to stringResource(R.string.admin_analytics_window_90d)
            ).forEach { (days, label) ->
                FilterChip(
                    selected = selectedWindow == days,
                    onClick = {
                        selectedWindow = days
                        adminViewModel.loadAnalytics(days)
                    },
                    label = { Text(label) }
                )
            }
        }

        if (analytics != null) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Registrations (${analytics.windowDays}d): ${analytics.registrationsCount}", fontWeight = FontWeight.Bold)
                    Text("Total Accounts: ${analytics.totalUsersCount}", fontSize = 13.sp)
                    Text("Subscriptions: ${analytics.premiumBreakdown}", fontSize = 12.sp)
                    Text("Bug Categories: ${analytics.bugCategories}", fontSize = 12.sp)
                    Text("Support Tickets: ${analytics.supportBreakdown}", fontSize = 12.sp)
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text(
                text = stringResource(R.string.admin_analytics_uninstrumented_notice),
                fontSize = 12.sp,
                modifier = Modifier.padding(14.dp)
            )
        }
    }
}

@Composable
internal fun AdminNotificationsSection(
    uiState: AdminDashboardUiState,
    session: FirebaseAccountSessionState.Authenticated,
    adminViewModel: AdminViewModel
) {
    var title by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    var targetUid by rememberSaveable { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("admin_notifications_section")) {
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.admin_broadcast_title_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    label = { Text(stringResource(R.string.admin_broadcast_message_label)) },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = targetUid,
                    onValueChange = { targetUid = it },
                    label = { Text(stringResource(R.string.admin_broadcast_target_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        adminViewModel.broadcastNotification(title, message, "ADMIN_BROADCAST", targetUid, session)
                        title = ""
                        message = ""
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text(stringResource(R.string.admin_broadcast_send_btn), fontWeight = FontWeight.Bold)
                }
            }
        }

        uiState.notifications.forEach { notif ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(notif.title, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(notif.message, fontSize = 12.sp)
                    }
                    if (!notif.read) {
                        TextButton(onClick = { adminViewModel.markNotificationRead(notif.notificationId, session) }) {
                            Text(stringResource(R.string.admin_mark_read_btn))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AdminAppConfigSection(
    uiState: AdminDashboardUiState,
    session: FirebaseAccountSessionState.Authenticated,
    adminViewModel: AdminViewModel
) {
    val cfg = uiState.appConfig
    var maintenanceMode by remember(cfg) { mutableStateOf(cfg.maintenanceMode) }
    var maintenanceMsg by remember(cfg) { mutableStateOf(cfg.maintenanceMessage) }
    var minVersion by remember(cfg) { mutableStateOf(cfg.minimumSupportedVersion) }
    var latestVersion by remember(cfg) { mutableStateOf(cfg.latestVersion) }
    var banner by remember(cfg) { mutableStateOf(cfg.announcementBanner) }
    var flags by remember(cfg) { mutableStateOf(cfg.featureFlags) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("admin_config_section")) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
        ) {
            Text(stringResource(R.string.admin_config_secret_notice), fontSize = 12.sp, modifier = Modifier.padding(12.dp))
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.admin_config_maintenance_mode), fontWeight = FontWeight.SemiBold)
                    Switch(checked = maintenanceMode, onCheckedChange = { maintenanceMode = it })
                }
                OutlinedTextField(
                    value = maintenanceMsg,
                    onValueChange = { maintenanceMsg = it },
                    label = { Text(stringResource(R.string.admin_config_maintenance_msg)) },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = minVersion,
                    onValueChange = { minVersion = it },
                    label = { Text(stringResource(R.string.admin_config_min_version)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = latestVersion,
                    onValueChange = { latestVersion = it },
                    label = { Text(stringResource(R.string.admin_config_latest_version)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = banner,
                    onValueChange = { banner = it },
                    label = { Text(stringResource(R.string.admin_config_banner)) },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(stringResource(R.string.admin_config_flags_title), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                flags.entries.forEach { (key, enabled) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(key, fontSize = 13.sp)
                        Switch(checked = enabled, onCheckedChange = { flags = flags + (key to it) })
                    }
                }
                Button(
                    onClick = {
                        adminViewModel.saveAppConfig(
                            AppRemoteConfigRecord(
                                maintenanceMode = maintenanceMode,
                                maintenanceMessage = maintenanceMsg,
                                minimumSupportedVersion = minVersion,
                                latestVersion = latestVersion,
                                announcementBanner = banner,
                                featureFlags = flags
                            ),
                            session
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text(stringResource(R.string.admin_config_save_btn), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
internal fun AdminAuditLogsSection(uiState: AdminDashboardUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("admin_audit_section")) {
        if (uiState.auditLogs.isEmpty()) {
            Text(stringResource(R.string.admin_audit_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            uiState.auditLogs.forEach { log ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("${log.actionType} • ${log.targetType}:${log.targetId}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(log.detailsSummary, fontSize = 12.sp)
                        Text("Actor: ${log.actorEmail ?: log.actorUid}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
internal fun AdminSecurityRolesSection(
    uiState: AdminDashboardUiState,
    session: FirebaseAccountSessionState.Authenticated,
    adminViewModel: AdminViewModel
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("admin_security_section")) {
        Text(stringResource(R.string.admin_security_roles_desc), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        uiState.adminDirectory.forEach { admin ->
            var selectedRole by remember(admin.uid, admin.role) { mutableStateOf(admin.role) }
            var isActive by remember(admin.uid, admin.active) { mutableStateOf(admin.active) }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(admin.displayName ?: admin.email ?: admin.username ?: admin.uid, fontWeight = FontWeight.Bold)
                    Text("UID: ${admin.uid}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.admin_active_toggle), fontSize = 13.sp)
                        Switch(checked = isActive, onCheckedChange = { isActive = it })
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            AccountRole.SUPER_ADMIN to stringResource(R.string.admin_role_super_admin),
                            AccountRole.USER_MANAGER to stringResource(R.string.admin_role_user_manager),
                            AccountRole.SUPPORT_MANAGER to stringResource(R.string.admin_role_support_manager),
                            AccountRole.BUG_REPORT_MANAGER to stringResource(R.string.admin_role_bug_manager)
                        ).forEach { (role, label) ->
                            FilterChip(
                                selected = selectedRole == role,
                                onClick = { selectedRole = role },
                                label = { Text(label, fontSize = 11.sp) }
                            )
                        }
                    }
                    Button(
                        onClick = {
                            adminViewModel.updateAdminRole(
                                targetUid = admin.uid,
                                role = selectedRole,
                                permissions = AdminPermission.defaultForRole(selectedRole),
                                active = isActive,
                                session = session
                            )
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text(stringResource(R.string.admin_update_role_btn))
                    }
                }
            }
        }
    }
}
