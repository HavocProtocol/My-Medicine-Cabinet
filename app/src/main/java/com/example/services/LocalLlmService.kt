package com.example.services

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

object LocalLlmConfig {
    private const val PREFS_NAME = "local_llm_prefs"
    private const val KEY_THEME_MODE = "theme_mode" // 0: System, 1: Light, 2: Dark
    private const val KEY_EXPIRY_WARNING_DAYS = "expiry_warning_days"

    const val DEFAULT_EXPIRY_WARNING_DAYS = 7

    private val _themeModeFlow = MutableStateFlow(0)
    val themeModeFlow: StateFlow<Int> = _themeModeFlow

    private val _expiryWarningDaysFlow = MutableStateFlow(DEFAULT_EXPIRY_WARNING_DAYS)
    val expiryWarningDaysFlow: StateFlow<Int> = _expiryWarningDaysFlow

    private val _premiumSubscribedFlow = MutableStateFlow(false)
    val premiumSubscribedFlow: StateFlow<Boolean> = _premiumSubscribedFlow

    internal fun syncInternalPremiumFlag(isPremium: Boolean) {
        _premiumSubscribedFlow.value = isPremium
    }

    fun getThemeMode(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val mode = prefs.getInt(KEY_THEME_MODE, 0)
        _themeModeFlow.value = mode
        return mode
    }

    fun hasThemeModeConfigured(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.contains(KEY_THEME_MODE)
    }

    fun setThemeMode(context: Context, mode: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_THEME_MODE, mode)
            .apply()
        _themeModeFlow.value = mode
    }

    fun getExpiryWarningDays(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val days = prefs.getInt(KEY_EXPIRY_WARNING_DAYS, DEFAULT_EXPIRY_WARNING_DAYS).coerceIn(1, 365)
        _expiryWarningDaysFlow.value = days
        return days
    }

    fun setExpiryWarningDays(context: Context, days: Int) {
        val validDays = days.coerceIn(1, 365)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_EXPIRY_WARNING_DAYS, validDays)
            .apply()
        _expiryWarningDaysFlow.value = validDays
    }

    fun isPremiumSubscribed(context: Context): Boolean {
        return PremiumEntitlementManager.isPremiumActive(context)
    }

    fun setPremiumSubscribed(context: Context, isPremium: Boolean) {
        if (isPremium) {
            PremiumEntitlementManager.subscribeToPlan(context, PremiumEntitlementManager.PLAN_ANNUAL_ID)
        } else {
            PremiumEntitlementManager.resetToFree(context)
        }
    }
}
