package dev.slev.dshremote

import android.content.Context
import android.util.Log
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * Injects small, standards-based compatibility patches before DSH's page
 * scripts run. The DSH client expects a handful of Web APIs that recent
 * Chromium releases provide but older system WebViews lack. The patches are
 * feature-detected, so a newer WebView runs its native implementations.
 */
object DshCompat {
    private const val TAG = "DshCompat"
    private const val ASSET_NAME = "dsh-compat.js"

    @Volatile
    private var cachedScript: String? = null

    fun install(webView: WebView, context: Context, baseUrl: String) {
        try {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                Log.w(TAG, "Document-start script is unsupported; compatibility patches were not applied")
                return
            }
            val origin = UrlTools.origin(baseUrl) ?: "*"
            try {
                WebViewCompat.addDocumentStartJavaScript(webView, script(context), setOf(origin))
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Origin rule rejected; applying compatibility patches to all origins", e)
                try {
                    WebViewCompat.addDocumentStartJavaScript(webView, script(context), setOf("*"))
                } catch (fallbackError: RuntimeException) {
                    Log.e(TAG, "Compatibility patches could not be installed", fallbackError)
                }
            }
        } catch (error: Throwable) {
            Log.w(TAG, "Compatibility patches were not installed", error)
        }
    }

    private fun script(context: Context): String {
        cachedScript?.let { return it }
        return synchronized(this) {
            cachedScript ?: context.applicationContext.assets
                .open(ASSET_NAME)
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
                .also { cachedScript = it }
        }
    }
}
