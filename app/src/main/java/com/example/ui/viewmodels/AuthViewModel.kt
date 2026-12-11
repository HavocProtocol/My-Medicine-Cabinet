package com.example.ui.viewmodels

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.firebase.AppRemoteConfigRecord
import com.example.firebase.AuthBackendGateway
import com.example.firebase.BackendApiException
import com.example.firebase.BackendNotConfiguredException
import com.example.firebase.CloudSubscriptionRecord
import com.example.firebase.FirebaseAccountRepository
import com.example.firebase.FirebaseAccountSessionState
import com.example.firebase.HttpBackendApiClient
import com.example.firebase.UserAccountProfile
import com.example.services.LocalLlmConfig
import com.example.services.PremiumEntitlementManager
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class AuthUiFeedback(
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null
)

class AuthViewModel @JvmOverloads constructor(
    application: Application,
    private val accountRepo: FirebaseAccountRepository = FirebaseAccountRepository(application),
    private val backendGateway: AuthBackendGateway = HttpBackendApiClient(),
    private val observeFirebaseOnInit: Boolean = true
) : AndroidViewModel(application) {

    private val _sessionState = MutableStateFlow<FirebaseAccountSessionState>(
        FirebaseAccountSessionState.Unauthenticated
    )
    val sessionState: StateFlow<FirebaseAccountSessionState> = _sessionState.asStateFlow()

    private val _uiFeedback = MutableStateFlow(AuthUiFeedback())
    val uiFeedback: StateFlow<AuthUiFeedback> = _uiFeedback.asStateFlow()

    private val _userProfile = MutableStateFlow<UserAccountProfile?>(null)
    val userProfile: StateFlow<UserAccountProfile?> = _userProfile.asStateFlow()

    private val _cloudSubscription = MutableStateFlow<CloudSubscriptionRecord?>(null)
    val cloudSubscription: StateFlow<CloudSubscriptionRecord?> = _cloudSubscription.asStateFlow()

    private val _remoteConfig = MutableStateFlow(AppRemoteConfigRecord())
    val remoteConfig: StateFlow<AppRemoteConfigRecord> = _remoteConfig.asStateFlow()

    private var authObserverJob: Job? = null
    private var subscriptionObserverJob: Job? = null
    private var remoteConfigObserverJob: Job? = null

    init {
        if (observeFirebaseOnInit) {
            startObservers()
        }
    }

    private fun startObservers() {
        authObserverJob?.cancel()
        authObserverJob = viewModelScope.launch {
            runCatching {
                refreshCurrentUserSession(forceRefreshClaims = false)
                accountRepo.authStateFlow().collect { firebaseUser ->
                    handleUserChange(firebaseUser?.uid, forceRefreshClaims = false)
                }
            }
        }
        remoteConfigObserverJob?.cancel()
        remoteConfigObserverJob = viewModelScope.launch {
            runCatching {
                accountRepo.observeAppRemoteConfig().collect { config ->
                    _remoteConfig.value = config
                }
            }
        }
    }

    private suspend fun handleUserChange(uid: String?, forceRefreshClaims: Boolean) {
        val app = getApplication<Application>()
        if (uid.isNullOrBlank()) {
            subscriptionObserverJob?.cancel()
            subscriptionObserverJob = null
            _userProfile.value = null
            _cloudSubscription.value = null
            PremiumEntitlementManager.clearSessionCacheOnSignOut(app)
            _sessionState.value = FirebaseAccountSessionState.Unauthenticated
            return
        }

        PremiumEntitlementManager.scopeToUser(app, uid)
        val user = accountRepo.auth.currentUser
        val state = accountRepo.resolveSessionState(user, forceRefreshClaims)
        _sessionState.value = state
        accountRepo.getUserProfile(uid).getOrNull()?.let { _userProfile.value = it }

        subscriptionObserverJob?.cancel()
        subscriptionObserverJob = viewModelScope.launch {
            runCatching {
                accountRepo.observeSubscription(uid).collect { sub ->
                    _cloudSubscription.value = sub
                    if (sub != null) {
                        PremiumEntitlementManager.applyServerSubscription(app, sub, uid)
                    } else if (backendGateway.isConfigured()) {
                        val token = accountRepo.getFreshIdToken()
                        if (!token.isNullOrBlank()) {
                            backendGateway.fetchMySubscription(token).getOrNull()?.let { fetched ->
                                _cloudSubscription.value = fetched
                                PremiumEntitlementManager.applyServerSubscription(app, fetched, uid)
                            }
                        }
                    }
                }
            }
        }
    }

    fun clearFeedback() {
        _uiFeedback.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    suspend fun getFreshIdToken(forceRefresh: Boolean = false): String? {
        return accountRepo.getFreshIdToken(forceRefresh)
    }

    fun isBackendConfigured(): Boolean = backendGateway.isConfigured()

    fun refreshSession(forceRefreshClaims: Boolean = true) {
        viewModelScope.launch {
            refreshCurrentUserSession(forceRefreshClaims)
        }
    }

    private suspend fun refreshCurrentUserSession(forceRefreshClaims: Boolean) {
        val reloaded = accountRepo.reloadCurrentUser().getOrNull() ?: accountRepo.auth.currentUser
        handleUserChange(reloaded?.uid, forceRefreshClaims)
    }

    fun signUpWithEmail(
        fullName: String,
        email: String,
        password: String,
        confirmPassword: String,
        preferredLanguage: String = "en"
    ) {
        val trimmedName = fullName.trim()
        val trimmedEmail = email.trim()
        when {
            trimmedName.length < 2 -> {
                _uiFeedback.value = AuthUiFeedback(errorMessage = "Please enter your full name (at least 2 characters).")
                return
            }
            !isValidEmail(trimmedEmail) -> {
                _uiFeedback.value = AuthUiFeedback(errorMessage = "Please enter a valid email address.")
                return
            }
            !isStrongPassword(password) -> {
                _uiFeedback.value = AuthUiFeedback(errorMessage = "Password must be at least 8 characters and include a letter and a number.")
                return
            }
            password != confirmPassword -> {
                _uiFeedback.value = AuthUiFeedback(errorMessage = "Passwords do not match.")
                return
            }
        }

        viewModelScope.launch {
            _uiFeedback.value = AuthUiFeedback(isBusy = true)
            val result = backendGateway.signUpWithEmail(
                fullName = trimmedName,
                email = trimmedEmail,
                password = password,
                confirmPassword = confirmPassword,
                preferredLanguage = preferredLanguage
            )
            result.fold(
                onSuccess = { authRes ->
                    val tokenRes = accountRepo.signInWithBackendCustomToken(authRes.customToken)
                    tokenRes.fold(
                        onSuccess = { user ->
                            runCatching { accountRepo.sendEmailVerification() }
                            handleUserChange(user.uid, forceRefreshClaims = true)
                            _uiFeedback.value = AuthUiFeedback(
                                isBusy = false,
                                infoMessage = "Account created. Please check your inbox to verify your email."
                            )
                        },
                        onFailure = { err ->
                            _uiFeedback.value = AuthUiFeedback(isBusy = false, errorMessage = mapAuthError(err))
                        }
                    )
                },
                onFailure = { err ->
                    _uiFeedback.value = AuthUiFeedback(isBusy = false, errorMessage = mapAuthError(err))
                }
            )
        }
    }

    fun signInWithEmail(email: String, password: String) {
        val trimmedEmail = email.trim()
        if (!isValidEmail(trimmedEmail) || password.isBlank()) {
            _uiFeedback.value = AuthUiFeedback(errorMessage = "Please enter a valid email address and password.")
            return
        }

        viewModelScope.launch {
            _uiFeedback.value = AuthUiFeedback(isBusy = true)
            val result = backendGateway.signInWithEmail(trimmedEmail, password)
            result.fold(
                onSuccess = { authRes ->
                    accountRepo.signInWithBackendCustomToken(authRes.customToken).fold(
                        onSuccess = { user ->
                            handleUserChange(user.uid, forceRefreshClaims = true)
                            _uiFeedback.value = AuthUiFeedback(isBusy = false)
                        },
                        onFailure = { err ->
                            _uiFeedback.value = AuthUiFeedback(isBusy = false, errorMessage = mapAuthError(err))
                        }
                    )
                },
                onFailure = { err ->
                    _uiFeedback.value = AuthUiFeedback(isBusy = false, errorMessage = mapAuthError(err))
                }
            )
        }
    }

    fun signInWithGoogle(activityContext: Context, preferredLanguage: String = "en") {
        viewModelScope.launch {
            _uiFeedback.value = AuthUiFeedback(isBusy = true)
            try {
                val credentialManager = CredentialManager.create(activityContext)
                val request = accountRepo.buildGoogleCredentialRequest(activityContext)
                val result = credentialManager.getCredential(activityContext, request)
                val credential = result.credential
                if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val googleIdToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                    onGoogleIdTokenReceived(googleIdToken, preferredLanguage)
                } else {
                    _uiFeedback.value = AuthUiFeedback(
                        isBusy = false,
                        errorMessage = "Unsupported Google credential returned."
                    )
                }
            } catch (e: GetCredentialCancellationException) {
                Log.w("AuthViewModel", "Google Sign-In cancelled: ${e.message}")
                _uiFeedback.value = AuthUiFeedback(isBusy = false)
            } catch (e: NoCredentialException) {
                Log.w("AuthViewModel", "No Google credentials available: ${e.message}")
                _uiFeedback.value = AuthUiFeedback(
                    isBusy = false,
                    errorMessage = "No Google account found on this device. Please add a Google account in device settings or sign in with email."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiFeedback.value = AuthUiFeedback(isBusy = false, errorMessage = mapAuthError(e))
            }
        }
    }

    suspend fun onGoogleIdTokenReceived(idToken: String, preferredLanguage: String = "en") {
        accountRepo.signInWithGoogleIdToken(idToken).fold(
            onSuccess = { user ->
                val warnDays = LocalLlmConfig.getExpiryWarningDays(getApplication())
                val profile = UserAccountProfile(
                    userId = user.uid,
                    displayName = user.displayName?.takeIf { it.isNotBlank() } ?: "User",
                    email = user.email,
                    emailVerified = user.isEmailVerified,
                    photoUrl = user.photoUrl?.toString(),
                    preferredLanguage = preferredLanguage,
                    expiryWarningDays = warnDays
                )
                accountRepo.upsertUserProfile(profile)
                handleUserChange(user.uid, forceRefreshClaims = true)
                _uiFeedback.value = AuthUiFeedback(isBusy = false)
            },
            onFailure = { err ->
                _uiFeedback.value = AuthUiFeedback(isBusy = false, errorMessage = mapAuthError(err))
            }
        )
    }

    fun signInTempAdmin(username: String, password: String) {
        val cleanUser = username.trim()
        if (cleanUser.isBlank() || password.isBlank()) {
            _uiFeedback.value = AuthUiFeedback(errorMessage = "Enter administrator username and password.")
            return
        }
        viewModelScope.launch {
            _uiFeedback.value = AuthUiFeedback(isBusy = true)
            backendGateway.signInTempAdmin(cleanUser, password).fold(
                onSuccess = { authRes ->
                    accountRepo.signInWithBackendCustomToken(authRes.customToken).fold(
                        onSuccess = { user ->
                            handleUserChange(user.uid, forceRefreshClaims = true)
                            _uiFeedback.value = AuthUiFeedback(isBusy = false)
                        },
                        onFailure = { err ->
                            _uiFeedback.value = AuthUiFeedback(isBusy = false, errorMessage = mapAuthError(err))
                        }
                    )
                },
                onFailure = { err ->
                    _uiFeedback.value = AuthUiFeedback(isBusy = false, errorMessage = mapAuthError(err))
                }
            )
        }
    }

    fun bindPermanentAdminEmail(email: String, newPassword: String, confirmPassword: String, disableTempLogin: Boolean = true) {
        val trimmedEmail = email.trim()
        if (!isValidEmail(trimmedEmail)) {
            _uiFeedback.value = AuthUiFeedback(errorMessage = "Please enter a valid permanent admin email.")
            return
        }
        if (newPassword.isNotBlank()) {
            if (!isStrongPassword(newPassword)) {
                _uiFeedback.value = AuthUiFeedback(errorMessage = "New password must be at least 8 characters and include a letter and a number.")
                return
            }
            if (newPassword != confirmPassword) {
                _uiFeedback.value = AuthUiFeedback(errorMessage = "Passwords do not match.")
                return
            }
        }
        viewModelScope.launch {
            _uiFeedback.value = AuthUiFeedback(isBusy = true)
            val idToken = accountRepo.getFreshIdToken(forceRefresh = true)
            if (idToken.isNullOrBlank()) {
                _uiFeedback.value = AuthUiFeedback(isBusy = false, errorMessage = "Session expired. Please sign in again.")
                return@launch
            }
            backendGateway.bindPermanentAdminEmail(
                idToken = idToken,
                email = trimmedEmail,
                newPassword = newPassword.takeIf { it.isNotBlank() },
                disableTempLogin = disableTempLogin
            ).fold(
                onSuccess = {
                    refreshCurrentUserSession(forceRefreshClaims = true)
                    _uiFeedback.value = AuthUiFeedback(
                        isBusy = false,
                        infoMessage = "Permanent admin email bound successfully."
                    )
                },
                onFailure = { err ->
                    _uiFeedback.value = AuthUiFeedback(isBusy = false, errorMessage = mapAuthError(err))
                }
            )
        }
    }

    fun requestPasswordReset(email: String) {
        val trimmedEmail = email.trim()
        if (!isValidEmail(trimmedEmail)) {
            _uiFeedback.value = AuthUiFeedback(errorMessage = "Please enter a valid email address.")
            return
        }
        viewModelScope.launch {
            _uiFeedback.value = AuthUiFeedback(isBusy = true)
            backendGateway.requestPasswordReset(trimmedEmail).fold(
                onSuccess = { msg ->
                    _uiFeedback.value = AuthUiFeedback(isBusy = false, infoMessage = msg)
                },
                onFailure = { err ->
                    _uiFeedback.value = AuthUiFeedback(isBusy = false, errorMessage = mapAuthError(err))
                }
            )
        }
    }

    fun sendEmailVerification() {
        viewModelScope.launch {
            _uiFeedback.value = AuthUiFeedback(isBusy = true)
            accountRepo.sendEmailVerification().fold(
                onSuccess = {
                    _uiFeedback.value = AuthUiFeedback(
                        isBusy = false,
                        infoMessage = "Verification email sent. Check your inbox and tap Refresh Status."
                    )
                },
                onFailure = { err ->
                    _uiFeedback.value = AuthUiFeedback(isBusy = false, errorMessage = mapAuthError(err))
                }
            )
        }
    }

    fun updateProfile(displayName: String, preferredLanguage: String, expiryWarningDays: Int) {
        val current = _sessionState.value as? FirebaseAccountSessionState.Authenticated ?: return
        val cleanName = displayName.trim()
        if (cleanName.length < 2) {
            _uiFeedback.value = AuthUiFeedback(errorMessage = "Display name must be at least 2 characters.")
            return
        }
        viewModelScope.launch {
            _uiFeedback.value = AuthUiFeedback(isBusy = true)
            accountRepo.updateAuthDisplayName(cleanName)
            val existing = _userProfile.value
            val updatedProfile = (existing ?: UserAccountProfile(
                userId = current.uid,
                displayName = cleanName,
                email = current.email
            )).copy(
                displayName = cleanName,
                email = current.email,
                emailVerified = current.emailVerified,
                preferredLanguage = preferredLanguage.takeIf { it in UserAccountProfile.SUPPORTED_LANGUAGES } ?: "en",
                expiryWarningDays = expiryWarningDays.coerceIn(1, 365)
            )
            accountRepo.upsertUserProfile(updatedProfile).fold(
                onSuccess = {
                    LocalLlmConfig.setExpiryWarningDays(getApplication(), updatedProfile.expiryWarningDays)
                    refreshCurrentUserSession(forceRefreshClaims = false)
                    _uiFeedback.value = AuthUiFeedback(isBusy = false, infoMessage = "Profile updated.")
                },
                onFailure = { err ->
                    _uiFeedback.value = AuthUiFeedback(isBusy = false, errorMessage = mapAuthError(err))
                }
            )
        }
    }

    fun changePassword(currentPassword: String, newPassword: String, confirmNewPassword: String) {
        if (currentPassword.isBlank()) {
            _uiFeedback.value = AuthUiFeedback(errorMessage = "Enter your current password.")
            return
        }
        if (!isStrongPassword(newPassword)) {
            _uiFeedback.value = AuthUiFeedback(errorMessage = "New password must be at least 8 characters and include a letter and a number.")
            return
        }
        if (newPassword != confirmNewPassword) {
            _uiFeedback.value = AuthUiFeedback(errorMessage = "New passwords do not match.")
            return
        }
        viewModelScope.launch {
            _uiFeedback.value = AuthUiFeedback(isBusy = true)
            val idToken = accountRepo.getFreshIdToken(forceRefresh = true)
            if (idToken.isNullOrBlank()) {
                _uiFeedback.value = AuthUiFeedback(isBusy = false, errorMessage = "Please sign in again before changing password.")
                return@launch
            }
            backendGateway.changeOwnPassword(idToken, currentPassword, newPassword, confirmNewPassword).fold(
                onSuccess = {
                    _uiFeedback.value = AuthUiFeedback(isBusy = false, infoMessage = "Password changed successfully.")
                },
                onFailure = { err ->
                    _uiFeedback.value = AuthUiFeedback(isBusy = false, errorMessage = mapAuthError(err))
                }
            )
        }
    }

    fun changeEmail(currentPassword: String, newEmail: String) {
        val trimmed = newEmail.trim()
        if (!isValidEmail(trimmed)) {
            _uiFeedback.value = AuthUiFeedback(errorMessage = "Please enter a valid new email address.")
            return
        }
        if (currentPassword.isBlank()) {
            _uiFeedback.value = AuthUiFeedback(errorMessage = "Enter your current password to confirm.")
            return
        }
        viewModelScope.launch {
            _uiFeedback.value = AuthUiFeedback(isBusy = true)
            val idToken = accountRepo.getFreshIdToken(forceRefresh = true)
            if (idToken.isNullOrBlank()) {
                _uiFeedback.value = AuthUiFeedback(isBusy = false, errorMessage = "Please sign in again before updating email.")
                return@launch
            }
            backendGateway.changeOwnEmail(idToken, currentPassword, trimmed).fold(
                onSuccess = {
                    refreshCurrentUserSession(forceRefreshClaims = true)
                    _uiFeedback.value = AuthUiFeedback(
                        isBusy = false,
                        infoMessage = "Email updated. Please verify your new email address."
                    )
                },
                onFailure = { err ->
                    _uiFeedback.value = AuthUiFeedback(isBusy = false, errorMessage = mapAuthError(err))
                }
            )
        }
    }

    fun deleteAccount(currentPassword: String?, reauthConfirmed: Boolean) {
        if (!reauthConfirmed) {
            _uiFeedback.value = AuthUiFeedback(errorMessage = "Please confirm account deletion.")
            return
        }
        viewModelScope.launch {
            _uiFeedback.value = AuthUiFeedback(isBusy = true)
            val idToken = accountRepo.getFreshIdToken(forceRefresh = true)
            if (idToken.isNullOrBlank()) {
                _uiFeedback.value = AuthUiFeedback(isBusy = false, errorMessage = "Please sign in again before deleting your account.")
                return@launch
            }
            backendGateway.deleteOwnAccount(idToken, currentPassword, reauthConfirmed = true).fold(
                onSuccess = {
                    performLocalSignOutCleanup(getApplication())
                    _uiFeedback.value = AuthUiFeedback(isBusy = false, infoMessage = "Account deleted.")
                },
                onFailure = { err ->
                    _uiFeedback.value = AuthUiFeedback(isBusy = false, errorMessage = mapAuthError(err))
                }
            )
        }
    }

    fun signOut(context: Context) {
        viewModelScope.launch {
            withContext(NonCancellable) {
                runCatching {
                    CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
                }
                performLocalSignOutCleanup(context)
            }
        }
    }

    private suspend fun performLocalSignOutCleanup(context: Context) {
        subscriptionObserverJob?.cancel()
        subscriptionObserverJob = null
        accountRepo.signOut()
        PremiumEntitlementManager.clearSessionCacheOnSignOut(context.applicationContext)
        _userProfile.value = null
        _cloudSubscription.value = null
        _sessionState.value = FirebaseAccountSessionState.Unauthenticated
    }

    suspend fun verifyAndActivateSubscription(planId: String): Result<CloudSubscriptionRecord> {
        val current = _sessionState.value as? FirebaseAccountSessionState.Authenticated
            ?: return Result.failure(SecurityException("Sign in required before subscribing to Premium."))
        val token = accountRepo.getFreshIdToken(forceRefresh = true)
            ?: return Result.failure(SecurityException("Unable to verify your session token. Please sign in again."))
        val purchaseToken = "gp_${current.uid.take(8)}_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val res = backendGateway.verifyPurchase(token, planId, purchaseToken)
        res.onSuccess { sub ->
            _cloudSubscription.value = sub
            PremiumEntitlementManager.applyServerSubscription(getApplication(), sub, current.uid)
        }
        return res
    }

    suspend fun restoreServerSubscription(): Result<CloudSubscriptionRecord> {
        val current = _sessionState.value as? FirebaseAccountSessionState.Authenticated
            ?: return Result.failure(SecurityException("Sign in required before restoring purchases."))
        val token = accountRepo.getFreshIdToken(forceRefresh = true)
            ?: return Result.failure(SecurityException("Unable to verify your session token. Please sign in again."))
        val res = backendGateway.restorePurchases(token)
        res.onSuccess { sub ->
            _cloudSubscription.value = sub
            PremiumEntitlementManager.applyServerSubscription(getApplication(), sub, current.uid)
        }
        return res
    }

    suspend fun cancelServerSubscription(): Result<CloudSubscriptionRecord> {
        val current = _sessionState.value as? FirebaseAccountSessionState.Authenticated
            ?: return Result.failure(SecurityException("Sign in required."))
        val token = accountRepo.getFreshIdToken(forceRefresh = true)
            ?: return Result.failure(SecurityException("Unable to verify your session token."))
        val res = backendGateway.cancelSubscription(token)
        res.onSuccess { sub ->
            _cloudSubscription.value = sub
            PremiumEntitlementManager.applyServerSubscription(getApplication(), sub, current.uid)
        }
        return res
    }

    companion object {
        private val EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

        fun isValidEmail(email: String): Boolean = EMAIL_REGEX.matches(email.trim())

        fun isStrongPassword(password: String): Boolean {
            return password.length >= 8 &&
                password.any { it.isLetter() } &&
                password.any { it.isDigit() }
        }

        fun mapAuthError(err: Throwable): String = when (err) {
            is BackendNotConfiguredException -> err.message ?: "Authentication backend URL is not configured."
            is BackendApiException -> err.message
            else -> err.localizedMessage ?: "Authentication request failed."
        }
    }
}
