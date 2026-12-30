package com.agenttools.floatingsheet

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
        }

        statusText = TextView(this).apply {
            textSize = 15f
            setPadding(0, 0, 0, 28)
        }

        val btnPermission = Button(this).apply {
            text = "Grant Overlay Permission"
            setOnClickListener { openOverlaySettings() }
        }

        val btnStartTwitter = Button(this).apply {
            text = "Start Twitter Sheet Bubble (+)"
            setOnClickListener { startBubble(FloatingBubbleService.EXTRA_SHOW_TWITTER) }
        }

        val btnStopTwitter = Button(this).apply {
            text = "Stop Twitter Sheet Bubble"
            setOnClickListener { stopBubble(FloatingBubbleService.EXTRA_SHOW_TWITTER) }
        }

        val btnStartHotmail = Button(this).apply {
            text = "Start Hotmail Bubble (Mail)"
            setOnClickListener { startBubble(FloatingBubbleService.EXTRA_SHOW_HOTMAIL) }
        }

        val btnStopHotmail = Button(this).apply {
            text = "Stop Hotmail Bubble"
            setOnClickListener { stopBubble(FloatingBubbleService.EXTRA_SHOW_HOTMAIL) }
        }

        val btnStopAll = Button(this).apply {
            text = "Stop All Bubbles"
            setOnClickListener {
                stopService(Intent(this@MainActivity, FloatingBubbleService::class.java))
                updateStatus()
            }
        }

        root.addView(statusText)
        root.addView(btnPermission)
        root.addView(btnStartTwitter)
        root.addView(btnStopTwitter)
        root.addView(btnStartHotmail)
        root.addView(btnStopHotmail)
        root.addView(btnStopAll)

        setContentView(root)
        updateStatus()
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }

    private fun hasOverlayPermission(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)
    }

    private fun openOverlaySettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }
    }

    private fun startBubble(target: String) {
        if (!hasOverlayPermission()) {
            Toast.makeText(this, "Enable overlay permission first", Toast.LENGTH_SHORT).show()
            openOverlaySettings()
            return
        }
        val intent = Intent(this, FloatingBubbleService::class.java).apply {
            action = FloatingBubbleService.ACTION_SHOW_BUBBLE
            putExtra(FloatingBubbleService.EXTRA_TARGET, target)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
        updateStatus()
    }

    private fun stopBubble(target: String) {
        val intent = Intent(this, FloatingBubbleService::class.java).apply {
            action = FloatingBubbleService.ACTION_HIDE_BUBBLE
            putExtra(FloatingBubbleService.EXTRA_TARGET, target)
        }
        startService(intent)
        updateStatus()
    }

    private fun updateStatus() {
        statusText.text = if (hasOverlayPermission()) {
            "Overlay permission: GRANTED\nControl Twitter & Hotmail bubbles separately."
        } else {
            "Overlay permission: REQUIRED\nTap Grant Overlay Permission first."
        }
    }
}
