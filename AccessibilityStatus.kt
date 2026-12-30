package com.lily.assistant

import android.content.Context
import android.provider.Settings
import android.text.TextUtils

/**
 * Reads Android's actual enabled-service list instead of relying only on the
 * in-process service instance, which can be null during service restarts.
 */
object AccessibilityStatus {
    fun isEnabled(context: Context): Boolean {
        val expected = android.content.ComponentName(context, JarvisAccessibilityService::class.java)
        val raw = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(raw)
        while (splitter.hasNext()) {
            val item = android.content.ComponentName.unflattenFromString(splitter.next()) ?: continue
            if (item == expected) return true
        }
        return false
    }

    fun isRunning(): Boolean = JarvisAccessibilityService.inst != null

    /** User-friendly Bengali status string for Settings and Permission dashboards. */
    fun statusLabel(context: Context): String = when {
        isEnabled(context) && isRunning() -> "✅ চালু ও সক্রিয়"
        isEnabled(context) -> "🟡 চালু আছে (পুনঃসংযোগ হচ্ছে...)"
        else -> "❌ বন্ধ আছে"
    }
}
