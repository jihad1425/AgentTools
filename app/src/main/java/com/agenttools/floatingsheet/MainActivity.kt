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
            textSize = 16f
        }

        val btnPermission = Button(this).apply {
            text = "Grant Overlay Permission"
            setOnClickListener { openOverlaySettings() }
        }

        val btnStart = Button(this).apply {
            text = "Start Floating Bubble"
            setOnClickListener { startOverlayService() }
        }

        val btnStop = Button(this).apply {
            text = "Stop Floating Bubble"
            setOnClickListener {
                stopService(Intent(this@MainActivity, FloatingBubbleService::class.java))
                updateStatus()
            }
        }

        root.addView(statusText)
        root.addView(btnPermission)
        root.addView(btnStart)
        root.addView(btnStop)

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

    private fun startOverlayService() {
        if (!hasOverlayPermission()) {
            Toast.makeText(this, "Enable overlay permission first", Toast.LENGTH_SHORT).show()
            openOverlaySettings()
            return
        }
        val intent = Intent(this, FloatingBubbleService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
        updateStatus()
    }

    private fun updateStatus() {
        statusText.text = if (hasOverlayPermission()) {
            "Overlay permission: GRANTED\nReady to start Agent Tools bubble."
        } else {
            "Overlay permission: REQUIRED\nTap Grant Overlay Permission first."
        }
    }
}
