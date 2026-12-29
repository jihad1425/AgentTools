package com.agenttools.floatingsheet

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ContentValues
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.provider.MediaStore
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

class FloatingBubbleService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var dbHelper: SheetDatabaseHelper
    private var bubbleView: View? = null
    private var panelView: View? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        dbHelper = SheetDatabaseHelper(this)
        startForegroundNotification()
        showBubble()
    }

    private fun startForegroundNotification() {
        val channelId = "agent_tools_overlay"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Agent Tools Overlay",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }

        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
            .setContentTitle("Agent Tools")
            .setContentText("Mini sheet bubble ready")
            .setSmallIcon(android.R.drawable.ic_menu_add)
            .build()

        startForeground(1, notification)
    }

    private fun showBubble() {
        if (bubbleView != null) return

        val inflater = LayoutInflater.from(this)
        val view = inflater.inflate(R.layout.layout_floating_bubble, null)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 300
        }

        val btnBubble = view.findViewById<ImageButton>(R.id.btnBubble)
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        btnBubble.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        moved = true
                        params.x = initialX + dx
                        params.y = initialY + dy
                        windowManager.updateViewLayout(view, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        togglePanel()
                    }
                    true
                }
                else -> false
            }
        }

        bubbleView = view
        windowManager.addView(view, params)
    }

    private fun togglePanel() {
        if (panelView != null) {
            removePanel()
            return
        }

        val inflater = LayoutInflater.from(this)
        val view = inflater.inflate(R.layout.layout_floating_panel, null)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        val titleView = view.findViewById<TextView>(R.id.tvSheetTitle)
        val containerRows = view.findViewById<LinearLayout>(R.id.containerRows)

        val fields = listOf(
            view.findViewById<EditText>(R.id.etField1),
            view.findViewById<EditText>(R.id.etField2),
            view.findViewById<EditText>(R.id.etField3),
            view.findViewById<EditText>(R.id.etField4),
            view.findViewById<EditText>(R.id.etField5),
            view.findViewById<EditText>(R.id.etField6),
            view.findViewById<EditText>(R.id.etField7)
        )

        fun refreshGrid() {
            val rows = dbHelper.getAllRows()
            titleView.text = "Agent Tools Mini Sheet (${rows.size} rows)"
            containerRows.removeAllViews()

            rows.forEachIndexed { index, row ->
                val rowLayout = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setBackgroundColor(
                        if (index % 2 == 0) Color.parseColor("#161B22")
                        else Color.parseColor("#1C2330")
                    )
                }

                val numView = TextView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(44), dp(34))
                    gravity = Gravity.CENTER
                    text = "${index + 1}"
                    setTextColor(Color.parseColor("#93C5FD"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                }
                rowLayout.addView(numView)

                row.fields.forEach { cell ->
                    val cellView = TextView(this).apply {
                        layoutParams = LinearLayout.LayoutParams(dp(90), dp(34)).apply {
                            marginStart = dp(2)
                        }
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(6), 0, dp(6), 0)
                        text = cell
                        setTextColor(Color.WHITE)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        maxLines = 1
                    }
                    rowLayout.addView(cellView)
                }

                containerRows.addView(rowLayout)
            }
        }

        refreshGrid()

        view.findViewById<Button>(R.id.btnSave).setOnClickListener {
            val values = fields.map { it.text.toString().trim() }
            if (values.all { it.isEmpty() }) {
                Toast.makeText(this, "অন্তত একটা ঘরে ডেটা দাও", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            dbHelper.insertRow(values)
            fields.forEach { it.text.clear() }
            fields.first().requestFocus()
            refreshGrid()
            val total = dbHelper.getAllRows().size
            Toast.makeText(this, "Row #$total সেভ হয়েছে", Toast.LENGTH_SHORT).show()
        }

        view.findViewById<Button>(R.id.btnExport).setOnClickListener {
            val csvContent = dbHelper.buildCsvContent()
            val fileName = "AgentTools_sheet.csv"
            val savedPath = saveCsvToDownloads(fileName, csvContent)
            if (savedPath != null) {
                Toast.makeText(this, "Exported: $savedPath", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, "Export ব্যর্থ হয়েছে", Toast.LENGTH_SHORT).show()
            }
        }

        view.findViewById<Button>(R.id.btnClear).setOnClickListener {
            dbHelper.clearAll()
            refreshGrid()
            Toast.makeText(this, "সব রো মুছে ফেলা হয়েছে", Toast.LENGTH_SHORT).show()
        }

        view.findViewById<Button>(R.id.btnClose).setOnClickListener {
            removePanel()
        }

        panelView = view
        windowManager.addView(view, params)
    }

    private fun saveCsvToDownloads(fileName: String, content: String): String? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "text/csv")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val resolver = contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
                "Downloads/$fileName"
            } else {
                @Suppress("DEPRECATION")
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, fileName)
                FileOutputStream(file).use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
                file.absolutePath
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun removePanel() {
        panelView?.let {
            windowManager.removeView(it)
            panelView = null
        }
    }

    private fun overlayWindowType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    override fun onDestroy() {
        removePanel()
        bubbleView?.let {
            windowManager.removeView(it)
            bubbleView = null
        }
        super.onDestroy()
    }
}
