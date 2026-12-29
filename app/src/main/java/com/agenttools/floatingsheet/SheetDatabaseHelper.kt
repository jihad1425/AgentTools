package com.agenttools.floatingsheet

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File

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

    fun exportCsv(outputFile: File): Int {
        val db = readableDatabase
        val cursor = db.rawQuery(
            "SELECT id, f1, f2, f3, f4, f5, f6, f7 FROM entries ORDER BY id ASC",
            null
        )
        var count = 0
        outputFile.bufferedWriter().use { writer ->
            writer.write("id,field1,field2,field3,field4,field5,field6,field7\n")
            cursor.use { c ->
                while (c.moveToNext()) {
                    val row = (0 until c.columnCount).joinToString(",") { idx ->
                        escapeCsv(c.getString(idx) ?: "")
                    }
                    writer.write("$row\n")
                    count++
                }
            }
        }
        return count
    }

    private fun escapeCsv(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}
