package com.lily.ai.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.view.Gravity
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.app.NotificationCompat
import java.io.ByteArrayInputStream

class LilyBackgroundBrowserService : Service() {

    companion object {
        const val CHANNEL_ID = "lily_music_browser_channel"
        const val NOTIFICATION_ID = 2002

        const val ACTION_PLAY_URL = "com.lily.ai.ACTION_PLAY_URL"
        const val ACTION_STOP_PLAYBACK = "com.lily.ai.ACTION_STOP_PLAYBACK"
        const val EXTRA_URL = "extra_url"
        const val EXTRA_TITLE = "extra_title"

        var isRunning = false
            private set
    }

    private var windowManager: WindowManager? = null
    private var webView: WebView? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var currentTitle: String = "Lily AI (পাওয়ার ও ডেটা সেভার মোড)"

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        acquireLowPowerWakeLock()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification(currentTitle))
        setupLowDataWebView()
    }

    private fun acquireLowPowerWakeLock() {
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "LilyAI::BackgroundAudioWakeLock"
        ).apply {
            setReferenceCounted(false)
            acquire(2 * 60 * 60 * 1000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_PLAYBACK -> {
                stopPlaybackAndSelf()
                return START_NOT_STICKY
            }
            ACTION_PLAY_URL -> {
                val url = intent.getStringExtra(EXTRA_URL) ?: "https://m.youtube.com"
                currentTitle = intent.getStringExtra(EXTRA_TITLE) ?: "YouTube (লো-ডেটা মোড)"
                updateNotification(currentTitle)
                webView?.post { webView?.loadUrl(url) }
            }
        }
        return START_STICKY
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupLowDataWebView() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        webView = WebView(this).apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                loadsImagesAutomatically = false
                blockNetworkImage = true
                cacheMode = WebSettings.LOAD_CACHE_ELSE_NETWORK
                databaseEnabled = true
                setSupportZoom(false)
                builtInZoomControls = false
                userAgentString =
                    "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
            }
            setLayerType(WebView.LAYER_TYPE_SOFTWARE, null)
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val reqUrl = request?.url?.toString()?.lowercase() ?: ""
                    if (reqUrl.contains("doubleclick") ||
                        reqUrl.contains("googlesyndication") ||
                        reqUrl.contains("google-analytics") ||
                        reqUrl.endsWith(".jpg") || reqUrl.endsWith(".jpeg") ||
                        reqUrl.endsWith(".png") || reqUrl.endsWith(".webp") ||
                        reqUrl.endsWith(".gif")
                    ) {
                        return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                    }
                    return super.shouldInterceptRequest(view, request)
                }
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    val js = "(function() { " +
                        "const video = document.querySelector('video'); " +
                        "if (video) { video.play().catch(function(){}); } " +
                        "Object.defineProperty(document, 'hidden', { value: false, writable: false }); " +
                        "Object.defineProperty(document, 'visibilityState', { value: 'visible', writable: false }); " +
                        "})();"
                    view?.evaluateJavascript(js, null)
                }
            }
            webChromeClient = WebChromeClient()
        }

        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            1, 1, layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0; y = 0
        }

        try { windowManager?.addView(webView, params) } catch (e: Exception) { e.printStackTrace() }
    }

    private fun buildNotification(contentText: String): Notification {
        val stopIntent = Intent(this, LilyBackgroundBrowserService::class.java).apply {
            action = ACTION_STOP_PLAYBACK
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 0, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Lily AI (ব্যাটারি ও ডেটা সেভার)")
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(android.R.drawable.ic_media_pause, "গান বন্ধ করুন", stopPendingIntent)
            .build()
    }

    private fun updateNotification(text: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun stopPlaybackAndSelf() {
        try { wakeLock?.let { if (it.isHeld) it.release() } } catch (_: Exception) {}
        webView?.post {
            webView?.loadUrl("about:blank")
            webView?.stopLoading()
            webView?.clearCache(false)
            webView?.destroy()
            webView = null
        }
        try { if (webView != null) windowManager?.removeView(webView) } catch (_: Exception) {}
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
            webView?.loadUrl("about:blank")
            webView?.destroy()
            windowManager?.removeView(webView)
        } catch (_: Exception) {}
        webView = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Lily AI Low-Power Music Browser", NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }
}
