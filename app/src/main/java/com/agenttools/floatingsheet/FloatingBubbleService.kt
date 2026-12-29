package com.agenttools.floatingsheet

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.Toast
import java.io.File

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
            .setContentText("Floating panel ready")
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
                    if (kotlin.math.abs(dx) > 10 || kotlin.math.abs(dy) > 10) {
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

        val fields = listOf(
            view.findViewById<EditText>(R.id.etField1),
            view.findViewById<EditText>(R.id.etField2),
            view.findViewById<EditText>(R.id.etField3),
            view.findViewById<EditText>(R.id.etField4),
            view.findViewById<EditText>(R.id.etField5),
            view.findViewById<EditText>(R.id.etField6),
            view.findViewById<EditText>(R.id.etField7)
        )

        view.findViewById<Button>(R.id.btnSave).setOnClickListener {
            val values = fields.map { it.text.toString().trim() }
            if (values.all { it.isEmpty() }) {
                Toast.makeText(this, "Enter at least one field", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            dbHelper.insertRow(values)
            fields.forEach { it.text.clear() }
            Toast.makeText(this, "Saved to SQLite", Toast.LENGTH_SHORT).show()
        }

        view.findViewById<Button>(R.id.btnExport).setOnClickListener {
            val dir = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: filesDir
            val outFile = File(dir, "agent_tools_export.csv")
            val rows = dbHelper.exportCsv(outFile)
            Toast.makeText(this, "Exported $rows rows to ${outFile.name}", Toast.LENGTH_LONG).show()
        }

        view.findViewById<Button>(R.id.btnClose).setOnClickListener {
            removePanel()
        }

        panelView = view
        windowManager.addView(view, params)
    }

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
