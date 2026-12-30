package com.lily.assistant

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageView
import kotlin.math.abs

/**
 * The round floating bubble (like Messenger's chat head). It shows while Lili's voice is running and the app itself is not on screen.
 * Tap = open Lili, long-press = mute / unmute, drag = move (it snaps to the nearest side).
 * It lives inside the process kept alive by [VoiceService]; it needs the "display over other apps" permission.
 */
object Bubble {
    @Volatile var appVisible = true
    @Volatile var serviceUp = false
    private val main = Handler(Looper.getMainLooper())
    private var wm: WindowManager? = null
    private var view: ImageView? = null
    private var tapCount = 0; private var lastTap = 0L
    private var circle: GradientDrawable? = null

    fun canDraw(ctx: Context): Boolean = Settings.canDrawOverlays(ctx)

    /** Shows or hides the bubble to match the current state. Safe to call from anywhere. */
    fun sync(ctx: Context) {
        val app = ctx.applicationContext
        main.post {
            if (serviceUp && !appVisible && canDraw(app) && Prefs.bubbleOn(app)) show(app) else hide()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun show(app: Context) {
        if (view != null) { refresh(); return }
        val manager = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val d = app.resources.displayMetrics
        val size = (76 * d.density).toInt()
        val bgShape = GradientDrawable()
        bgShape.setShape(GradientDrawable.OVAL)
        bgShape.setColor(0xFF6B4FE0.toInt())
        bgShape.setStroke((3 * d.density).toInt(), 0x66FFFFFF)
        val tv = ImageView(app)
        tv.setImageResource(R.drawable.lily_doll)
        tv.scaleType = ImageView.ScaleType.FIT_CENTER
        tv.elevation = 8 * d.density
        val params = WindowManager.LayoutParams(
            size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = d.widthPixels - size
        params.y = d.heightPixels / 3

        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0
        var moved = false; var longFired = false
        val slop = ViewConfiguration.get(app).scaledTouchSlop
        val longPress = Runnable { if (!moved) { longFired = true; Assistant.toggleMute() } }
        tv.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y
                    moved = false; longFired = false
                    main.postDelayed(longPress, 600)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (!moved && (abs(dx) > slop || abs(dy) > slop)) { moved = true; main.removeCallbacks(longPress) }
                    if (moved) {
                        params.x = (startX + dx).toInt()
                        params.y = (startY + dy).toInt()
                        try { manager.updateViewLayout(tv, params) } catch (_: Exception) {}
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    main.removeCallbacks(longPress)
                    if (moved) {
                        // Drag to bottom-center X zone removes the doll (Messenger style)
                        if (params.y > d.heightPixels * 0.82 && abs(params.x + size / 2 - d.widthPixels / 2) < d.widthPixels * 0.22) {
                            Prefs.put(app, "bubble", "0"); hide(); return@setOnTouchListener true
                        }
                        params.x = if (params.x + size / 2 < d.widthPixels / 2) 0 else d.widthPixels - size
                        try { manager.updateViewLayout(tv, params) } catch (_: Exception) {}
                    } else if (!longFired && e.action == MotionEvent.ACTION_UP) {
                        val now = System.currentTimeMillis()
                        tapCount = if (now - lastTap < 600) tapCount + 1 else 1
                        lastTap = now
                        if (tapCount >= 3) {
                            tapCount = 0
                            // Triple tap: read screen, translate to Bengali and speak
                            val screen = try { JarvisAccessibilityService.inst?.root(800)?.let { collectText(it) } } catch (_: Exception) { null }
                            Assistant.sendText("স্ক্রিনে যা লেখা আছে যেকোনো ভাষায় হোক, বাংলায় অনুবাদ করে উচ্চারণ করে শোনাও: " + (screen ?: ""))
                        } else {
                            main.postDelayed({ if (tapCount == 1) openApp(app); tapCount = 0 }, 650)
                        }
                    }
                }
            }
            true
        }
        try { manager.addView(tv, params) } catch (_: Exception) { return }
        wm = manager; view = tv; circle = bgShape
        refresh()
    }

    private fun openApp(app: Context) {
        try {
            app.packageManager.getLaunchIntentForPackage(app.packageName)?.let {
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                app.startActivity(it)
            }
        } catch (_: Exception) {}
    }

    /** Updates the icon: listening, speaking, muted, connecting or sleeping. */
    fun refresh() {
        main.post {
            val v = view ?: return@post
            val muted = AppState.muted.value
            val mode = AppState.mode.value
            // Doll bobs/tilts while Lily speaks, like talking
            val speaking = AppState.status.value.startsWith("🔊")
            v.animate().scaleX(if (speaking) 1.08f else 1f).scaleY(if (speaking) 1.08f else 1f)
                .rotation(if (speaking) 4f else 0f).setDuration(220).start()
            v.alpha = if (muted) 0.55f else 1f
        }
    }

    private fun collectText(n: android.view.accessibility.AccessibilityNodeInfo): String {
        val sb = StringBuilder()
        fun walk(x: android.view.accessibility.AccessibilityNodeInfo?) {
            if (x == null || sb.length > 3000) return
            x.text?.let { if (it.isNotBlank()) sb.append(it).append("\n") }
            for (i in 0 until x.childCount) walk(x.getChild(i))
        }
        walk(n); return sb.toString()
    }

    fun hide() {
        val v = view ?: return
        try { wm?.removeView(v) } catch (_: Exception) {}
        view = null; circle = null; wm = null
    }
}
