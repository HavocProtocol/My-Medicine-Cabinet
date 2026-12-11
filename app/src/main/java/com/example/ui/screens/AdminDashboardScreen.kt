package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.firebase.AdminPermission
import com.example.firebase.FirebaseAccountSessionState
import com.example.ui.viewmodels.AdminSection
import com.example.ui.viewmodels.AdminViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboardScreen(
    sessionState: FirebaseAccountSessionState,
    onBack: () -> Unit,
    onNavigateToAuth: () -> Unit,
    adminViewModel: AdminViewModel = viewModel()
) {
    val authSession = sessionState as? FirebaseAccountSessionState.Authenticated
    val uiState by adminViewModel.uiState.collectAsStateWithLifecycle()

    // Defense-in-depth RBAC guard
    if (authSession == null || !authSession.isAdmin) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.admin_dashboard_title), fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    }
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp)
                    .testTag("admin_unauthorized_banner"),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Default.GppBad, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(56.dp))
                Spacer(modifier = Modifier.height(12.dp))
                Text(stringResource(R.string.admin_unauthorized_title), fontWeight = FontWeight.Bold, fontSize = 19.sp)
                Spacer(modifier = Modifier.height(6.dp))
                Text(stringResource(R.string.admin_unauthorized_desc), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = onBack, modifier = Modifier.height(48.dp)) {
                    Text(stringResource(R.string.back))
                }
            }
        }
        return
    }

    if (authSession.requiresPermanentEmailBinding) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.admin_dashboard_title), fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    }
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp)
                    .testTag("admin_requires_binding_gate"),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Default.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
                Spacer(modifier = Modifier.height(12.dp))
                Text(stringResource(R.string.auth_bind_email_title), fontWeight = FontWeight.Bold, fontSize = 19.sp)
                Spacer(modifier = Modifier.height(6.dp))
                Text(stringResource(R.string.auth_bind_email_desc), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = onNavigateToAuth, modifier = Modifier.height(48.dp)) {
                    Text(stringResource(R.string.auth_bind_submit_btn))
                }
            }
        }
        return
    }

    val allowedSections = remember(authSession.role, authSession.permissions) {
        AdminSection.entries.filter { section ->
            when (section) {
                AdminSection.OVERVIEW -> authSession.hasPermission(AdminPermission.VIEW_OVERVIEW)
                AdminSection.USERS -> authSession.hasPermission(AdminPermission.MANAGE_USERS)
                AdminSection.SUBSCRIPTIONS -> authSession.hasPermission(AdminPermission.MANAGE_PREMIUM)
                AdminSection.BUG_REPORTS -> authSession.hasPermission(AdminPermission.MANAGE_BUGS)
                AdminSection.SUPPORT -> authSession.hasPermission(AdminPermission.MANAGE_SUPPORT)
                AdminSection.ANALYTICS -> authSession.hasPermission(AdminPermission.VIEW_ANALYTICS)
                AdminSection.NOTIFICATIONS -> authSession.hasPermission(AdminPermission.MANAGE_NOTIFICATIONS)
                AdminSection.CONFIG -> authSession.hasPermission(AdminPermission.MANAGE_CONFIG)
                AdminSection.AUDIT_LOGS -> authSession.hasPermission(AdminPermission.VIEW_AUDIT_LOGS)
                AdminSection.SECURITY -> authSession.hasPermission(AdminPermission.MANAGE_ROLES)
            }
        }
    }

    var selectedSectionName by rememberSaveable {
        mutableStateOf(allowedSections.firstOrNull()?.name ?: AdminSection.OVERVIEW.name)
    }
    val selectedSection = allowedSections.find { it.name == selectedSectionName }
        ?: allowedSections.firstOrNull()
        ?: AdminSection.OVERVIEW

    LaunchedEffect(authSession.uid) {
        adminViewModel.loadDashboardData(authSession)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.admin_dashboard_title), fontWeight = FontWeight.Bold)
                        Text(
                            text = "${authSession.displayName ?: authSession.email ?: authSession.uid} • ${authSession.role.displayLabel}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("admin_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(
                        onClick = { adminViewModel.loadDashboardData(authSession) },
                        modifier = Modifier.testTag("admin_refresh_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.admin_refresh_btn))
                    }
                }
            )
        }
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
        ) {
            val isWide = maxWidth >= 760.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (isWide) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight().verticalScroll(rememberScrollState())
                    ) {
                        allowedSections.forEach { sec ->
                            NavigationRailItem(
                                selected = sec == selectedSection,
                                onClick = {
                                    selectedSectionName = sec.name
                                    adminViewModel.clearMessages()
                                },
                                icon = { Icon(adminSectionIcon(sec), contentDescription = null) },
                                label = { Text(adminSectionLabel(sec), maxLines = 1) },
                                modifier = Modifier.testTag("admin_nav_${sec.name.lowercase()}")
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (!isWide) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            allowedSections.forEach { sec ->
                                FilterChip(
                                    selected = sec == selectedSection,
                                    onClick = {
                                        selectedSectionName = sec.name
                                        adminViewModel.clearMessages()
                                    },
                                    leadingIcon = { Icon(adminSectionIcon(sec), contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    label = { Text(adminSectionLabel(sec)) },
                                    modifier = Modifier.testTag("admin_tab_${sec.name.lowercase()}")
                                )
                            }
                        }
                    }

                    if (uiState.isLoading) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    uiState.errorMessage?.let { err ->
                        Card(
                            modifier = Modifier.fillMaxWidth().testTag("admin_error_banner"),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                        ) {
                            Text(err, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp))
                        }
                    }

                    uiState.statusMessage?.let { msg ->
                        Card(
                            modifier = Modifier.fillMaxWidth().testTag("admin_status_banner"),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                        ) {
                            Text(msg, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(12.dp))
                        }
                    }

                    when (selectedSection) {
                        AdminSection.OVERVIEW -> AdminOverviewSection(
                            uiState = uiState,
                            allowedSections = allowedSections,
                            onSelectSection = { selectedSectionName = it.name }
                        )
                        AdminSection.USERS -> AdminUsersSection(uiState, authSession, adminViewModel)
                        AdminSection.SUBSCRIPTIONS -> AdminSubscriptionsSection(uiState, authSession, adminViewModel)
                        AdminSection.BUG_REPORTS -> AdminBugReportsSection(uiState, authSession, adminViewModel)
                        AdminSection.SUPPORT -> AdminSupportSection(uiState, authSession, adminViewModel)
                        AdminSection.ANALYTICS -> AdminAnalyticsSection(uiState, adminViewModel)
                        AdminSection.NOTIFICATIONS -> AdminNotificationsSection(uiState, authSession, adminViewModel)
                        AdminSection.CONFIG -> AdminAppConfigSection(uiState, authSession, adminViewModel)
                        AdminSection.AUDIT_LOGS -> AdminAuditLogsSection(uiState)
                        AdminSection.SECURITY -> AdminSecurityRolesSection(uiState, authSession, adminViewModel)
                    }
                }
            }
        }
    }
}

private fun adminSectionIcon(section: AdminSection): ImageVector = when (section) {
    AdminSection.OVERVIEW -> Icons.Outlined.Dashboard
    AdminSection.USERS -> Icons.Outlined.People
    AdminSection.SUBSCRIPTIONS -> Icons.Outlined.WorkspacePremium
    AdminSection.BUG_REPORTS -> Icons.Outlined.BugReport
    AdminSection.SUPPORT -> Icons.Outlined.SupportAgent
    AdminSection.ANALYTICS -> Icons.Outlined.Analytics
    AdminSection.NOTIFICATIONS -> Icons.Outlined.Campaign
    AdminSection.CONFIG -> Icons.Outlined.Tune
    AdminSection.AUDIT_LOGS -> Icons.Outlined.History
    AdminSection.SECURITY -> Icons.Outlined.AdminPanelSettings
}

@Composable
private fun adminSectionLabel(section: AdminSection): String = when (section) {
    AdminSection.OVERVIEW -> stringResource(R.string.admin_section_overview)
    AdminSection.USERS -> stringResource(R.string.admin_section_users)
    AdminSection.SUBSCRIPTIONS -> stringResource(R.string.admin_section_subscriptions)
    AdminSection.BUG_REPORTS -> stringResource(R.string.admin_section_bugs)
    AdminSection.SUPPORT -> stringResource(R.string.admin_section_support)
    AdminSection.ANALYTICS -> stringResource(R.string.admin_section_analytics)
    AdminSection.NOTIFICATIONS -> stringResource(R.string.admin_section_notifications)
    AdminSection.CONFIG -> stringResource(R.string.admin_section_config)
    AdminSection.AUDIT_LOGS -> stringResource(R.string.admin_section_audit)
    AdminSection.SECURITY -> stringResource(R.string.admin_section_security)
}
