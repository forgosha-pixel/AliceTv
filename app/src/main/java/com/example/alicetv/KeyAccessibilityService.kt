package com.example.alicetv

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

class KeyAccessibilityService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val prefs = getSharedPreferences("tv_prefs", MODE_PRIVATE)
        val targetKey = prefs.getInt("trigger_key", KeyEvent.KEYCODE_MENU)
        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == targetKey && event.repeatCount == 0) {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra("START_VOICE", true)
            }
            startActivity(intent)
            return true
        }
        return false
    }
}
