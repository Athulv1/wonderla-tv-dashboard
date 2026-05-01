package com.wonderla.tvdashboard

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var webView: WebView
    private lateinit var statusView: TextView
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastErrorAt = 0L

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyImmersive()

        val container = FrameLayout(this)
        container.setBackgroundColor(0xFF000000.toInt())

        webView = WebView(this).apply {
            setBackgroundColor(0xFF000000.toInt())
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mediaPlaybackRequiresUserGesture = false
                cacheMode = WebSettings.LOAD_DEFAULT
                useWideViewPort = true
                loadWithOverviewMode = true
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                setSupportZoom(false)
                builtInZoomControls = false
            }
            webViewClient = DashboardWebViewClient()
            isFocusable = true
            isFocusableInTouchMode = true
        }

        statusView = TextView(this).apply {
            text = "Connecting to dashboard…"
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 22f
            setPadding(48, 48, 48, 48)
            visibility = View.VISIBLE
        }

        container.addView(
            webView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        container.addView(
            statusView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        )
        setContentView(container)

        loadDashboard()
    }

    private fun loadDashboard() {
        if (hasNetwork()) {
            statusView.text = "Loading $DASHBOARD_URL …"
            webView.loadUrl(DASHBOARD_URL)
        } else {
            statusView.text = "Waiting for network…"
            mainHandler.postDelayed({ loadDashboard() }, RETRY_MS)
        }
    }

    private fun hasNetwork(): Boolean {
        val cm = getSystemService(CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private inner class DashboardWebViewClient : WebViewClient() {
        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            statusView.visibility = View.VISIBLE
            statusView.text = "Loading…"
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            statusView.visibility = View.GONE
        }

        override fun onReceivedError(
            view: WebView?,
            request: WebResourceRequest?,
            error: WebResourceError?
        ) {
            // Only react to main-frame errors.
            if (request?.isForMainFrame != true) return
            val now = System.currentTimeMillis()
            if (now - lastErrorAt < RETRY_MS) return
            lastErrorAt = now
            statusView.visibility = View.VISIBLE
            statusView.text = "Connection lost — retrying…"
            mainHandler.postDelayed({ webView.loadUrl(DASHBOARD_URL) }, RETRY_MS)
        }
    }

    @Suppress("DEPRECATION")
    private fun applyImmersive() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.hide(
                WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars()
            )
        } else {
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                )
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        // Allow remote MENU key to force a reload.
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            webView.loadUrl(DASHBOARD_URL)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onBackPressed() {
        if (webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        const val DASHBOARD_URL = "http://10.196.210.33:5000/"
        const val RETRY_MS = 5000L
    }
}
