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
import android.net.Uri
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
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

class FloatingBubbleService : Service() {

    companion object {
        const val ACTION_SHOW_BUBBLE = "com.agenttools.floatingsheet.SHOW_BUBBLE"
        const val ACTION_HIDE_BUBBLE = "com.agenttools.floatingsheet.HIDE_BUBBLE"
        const val EXTRA_TARGET = "extra_target"
        const val EXTRA_SHOW_TWITTER = "twitter"
        const val EXTRA_SHOW_HOTMAIL = "hotmail"
    }

    private lateinit var windowManager: WindowManager
    private lateinit var dbHelper: SheetDatabaseHelper

    private var bubbleView: View? = null
    private var hotmailBubbleView: View? = null

    private var panelView: View? = null
    private var panelParams: WindowManager.LayoutParams? = null

    private var hotmailPanelView: View? = null
    private var hotmailPanelParams: WindowManager.LayoutParams? = null

    private var editingId: Long? = null
    private var clearArmed = false
    private var hotmailClearArmed = false
    private var expandedMode = false
    private var hotmailExpandedMode = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val resetClearRunnable = Runnable {
        clearArmed = false
        panelView?.findViewById<Button>(R.id.btnClear)?.text = "Clear"
    }
    private val resetHotmailClearRunnable = Runnable {
        hotmailClearArmed = false
        hotmailPanelView?.findViewById<Button>(R.id.btnClearHotmail)?.text = "Clear"
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        dbHelper = SheetDatabaseHelper(this)
        startForegroundNotification()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundNotification()
        val action = intent?.action
        val target = intent?.getStringExtra(EXTRA_TARGET)

        when (action) {
            ACTION_SHOW_BUBBLE -> {
                when (target) {
                    EXTRA_SHOW_TWITTER -> showBubble()
                    EXTRA_SHOW_HOTMAIL -> showHotmailBubble()
                }
            }
            ACTION_HIDE_BUBBLE -> {
                when (target) {
                    EXTRA_SHOW_TWITTER -> {
                        removePanel()
                        removeBubbleView()
                    }
                    EXTRA_SHOW_HOTMAIL -> {
                        removeHotmailPanel()
                        removeHotmailBubbleView()
                    }
                }
                if (bubbleView == null && hotmailBubbleView == null) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
            else -> {
                if (bubbleView == null && hotmailBubbleView == null) {
                    showBubble()
                }
            }
        }
        return START_STICKY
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
            .setContentText("Overlay bubbles ready")
            .setSmallIcon(android.R.drawable.ic_input_add)
            .build()

        startForeground(1, notification)
    }

    private fun showBubble() {
        if (bubbleView != null) return

        val view = LayoutInflater.from(this).inflate(R.layout.layout_floating_bubble, null)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 260
        }

        attachBubbleDragAndTap(view, params, view.findViewById(R.id.btnBubble)) {
            togglePanel()
        }

        bubbleView = view
        windowManager.addView(view, params)
    }

    private fun showHotmailBubble() {
        if (hotmailBubbleView != null) return

        val view = LayoutInflater.from(this).inflate(R.layout.layout_floating_hotmail_bubble, null)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 34
            y = 338
        }

        attachBubbleDragAndTap(view, params, view.findViewById(R.id.btnHotmailBubble)) {
            toggleHotmailPanel()
        }

        hotmailBubbleView = view
        windowManager.addView(view, params)
    }

    private fun attachBubbleDragAndTap(
        view: View,
        params: WindowManager.LayoutParams,
        button: ImageButton,
        onTap: () -> Unit
    ) {
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        button.setOnTouchListener { _, event ->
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
                    if (!moved) onTap()
                    true
                }
                else -> false
            }
        }
    }

    private fun togglePanel() {
        if (panelView != null) {
            removePanel()
            return
        }

        val view = LayoutInflater.from(this).inflate(R.layout.layout_floating_panel, null)
        val panelRoot = view.findViewById<LinearLayout>(R.id.panelRoot)

        val sizePrefs = getSharedPreferences("agent_tools_panel", Context.MODE_PRIVATE)
        val savedWidth = sizePrefs.getInt("width", dp(356))
        val savedHeight = sizePrefs.getInt("height", dp(470))
        val savedX = sizePrefs.getInt("x", dp(16))
        val savedY = sizePrefs.getInt("y", dp(110))

        panelRoot.layoutParams = LinearLayout.LayoutParams(savedWidth, savedHeight)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = savedX
            y = savedY
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
        }

        attachWindowDrag(view.findViewById(R.id.dragHeader), view, params) { x, y ->
            sizePrefs.edit().putInt("x", x).putInt("y", y).apply()
        }

        val btnResizeMode = view.findViewById<Button>(R.id.btnResizeMode)
        btnResizeMode.setOnClickListener {
            expandedMode = !expandedMode
            val dm = resources.displayMetrics
            if (expandedMode) {
                panelRoot.layoutParams = LinearLayout.LayoutParams(
                    (dm.widthPixels * 0.96f).toInt(),
                    (dm.heightPixels * 0.78f).toInt()
                )
                btnResizeMode.text = "Compact"
            } else {
                panelRoot.layoutParams = LinearLayout.LayoutParams(dp(340), dp(360))
                btnResizeMode.text = "Expand"
            }
            windowManager.updateViewLayout(view, params)
            sizePrefs.edit()
                .putInt("width", panelRoot.layoutParams.width)
                .putInt("height", panelRoot.layoutParams.height)
                .apply()
        }

        attachResizeHandle(
            handle = view.findViewById(R.id.resizeHandle),
            target = panelRoot,
            view = view,
            params = params,
            fallbackW = savedWidth,
            fallbackH = savedHeight
        ) { w, h ->
            sizePrefs.edit().putInt("width", w).putInt("height", h).apply()
        }

        val titleView = view.findViewById<TextView>(R.id.tvSheetTitle)
        val nextSerialView = view.findViewById<TextView>(R.id.tvNextSerial)
        val containerRows = view.findViewById<LinearLayout>(R.id.containerRows)

        val etUsername = view.findViewById<EditText>(R.id.etUsername)
        val etPassword = view.findViewById<EditText>(R.id.etPassword)
        val et2FA = view.findViewById<EditText>(R.id.et2FA)
        val etCookies = view.findViewById<EditText>(R.id.etCookies)
        val etHotmail = view.findViewById<EditText>(R.id.etHotmail)

        val allInputs = listOf(etUsername, etPassword, et2FA, etCookies, etHotmail)
        allInputs.forEach { et ->
            et.setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_UP) {
                    focusField(view, et)
                }
                false
            }
        }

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
        etHotmail.setText(prefs.getString("draft_h", "") ?: "")
        suppressingDraftSave = false

        fun saveDraft() {
            if (suppressingDraftSave || editingId != null) return
            prefs.edit()
                .putString("draft_u", etUsername.text.toString())
                .putString("draft_p", etPassword.text.toString())
                .putString("draft_2fa", et2FA.text.toString())
                .putString("draft_c", etCookies.text.toString())
                .putString("draft_h", etHotmail.text.toString())
                .apply()
        }

        fun clearDraft() = prefs.edit().clear().apply()

        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = saveDraft()
        }
        allInputs.forEach { it.addTextChangedListener(watcher) }

        fun refreshGrid() {
            val rows = dbHelper.getAllEntries()
            titleView.text = "Twitter Sheet (${rows.size})"
            nextSerialView.text = if (editingId != null) "ED" else "${rows.size + 1}"
            containerRows.removeAllViews()

            rows.forEachIndexed { index, entry ->
                val rowLayout = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setBackgroundColor(
                        if (editingId == entry.id) Color.parseColor("#2A3B1E")
                        else if (index % 2 == 0) Color.parseColor("#111827")
                        else Color.parseColor("#172033")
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
                    "Cookies" to entry.cookies to 160,
                    "Hotmail" to entry.hotmail to 150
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
                        setOnClickListener { copyToClipboard(label, value) }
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
                        etHotmail.setText(entry.hotmail)
                        suppressingDraftSave = false
                        btnSaveOrUpdate.text = "Update"
                        btnCancelEdit.visibility = View.VISIBLE
                        refreshGrid()
                        focusField(view, etUsername)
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
            allInputs.forEach { it.text.clear() }
            suppressingDraftSave = false
            refreshGrid()
        }

        fun exportAndShare(openShare: Boolean) {
            val file = exportCsvReliable("AgentTools_sheet.csv", dbHelper.buildCsvContent())
            if (file == null) {
                Toast.makeText(this, "Export ব্যর্থ হয়েছে", Toast.LENGTH_SHORT).show()
                return
            }
            if (openShare) {
                Toast.makeText(this, "Exported: Downloads & Documents", Toast.LENGTH_SHORT).show()
                shareCsvFile(file)
            }
        }

        refreshGrid()

        btnSaveOrUpdate.setOnClickListener {
            val u = etUsername.text.toString().trim()
            val p = etPassword.text.toString().trim()
            val t = et2FA.text.toString().trim()
            val c = etCookies.text.toString().trim()
            val h = etHotmail.text.toString().trim()

            if (u.isEmpty() && p.isEmpty() && t.isEmpty() && c.isEmpty() && h.isEmpty()) {
                Toast.makeText(this, "অন্তত একটা ঘর পূরণ করো", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val currentEditId = editingId
            if (currentEditId != null) {
                dbHelper.updateEntry(currentEditId, u, p, t, c, h)
                exitEditMode()
                exportAndShare(false)
                Toast.makeText(this, "Updated & CSV synced", Toast.LENGTH_SHORT).show()
            } else {
                dbHelper.insertEntry(u, p, t, c, h)
                clearDraft()
                suppressingDraftSave = true
                allInputs.forEach { it.text.clear() }
                suppressingDraftSave = false
                refreshGrid()
                focusField(view, etUsername)
                exportAndShare(false)
                val count = dbHelper.getAllEntries().size
                Toast.makeText(this, "Saved #$count & CSV synced", Toast.LENGTH_SHORT).show()
            }
        }

        btnCancelEdit.setOnClickListener { exitEditMode() }
        btnExport.setOnClickListener { exportAndShare(true) }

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
                exportAndShare(false)
                Toast.makeText(this, "সব ডেটা ক্লিয়ার করা হয়েছে", Toast.LENGTH_SHORT).show()
            }
        }

        btnClose.setOnClickListener {
            saveDraft()
            removePanel()
        }

        panelParams = params
        panelView = view
        windowManager.addView(view, params)
    }

    private fun toggleHotmailPanel() {
        if (hotmailPanelView != null) {
            removeHotmailPanel()
            return
        }

        val view = LayoutInflater.from(this).inflate(R.layout.layout_floating_hotmail_panel, null)

        val prefs = getSharedPreferences("agent_tools_hotmail_vault", Context.MODE_PRIVATE)
        val dm = resources.displayMetrics
        val defaultW = dp(290)
        val defaultH = dp(270)
        val savedWidth = prefs.getInt("width", defaultW).coerceIn(dp(230), (dm.widthPixels * 0.92f).toInt())
        val savedHeight = prefs.getInt("height", defaultH).coerceIn(dp(200), (dm.heightPixels * 0.60f).toInt())
        val savedX = prefs.getInt("x", dp(20))
        val savedY = prefs.getInt("y", dp(120))

        val params = WindowManager.LayoutParams(
            savedWidth,
            savedHeight,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = savedX
            y = savedY
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
        }

        attachWindowDrag(view.findViewById(R.id.hotmailDragHeader), view, params) { x, y ->
            prefs.edit().putInt("x", x).putInt("y", y).apply()
        }

        val btnResize = view.findViewById<Button>(R.id.btnHotmailResize)
        btnResize.setOnClickListener {
            hotmailExpandedMode = !hotmailExpandedMode
            if (hotmailExpandedMode) {
                params.width = (dm.widthPixels * 0.88f).toInt()
                params.height = (dm.heightPixels * 0.55f).toInt()
                btnResize.text = "Small"
            } else {
                params.width = defaultW
                params.height = defaultH
                btnResize.text = "Big"
            }
            windowManager.updateViewLayout(view, params)
            prefs.edit()
                .putInt("width", params.width)
                .putInt("height", params.height)
                .apply()
        }

        val resizeHandle = view.findViewById<TextView>(R.id.hotmailResizeHandle)
        var startW = 0
        var startH = 0
        var rawX = 0f
        var rawY = 0f
        resizeHandle.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startW = params.width
                    startH = params.height
                    rawX = event.rawX
                    rawY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.width = (startW + (event.rawX - rawX)).toInt()
                        .coerceIn(dp(230), (dm.widthPixels * 0.94f).toInt())
                    params.height = (startH + (event.rawY - rawY)).toInt()
                        .coerceIn(dp(200), (dm.heightPixels * 0.65f).toInt())
                    windowManager.updateViewLayout(view, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    prefs.edit().putInt("width", params.width).putInt("height", params.height).apply()
                    true
                }
                else -> false
            }
        }

        val titleTv = view.findViewById<TextView>(R.id.tvHotmailTitle)
        val etBulk = view.findViewById<EditText>(R.id.etHotmailBulk)
        val container = view.findViewById<LinearLayout>(R.id.containerHotmailRows)
        val btnAdd = view.findViewById<Button>(R.id.btnAddHotmailLines)
        val btnClear = view.findViewById<Button>(R.id.btnClearHotmail)
        val btnClose = view.findViewById<Button>(R.id.btnHotmailClose)

        etBulk.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                focusField(view, etBulk)
            }
            false
        }

        fun loadLines(): MutableList<String> {
            val raw = prefs.getString("lines_json", "[]") ?: "[]"
            val arr = JSONArray(raw)
            val list = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                list.add(arr.optString(i, ""))
            }
            return list
        }

        fun saveLines(list: List<String>) {
            val arr = JSONArray()
            list.forEach { arr.put(it) }
            prefs.edit().putString("lines_json", arr.toString()).apply()
        }

        fun loadCopiedSet(): MutableSet<String> {
            return prefs.getStringSet("copied_lines", emptySet())?.toMutableSet() ?: mutableSetOf()
        }

        fun markAsCopied(line: String) {
            val set = loadCopiedSet()
            set.add(line)
            prefs.edit().putStringSet("copied_lines", set).apply()
        }

        fun renderLines() {
            val lines = loadLines()
            val copiedSet = loadCopiedSet()
            titleTv.text = "Hotmail (${lines.size})"
            container.removeAllViews()

            lines.forEachIndexed { idx, line ->
                val isCopied = copiedSet.contains(line)
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(5), dp(6), dp(5), dp(6))
                    setBackgroundColor(
                        if (isCopied) Color.parseColor("#14532D")
                        else if (idx % 2 == 0) Color.parseColor("#111827")
                        else Color.parseColor("#172033")
                    )
                    setOnClickListener {
                        copyToClipboard("Hotmail #${idx + 1}", line)
                        markAsCopied(line)
                        renderLines()
                    }
                }

                val numTv = TextView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(28), LinearLayout.LayoutParams.WRAP_CONTENT)
                    text = "${idx + 1}."
                    setTextColor(if (isCopied) Color.parseColor("#4ADE80") else Color.parseColor("#38BDF8"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                }

                val lineTv = TextView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    text = line
                    setTextColor(if (isCopied) Color.parseColor("#DCFCE7") else Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    maxLines = 1
                }

                val delTv = TextView(this).apply {
                    text = "✕"
                    setPadding(dp(6), 0, dp(2), 0)
                    setTextColor(Color.parseColor("#F87171"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setOnClickListener {
                        val updated = loadLines().toMutableList().apply { removeAt(idx) }
                        saveLines(updated)
                        renderLines()
                    }
                }

                row.addView(numTv)
                row.addView(lineTv)
                row.addView(delTv)
                container.addView(row)
            }
        }

        renderLines()

        btnAdd.setOnClickListener {
            val newLines = etBulk.text.toString()
                .replace("\r\n", "\n")
                .replace("\r", "\n")
                .split("\n")
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            if (newLines.isEmpty()) {
                Toast.makeText(this, "অন্তত ১টা Hotmail লাইন পেস্ট করো", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val updated = loadLines().apply { addAll(newLines) }
            saveLines(updated)
            etBulk.text.clear()
            renderLines()
            Toast.makeText(this, "${newLines.size}টা লাইন যুক্ত হয়েছে", Toast.LENGTH_SHORT).show()
        }

        btnClear.setOnClickListener {
            if (!hotmailClearArmed) {
                hotmailClearArmed = true
                btnClear.text = "Confirm?"
                Toast.makeText(this, "সব মুছতে ৪ সেকেন্ডে আবার Clear চাপো", Toast.LENGTH_SHORT).show()
                mainHandler.removeCallbacks(resetHotmailClearRunnable)
                mainHandler.postDelayed(resetHotmailClearRunnable, 4000)
            } else {
                mainHandler.removeCallbacks(resetHotmailClearRunnable)
                hotmailClearArmed = false
                btnClear.text = "Clear"
                saveLines(emptyList())
                prefs.edit().remove("copied_lines").apply()
                renderLines()
                Toast.makeText(this, "Hotmail লিস্ট ক্লিয়ার হয়েছে", Toast.LENGTH_SHORT).show()
            }
        }

        btnClose.setOnClickListener { removeHotmailPanel() }

        hotmailPanelParams = params
        hotmailPanelView = view
        windowManager.addView(view, params)
    }

    private fun attachWindowDrag(
        handle: View,
        targetView: View,
        params: WindowManager.LayoutParams,
        onSavePos: (Int, Int) -> Unit
    ) {
        var startX = 0
        var startY = 0
        var rawX = 0f
        var rawY = 0f

        handle.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    rawX = event.rawX
                    rawY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = (startX + (event.rawX - rawX)).toInt()
                    params.y = (startY + (event.rawY - rawY)).toInt()
                    windowManager.updateViewLayout(targetView, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    onSavePos(params.x, params.y)
                    true
                }
                else -> false
            }
        }
    }

    private fun attachResizeHandle(
        handle: View,
        target: LinearLayout,
        view: View,
        params: WindowManager.LayoutParams,
        fallbackW: Int,
        fallbackH: Int,
        onSaveSize: (Int, Int) -> Unit
    ) {
        var startW = 0
        var startH = 0
        var rawX = 0f
        var rawY = 0f

        handle.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startW = target.width.takeIf { it > 0 } ?: fallbackW
                    startH = target.height.takeIf { it > 0 } ?: fallbackH
                    rawX = event.rawX
                    rawY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dm = resources.displayMetrics
                    val newW = (startW + (event.rawX - rawX)).toInt()
                        .coerceIn(dp(260), (dm.widthPixels * 0.98f).toInt())
                    val newH = (startH + (event.rawY - rawY)).toInt()
                        .coerceIn(dp(240), (dm.heightPixels * 0.85f).toInt())
                    target.layoutParams = LinearLayout.LayoutParams(newW, newH)
                    windowManager.updateViewLayout(view, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    onSaveSize(target.layoutParams.width, target.layoutParams.height)
                    true
                }
                else -> false
            }
        }
    }

    private fun focusField(targetView: View, editText: EditText) {
        val currentParams = if (targetView === panelView) panelParams else hotmailPanelParams
        currentParams?.let { p ->
            p.flags = p.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
            windowManager.updateViewLayout(targetView, p)
        }
        editText.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(editText, InputMethodManager.SHOW_IMPLICIT)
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

    private fun exportCsvReliable(fileName: String, content: String): File? {
        val bytes = content.toByteArray(Charsets.UTF_8)

        val docsDir = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: filesDir
        if (!docsDir.exists()) docsDir.mkdirs()
        val appFile = File(docsDir, fileName)
        try {
            FileOutputStream(appFile).use { it.write(bytes) }
        } catch (_: Exception) {
            return null
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "text/csv")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
            } else {
                @Suppress("DEPRECATION")
                val pubDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!pubDownloads.exists()) pubDownloads.mkdirs()
                FileOutputStream(File(pubDownloads, fileName)).use { it.write(bytes) }
            }
        } catch (_: Exception) {
            // Keep appFile fallback
        }

        return appFile
    }

    private fun shareCsvFile(file: File) {
        try {
            val uri: Uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, "Save or Share CSV").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(chooser)
        } catch (_: Exception) {
            Toast.makeText(this, "Saved to ${file.absolutePath}", Toast.LENGTH_LONG).show()
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun removeBubbleView() {
        bubbleView?.let {
            windowManager.removeView(it)
            bubbleView = null
        }
    }

    private fun removeHotmailBubbleView() {
        hotmailBubbleView?.let {
            windowManager.removeView(it)
            hotmailBubbleView = null
        }
    }

    private fun removePanel() {
        mainHandler.removeCallbacks(resetClearRunnable)
        clearArmed = false
        editingId = null
        panelView?.let {
            windowManager.removeView(it)
            panelView = null
        }
        panelParams = null
    }

    private fun removeHotmailPanel() {
        mainHandler.removeCallbacks(resetHotmailClearRunnable)
        hotmailClearArmed = false
        hotmailPanelView?.let {
            windowManager.removeView(it)
            hotmailPanelView = null
        }
        hotmailPanelParams = null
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
        removeHotmailPanel()
        removeBubbleView()
        removeHotmailBubbleView()
        super.onDestroy()
    }
}
