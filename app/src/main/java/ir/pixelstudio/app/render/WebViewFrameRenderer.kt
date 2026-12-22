package ir.pixelstudio.app.render

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayInputStream
import kotlin.coroutines.resume

/**
 * Renders the generated HTML page off-screen with a hardware-free WebView and draws it
 * into Bitmaps via View.draw(Canvas) (software equivalent of PixelCopy).
 *
 * Security: JavaScript is enabled, but NO JavascriptInterface is registered, file/content
 * access is disabled, network loads are blocked, and all http(s) sub-resource requests
 * are refused. The page can only report status via console.log("PS:...").
 */
class WebViewFrameRenderer(private val activity: Activity) {

    private var webView: WebView? = null
    private var container: ViewGroup? = null
    private var pageReady = false
    private var lastConsoleError: String? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    suspend fun prepare(html: String, width: Int, height: Int, overlayJs: String = "") = withContext(Dispatchers.Main) {
        release()
        pageReady = false
        lastConsoleError = null
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val decor = root.getChildAt(0) as? ViewGroup ?: root
        val wv = WebView(activity)
        @Suppress("DEPRECATION")
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = false
            databaseEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            loadsImagesAutomatically = true
            blockNetworkLoads = true
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_NO_CACHE
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically = false
        }
        wv.isVerticalScrollBarEnabled = false
        wv.isHorizontalScrollBarEnabled = false
        wv.overScrollMode = View.OVER_SCROLL_NEVER
        wv.setBackgroundColor(0xFF000000.toInt())
        // Software layer so View.draw(Canvas) always captures the current page state.
        wv.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val url = request?.url?.toString().orEmpty()
                if (url.startsWith("data:") || url.startsWith("about:")) return null
                // Never allow network sub-resources in the generated page.
                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                val msg = consoleMessage.message()
                if (consoleMessage.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                    lastConsoleError = msg
                    Log.w(TAG, "page console error: $msg")
                } else if (msg.startsWith("PS:")) {
                    Log.d(TAG, "page: $msg")
                }
                return true
            }
        }
        val lp = ViewGroup.LayoutParams(width, height)
        // Attach off-screen so the WebView is realized and can be drawn, but never visible.
        wv.translationX = -(width + 10_000f)
        wv.translationY = -(height + 10_000f)
        decor.addView(wv, lp)
        container = decor
        webView = wv

        val loaded = suspendCancellableCoroutine<Boolean> { cont ->
            var done = false
            wv.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    val url = request?.url?.toString().orEmpty()
                    if (url.startsWith("data:") || url.startsWith("about:")) return null
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }

                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true

                override fun onPageFinished(view: WebView?, url: String?) {
                    if (!done) {
                        done = true
                        cont.resume(true)
                    }
                }
            }
            wv.webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                    val msg = consoleMessage.message()
                    if (consoleMessage.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                        lastConsoleError = msg
                        Log.w(TAG, "page console error: $msg")
                    }
                    return true
                }
            }
            wv.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
        }
        if (!loaded) error("بارگذاری صفحه در WebView ناموفق بود.")

        // Force the stage canvas to fill the viewport, pixelated, with no margins.
        val css = "html,body{margin:0!important;padding:0!important;overflow:hidden!important;background:#000!important;width:100vw;height:100vh}" +
            "canvas#stage{display:block!important;width:100vw!important;height:100vh!important;image-rendering:pixelated!important;image-rendering:crisp-edges!important}"
        val styleJs = "javascript:(function(){var s=document.createElement('style');s.textContent=${jsString(css)};document.head.appendChild(s);return 'ok';})()"
        evaluate(styleJs)

        // Wait until the time contract is available.
        val duration = withTimeout(10_000) {
            var value = ""
            var tries = 0
            while (value.isEmpty() && tries < 80) {
                value = evaluate("(function(){try{return (typeof window.__seek==='function'&&typeof window.__duration!=='undefined')?String(window.__duration):'';}catch(e){return '';}})()") ?: ""
                if (value.isEmpty()) {
                    delayMain(100)
                    tries++
                }
            }
            value
        }
        if (duration.isBlank()) {
            val err = lastConsoleError
            error("صفحه آماده نشد: window.__seek یا window.__duration در دسترس نیست." + if (err != null) " (خطای صفحه: ${err.take(120)})" else "")
        }
        // Inject the subtitle overlay (burn-in). It hooks window.__seek so it stays in sync with frames.
        if (overlayJs.isNotBlank()) {
            evaluate(overlayJs)
            val sub = evaluate("(function(){try{return window.__pixelStudioSubtitles?'ok':'missing';}catch(e){return 'err';}})()")
            if (sub != "\"ok\"") {
                Log.w(TAG, "subtitle overlay was not installed")
            }
        }
        pageReady = true
    }

    /** Draws the frame at time t (seconds) into the given bitmap (must be width x height). */
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun drawFrame(t: Double, target: Bitmap) = withContext(Dispatchers.Main) {
        val wv = webView ?: error("WebView آماده نیست.")
        if (target.width != wv.width || target.height != wv.height) {
            target.reconfigure(wv.width, wv.height, Bitmap.Config.ARGB_8888)
        }
        val tStr = String.format(java.util.Locale.US, "%.5f", t)
        evaluate("(function(){window.__seek($tStr);return 'ok';})()")
        // Give the renderer one main-loop turn to flush paint commands.
        delayMain(8)
        val canvas = Canvas(target)
        canvas.drawColor(0xFF000000.toInt())
        wv.draw(canvas)
    }

    fun release() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { release() }
            return
        }
        webView?.let { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.destroy()
        }
        webView = null
        pageReady = false
    }

    private suspend fun evaluate(js: String): String? = suspendCancellableCoroutine { cont ->
        val wv = webView
        if (wv == null) {
            cont.resume(null)
            return@suspendCancellableCoroutine
        }
        wv.evaluateJavascript(js) { value ->
            if (cont.isActive) cont.resume(value)
        }
    }

    private suspend fun delayMain(ms: Long) {
        suspendCancellableCoroutine<Unit> { cont ->
            mainHandler.postDelayed({ if (cont.isActive) cont.resume(Unit) }, ms)
        }
    }

    private fun jsString(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) {
            when (c) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                else -> sb.append(c)
            }
        }
        sb.append("\"")
        return sb.toString()
    }

    companion object {
        private const val TAG = "PixelRenderer"
    }
}
