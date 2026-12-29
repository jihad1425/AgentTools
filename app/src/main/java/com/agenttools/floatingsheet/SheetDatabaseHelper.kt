package com.agenttools.floatingsheet

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class SheetRow(
    val id: Long,
    val fields: List<String>
)

class SheetDatabaseHelper(context: Context) :
    SQLiteOpenHelper(context, "agent_tools.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE entries (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                f1 TEXT,
                f2 TEXT,
                f3 TEXT,
                f4 TEXT,
                f5 TEXT,
                f6 TEXT,
                f7 TEXT
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS entries")
        onCreate(db)
    }

    fun insertRow(fields: List<String>): Long {
        val values = ContentValues().apply {
            for (i in 0 until 7) {
                put("f${i + 1}", fields.getOrElse(i) { "" })
            }
        }
        return writableDatabase.insert("entries", null, values)
    }

    fun getAllRows(): List<SheetRow> {
        val list = mutableListOf<SheetRow>()
        val cursor = readableDatabase.rawQuery(
            "SELECT id, f1, f2, f3, f4, f5, f6, f7 FROM entries ORDER BY id ASC",
            null
        )
        cursor.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val fields = (1..7).map { idx -> c.getString(idx) ?: "" }
                list.add(SheetRow(id, fields))
            }
        }
        return list
    }

    fun clearAll() {
        writableDatabase.delete("entries", null, null)
    }

    fun buildCsvContent(): String {
        val sb = StringBuilder()
        sb.append("Row,F1,F2,F3,F4,F5,F6,F7\n")
        val rows = getAllRows()
        rows.forEachIndexed { index, row ->
            val escaped = row.fields.joinToString(",") { escapeCsv(it) }
            sb.append("${index + 1},$escaped\n")
        }
        return sb.toString()
    }

    private fun escapeCsv(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}
