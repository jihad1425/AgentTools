package com.agenttools.floatingsheet

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class SheetEntry(
    val id: Long,
    val username: String,
    val password: String,
    val twoFa: String,
    val cookies: String,
    val hotmail: String
)

class SheetDatabaseHelper(context: Context) :
    SQLiteOpenHelper(context, "agent_tools.db", null, 3) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE entries (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                username TEXT DEFAULT '',
                password TEXT DEFAULT '',
                two_fa TEXT DEFAULT '',
                cookies TEXT DEFAULT '',
                hotmail TEXT DEFAULT ''
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS entries")
        onCreate(db)
    }

    fun insertEntry(
        username: String,
        password: String,
        twoFa: String,
        cookies: String,
        hotmail: String
    ): Long {
        val values = ContentValues().apply {
            put("username", username)
            put("password", password)
            put("two_fa", twoFa)
            put("cookies", cookies)
            put("hotmail", hotmail)
        }
        return writableDatabase.insert("entries", null, values)
    }

    fun updateEntry(
        id: Long,
        username: String,
        password: String,
        twoFa: String,
        cookies: String,
        hotmail: String
    ): Int {
        val values = ContentValues().apply {
            put("username", username)
            put("password", password)
            put("two_fa", twoFa)
            put("cookies", cookies)
            put("hotmail", hotmail)
        }
        return writableDatabase.update("entries", values, "id = ?", arrayOf(id.toString()))
    }

    fun getAllEntries(): List<SheetEntry> {
        val list = mutableListOf<SheetEntry>()
        val cursor = readableDatabase.rawQuery(
            "SELECT id, username, password, two_fa, cookies, hotmail FROM entries ORDER BY id ASC",
            null
        )
        cursor.use { c ->
            while (c.moveToNext()) {
                list.add(
                    SheetEntry(
                        id = c.getLong(0),
                        username = c.getString(1) ?: "",
                        password = c.getString(2) ?: "",
                        twoFa = c.getString(3) ?: "",
                        cookies = c.getString(4) ?: "",
                        hotmail = c.getString(5) ?: ""
                    )
                )
            }
        }
        return list
    }

    fun clearAll() {
        writableDatabase.delete("entries", null, null)
    }

    fun buildCsvContent(): String {
        val sb = StringBuilder()
        sb.append("Serial,Username,Password,2FA,Cookies,Hotmail\n")
        val rows = getAllEntries()
        rows.forEachIndexed { index, row ->
            sb.append(
                "${index + 1}," +
                    "${escapeCsv(row.username)}," +
                    "${escapeCsv(row.password)}," +
                    "${escapeCsv(row.twoFa)}," +
                    "${escapeCsv(row.cookies)}," +
                    "${escapeCsv(row.hotmail)}\n"
            )
        }
        return sb.toString()
    }

    private fun escapeCsv(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}
