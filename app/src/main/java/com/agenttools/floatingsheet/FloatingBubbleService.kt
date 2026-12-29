package com.agenttools.floatingsheet

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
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

    private var editingId: Long? = null
    private var clearArmed = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val resetClearRunnable = Runnable {
        clearArmed = false
        panelView?.findViewById<Button>(R.id.btnClear)?.text = "Clear"
    }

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
            .setContentText("Username | Password | 2FA | Cookies sheet ready")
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
        val nextSerialView = view.findViewById<TextView>(R.id.tvNextSerial)
        val containerRows = view.findViewById<LinearLayout>(R.id.containerRows)

        val etUsername = view.findViewById<EditText>(R.id.etUsername)
        val etPassword = view.findViewById<EditText>(R.id.etPassword)
        val et2FA = view.findViewById<EditText>(R.id.et2FA)
        val etCookies = view.findViewById<EditText>(R.id.etCookies)

        val btnSaveOrUpdate = view.findViewById<Button>(R.id.btnSaveOrUpdate)
        val btnCancelEdit = view.findViewById<Button>(R.id.btnCancelEdit)
        val btnExport = view.findViewById<Button>(R.id.btnExport)
        val btnClear = view.findViewById<Button>(R.id.btnClear)
        val btnClose = view.findViewById<Button>(R.id.btnClose)

        val prefs = getSharedPreferences("agent_tools_draft", Context.MODE_PRIVATE)
        var suppressingDraftSave = true
        etUsername.setText(prefs.getString("draft_u", "") ?: "")
        etPassword.setText(prefs.getString("draft_p", "") ?: "")
        et2FA.setText(prefs.getString("draft_2fa", "") ?: "")
        etCookies.setText(prefs.getString("draft_c", "") ?: "")
        suppressingDraftSave = false

        fun saveDraft() {
            if (suppressingDraftSave || editingId != null) return
            prefs.edit()
                .putString("draft_u", etUsername.text.toString())
                .putString("draft_p", etPassword.text.toString())
                .putString("draft_2fa", et2FA.text.toString())
                .putString("draft_c", etCookies.text.toString())
                .apply()
        }

        fun clearDraft() {
            prefs.edit().clear().apply()
        }

        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                saveDraft()
            }
        }
        listOf(etUsername, etPassword, et2FA, etCookies).forEach { it.addTextChangedListener(watcher) }

        fun refreshGrid() {
            val rows = dbHelper.getAllEntries()
            titleView.text = "Agent Tools Sheet (${rows.size})"
            nextSerialView.text = if (editingId != null) "ED" else "${rows.size + 1}"
            containerRows.removeAllViews()

            rows.forEachIndexed { index, entry ->
                val rowLayout = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setBackgroundColor(
                        if (editingId == entry.id) Color.parseColor("#2A3B1E")
                        else if (index % 2 == 0) Color.parseColor("#131923")
                        else Color.parseColor("#18202C")
                    )
                }

                val serialTv = TextView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(42), dp(36))
                    gravity = Gravity.CENTER
                    text = "${index + 1}"
                    setTextColor(Color.parseColor("#93C5FD"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                }
                rowLayout.addView(serialTv)

                val cells = listOf(
                    "Username" to entry.username to 115,
                    "Password" to entry.password to 115,
                    "2FA" to entry.twoFa to 110,
                    "Cookies" to entry.cookies to 160
                )

                cells.forEach { (pair, widthDp) ->
                    val (label, value) = pair
                    val cellTv = TextView(this).apply {
                        layoutParams = LinearLayout.LayoutParams(dp(widthDp), dp(36)).apply {
                            marginStart = dp(2)
                        }
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(6), 0, dp(6), 0)
                        text = value
                        setTextColor(Color.WHITE)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        maxLines = 1
                        setOnClickListener {
                            copyToClipboard(label, value)
                        }
                    }
                    rowLayout.addView(cellTv)
                }

                val editBtn = Button(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(64), dp(36)).apply {
                        marginStart = dp(2)
                    }
                    text = "Edit"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    setOnClickListener {
                        editingId = entry.id
                        suppressingDraftSave = true
                        etUsername.setText(entry.username)
                        etPassword.setText(entry.password)
                        et2FA.setText(entry.twoFa)
                        etCookies.setText(entry.cookies)
                        suppressingDraftSave = false
                        btnSaveOrUpdate.text = "Update"
                        btnCancelEdit.visibility = View.VISIBLE
                        refreshGrid()
                    }
                }
                rowLayout.addView(editBtn)

                containerRows.addView(rowLayout)
            }
        }

        fun exitEditMode() {
            editingId = null
            btnSaveOrUpdate.text = "Save"
            btnCancelEdit.visibility = View.GONE
            suppressingDraftSave = true
            etUsername.text.clear()
            etPassword.text.clear()
            et2FA.text.clear()
            etCookies.text.clear()
            suppressingDraftSave = false
            refreshGrid()
        }

        fun instantExport(showToast: Boolean) {
            val savedPath = saveCsvToDownloads("AgentTools_sheet.csv", dbHelper.buildCsvContent())
            if (showToast) {
                if (savedPath != null) {
                    Toast.makeText(this, "Exported: $savedPath", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, "Export ব্যর্থ হয়েছে", Toast.LENGTH_SHORT).show()
                }
            }
        }

        refreshGrid()

        btnSaveOrUpdate.setOnClickListener {
            val u = etUsername.text.toString().trim()
            val p = etPassword.text.toString().trim()
            val t = et2FA.text.toString().trim()
            val c = etCookies.text.toString().trim()

            if (u.isEmpty() && p.isEmpty() && t.isEmpty() && c.isEmpty()) {
                Toast.makeText(this, "অন্তত একটা ঘর পূরণ করো", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val currentEditId = editingId
            if (currentEditId != null) {
                dbHelper.updateEntry(currentEditId, u, p, t, c)
                exitEditMode()
                instantExport(showToast = false)
                Toast.makeText(this, "Updated & CSV synced", Toast.LENGTH_SHORT).show()
            } else {
                dbHelper.insertEntry(u, p, t, c)
                clearDraft()
                suppressingDraftSave = true
                etUsername.text.clear()
                etPassword.text.clear()
                et2FA.text.clear()
                etCookies.text.clear()
                suppressingDraftSave = false
                etUsername.requestFocus()
                refreshGrid()
                instantExport(showToast = false)
                val count = dbHelper.getAllEntries().size
                Toast.makeText(this, "Saved #$count & CSV synced", Toast.LENGTH_SHORT).show()
            }
        }

        btnCancelEdit.setOnClickListener {
            exitEditMode()
        }

        btnExport.setOnClickListener {
            instantExport(showToast = true)
        }

        btnClear.setOnClickListener {
            if (!clearArmed) {
                clearArmed = true
                btnClear.text = "Confirm?"
                Toast.makeText(this, "সব মুছতে ৪ সেকেন্ডের মধ্যে আবার Clear চাপো", Toast.LENGTH_SHORT).show()
                mainHandler.removeCallbacks(resetClearRunnable)
                mainHandler.postDelayed(resetClearRunnable, 4000)
            } else {
                mainHandler.removeCallbacks(resetClearRunnable)
                clearArmed = false
                btnClear.text = "Clear"
                dbHelper.clearAll()
                clearDraft()
                exitEditMode()
                instantExport(showToast = false)
                Toast.makeText(this, "সব ডেটা ক্লিয়ার করা হয়েছে", Toast.LENGTH_SHORT).show()
            }
        }

        btnClose.setOnClickListener {
            saveDraft()
            removePanel()
        }

        panelView = view
        windowManager.addView(view, params)
    }

    private fun copyToClipboard(label: String, value: String) {
        if (value.isEmpty()) {
            Toast.makeText(this, "$label খালি", Toast.LENGTH_SHORT).show()
            return
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(this, "$label কপি হয়েছে", Toast.LENGTH_SHORT).show()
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
        mainHandler.removeCallbacks(resetClearRunnable)
        clearArmed = false
        editingId = null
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
