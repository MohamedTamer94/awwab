package app.awwab.debugtest

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView

/**
 * Debug-only test: can a page in Android's built-in WebView (Chromium) read the pixels of a playing video?
 * (In GeckoView it can't: hardware-decoded frames come back blank.) A script checks every video once a second,
 * reads a 64×36 copy of its current frame and reports whether it's blank, cross-origin blocked, or real
 * (brightness spread), plus how long the read took. Results show at the top and go to files/debug.log.
 * Nothing about the page (address, picture) is stored: only the numbers.
 */
class WebViewTestActivity : Activity() {
    private lateinit var status: TextView

    private val probe = """
        (function () {
          if (window.__awTest) return; window.__awTest = 1;
          const c = document.createElement('canvas'); c.width = 64; c.height = 36;
          const ctx = c.getContext('2d', { willReadFrequently: true });
          let last = null;
          setInterval(() => {
            const vids = [...document.querySelectorAll('video')];
            const out = { videos: vids.length, results: [] };
            for (const v of vids) {
              if (!(v.readyState >= 2 && v.videoWidth)) { out.results.push('no-frames'); continue; }
              const t0 = performance.now();
              try {
                ctx.drawImage(v, 0, 0, 64, 36);
                const d = ctx.getImageData(0, 0, 64, 36).data;
                let s = 0, s2 = 0, n = 0, sig = 0;
                for (let i = 0; i < d.length; i += 4) { const y = (d[i] * 3 + d[i+1] * 6 + d[i+2]) / 10; s += y; s2 += y * y; n++; sig = (sig * 31 + (y | 0)) | 0; }
                const mean = s / n, sd = Math.sqrt(Math.max(0, s2 / n - mean * mean));
                const changed = last !== null && last !== sig; last = sig;
                out.results.push((sd < 1 && mean < 2 ? 'BLANK' : 'REAL') + ' mean=' + mean.toFixed(0) + ' spread=' + sd.toFixed(0) +
                  ' changes=' + changed + ' ' + (performance.now() - t0).toFixed(1) + 'ms ' + (v.paused ? 'paused' : 'playing'));
              } catch (e) { out.results.push('BLOCKED ' + e.name); }
            }
            AwwabTest.report(JSON.stringify(out));
          }, 1000);
        })();
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = false
        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) { view.evaluateJavascript(probe, null) }
        }
        web.addJavascriptInterface(object {
            @JavascriptInterface fun report(json: String) {
                runOnUiThread { status.text = json }
                runCatching { java.io.File(filesDir, "debug.log").appendText("webview-test $json\n") }
            }
        }, "AwwabTest")
        status = TextView(this).apply {
            setBackgroundColor(Color.argb(220, 0, 0, 0)); setTextColor(Color.WHITE); textSize = 12f; setPadding(16, 16, 16, 16)
            text = "waiting for a video…"
        }
        val root = FrameLayout(this)
        root.addView(web, FrameLayout.LayoutParams(-1, -1))
        root.addView(status, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        setContentView(root)
        // Re-run the probe now and then (single-page sites like YouTube don't reload between videos).
        root.postDelayed(object : Runnable { override fun run() { web.evaluateJavascript(probe, null); root.postDelayed(this, 3000) } }, 3000)
        web.loadUrl(intent?.dataString ?: "https://m.youtube.com/")
    }
}
