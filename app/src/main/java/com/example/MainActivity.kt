package com.example

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.compose.rememberNavController
import com.example.services.DiagnosticLogManager
import com.example.services.LocalLlmConfig
import com.example.ui.AppNavigation
import com.example.ui.theme.MyApplicationTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val HARNESS_INJECTED_TOKEN_KEY = "com.google.firebase.appcheck.debug.HARNESS_INJECTED_TOKEN"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val prefs = context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)

        if (!debugToken.isNullOrEmpty()) {
            prefs.edit()
                .putString(DEBUG_SECRET_KEY, debugToken)
                .putString(HARNESS_INJECTED_TOKEN_KEY, debugToken)
                .commit()
            Log.d(TAG, "App Check debug secret configured successfully.")
        } else {
            Log.w(TAG, "No debug token found in Intent extra.")
        }

        val effectiveHarnessToken = if (!debugToken.isNullOrEmpty()) {
            debugToken
        } else {
            prefs.getString(HARNESS_INJECTED_TOKEN_KEY, null)
        }

        if (BuildConfig.DEBUG && !effectiveHarnessToken.isNullOrEmpty()) {
            prefs.edit()
                .putString(DEBUG_SECRET_KEY, effectiveHarnessToken)
                .commit()
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed with harness debug token.")
        } else {
            val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
            val siteKey = if (resId != 0) context.getString(resId) else ""
            if (siteKey.isNotBlank()) {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                )
                Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
            } else if (BuildConfig.DEBUG) {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                Log.d(TAG, "DebugAppCheckProviderFactory installed.")
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found or blank in package.")
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        DiagnosticLogManager.markSessionStart()
        DiagnosticLogManager.installCrashHandler(this)
        enableEdgeToEdge()

        val prefs = getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE)
        val isOnboardingComplete = prefs.getBoolean("onboarding_complete", false)
        val isLangInit = prefs.getBoolean("lang_initialized", false)
        
        if (!isLangInit) {
            // Only apply default Light mode and English if the user hasn't completed onboarding yet (fresh install).
            // Users who already configured the app keep their existing theme and language untouched.
            val isFreshInstall = !isOnboardingComplete &&
                androidx.appcompat.app.AppCompatDelegate.getApplicationLocales().isEmpty &&
                !LocalLlmConfig.hasThemeModeConfigured(this)

            prefs.edit().putBoolean("lang_initialized", true).apply()

            if (isFreshInstall) {
                LocalLlmConfig.setThemeMode(this, 1) // 1 = Light Mode
                androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(
                    androidx.core.os.LocaleListCompat.forLanguageTags("en")
                )
            }
        }

        setContent {
            val navController = rememberNavController()
            var themeMode by rememberSaveable { mutableIntStateOf(LocalLlmConfig.getThemeMode(this)) }
            val onThemeChanged = remember {
                { newMode: Int ->
                    themeMode = newMode
                    LocalLlmConfig.setThemeMode(this@MainActivity, newMode)
                }
            }

            MyApplicationTheme(
                themeMode = themeMode,
                onThemeChanged = onThemeChanged
            ) {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    Box(modifier = Modifier.padding(innerPadding)) {
                        AppNavigation(navController = navController)
                    }
                }
            }
        }
    }
}
