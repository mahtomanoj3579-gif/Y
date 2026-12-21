package com.bypassgaming.instareload

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout

/**
 * Owns the ONE WebView of the whole app (low-RAM friendly).
 * The Activity only borrows it while visible; the service keeps using it in the background.
 */
object WebViewHolder {

    // Mutes every <video> and tries to autoplay it, a few times while the page settles.
    private const val MUTE_AUTOPLAY_JS = """
        (function () {
          function prep() {
            var vids = document.querySelectorAll('video');
            for (var i = 0; i < vids.length; i++) {
              var v = vids[i];
              v.muted = true;
              v.setAttribute('playsinline', '');
              var p = v.play();
              if (p && p.catch) { p.catch(function () {}); }
            }
          }
          prep();
          var n = 0;
          var t = setInterval(function () { prep(); if (++n >= 8) { clearInterval(t); } }, 1500);
        })();
    """

    private var webView: WebView? = null
    private var container: FrameLayout? = null
    private var appContext: Context? = null
    private var lastUrl: String? = null

    fun peek(): WebView? = webView

    @SuppressLint("SetJavaScriptEnabled")
    private fun obtain(context: Context): WebView {
        webView?.let { return it }
        val app = context.applicationContext
        appContext = app

        val wv = WebView(MutableContextWrapper(app))
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
            cacheMode = WebSettings.LOAD_DEFAULT
            allowFileAccess = false
            allowContentAccess = false
            setSupportMultipleWindows(false)
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(wv, true)
        }
        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                // Instagram only: block navigation to any other domain.
                return !UrlValidator.isInstagramHost(request.url.host)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                view.evaluateJavascript(MUTE_AUTOPLAY_JS, null)
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                handleRenderProcessGone(view)
                return true
            }
        }
        webView = wv
        return wv
    }

    /** Puts the WebView inside [target] (called when the Activity becomes visible). */
    fun attach(target: FrameLayout) {
        val wv = obtain(target.context)
        (wv.parent as? ViewGroup)?.removeView(wv)
        (wv.context as? MutableContextWrapper)?.baseContext = target.context
        target.addView(
            wv,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        container = target
        wv.onResume()
        wv.resumeTimers()
    }

    /** Takes the WebView out of the Activity so it never leaks it; it keeps running if the service is active. */
    fun detach() {
        webView?.let { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            (wv.context as? MutableContextWrapper)?.baseContext = appContext
            if (!ReloadState.status.value.running) wv.onPause()
        }
        container = null
    }

    fun load(context: Context, url: String) {
        lastUrl = url
        val wv = obtain(context)
        wv.onResume()
        wv.resumeTimers()
        wv.loadUrl(url)
    }

    fun trimMemory() {
        webView?.clearCache(false)
    }

    fun destroy() {
        webView?.let { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.destroy()
        }
        webView = null
        container = null
        lastUrl = null
    }

    fun destroyIfDetached() {
        if (container == null) destroy()
    }

    // The renderer can be killed on low-RAM phones: rebuild the single WebView instead of crashing.
    private fun handleRenderProcessGone(dead: WebView) {
        (dead.parent as? ViewGroup)?.removeView(dead)
        dead.destroy()
        if (webView === dead) webView = null

        val ctx = appContext ?: return
        container?.let { attach(it) }
        val url = lastUrl
        if (url != null && ReloadState.status.value.running) load(ctx, url)
    }
}
