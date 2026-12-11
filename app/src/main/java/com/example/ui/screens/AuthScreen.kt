package com.example.ui.screens

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.firebase.FirebaseAccountSessionState
import com.example.ui.viewmodels.AuthViewModel

private enum class AuthScreenMode {
    SIGN_IN,
    SIGN_UP,
    FORGOT_PASSWORD,
    ADMIN_LOGIN
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthScreen(
    onBack: () -> Unit,
    onAuthenticated: (FirebaseAccountSessionState.Authenticated) -> Unit,
    authViewModel: AuthViewModel = viewModel()
) {
    val context = LocalContext.current
    val sessionState by authViewModel.sessionState.collectAsStateWithLifecycle()
    val feedback by authViewModel.uiFeedback.collectAsStateWithLifecycle()

    var mode by rememberSaveable { mutableStateOf(AuthScreenMode.SIGN_IN) }
    var fullName by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var adminUsername by rememberSaveable { mutableStateOf("") }
    var adminPassword by rememberSaveable { mutableStateOf("") }
    var bindEmail by rememberSaveable { mutableStateOf("") }
    var bindPassword by rememberSaveable { mutableStateOf("") }
    var bindConfirmPassword by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }

    val preferredLanguage = remember {
        val locales = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        val lang = if (locales.isNotEmpty()) locales else context.resources.configuration.locales[0].language
        lang.take(2).lowercase().takeIf { it in setOf("ar", "en", "fr", "de") } ?: "en"
    }

    val authenticatedSession = sessionState as? FirebaseAccountSessionState.Authenticated
    LaunchedEffect(authenticatedSession) {
        if (authenticatedSession != null && !authenticatedSession.requiresPermanentEmailBinding) {
            onAuthenticated(authenticatedSession)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    val titleText = when {
                        authenticatedSession?.requiresPermanentEmailBinding == true ->
                            stringResource(R.string.auth_bind_email_title)
                        mode == AuthScreenMode.SIGN_UP -> stringResource(R.string.auth_title_sign_up)
                        mode == AuthScreenMode.FORGOT_PASSWORD -> stringResource(R.string.auth_title_forgot_password)
                        mode == AuthScreenMode.ADMIN_LOGIN -> stringResource(R.string.auth_title_admin)
                        else -> stringResource(R.string.auth_title_sign_in)
                    }
                    Text(titleText, fontWeight = FontWeight.Bold)
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("auth_back_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back)
                        )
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
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .widthIn(max = 560.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            feedback.errorMessage?.let { err ->
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("auth_error_banner"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                        Text(err, color = MaterialTheme.colorScheme.onErrorContainer, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    }
                }
            }

            feedback.infoMessage?.let { info ->
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("auth_info_banner"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.CheckCircleOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(info, color = MaterialTheme.colorScheme.onPrimaryContainer, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    }
                }
            }

            if (authenticatedSession?.requiresPermanentEmailBinding == true) {
                BindPermanentAdminEmailCard(
                    email = bindEmail,
                    onEmailChange = { bindEmail = it; authViewModel.clearFeedback() },
                    newPassword = bindPassword,
                    onNewPasswordChange = { bindPassword = it; authViewModel.clearFeedback() },
                    confirmPassword = bindConfirmPassword,
                    onConfirmPasswordChange = { bindConfirmPassword = it; authViewModel.clearFeedback() },
                    isBusy = feedback.isBusy,
                    onSubmit = {
                        authViewModel.bindPermanentAdminEmail(
                            email = bindEmail,
                            newPassword = bindPassword,
                            confirmPassword = bindConfirmPassword,
                            disableTempLogin = true
                        )
                    }
                )
                return@Column
            }

            when (mode) {
                AuthScreenMode.SIGN_IN, AuthScreenMode.SIGN_UP -> {
                    Text(
                        text = stringResource(R.string.auth_subtitle_user),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilterChip(
                            selected = mode == AuthScreenMode.SIGN_IN,
                            onClick = {
                                mode = AuthScreenMode.SIGN_IN
                                authViewModel.clearFeedback()
                            },
                            label = { Text(stringResource(R.string.auth_tab_sign_in)) },
                            modifier = Modifier.weight(1f).testTag("auth_tab_sign_in")
                        )
                        FilterChip(
                            selected = mode == AuthScreenMode.SIGN_UP,
                            onClick = {
                                mode = AuthScreenMode.SIGN_UP
                                authViewModel.clearFeedback()
                            },
                            label = { Text(stringResource(R.string.auth_tab_sign_up)) },
                            modifier = Modifier.weight(1f).testTag("auth_tab_sign_up")
                        )
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (mode == AuthScreenMode.SIGN_UP) {
                                OutlinedTextField(
                                    value = fullName,
                                    onValueChange = { fullName = it; authViewModel.clearFeedback() },
                                    label = { Text(stringResource(R.string.auth_full_name_label)) },
                                    leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("auth_full_name_input")
                                )
                            }

                            OutlinedTextField(
                                value = email,
                                onValueChange = { email = it; authViewModel.clearFeedback() },
                                label = { Text(stringResource(R.string.auth_email_label)) },
                                leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("auth_email_input")
                            )

                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it; authViewModel.clearFeedback() },
                                label = { Text(stringResource(R.string.auth_password_label)) },
                                leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                                trailingIcon = {
                                    IconButton(onClick = { showPassword = !showPassword }) {
                                        Icon(
                                            if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                            contentDescription = null
                                        )
                                    }
                                },
                                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("auth_password_input")
                            )

                            if (mode == AuthScreenMode.SIGN_UP) {
                                Text(
                                    text = stringResource(R.string.auth_password_requirements),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedTextField(
                                    value = confirmPassword,
                                    onValueChange = { confirmPassword = it; authViewModel.clearFeedback() },
                                    label = { Text(stringResource(R.string.auth_confirm_password_label)) },
                                    leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("auth_confirm_password_input")
                                )
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(
                                        onClick = {
                                            mode = AuthScreenMode.FORGOT_PASSWORD
                                            authViewModel.clearFeedback()
                                        },
                                        modifier = Modifier.testTag("auth_forgot_password_button")
                                    ) {
                                        Text(stringResource(R.string.auth_forgot_password_link))
                                    }
                                }
                            }

                            Button(
                                onClick = {
                                    if (mode == AuthScreenMode.SIGN_UP) {
                                        authViewModel.signUpWithEmail(fullName, email, password, confirmPassword, preferredLanguage)
                                    } else {
                                        authViewModel.signInWithEmail(email, password)
                                    }
                                },
                                enabled = !feedback.isBusy,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("auth_submit_button")
                            ) {
                                if (feedback.isBusy) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                } else {
                                    Text(
                                        text = if (mode == AuthScreenMode.SIGN_UP) stringResource(R.string.auth_sign_up_btn)
                                        else stringResource(R.string.auth_sign_in_btn),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        HorizontalDivider(modifier = Modifier.weight(1f))
                        Text(stringResource(R.string.auth_or_divider), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                        HorizontalDivider(modifier = Modifier.weight(1f))
                    }

                    OutlinedButton(
                        onClick = { authViewModel.signInWithGoogle(context, preferredLanguage) },
                        enabled = !feedback.isBusy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("auth_google_sign_in_button")
                    ) {
                        Icon(Icons.Default.AccountCircle, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.auth_continue_google_btn), fontWeight = FontWeight.SemiBold)
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    TextButton(
                        onClick = {
                            mode = AuthScreenMode.ADMIN_LOGIN
                            authViewModel.clearFeedback()
                        },
                        modifier = Modifier.align(Alignment.CenterHorizontally).testTag("auth_admin_access_button")
                    ) {
                        Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.auth_admin_access_button), fontSize = 13.sp)
                    }
                }

                AuthScreenMode.FORGOT_PASSWORD -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(stringResource(R.string.auth_forgot_password_desc), style = MaterialTheme.typography.bodyMedium)
                            OutlinedTextField(
                                value = email,
                                onValueChange = { email = it; authViewModel.clearFeedback() },
                                label = { Text(stringResource(R.string.auth_email_label)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("auth_reset_email_input")
                            )
                            Button(
                                onClick = { authViewModel.requestPasswordReset(email) },
                                enabled = !feedback.isBusy,
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("auth_reset_submit_button")
                            ) {
                                Text(stringResource(R.string.auth_send_reset_btn))
                            }
                            TextButton(
                                onClick = {
                                    mode = AuthScreenMode.SIGN_IN
                                    authViewModel.clearFeedback()
                                },
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            ) {
                                Text(stringResource(R.string.auth_back_to_user_login))
                            }
                        }
                    }
                }

                AuthScreenMode.ADMIN_LOGIN -> {
                    Card(
                        modifier = Modifier.fillMaxWidth().testTag("admin_login_card"),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(stringResource(R.string.auth_title_admin), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            }
                            Text(
                                text = stringResource(R.string.auth_admin_access_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = adminUsername,
                                onValueChange = { adminUsername = it; authViewModel.clearFeedback() },
                                label = { Text(stringResource(R.string.auth_admin_username_label)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("admin_username_input")
                            )
                            OutlinedTextField(
                                value = adminPassword,
                                onValueChange = { adminPassword = it; authViewModel.clearFeedback() },
                                label = { Text(stringResource(R.string.auth_admin_password_label)) },
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("admin_password_input")
                            )
                            Button(
                                onClick = { authViewModel.signInTempAdmin(adminUsername, adminPassword) },
                                enabled = !feedback.isBusy,
                                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("admin_login_submit_button")
                            ) {
                                if (feedback.isBusy) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                } else {
                                    Text(stringResource(R.string.auth_admin_sign_in_btn), fontWeight = FontWeight.Bold)
                                }
                            }
                            TextButton(
                                onClick = {
                                    mode = AuthScreenMode.SIGN_IN
                                    authViewModel.clearFeedback()
                                },
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            ) {
                                Text(stringResource(R.string.auth_back_to_user_login))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BindPermanentAdminEmailCard(
    email: String,
    onEmailChange: (String) -> Unit,
    newPassword: String,
    onNewPasswordChange: (String) -> Unit,
    confirmPassword: String,
    onConfirmPasswordChange: (String) -> Unit,
    isBusy: Boolean,
    onSubmit: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("bind_admin_email_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Default.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.auth_bind_email_title), fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
            Text(stringResource(R.string.auth_bind_email_desc), style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(
                value = email,
                onValueChange = onEmailChange,
                label = { Text(stringResource(R.string.auth_bind_email_label)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("bind_admin_email_input")
            )
            OutlinedTextField(
                value = newPassword,
                onValueChange = onNewPasswordChange,
                label = { Text(stringResource(R.string.auth_bind_new_password_label)) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("bind_admin_password_input")
            )
            OutlinedTextField(
                value = confirmPassword,
                onValueChange = onConfirmPasswordChange,
                label = { Text(stringResource(R.string.auth_bind_confirm_password_label)) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("bind_admin_confirm_input")
            )
            Button(
                onClick = onSubmit,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("bind_admin_submit_button")
            ) {
                Text(stringResource(R.string.auth_bind_submit_btn), fontWeight = FontWeight.Bold)
            }
        }
    }
}
