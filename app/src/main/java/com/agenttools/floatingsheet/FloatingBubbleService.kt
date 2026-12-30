    private fun toggleHotmailPanel() {
        if (hotmailPanelView != null) {
            removeHotmailPanel()
            return
        }

        val view = LayoutInflater.from(this).inflate(R.layout.layout_floating_hotmail_panel, null)
        val panelRoot = view.findViewById<LinearLayout>(R.id.hotmailPanelRoot)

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

        // Fixed WindowManager resize handle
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
                        if (isCopied) Color.parseColor("#14532D") // Green when copied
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
