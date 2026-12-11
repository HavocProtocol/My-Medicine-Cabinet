package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.firebase.CloudBugReportRecord
import com.example.firebase.CloudSubscriptionRecord
import com.example.firebase.CloudSupportConversationRecord
import com.example.firebase.FirebaseAccountSessionState
import com.example.firebase.UserAccountProfile
import com.example.ui.viewmodels.AdminDashboardUiState
import com.example.ui.viewmodels.AdminSection
import com.example.ui.viewmodels.AdminViewModel

@Composable
internal fun AdminOverviewSection(
    uiState: AdminDashboardUiState,
    allowedSections: List<AdminSection>,
    onSelectSection: (AdminSection) -> Unit
) {
    val kpis = uiState.kpis
    val kpiPairs = listOf(
        stringResource(R.string.admin_kpi_total_users) to kpis.totalUsers,
        stringResource(R.string.admin_kpi_active_users) to kpis.activeUsers,
        stringResource(R.string.admin_kpi_disabled_users) to kpis.disabledUsers,
        stringResource(R.string.admin_kpi_premium_users) to kpis.activePremiumSubscribers,
        stringResource(R.string.admin_kpi_free_users) to kpis.freeUsers,
        stringResource(R.string.admin_kpi_new_signups_7d) to kpis.newSignupsLast7Days,
        stringResource(R.string.admin_kpi_open_bugs) to kpis.openBugReports,
        stringResource(R.string.admin_kpi_open_tickets) to kpis.openSupportConversations,
        stringResource(R.string.admin_kpi_unread_alerts) to kpis.unreadAdminNotifications,
        stringResource(R.string.admin_kpi_audit_events) to kpis.recentAuditEventsCount
    )

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("admin_overview_section")) {
        kpiPairs.chunked(2).forEach { rowItems ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                rowItems.forEach { (label, value) ->
                    Card(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(value.toString(), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                            Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        Text(stringResource(R.string.admin_quick_actions_title), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            allowedSections.filter { it != AdminSection.OVERVIEW }.forEach { sec ->
                OutlinedButton(onClick = { onSelectSection(sec) }, modifier = Modifier.height(48.dp)) {
                    Text(sec.name.replace('_', ' '))
                }
            }
        }
    }
}

@Composable
internal fun AdminUsersSection(
    uiState: AdminDashboardUiState,
    session: FirebaseAccountSessionState.Authenticated,
    adminViewModel: AdminViewModel
) {
    var search by rememberSaveable { mutableStateOf("") }
    var statusFilter by rememberSaveable { mutableStateOf("ALL") }
    var selectedUser by remember { mutableStateOf<UserAccountProfile?>(null) }
    var reasonInput by rememberSaveable { mutableStateOf("") }

    selectedUser?.let { target ->
        AlertDialog(
            onDismissRequest = { selectedUser = null },
            title = { Text(target.displayName.ifBlank { target.userId }, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("UID: ${target.userId}", fontSize = 12.sp)
                    Text("Email: ${target.email ?: "—"}", fontSize = 12.sp)
                    Text("Role: ${target.role.key} • Status: ${target.accountStatus}", fontSize = 12.sp)
                    Text("Subscription: ${target.subscriptionStatus} (${target.activePlanId ?: "none"})", fontSize = 12.sp)
                    OutlinedTextField(
                        value = reasonInput,
                        onValueChange = { reasonInput = it },
                        label = { Text(stringResource(R.string.admin_reason_label)) },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                val isDisabled = target.accountStatus == "DISABLED"
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                adminViewModel.setUserDisabled(target.userId, !isDisabled, reasonInput.ifBlank { "Admin action" }, session)
                                selectedUser = null
                            },
                            enabled = target.userId != session.uid,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (isDisabled) stringResource(R.string.admin_user_enable_btn) else stringResource(R.string.admin_user_disable_btn))
                        }
                        OutlinedButton(
                            onClick = {
                                adminViewModel.revokeUserSessions(target.userId, session)
                                selectedUser = null
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.admin_user_revoke_btn))
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        OutlinedButton(
                            onClick = {
                                adminViewModel.deleteUser(target.userId, "DELETE", session)
                                selectedUser = null
                            },
                            enabled = target.userId != session.uid,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text(stringResource(R.string.admin_user_delete_btn))
                        }
                        TextButton(onClick = { selectedUser = null }) {
                            Text(stringResource(R.string.admin_close_btn))
                        }
                    }
                }
            }
        )
    }

    val filtered = remember(uiState.users, search, statusFilter) {
        uiState.users.filter { u ->
            val matchQuery = search.isBlank() ||
                u.displayName.contains(search, ignoreCase = true) ||
                (u.email?.contains(search, ignoreCase = true) == true) ||
                u.userId.contains(search, ignoreCase = true)
            val matchFilter = when (statusFilter) {
                "ACTIVE" -> u.accountStatus != "DISABLED"
                "DISABLED" -> u.accountStatus == "DISABLED"
                else -> true
            }
            matchQuery && matchFilter
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("admin_users_section")) {
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text(stringResource(R.string.admin_search_users_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "ALL" to stringResource(R.string.admin_filter_all),
                "ACTIVE" to stringResource(R.string.admin_filter_active),
                "DISABLED" to stringResource(R.string.admin_filter_disabled)
            ).forEach { (key, label) ->
                FilterChip(selected = statusFilter == key, onClick = { statusFilter = key }, label = { Text(label) })
            }
        }
        filtered.forEach { user ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(user.displayName.ifBlank { user.userId }, fontWeight = FontWeight.Bold)
                        Text(user.email ?: user.userId, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${user.role.key} • ${user.accountStatus} • ${user.subscriptionStatus}", fontSize = 11.sp)
                    }
                    OutlinedButton(onClick = { selectedUser = user }, modifier = Modifier.height(48.dp)) {
                        Text(stringResource(R.string.admin_view_detail_btn))
                    }
                }
            }
        }
    }
}

@Composable
internal fun AdminSubscriptionsSection(
    uiState: AdminDashboardUiState,
    session: FirebaseAccountSessionState.Authenticated,
    adminViewModel: AdminViewModel
) {
    var editingSub by remember { mutableStateOf<CloudSubscriptionRecord?>(null) }
    var targetStatus by rememberSaveable { mutableStateOf("ACTIVE") }
    var planId by rememberSaveable { mutableStateOf("premium_annual") }
    var daysStr by rememberSaveable { mutableStateOf("30") }
    var reason by rememberSaveable { mutableStateOf("") }

    editingSub?.let { sub ->
        AlertDialog(
            onDismissRequest = { editingSub = null },
            title = { Text("${stringResource(R.string.admin_override_sub_btn)}: ${sub.userId.take(10)}", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("ACTIVE", "TRIAL", "GRACE_PERIOD", "EXPIRED", "CANCELLED", "FREE").forEach { st ->
                            FilterChip(selected = targetStatus == st, onClick = { targetStatus = st }, label = { Text(st) })
                        }
                    }
                    OutlinedTextField(
                        value = planId,
                        onValueChange = { planId = it },
                        label = { Text(stringResource(R.string.admin_sub_plan_label)) },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = daysStr,
                        onValueChange = { if (it.all { c -> c.isDigit() }) daysStr = it },
                        label = { Text(stringResource(R.string.admin_sub_days_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text(stringResource(R.string.admin_reason_label)) },
                        singleLine = true,
                        modifier = Modifier.testTag("admin_override_reason_input")
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val days = daysStr.toIntOrNull()?.coerceIn(1, 3650) ?: 30
                    adminViewModel.overrideSubscription(sub.userId, targetStatus, planId.ifBlank { null }, days, reason, session)
                    editingSub = null
                }) {
                    Text(stringResource(R.string.admin_save_changes_btn))
                }
            },
            dismissButton = {
                TextButton(onClick = { editingSub = null }) { Text(stringResource(R.string.admin_close_btn)) }
            }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("admin_subscriptions_section")) {
        Button(
            onClick = { adminViewModel.reconcileSubscriptions(session) },
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Text(stringResource(R.string.admin_reconcile_subs_btn), fontWeight = FontWeight.Bold)
        }
        uiState.subscriptions.forEach { sub ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(sub.userId, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text("${sub.status} • ${sub.planId ?: "—"} • ${sub.source}", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            targetStatus = sub.status
                            planId = sub.planId ?: "premium_annual"
                            editingSub = sub
                        },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(stringResource(R.string.admin_override_sub_btn), fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun AdminBugReportsSection(
    uiState: AdminDashboardUiState,
    session: FirebaseAccountSessionState.Authenticated,
    adminViewModel: AdminViewModel
) {
    var editingBug by remember { mutableStateOf<CloudBugReportRecord?>(null) }
    var bugStatus by rememberSaveable { mutableStateOf("NEW") }
    var adminNote by rememberSaveable { mutableStateOf("") }
    var dupId by rememberSaveable { mutableStateOf("") }

    editingBug?.let { bug ->
        AlertDialog(
            onDismissRequest = { editingBug = null },
            title = { Text(bug.reportId, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(bug.shortDescription, fontSize = 13.sp)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("NEW", "UNDER_REVIEW", "IN_PROGRESS", "RESOLVED", "CLOSED").forEach { st ->
                            FilterChip(selected = bugStatus == st, onClick = { bugStatus = st }, label = { Text(st) })
                        }
                    }
                    OutlinedTextField(
                        value = adminNote,
                        onValueChange = { adminNote = it },
                        label = { Text(stringResource(R.string.admin_bug_note_label)) }
                    )
                    OutlinedTextField(
                        value = dupId,
                        onValueChange = { dupId = it },
                        label = { Text(stringResource(R.string.admin_bug_dup_label)) },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    adminViewModel.updateBugReport(bug.reportId, bugStatus, adminNote.takeIf { it.isNotBlank() }, dupId.takeIf { it.isNotBlank() }, session)
                    editingBug = null
                }) {
                    Text(stringResource(R.string.admin_save_changes_btn))
                }
            },
            dismissButton = {
                TextButton(onClick = { editingBug = null }) { Text(stringResource(R.string.admin_close_btn)) }
            }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("admin_bugs_section")) {
        uiState.bugReports.forEach { bug ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${bug.reportId} • ${bug.status}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(bug.shortDescription, fontSize = 12.sp)
                        Text("${bug.category} • ${bug.userEmail ?: bug.userId}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(
                        onClick = {
                            bugStatus = bug.status
                            adminNote = bug.adminNote ?: ""
                            dupId = bug.duplicateOfId ?: ""
                            editingBug = bug
                        },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(stringResource(R.string.admin_view_detail_btn))
                    }
                }
            }
        }
    }
}

@Composable
internal fun AdminSupportSection(
    uiState: AdminDashboardUiState,
    session: FirebaseAccountSessionState.Authenticated,
    adminViewModel: AdminViewModel
) {
    var activeTicket by remember { mutableStateOf<CloudSupportConversationRecord?>(null) }
    var ticketStatus by rememberSaveable { mutableStateOf("OPEN") }
    var internalNote by rememberSaveable { mutableStateOf("") }
    var replyText by rememberSaveable { mutableStateOf("") }

    activeTicket?.let { conv ->
        val msgs = uiState.supportMessages[conv.conversationId].orEmpty()
        AlertDialog(
            onDismissRequest = { activeTicket = null },
            title = { Text(conv.conversationId, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("OPEN", "WAITING_FOR_SUPPORT", "REPLIED", "CLOSED").forEach { st ->
                            FilterChip(selected = ticketStatus == st, onClick = { ticketStatus = st }, label = { Text(st) })
                        }
                    }
                    msgs.takeLast(6).forEach { msg ->
                        Text("${msg.senderType}: ${msg.messageText}", fontSize = 12.sp)
                    }
                    OutlinedTextField(
                        value = replyText,
                        onValueChange = { replyText = it },
                        label = { Text(stringResource(R.string.admin_support_reply_label)) }
                    )
                    OutlinedTextField(
                        value = internalNote,
                        onValueChange = { internalNote = it },
                        label = { Text(stringResource(R.string.admin_support_internal_note_label)) }
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    adminViewModel.updateSupportTicket(
                        conv.conversationId,
                        ticketStatus,
                        internalNote.takeIf { it.isNotBlank() },
                        replyText.takeIf { it.isNotBlank() },
                        session
                    )
                    replyText = ""
                    activeTicket = null
                }) {
                    Text(stringResource(R.string.admin_support_send_update_btn))
                }
            },
            dismissButton = {
                TextButton(onClick = { activeTicket = null }) { Text(stringResource(R.string.admin_close_btn)) }
            }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("admin_support_section")) {
        uiState.supportConversations.forEach { conv ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${conv.conversationId} • ${conv.status}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(conv.lastMessagePreview ?: "—", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            ticketStatus = conv.status
                            internalNote = conv.internalNote ?: ""
                            replyText = ""
                            adminViewModel.loadSupportMessages(conv.conversationId)
                            activeTicket = conv
                        },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(stringResource(R.string.admin_view_detail_btn))
                    }
                }
            }
        }
    }
}
