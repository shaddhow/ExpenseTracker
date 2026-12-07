package com.example.expensetracker

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Listens for incoming Bangladeshi MFS (bKash, Nagad, Rocket, Upay, CellFin, Tap)
 * and Bank/SMS notifications when enabled in Profile -> Preferences, and auto-logs
 * verified financial transactions with TrxID deduplication.
 */
class MfsNotificationListenerService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return
        if (!UserManager.isMfsAutoDetectEnabled(applicationContext)) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val combined = "$title\n$text".trim()
        if (combined.isBlank()) return

        val pkgLow = pkg.lowercase()
        val isKnownSource = KNOWN_PACKAGES.any { pkgLow.contains(it) } ||
            MfsTransactionParser.looksLikeFinancialAlert(combined)
        if (!isKnownSource) return

        MfsTransactionParser.parseAsync(combined, allowAiFallback = true) { parsed ->
            if (parsed == null || parsed.amount <= 0L) return@parseAsync

            val dedupKey = parsed.trxId ?: "${parsed.provider}_${parsed.amount}_${parsed.title}_${sbn.postTime / 60_000L}"
            if (UserManager.hasProcessedTrxId(applicationContext, dedupKey)) return@parseAsync
            UserManager.markProcessedTrxId(applicationContext, dedupKey)

            val totalAmount = if (!parsed.isIncome && parsed.fee > 0L) {
                parsed.amount + parsed.fee
            } else {
                parsed.amount
            }
            val finalTitle = if (!parsed.isIncome && parsed.fee > 0L) {
                "${parsed.title} (+৳${parsed.fee} fee)"
            } else {
                parsed.title
            }

            TransactionRepository.add(
                context = applicationContext,
                title = finalTitle,
                category = parsed.category,
                amount = totalAmount,
                isIncome = parsed.isIncome,
                timeMillis = System.currentTimeMillis()
            )
            NotificationHelper.notifyAutoLogged(applicationContext, finalTitle, totalAmount, parsed.isIncome)
            if (!parsed.isIncome) {
                NotificationHelper.checkAndNotifyBudget(applicationContext)
            }
        }
    }

    companion object {
        private val KNOWN_PACKAGES = setOf(
            "bkash", "nagad", "rocket", "upay", "cellfin", "tap",
            "dbbl", "brac", "city", "ebl", "islami", "ucb", "mtb",
            "messaging", "mms", "messages"
        )

        fun isPermissionGranted(context: Context): Boolean {
            val cn = ComponentName(context, MfsNotificationListenerService::class.java)
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            return flat?.contains(cn.flattenToString()) == true
        }
    }
}
