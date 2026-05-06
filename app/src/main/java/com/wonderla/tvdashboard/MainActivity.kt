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
import android.os.Process
import android.view.Gravity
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
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

class MainActivity : Activity() {

    private var webView: WebView? = null
    private lateinit var rootContainer: FrameLayout
    private lateinit var statusView: TextView
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastErrorAt = 0L

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installCrashHandler()

        try {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            applyImmersive()
            buildBaseUi()

            val previousCrash = readAndClearCrashLog()
            if (previousCrash != null) {
                showCrashScreen(previousCrash)
                return
            }

            createAndLoadWebView()
        } catch (t: Throwable) {
            showFatalScreen("onCreate failed", t)
        }
    }

    private fun buildBaseUi() {
        rootContainer = FrameLayout(this).apply {
            setBackgroundColor(0xFF000000.toInt())
        }
        statusView = TextView(this).apply {
            text = "Starting Wonderla Dashboard…"
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 24f
            gravity = Gravity.CENTER
            setPadding(64, 64, 64, 64)
        }
        rootContainer.addView(
            statusView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        setContentView(rootContainer)
    }

    private fun createAndLoadWebView() {
        val wv = WebView(this).apply {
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
        webView = wv
        rootContainer.addView(
            wv,
            0,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        loadDashboard()
    }

    private fun loadDashboard() {
        if (hasNetwork()) {
            statusView.text = "Loading…\n$DASHBOARD_URL"
            statusView.visibility = View.VISIBLE
            webView?.loadUrl(DASHBOARD_URL)
        } else {
            statusView.text = "Waiting for Wi-Fi…"
            statusView.visibility = View.VISIBLE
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
            if (request?.isForMainFrame != true) return
            val now = System.currentTimeMillis()
            if (now - lastErrorAt < RETRY_MS) return
            lastErrorAt = now
            statusView.visibility = View.VISIBLE
            statusView.text =
                "Cannot reach\n$DASHBOARD_URL\n(${error?.description ?: "no response"})\n\nRetrying in 5s…"
            mainHandler.postDelayed({ webView?.loadUrl(DASHBOARD_URL) }, RETRY_MS)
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

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                File(filesDir, CRASH_FILE).writeText(
                    "Time: ${java.util.Date()}\nThread: ${thread.name}\nAndroid: ${Build.VERSION.SDK_INT} (${Build.VERSION.RELEASE})\nDevice: ${Build.MANUFACTURER} ${Build.MODEL}\n\n$sw"
                )
            }
            previous?.uncaughtException(thread, throwable)
            Process.killProcess(Process.myPid())
        }
    }

    private fun readAndClearCrashLog(): String? {
        val file = File(filesDir, CRASH_FILE)
        if (!file.exists()) return null
        val content = runCatching { file.readText() }.getOrNull()
        runCatching { file.delete() }
        return content
    }

    private fun showCrashScreen(crash: String) {
        val tv = TextView(this).apply {
            text = "PREVIOUS LAUNCH CRASHED\n\n$crash\n\nTap anywhere to retry."
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 13f
            setPadding(32, 32, 32, 32)
            setTextIsSelectable(true)
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(0xFF8B0000.toInt())
            addView(tv)
            setOnClickListener { recreate() }
        }
        tv.setOnClickListener { recreate() }
        rootContainer.removeAllViews()
        rootContainer.addView(
            scroll,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
    }

    private fun showFatalScreen(label: String, t: Throwable) {
        val sw = StringWriter()
        t.printStackTrace(PrintWriter(sw))
        statusView.text = "$label\n\n${t.javaClass.simpleName}: ${t.message}\n\n$sw"
        statusView.textSize = 12f
        statusView.gravity = Gravity.START
        statusView.setTextIsSelectable(true)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            webView?.loadUrl(DASHBOARD_URL)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val wv = webView
        if (wv != null && wv.canGoBack()) wv.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        const val DASHBOARD_URL = "http://10.196.210.33:5000/"
        const val RETRY_MS = 5000L
        const val CRASH_FILE = "last_crash.txt"
    }
}
