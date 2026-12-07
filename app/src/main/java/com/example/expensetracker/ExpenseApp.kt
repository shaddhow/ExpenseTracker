package com.example.expensetracker

import android.app.Application

/**
 * Application class. Runs once when the app process starts.
 * We apply the saved Light/Dark theme here, so every screen starts with the correct theme.
 */
class ExpenseApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppCheckInstaller.install(this)
        UserManager.applyTheme(this)
        NotificationHelper.createChannels(this)
    }
}
