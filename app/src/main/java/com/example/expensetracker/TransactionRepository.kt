package com.example.expensetracker

import android.content.Context

/**
 * Single entry point for reading and writing transactions in the local SQLite database,
 * automatically syncing changes to Cloud Firestore when signed in.
 */
object TransactionRepository {

    @Volatile
    private var db: ExpenseDatabase? = null

    private fun database(context: Context): ExpenseDatabase {
        return db ?: synchronized(this) {
            db ?: ExpenseDatabase(context.applicationContext).also { db = it }
        }
    }

    fun getAll(context: Context): List<Transaction> = database(context).getAll()

    fun getById(context: Context, id: Long): Transaction? =
        getAll(context).firstOrNull { it.id == id }

    fun add(
        context: Context,
        title: String,
        category: Category,
        amount: Long,
        isIncome: Boolean,
        timeMillis: Long,
        syncToCloud: Boolean = true
    ): Long {
        val id = database(context).insert(title, category, amount, isIncome, timeMillis)
        if (syncToCloud && id > 0) {
            CloudSyncManager.uploadTransaction(
                Transaction(id, title, category, amount, isIncome, timeMillis)
            )
        }
        return id
    }

    fun update(
        context: Context,
        id: Long,
        title: String,
        category: Category,
        amount: Long,
        isIncome: Boolean,
        timeMillis: Long,
        syncToCloud: Boolean = true
    ): Boolean {
        val updated = database(context).update(id, title, category, amount, isIncome, timeMillis)
        if (updated && syncToCloud) {
            CloudSyncManager.uploadTransaction(
                Transaction(id, title, category, amount, isIncome, timeMillis)
            )
        }
        return updated
    }

    fun delete(context: Context, id: Long): Boolean {
        val deleted = database(context).deleteById(id)
        if (deleted) {
            CloudSyncManager.deleteTransaction(id)
        }
        return deleted
    }

    fun clearAll(context: Context) {
        database(context).deleteAll()
    }
}
