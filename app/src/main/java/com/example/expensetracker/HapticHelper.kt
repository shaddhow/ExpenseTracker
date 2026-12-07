package com.example.expensetracker

import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Centralized haptic feedback helper respecting the user's Profile -> Haptic feedback setting.
 */
object HapticHelper {

    fun tap(view: View?) {
        if (view == null) return
        if (!UserManager.isHapticEnabled(view.context)) return
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    fun confirm(view: View?) {
        if (view == null) return
        if (!UserManager.isHapticEnabled(view.context)) return
        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
    }
}
