package com.example.expensetracker

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Local SQLite database for storing transactions offline on the device.
 */
class ExpenseDatabase(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_TX (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_TITLE TEXT NOT NULL,
                $COL_CATEGORY TEXT NOT NULL,
                $COL_AMOUNT INTEGER NOT NULL,
                $COL_IS_INCOME INTEGER NOT NULL,
                $COL_TIME INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE_TX")
        onCreate(db)
    }

    fun insert(
        title: String,
        category: Category,
        amount: Long,
        isIncome: Boolean,
        timeMillis: Long
    ): Long {
        val values = ContentValues().apply {
            put(COL_TITLE, title)
            put(COL_CATEGORY, category.name)
            put(COL_AMOUNT, amount)
            put(COL_IS_INCOME, if (isIncome) 1 else 0)
            put(COL_TIME, timeMillis)
        }
        return writableDatabase.insert(TABLE_TX, null, values)
    }

    fun update(
        id: Long,
        title: String,
        category: Category,
        amount: Long,
        isIncome: Boolean,
        timeMillis: Long
    ): Boolean {
        val values = ContentValues().apply {
            put(COL_TITLE, title)
            put(COL_CATEGORY, category.name)
            put(COL_AMOUNT, amount)
            put(COL_IS_INCOME, if (isIncome) 1 else 0)
            put(COL_TIME, timeMillis)
        }
        return writableDatabase.update(TABLE_TX, values, "$COL_ID = ?", arrayOf(id.toString())) > 0
    }

    fun getAll(): List<Transaction> {
        val list = ArrayList<Transaction>()
        val cursor = readableDatabase.query(
            TABLE_TX,
            null,
            null,
            null,
            null,
            null,
            "$COL_TIME DESC, $COL_ID DESC"
        )
        cursor.use { c ->
            val iId = c.getColumnIndexOrThrow(COL_ID)
            val iTitle = c.getColumnIndexOrThrow(COL_TITLE)
            val iCat = c.getColumnIndexOrThrow(COL_CATEGORY)
            val iAmt = c.getColumnIndexOrThrow(COL_AMOUNT)
            val iInc = c.getColumnIndexOrThrow(COL_IS_INCOME)
            val iTime = c.getColumnIndexOrThrow(COL_TIME)

            while (c.moveToNext()) {
                val catName = c.getString(iCat)
                val category = runCatching { Category.valueOf(catName) }.getOrDefault(Category.OTHER)
                list.add(
                    Transaction(
                        id = c.getLong(iId),
                        title = c.getString(iTitle),
                        category = category,
                        amount = c.getLong(iAmt),
                        isIncome = c.getInt(iInc) == 1,
                        timeMillis = c.getLong(iTime)
                    )
                )
            }
        }
        return list
    }

    fun deleteById(id: Long): Boolean {
        return writableDatabase.delete(TABLE_TX, "$COL_ID = ?", arrayOf(id.toString())) > 0
    }

    fun deleteAll() {
        writableDatabase.delete(TABLE_TX, null, null)
    }

    private companion object {
        const val DB_NAME = "expense_tracker.db"
        const val DB_VERSION = 1
        const val TABLE_TX = "transactions"
        const val COL_ID = "id"
        const val COL_TITLE = "title"
        const val COL_CATEGORY = "category"
        const val COL_AMOUNT = "amount"
        const val COL_IS_INCOME = "is_income"
        const val COL_TIME = "time_millis"
    }
}
