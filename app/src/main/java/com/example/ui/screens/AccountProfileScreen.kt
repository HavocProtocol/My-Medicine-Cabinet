package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.firebase.FirebaseAccountSessionState
import com.example.services.PremiumEntitlementManager
import com.example.ui.viewmodels.AuthViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountProfileScreen(
    onBack: () -> Unit,
    onNavigateToAuth: () -> Unit,
    onNavigateToPremium: () -> Unit,
    onNavigateToAdminDashboard: () -> Unit,
    authViewModel: AuthViewModel = viewModel()
) {
    val context = LocalContext.current
    val sessionState by authViewModel.sessionState.collectAsStateWithLifecycle()
    val profile by authViewModel.userProfile.collectAsStateWithLifecycle()
    val feedback by authViewModel.uiFeedback.collectAsStateWithLifecycle()
    val subscriptionState by PremiumEntitlementManager.subscriptionStateFlow.collectAsStateWithLifecycle()

    var showChangePasswordDialog by rememberSaveable { mutableStateOf(false) }
    var showChangeEmailDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteAccountDialog by rememberSaveable { mutableStateOf(false) }

    val authSession = sessionState as? FirebaseAccountSessionState.Authenticated

    var editDisplayName by remember(authSession?.uid, profile?.displayName) {
        mutableStateOf(profile?.displayName ?: authSession?.displayName ?: "")
    }
    var editLanguage by remember(authSession?.uid, profile?.preferredLanguage) {
        mutableStateOf(profile?.preferredLanguage ?: "en")
    }
    var editWarningDays by remember(authSession?.uid, profile?.expiryWarningDays) {
        mutableStateOf((profile?.expiryWarningDays ?: 7).toString())
    }

    if (showChangePasswordDialog) {
        ChangePasswordDialog(
            onDismiss = { showChangePasswordDialog = false },
            onSubmit = { curr, newPass, conf ->
                authViewModel.changePassword(curr, newPass, conf)
                showChangePasswordDialog = false
            }
        )
    }

    if (showChangeEmailDialog) {
        ChangeEmailDialog(
            onDismiss = { showChangeEmailDialog = false },
            onSubmit = { currPass, newEmail ->
                authViewModel.changeEmail(currPass, newEmail)
                showChangeEmailDialog = false
            }
        )
    }

    if (showDeleteAccountDialog) {
        DeleteAccountDialog(
            onDismiss = { showDeleteAccountDialog = false },
            onConfirm = { currPass, confirmed ->
                authViewModel.deleteAccount(currPass, confirmed)
                showDeleteAccountDialog = false
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.account_profile_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("account_back_button")) {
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
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .widthIn(max = 600.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            feedback.errorMessage?.let { err ->
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("account_error_banner"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Text(err, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(14.dp))
                }
            }
            feedback.infoMessage?.let { info ->
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("account_info_banner"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Text(info, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(14.dp))
                }
            }

            if (authSession == null) {
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("account_unauthenticated_card"),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Outlined.AccountCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                        Text(stringResource(R.string.account_sign_in_prompt_title), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(stringResource(R.string.account_sign_in_prompt_desc), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        Button(
                            onClick = onNavigateToAuth,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("account_open_auth_button")
                        ) {
                            Text(stringResource(R.string.account_open_auth_btn), fontWeight = FontWeight.Bold)
                        }
                    }
                }
                return@Column
            }

            // Admin Console Access Card (ONLY visible to authenticated admins)
            if (authSession.isAdmin) {
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("account_admin_access_card"),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = "${stringResource(R.string.account_role_label)}: ${authSession.role.displayLabel}",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Button(
                            onClick = {
                                if (authSession.requiresPermanentEmailBinding) {
                                    onNavigateToAuth()
                                } else {
                                    onNavigateToAdminDashboard()
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("account_open_admin_dashboard_button")
                        ) {
                            Icon(Icons.Default.Dashboard, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (authSession.requiresPermanentEmailBinding) stringResource(R.string.auth_bind_email_title)
                                else stringResource(R.string.account_open_admin_dashboard_btn),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // User Identity & Email Verification Card
            Card(
                modifier = Modifier.fillMaxWidth().testTag("account_identity_card"),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Default.AccountCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(authSession.displayName ?: "User", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            Text(authSession.email ?: authSession.uid, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        AssistChip(
                            onClick = {},
                            label = {
                                Text(
                                    if (authSession.emailVerified) stringResource(R.string.account_verified_badge)
                                    else stringResource(R.string.account_unverified_badge),
                                    fontSize = 11.sp
                                )
                            }
                        )
                    }
                    Text("${stringResource(R.string.account_status_label)}: ${authSession.accountStatus}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    if (!authSession.emailVerified && !authSession.email.isNullOrBlank()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { authViewModel.sendEmailVerification() },
                                modifier = Modifier.weight(1f).testTag("account_resend_verification_button")
                            ) {
                                Text(stringResource(R.string.account_resend_verification_btn), fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = { authViewModel.refreshSession(forceRefreshClaims = true) },
                                modifier = Modifier.weight(1f).testTag("account_refresh_status_button")
                            ) {
                                Text(stringResource(R.string.account_refresh_status_btn), fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // Linked Subscription Card
            Card(
                modifier = Modifier.fillMaxWidth().testTag("account_subscription_card"),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.menu_premium_subscription), fontWeight = FontWeight.Bold)
                        Text(
                            text = "${subscriptionState.status.name}${subscriptionState.activePlanId?.let { " • $it" } ?: ""}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = onNavigateToPremium,
                        modifier = Modifier.testTag("account_manage_subscription_button")
                    ) {
                        Text(stringResource(R.string.account_manage_subscription_btn))
                    }
                }
            }

            // Edit Profile Card
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.account_edit_profile_title), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    OutlinedTextField(
                        value = editDisplayName,
                        onValueChange = { editDisplayName = it },
                        label = { Text(stringResource(R.string.auth_full_name_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("account_display_name_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("en" to "EN", "ar" to "AR", "fr" to "FR", "de" to "DE").forEach { (code, label) ->
                            FilterChip(
                                selected = editLanguage == code,
                                onClick = { editLanguage = code },
                                label = { Text(label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = editWarningDays,
                        onValueChange = { if (it.all { c -> c.isDigit() }) editWarningDays = it },
                        label = { Text(stringResource(R.string.account_expiry_days_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val days = editWarningDays.toIntOrNull()?.coerceIn(1, 365) ?: 7
                            authViewModel.updateProfile(editDisplayName, editLanguage, days)
                        },
                        enabled = !feedback.isBusy,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("account_save_profile_button")
                    ) {
                        Text(stringResource(R.string.account_save_profile_btn), fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Security Actions Card
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.account_security_actions_title), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { showChangePasswordDialog = true },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("account_change_password_button")
                        ) {
                            Text(stringResource(R.string.account_change_password_btn), fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { showChangeEmailDialog = true },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("account_change_email_button")
                        ) {
                            Text(stringResource(R.string.account_change_email_btn), fontSize = 12.sp)
                        }
                    }
                    OutlinedButton(
                        onClick = { authViewModel.signOut(context) },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("account_sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.account_sign_out_btn), fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = { showDeleteAccountDialog = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("account_delete_button")
                    ) {
                        Icon(Icons.Outlined.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.account_delete_account_btn), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ChangePasswordDialog(onDismiss: () -> Unit, onSubmit: (String, String, String) -> Unit) {
    var currentPass by rememberSaveable { mutableStateOf("") }
    var newPass by rememberSaveable { mutableStateOf("") }
    var confirmPass by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.account_change_password_btn), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = currentPass,
                    onValueChange = { currentPass = it },
                    label = { Text(stringResource(R.string.account_current_password_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = newPass,
                    onValueChange = { newPass = it },
                    label = { Text(stringResource(R.string.account_new_password_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = confirmPass,
                    onValueChange = { confirmPass = it },
                    label = { Text(stringResource(R.string.auth_confirm_password_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSubmit(currentPass, newPass, confirmPass) }) {
                Text(stringResource(R.string.account_update_btn))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun ChangeEmailDialog(onDismiss: () -> Unit, onSubmit: (String, String) -> Unit) {
    var currentPass by rememberSaveable { mutableStateOf("") }
    var newEmail by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.account_change_email_btn), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = currentPass,
                    onValueChange = { currentPass = it },
                    label = { Text(stringResource(R.string.account_current_password_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = newEmail,
                    onValueChange = { newEmail = it },
                    label = { Text(stringResource(R.string.account_new_email_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSubmit(currentPass, newEmail) }) {
                Text(stringResource(R.string.account_update_btn))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun DeleteAccountDialog(onDismiss: () -> Unit, onConfirm: (String?, Boolean) -> Unit) {
    var currentPass by rememberSaveable { mutableStateOf("") }
    var confirmed by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.account_delete_confirm_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.account_delete_confirm_desc), fontSize = 13.sp)
                OutlinedTextField(
                    value = currentPass,
                    onValueChange = { currentPass = it },
                    label = { Text(stringResource(R.string.account_delete_password_hint)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = confirmed, onCheckedChange = { confirmed = it })
                    Text(stringResource(R.string.account_delete_checkbox), fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(currentPass.takeIf { it.isNotBlank() }, confirmed) },
                enabled = confirmed,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Text(stringResource(R.string.account_delete_account_btn))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}
