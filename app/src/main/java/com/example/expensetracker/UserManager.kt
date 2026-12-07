package com.example.expensetracker

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate

/**
 * UserManager manages saving and retrieving user profile data and theme settings
 * using Android's local SharedPreferences.
 */
object UserManager {

    private const val PREF_NAME = "expense_tracker_user_prefs"
    private const val KEY_IS_FIRST_TIME = "is_first_time"
    private const val KEY_USER_NAME = "user_name"
    private const val KEY_PROFILE_IMAGE_URI = "profile_image_uri"
    private const val KEY_IS_DARK_MODE = "is_dark_mode"
    private const val KEY_MONTHLY_BUDGET = "monthly_budget"
    private const val KEY_DAILY_REMINDER = "daily_reminder_enabled"
    private const val KEY_HAPTIC_ENABLED = "haptic_enabled"
    private const val KEY_MFS_AUTO_DETECT = "mfs_auto_detect_enabled"
    private const val KEY_PROCESSED_TRX_IDS = "processed_trx_ids"
    private const val KEY_BUDGET_ALERT_MONTH = "budget_alert_month"
    private const val DEFAULT_MONTHLY_BUDGET = 30_000L

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    }

    /**
     * Checks if Dark Mode is enabled. Defaults to true (matches the HTML dark theme!).
     */
    fun isDarkMode(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_IS_DARK_MODE, true)
    }

    /**
     * Saves dark mode preference and updates AppCompatDelegate.
     */
    fun setDarkMode(context: Context, isDark: Boolean) {
        getPrefs(context).edit().putBoolean(KEY_IS_DARK_MODE, isDark).apply()
        applyTheme(context)
    }

    /**
     * Applies the current theme mode to the app runtime.
     */
    fun applyTheme(context: Context) {
        val mode = if (isDarkMode(context)) {
            AppCompatDelegate.MODE_NIGHT_YES
        } else {
            AppCompatDelegate.MODE_NIGHT_NO
        }
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    /**
     * Checks if this is the user's first time opening the app.
     */
    fun isFirstTime(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_IS_FIRST_TIME, true)
    }

    /**
     * Marks first-time onboarding as completed.
     */
    fun setFirstTimeCompleted(context: Context) {
        getPrefs(context).edit().putBoolean(KEY_IS_FIRST_TIME, false).apply()
    }

    /**
     * Requires onboarding/welcome screen again (used after log out).
     */
    fun setFirstTimeRequired(context: Context) {
        getPrefs(context).edit().putBoolean(KEY_IS_FIRST_TIME, true).apply()
    }

    /**
     * Retrieves the saved user's name. Defaults to empty string if not set.
     */
    fun getUserName(context: Context): String {
        return getPrefs(context).getString(KEY_USER_NAME, "") ?: ""
    }

    /**
     * Saves or updates the user's name.
     */
    fun saveUserName(context: Context, name: String) {
        getPrefs(context).edit().putString(KEY_USER_NAME, name.trim()).apply()
    }

    /**
     * Retrieves the saved profile image URI (if any).
     */
    fun getProfileImageUri(context: Context): String? {
        return getPrefs(context).getString(KEY_PROFILE_IMAGE_URI, null)
    }

    /**
     * Saves or removes (if null) the profile image URI.
     */
    fun saveProfileImageUri(context: Context, uriString: String?) {
        if (uriString == null) {
            getPrefs(context).edit().remove(KEY_PROFILE_IMAGE_URI).apply()
        } else {
            getPrefs(context).edit().putString(KEY_PROFILE_IMAGE_URI, uriString).apply()
        }
    }

    fun getMonthlyBudget(context: Context): Long {
        return getPrefs(context).getLong(KEY_MONTHLY_BUDGET, DEFAULT_MONTHLY_BUDGET)
    }

    fun saveMonthlyBudget(context: Context, budget: Long) {
        getPrefs(context).edit().putLong(KEY_MONTHLY_BUDGET, budget).apply()
    }

    fun isDailyReminderEnabled(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_DAILY_REMINDER, true)
    }

    fun setDailyReminderEnabled(context: Context, enabled: Boolean) {
        getPrefs(context).edit().putBoolean(KEY_DAILY_REMINDER, enabled).apply()
    }

    fun isHapticEnabled(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_HAPTIC_ENABLED, true)
    }

    fun setHapticEnabled(context: Context, enabled: Boolean) {
        getPrefs(context).edit().putBoolean(KEY_HAPTIC_ENABLED, enabled).apply()
    }

    fun isMfsAutoDetectEnabled(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_MFS_AUTO_DETECT, false)
    }

    fun setMfsAutoDetectEnabled(context: Context, enabled: Boolean) {
        getPrefs(context).edit().putBoolean(KEY_MFS_AUTO_DETECT, enabled).apply()
    }

    fun hasProcessedTrxId(context: Context, trxKey: String): Boolean {
        val raw = getPrefs(context).getString(KEY_PROCESSED_TRX_IDS, "") ?: ""
        if (raw.isEmpty()) return false
        return raw.split("|").contains(trxKey)
    }

    fun markProcessedTrxId(context: Context, trxKey: String) {
        val raw = getPrefs(context).getString(KEY_PROCESSED_TRX_IDS, "") ?: ""
        val list = if (raw.isEmpty()) mutableListOf() else raw.split("|").toMutableList()
        if (!list.contains(trxKey)) {
            list.add(trxKey)
            val trimmed = if (list.size > 150) list.takeLast(150) else list
            getPrefs(context).edit().putString(KEY_PROCESSED_TRX_IDS, trimmed.joinToString("|")).apply()
        }
    }

    fun getLastBudgetAlertMonth(context: Context): String {
        return getPrefs(context).getString(KEY_BUDGET_ALERT_MONTH, "") ?: ""
    }

    fun setLastBudgetAlertMonth(context: Context, monthKey: String) {
        getPrefs(context).edit().putString(KEY_BUDGET_ALERT_MONTH, monthKey).apply()
    }

    /**
     * Clears all stored user preferences. Useful for testing or account reset.
     */
    fun clearUserData(context: Context) {
        getPrefs(context).edit().clear().apply()
    }

    /**
     * Resets user data by clearing all stored user preferences.
     */
    fun resetUserData(context: Context) {
        clearUserData(context)
    }
}
