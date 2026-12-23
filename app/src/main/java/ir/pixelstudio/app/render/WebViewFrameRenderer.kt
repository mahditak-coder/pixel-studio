package ir.pixelstudio.app.render

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import ir.pixelstudio.app.core.PagePreparer
import ir.pixelstudio.app.core.VideoStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream
import kotlin.coroutines.resume
import kotlin.math.abs

/**
 * Renders the generated HTML page off-screen with a software-layer WebView at the requested
 * canvas size and draws it into Bitmaps via View.draw(Canvas). Pixel Art uses the logical canvas
 * size; Motion Graphics uses the full output size.
 *
 * - The app owns the clock: PagePreparer disables the page's requestAnimationFrame before its scripts run.
 * - window.__duration is validated against the project duration before any frame is drawn.
 * - __seek JS exceptions and timeouts are surfaced as errors instead of producing stale frames.
 * - Every frame waits for real paint (Choreographer frame callbacks) before capture.
 *
 * Security: JavaScript is enabled, but NO JavascriptInterface is registered, file/content
 * access is disabled, network loads are blocked, and all http(s) sub-resource requests are refused.
 */
class WebViewFrameRenderer(private val activity: Activity) {

    private var webView: WebView? = null
    private var container: ViewGroup? = null
    private var pageReady = false
    private var lastConsoleError: String? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var viewWidth = 0
    private var viewHeight = 0

    suspend fun prepare(
        html: String,
        width: Int,
        height: Int,
        overlayJs: String = "",
        expectedDurationSeconds: Double? = null,
        style: VideoStyle = VideoStyle.PIXEL_ART,
    ) = withContext(Dispatchers.Main) {
        release()
        pageReady = false
        lastConsoleError = null
        viewWidth = width
        viewHeight = height
        val prepared = PagePreparer.prepare(html, injectEngine = true, style = style)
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

        val loaded = withTimeoutOrNull(20_000) {
            suspendCancellableCoroutine<Boolean> { cont ->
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
                            if (cont.isActive) cont.resume(true)
                        }
                    }

                    override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: android.webkit.WebResourceError?) {
                        // Sub-resource errors are blocked by design; main page load errors are reported here.
                        if (request?.url?.toString()?.startsWith("data:") == true || request?.url?.toString()?.startsWith("about:") == true) {
                            lastConsoleError = error?.description?.toString()
                        }
                    }
                }
                wv.loadDataWithBaseURL(null, prepared, "text/html", "UTF-8", null)
            }
        } ?: false
        if (!loaded) error("بارگذاری صفحه در WebView ناموفق بود یا بیش از حد طول کشید.")

        // Wait until the time contract is available and surface real JS errors.
        var durationValue: Double? = null
        var lastProbe = ""
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline) {
            val probe = evaluateWithTimeout(PagePreparer.probeJs(), 2000).orEmpty()
            lastProbe = probe
            when {
                probe.contains("MISSING_SEEK") || probe.contains("MISSING_DURATION") -> {
                    delayMain(100)
                }
                probe.contains("BAD_DURATION") -> error("window.__duration در صفحه عدد مثبت نیست.")
                probe.contains("ERR:") -> error("خطای صفحه هنگام بررسی قرارداد زمان: ${cleanEval(probe).removePrefix("ERR:")}")
                probe.contains("OK:") -> {
                    durationValue = cleanEval(probe).removePrefix("OK:").toDoubleOrNull()
                    break
                }
                else -> delayMain(100)
            }
        }
        val duration = durationValue
        if (duration == null) {
            val detail = lastConsoleError?.take(160) ?: cleanEval(lastProbe).take(120)
            error("صفحه آماده نشد: window.__seek یا window.__duration در دسترس نیست." + if (detail.isNotBlank()) " ($detail)" else "")
        }
        if (expectedDurationSeconds != null && abs(duration - expectedDurationSeconds) > 0.05) {
            error(
                "مدت انیمیشن (${fmt(duration)} ثانیه) با مدت پروژه (${fmt(expectedDurationSeconds)} ثانیه) یکی نیست. " +
                    "کد را دوباره بسازید یا window.__duration را در بخش کد اصلاح کنید.",
            )
        }
        // Inject the subtitle overlay (burn-in). It hooks window.__seek so it stays in sync with frames.
        if (overlayJs.isNotBlank()) {
            evaluateWithTimeout(overlayJs, 4000)
            val sub = evaluateWithTimeout("(function(){try{return window.__pixelStudioSubtitles?'ok':'missing';}catch(e){return 'err:'+e;}})()", 2000)
            if (cleanEval(sub.orEmpty()) != "ok") {
                Log.w(TAG, "subtitle overlay was not installed")
            }
        }
        pageReady = true
    }

    /** Draws the frame at time t (seconds) into the given bitmap (must be width x height). */
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun drawFrame(t: Double, target: Bitmap) = withContext(Dispatchers.Main) {
        val wv = webView ?: error("WebView آماده نیست.")
        if (target.width != viewWidth || target.height != viewHeight) {
            target.reconfigure(viewWidth, viewHeight, Bitmap.Config.ARGB_8888)
        }
        val raw = evaluateWithTimeout(PagePreparer.seekJs(t), 3000)
            ?: error("اجرای window.__seek در ثانیه ${fmt(t)} بیش از حد طول کشید (Timeout).")
        val result = cleanEval(raw)
        if (result.startsWith("ERR:")) {
            error("خطای جاوااسکریپت در window.__seek (ثانیه ${fmt(t)}): ${result.removePrefix("ERR:").take(200)}")
        }
        // Wait for real paint: two animation frame callbacks.
        waitForPaint()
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

    private suspend fun waitForPaint() {
        withTimeoutOrNull(600) {
            repeat(2) {
                suspendCancellableCoroutine<Unit> { cont ->
                    var resumed = false
                    val cb = Choreographer.FrameCallback {
                        if (!resumed) {
                            resumed = true
                            if (cont.isActive) cont.resume(Unit)
                        }
                    }
                    Choreographer.getInstance().postFrameCallback(cb)
                }
            }
        }
        // One main-loop turn after paint so the software layer is flushed.
        delayMain(2)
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

    private suspend fun evaluateWithTimeout(js: String, timeoutMs: Long): String? =
        withTimeoutOrNull(timeoutMs) { evaluate(js) }

    private suspend fun delayMain(ms: Long) {
        suspendCancellableCoroutine<Unit> { cont ->
            mainHandler.postDelayed({ if (cont.isActive) cont.resume(Unit) }, ms)
        }
    }

    /** evaluateJavascript returns JSON: "OK" becomes "\"OK\"". Unquote it for checks. */
    private fun cleanEval(value: String): String {
        val v = value.trim()
        if (v.length >= 2 && v.startsWith("\"") && v.endsWith("\"")) {
            return v.substring(1, v.length - 1)
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .replace("\\n", "\n")
        }
        return v
    }

    private fun fmt(v: Double): String = String.format(java.util.Locale.US, "%.2f", v)

    companion object {
        private const val TAG = "PixelRenderer"
    }
}
