package dev.slev.dshremote

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.view.LayoutInflater
import android.view.View
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import dev.slev.dshremote.databinding.ViewWebTabBinding
import java.io.ByteArrayInputStream

interface WebTabCallbacks {
    fun onTitleChanged(tab: WebTab, title: String)
    fun onExternalLink(tab: WebTab, url: String)
    fun onBlockedLink(tab: WebTab, url: String)
    fun onDownloadRequested(tab: WebTab, url: String)
    fun onFileChooser(
        tab: WebTab,
        callback: ValueCallback<Array<Uri>>,
        params: WebChromeClient.FileChooserParams,
    )
    fun onRendererGone(tab: WebTab)
}

/**
 * One DSH tab: a full-screen WebView restricted to the same origin as its
 * verified base URL. Authentication and page content are owned by DSH.
 */
class WebTab(
    override val id: Long,
    val baseUrl: String,
    private val context: Context,
    inflater: LayoutInflater,
    private val callbacks: WebTabCallbacks,
) : BrowserTab {

    override val closable: Boolean = true
    override var title: String = UrlTools.displayHost(baseUrl)

    val binding: ViewWebTabBinding = ViewWebTabBinding.inflate(inflater)
    val root: View get() = binding.root
    val webView: WebView get() = binding.webView

    init {
        binding.root.visibility = View.GONE
        binding.root.layoutParams = android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
        )
        configureWebView()
        binding.retryButton.setOnClickListener { loadBase() }
    }

    fun loadInitial(url: String) {
        binding.errorView.isVisible = false
        binding.webView.loadUrl(url)
    }

    fun loadBase() {
        binding.errorView.isVisible = false
        binding.webView.loadUrl(baseUrl)
    }

    /** Drops in-tab navigation history after credentials were cleared locally. */
    fun resetAfterLogout() {
        binding.webView.clearHistory()
        loadBase()
    }

    fun reload() {
        binding.webView.reload()
    }

    fun setVisible(visible: Boolean) {
        binding.root.visibility = if (visible) View.VISIBLE else View.GONE
    }

    fun onPause() {
        binding.webView.onPause()
    }

    fun onResume() {
        binding.webView.onResume()
    }

    fun destroy() {
        binding.webView.stopLoading()
        binding.webView.destroy()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        val webView = binding.webView
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadsImagesAutomatically = true
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = false
            displayZoomControls = false
            setSupportZoom(false)
            allowFileAccess = false
            allowContentAccess = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            mediaPlaybackRequiresUserGesture = true
            setSupportMultipleWindows(false)
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, false)
        }
        webView.setBackgroundColor(ContextCompat.getColor(context, R.color.background))
        webView.webViewClient = DshWebViewClient()
        webView.webChromeClient = DshWebChromeClient()
        webView.setDownloadListener { url, _, _, _, _ ->
            callbacks.onDownloadRequested(this, url)
        }
        DshCompat.install(webView, context, baseUrl)
    }

    private fun isAllowedNavigation(url: String): Boolean =
        url.startsWith("about:blank") || (UrlTools.isHttpUrl(url) && UrlTools.isSameOrigin(baseUrl, url))

    private fun showError(title: String, detail: String) {
        binding.errorTitle.text = title
        binding.errorDetail.text = detail
        binding.errorView.isVisible = true
        binding.progressBar.isVisible = false
    }

    private inner class DshWebViewClient : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            if (request == null || !request.isForMainFrame) return false
            val url = request.url.toString()
            return when {
                isAllowedNavigation(url) -> false
                UrlTools.isHttpUrl(url) -> {
                    callbacks.onExternalLink(this@WebTab, url)
                    true
                }
                else -> {
                    callbacks.onBlockedLink(this@WebTab, url)
                    true
                }
            }
        }

        override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?,
        ): WebResourceResponse? {
            if (request == null || !request.isForMainFrame) return super.shouldInterceptRequest(view, request)
            val url = request.url.toString()
            if (UrlTools.isHttpUrl(url) && !UrlTools.isSameOrigin(baseUrl, url)) {
                // Server-side redirects bypass shouldOverrideUrlLoading; refuse them here.
                return WebResourceResponse(
                    "text/plain",
                    "utf-8",
                    403,
                    "Forbidden",
                    emptyMap(),
                    ByteArrayInputStream(ByteArray(0)),
                )
            }
            return super.shouldInterceptRequest(view, request)
        }

        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            super.onPageStarted(view, url, favicon)
            if (url == null || url == "about:blank") return
            if (!isAllowedNavigation(url)) {
                view?.stopLoading()
                if (UrlTools.isHttpUrl(url)) {
                    showError(
                        context.getString(R.string.web_error_blocked_title),
                        context.getString(R.string.web_error_blocked_detail),
                    )
                    callbacks.onExternalLink(this@WebTab, url)
                } else {
                    showError(
                        context.getString(R.string.web_error_blocked_title),
                        context.getString(R.string.web_error_blocked_detail),
                    )
                    callbacks.onBlockedLink(this@WebTab, url)
                }
                return
            }
            binding.errorView.isVisible = false
            binding.progressBar.isVisible = true
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            binding.progressBar.isVisible = false
            CookieManager.getInstance().flush()
        }

        override fun onReceivedError(
            view: WebView?,
            request: WebResourceRequest?,
            error: WebResourceError?,
        ) {
            super.onReceivedError(view, request, error)
            if (request?.isForMainFrame == true) {
                showError(
                    context.getString(R.string.web_error_title),
                    context.getString(R.string.web_error_default_detail),
                )
            }
        }

        override fun onReceivedSslError(
            view: WebView?,
            handler: SslErrorHandler?,
            error: SslError?,
        ) {
            handler?.cancel()
            showError(
                context.getString(R.string.web_error_title),
                context.getString(R.string.web_error_ssl),
            )
        }

        override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
            callbacks.onRendererGone(this@WebTab)
            return true
        }
    }

    private inner class DshWebChromeClient : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            binding.progressBar.progress = newProgress
            binding.progressBar.isVisible = newProgress in 1 until 100
        }

        override fun onReceivedTitle(view: WebView?, title: String?) {
            val received = title?.trim().orEmpty()
            if (received.isEmpty()) return
            this@WebTab.title = received
            callbacks.onTitleChanged(this@WebTab, received)
        }

        override fun onShowFileChooser(
            webView: WebView?,
            filePathCallback: ValueCallback<Array<Uri>>?,
            fileChooserParams: FileChooserParams?,
        ): Boolean {
            val callback = filePathCallback ?: return false
            val params = fileChooserParams ?: run {
                callback.onReceiveValue(null)
                return true
            }
            callbacks.onFileChooser(this@WebTab, callback, params)
            return true
        }
    }
}
