package com.lily.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The "hands" of Lili: reads the screen tree and performs taps, swipes, typing and system keys. */
class JarvisAccessibilityService : AccessibilityService() {
    companion object { @Volatile var inst: JarvisAccessibilityService? = null }

    /** Apps that actively need the microphone or camera; Lily yields the mic automatically when these come in front. */
    private val voiceApps = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "com.facebook.orca",
        "org.telegram.messenger", "com.instagram.android", "com.imo.android.imoim",
        "com.discord", "com.skype.raider", "us.zoom.videomeetings",
        "com.google.android.apps.meetings", "com.android.camera",
        "com.google.android.GoogleCamera", "com.android.dialer",
        "com.google.android.dialer", "com.samsung.android.dialer"
    )

    /** Transient system/keyboard packages that must not trigger mic yield. */
    private val ignoredPackages = setOf(
        "com.android.systemui", "android",
        "com.google.android.inputmethod.latin",
        "com.samsung.android.honeyboard",
        "com.touchtype.swiftkey"
    )

    /** Time of the last real UI change in an app window; used to wait until a screen has settled. */
    @Volatile var lastEventAt = 0L
    @Volatile var micYielded = false
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        // Re-apply the declared configuration safely after Android reconnects the service.
        try {
            val info = serviceInfo ?: AccessibilityServiceInfo()
            info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                AccessibilityEvent.TYPE_VIEW_CLICKED or
                AccessibilityEvent.TYPE_VIEW_FOCUSED or
                AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
            info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            info.notificationTimeout = 120
            info.flags = info.flags or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
            serviceInfo = info
        } catch (_: Exception) { }
        inst = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (inst === this) inst = null
        micYielded = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (inst === this) inst = null
        micYielded = false
        super.onDestroy()
    }

    override fun onInterrupt() { /* Android may interrupt callbacks; service remains user-controlled. */ }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        try { handleEvent(event) } catch (_: Exception) {}
    }

    private fun handleEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val p = event.packageName?.toString() ?: return
        if (p in ignoredPackages) return
        lastEventAt = SystemClock.uptimeMillis()

        // Only yield mic on real window changes into voice/camera/call apps (or any app if user enables strict yield).
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val strictYield = Prefs.get(this, "strict_mic_yield", "0") == "1"
        val shouldYield = if (strictYield) (p != packageName) else (p in voiceApps)

        if (shouldYield) {
            if (!micYielded) {
                micYielded = true
                Assistant.stop()
            }
        } else if (p == packageName && micYielded) {
            // Do not seize the microphone automatically on return; clear the flag only.
            micYielded = false
        }
    }

    /** The active window; waits a moment while the phone is switching windows. */
    fun root(waitMs: Long = 1500): AccessibilityNodeInfo? {
        val end = SystemClock.uptimeMillis() + waitMs
        while (true) {
            rootInActiveWindow?.let { return it }
            if (SystemClock.uptimeMillis() >= end) return null
            try { Thread.sleep(120) } catch (_: InterruptedException) { return null }
        }
    }

    /** Blocks until the screen has been quiet for [quietMs] (a page finished loading). */
    fun awaitStable(quietMs: Long = 350, timeoutMs: Long = 3500) {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (SystemClock.uptimeMillis() - lastEventAt >= quietMs) return
            try { Thread.sleep(80) } catch (_: InterruptedException) { return }
        }
    }

    private fun gesture(p: Path, dur: Long): Boolean {
        val latch = CountDownLatch(1)
        var ok = false
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, dur.coerceAtLeast(1))).build()
        val posted = dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { ok = true; latch.countDown() }
            override fun onCancelled(d: GestureDescription?) { latch.countDown() }
        }, null)
        if (!posted) return false
        return try {
            latch.await(4, TimeUnit.SECONDS) && ok
        } catch (_: InterruptedException) {
            false
        }
    }

    fun tap(x: Float, y: Float) = gesture(Path().apply { moveTo(x, y) }, 50)
    fun longPress(x: Float, y: Float) = gesture(Path().apply { moveTo(x, y) }, 700)
    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, ms: Long) =
        gesture(Path().apply { moveTo(x1, y1); lineTo(x2, y2) }, ms)

    /** direction = which way the CONTENT should move into view: "down" shows what is further down the page. */
    fun scroll(direction: String): Boolean {
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()
        return when (direction.lowercase()) {
            "down" -> swipe(w / 2, h * 0.72f, w / 2, h * 0.28f, 350)
            "up" -> swipe(w / 2, h * 0.28f, w / 2, h * 0.72f, 350)
            "left" -> swipe(w * 0.8f, h / 2, w * 0.2f, h / 2, 350)
            "right" -> swipe(w * 0.2f, h / 2, w * 0.8f, h / 2, 350)
            else -> false
        }
    }

    private fun labelOf(n: AccessibilityNodeInfo): String = (n.text ?: n.contentDescription)?.toString()?.trim().orEmpty()

    private fun clickNode(n: AccessibilityNodeInfo): Boolean {
        var c: AccessibilityNodeInfo? = n
        var depth = 0
        while (c != null && !(c.isClickable && c.isEnabled) && depth < 6) { c = c.parent; depth++ }
        if (c != null && c.isClickable && c.isEnabled && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        val r = Rect()
        n.getBoundsInScreen(r)
        if (r.width() <= 0 || r.height() <= 0) return false
        return tap(r.exactCenterX(), r.exactCenterY())
    }

    fun clickText(text: String): Boolean {
        val root = root() ?: return false
        val q = text.trim()
        if (q.isEmpty()) return false
        val hits = root.findAccessibilityNodeInfosByText(q).filter { it.isVisibleToUser }
        if (hits.isEmpty()) return false
        fun score(n: AccessibilityNodeInfo): Int {
            val l = labelOf(n)
            var s = 0
            if (l.equals(q, true)) s += 100 else if (l.startsWith(q, true)) s += 40
            if (n.isClickable) s += 20
            if (n.isEnabled) s += 10
            if (n.isEditable) s -= 200
            s -= (l.length - q.length).coerceIn(0, 30)
            return s
        }
        val best = hits.maxByOrNull { score(it) } ?: return false
        return clickNode(best)
    }

    private fun findEditable(n: AccessibilityNodeInfo, depth: Int = 0): AccessibilityNodeInfo? {
        if (depth > 25) return null
        if (n.isEditable && n.isVisibleToUser && n.isEnabled && !n.isPassword) return n
        for (i in 0 until n.childCount) {
            n.getChild(i)?.let { c -> findEditable(c, depth + 1)?.let { return it } }
        }
        return null
    }

    private fun setNodeText(n: AccessibilityNodeInfo, text: String): Boolean {
        if (!n.isFocused) {
            n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        }
        val b = Bundle()
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        return n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
    }

    /** Types into the focused text field (or the first one on screen). Returns "ok" or a reason it failed. Password fields are never filled. */
    fun typeText(text: String, replace: Boolean): String {
        val root = root() ?: return "no active window"
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
        if (focused != null && focused.isPassword) return "this is a password field: ask the user to type it themselves"
        val n = focused ?: findEditable(root)
            ?: return "no text field on screen: tap the field first, then type"
        if (n.isPassword) return "this is a password field: ask the user to type it themselves"
        val cur = if (replace || n.isShowingHintText) "" else (n.text?.toString() ?: "")
        return if (setNodeText(n, cur + text)) "ok" else "the field refused the text"
    }

    fun pressEnter(): Boolean {
        if (Build.VERSION.SDK_INT < 30) return false
        val n = root()?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        return n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
    }

    fun key(name: String): Boolean = when (name.lowercase().trim()) {
        "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
        "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
        "recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
        "notifications" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
        "quick_settings" -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        "lock" -> Build.VERSION.SDK_INT >= 28 && performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        "enter" -> pressEnter()
        else -> false
    }

    /** Text of the focused field, or null. */
    fun focusedText(): String? =
        root()?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { !it.isPassword }?.text?.toString()

    /** All visible (non-password) text on screen. */
    fun visibleText(max: Int): String {
        val root = root() ?: return ""
        val sb = StringBuilder()
        fun walk(n: AccessibilityNodeInfo, depth: Int) {
            if (sb.length >= max || depth > 25) return
            if (n.isVisibleToUser && !n.isPassword) {
                val t = n.text?.toString()
                if (!t.isNullOrBlank()) sb.append(t).append('\n')
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, depth + 1) }
        }
        walk(root, 0)
        return sb.toString().take(max)
    }

    /** The on-screen text block that contains [query]. */
    fun nodeTextFor(query: String): String? {
        if (query.isBlank()) return null
        val root = root() ?: return null
        val hit = root.findAccessibilityNodeInfosByText(query).firstOrNull { it.isVisibleToUser && !it.isPassword } ?: return null
        return (hit.text ?: hit.contentDescription)?.toString()
    }

    /** Pastes the clipboard into the focused (or first) text field; falls back to typing [fallback]. */
    fun pasteIntoFocus(fallback: String?): Boolean {
        val root = root() ?: return false
        val n = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findEditable(root) ?: return false
        if (n.isPassword) return false
        if (!n.isFocused) n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        if (n.performAction(AccessibilityNodeInfo.ACTION_PASTE)) return true
        return fallback != null && typeText(fallback, false) == "ok"
    }

    /** A numbered-by-position text list of everything visible: "[x,y] Class \"label\" click edit scroll". The model uses x,y to tap. */
    fun dumpScreen(max: Int): String {
        val root = root(800) ?: return "No active window (screen may be locked or changing)"
        val dm = resources.displayMetrics
        val sb = StringBuilder("screen=${dm.widthPixels}x${dm.heightPixels} app=${root.packageName}\n")
        var count = 0
        fun walk(n: AccessibilityNodeInfo, depth: Int) {
            if (count >= max || depth > 25) return
            val label = (n.text ?: n.contentDescription ?: n.hintText)?.toString()?.replace("\n", " ")?.take(100)
            if (n.isVisibleToUser && (label != null || n.isClickable || n.isEditable)) {
                val r = Rect()
                n.getBoundsInScreen(r)
                if (r.width() > 0 && r.height() > 0) {
                    sb.append("[${r.centerX()},${r.centerY()}] ")
                    sb.append((n.className?.toString() ?: "").substringAfterLast('.'))
                    if (label != null) sb.append(" \"$label\"")
                    if (n.isClickable) sb.append(" click")
                    if (n.isEditable) sb.append(" edit")
                    if (n.isScrollable) sb.append(" scroll")
                    if (n.isChecked) sb.append(" checked")
                    sb.append('\n')
                    count++
                }
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, depth + 1) }
        }
        walk(root, 0)
        return sb.toString()
    }
}
