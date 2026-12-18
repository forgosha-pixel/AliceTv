package com.example.alicetv

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

class KeyAccessibilityService : AccessibilityService() {

    private val TAG = "AliceKeyService"

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onKeyEvent(event: KeyEvent): Boolean {
        Log.d(TAG, "Key event: keyCode=${event.keyCode} action=${event.action} repeat=${event.repeatCount}")
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0) return false

        val prefs = getSharedPreferences("tv_prefs", MODE_PRIVATE)
        val targetKey = prefs.getInt("trigger_key", KeyEvent.KEYCODE_MENU)

        if (event.keyCode == targetKey) {
            Log.d(TAG, "Trigger key matched! Starting voice search")
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("START_VOICE", true)
            }
            startActivity(intent)
            return true
        }
        return false
    }
}
