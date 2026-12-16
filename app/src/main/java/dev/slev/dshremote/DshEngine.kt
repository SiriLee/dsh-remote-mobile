package dev.slev.dshremote

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebView
import com.norman.webviewup.lib.UpgradeCallback
import com.norman.webviewup.lib.WebViewUpgrade
import com.norman.webviewup.lib.source.UpgradeFileSource
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.Executors

private const val UPGRADE_PREFS_NAME = "UPGRADE_PATH_SOURCE"

/**
 * Installs the bundled WebView provider and gates all Android WebView use.
 * WebViewUpgrade has to replace the provider before the first WebView or
 * CookieManager call in the process; callers must not touch those APIs until
 * [isReady] is true.
 */
object DshEngine {
    enum class State { PREPARING, READY, FAILED }

    fun interface Listener {
        fun onEngineStateChanged(state: State, progress: Int)
    }

    private const val TAG = "DshEngine"
    private const val COPY_BUFFER_SIZE = 1 shl 20

    @Volatile
    var state: State = State.PREPARING
        private set

    @Volatile
    var progress: Int = 0
        private set

    @Volatile
    var error: Throwable? = null
        private set

    private val listeners = LinkedHashSet<Listener>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val copyExecutor = Executors.newSingleThreadExecutor()
    private var appContext: Context? = null
    private var started = false

    private val upgradeCallback = object : UpgradeCallback {
        override fun onUpgradeProcess(percent: Float) {
            val value = (percent.coerceIn(0f, 1f) * 100).toInt().coerceAtMost(99)
            if (value > progress) {
                progress = value
                notifyListeners()
            }
        }

        override fun onUpgradeComplete() {
            if (BuildConfig.DEBUG) {
                WebView.setWebContentsDebuggingEnabled(true)
            }
            CookieManager.getInstance().setAcceptCookie(true)
            Log.i(
                TAG,
                "WebView engine ready: ${WebViewUpgrade.getUpgradeWebViewPackageName()} " +
                    WebViewUpgrade.getUpgradeWebViewVersion(),
            )
            progress = 100
            error = null
            state = State.READY
            notifyListeners()
            appContext?.let { context ->
                copyExecutor.execute { cleanupOldEngineFiles(context) }
            }
        }

        override fun onUpgradeError(throwable: Throwable) {
            Log.e(TAG, "WebView provider replacement failed", throwable)
            fail(throwable)
        }
    }

    fun start(context: Context) {
        if (started) return
        started = true
        appContext = context.applicationContext
        WebViewUpgrade.addUpgradeCallback(upgradeCallback)
        prepare()
    }

    fun retry() {
        if (state != State.FAILED) return
        state = State.PREPARING
        progress = 0
        error = null
        notifyListeners()
        prepare()
    }

    fun isReady(): Boolean = state == State.READY

    fun addListener(listener: Listener) {
        listeners.add(listener)
        listener.onEngineStateChanged(state, progress)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    private fun prepare() {
        val context = appContext ?: return
        val assetName = BuildConfig.WEBVIEW_ENGINE_ASSET
        val target = File(context.filesDir, assetName)
        if (target.isFile && target.length() > 0L) {
            installProvider(context, target)
            return
        }
        copyExecutor.execute {
            try {
                copyEngineAsset(context, assetName, target)
                mainHandler.post {
                    if (state == State.PREPARING) {
                        installProvider(context, target)
                    }
                }
            } catch (throwable: Throwable) {
                Log.e(TAG, "Could not copy bundled WebView engine", throwable)
                mainHandler.post { fail(throwable) }
            }
        }
    }

    /**
     * Copies and verifies the engine with regular streams. The library's
     * 0.1.0 asset source relies on a single FileChannel.transferTo call per
     * chunk, which is not guaranteed to copy the whole chunk.
     */
    private fun copyEngineAsset(context: Context, assetName: String, target: File) {
        val temp = File(target.parentFile, "${target.name}.part")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            context.assets.open(assetName).use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(COPY_BUFFER_SIZE)
                    var copied = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        copied += read
                        val value = ((copied * 100) / BuildConfig.WEBVIEW_ENGINE_SIZE)
                            .toInt()
                            .coerceAtMost(99)
                        if (value > progress) {
                            progress = value
                            mainHandler.post { notifyListeners() }
                        }
                    }
                    output.fd.sync()
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (actual != BuildConfig.WEBVIEW_ENGINE_SHA256) {
                throw IOException("Bundled WebView engine checksum mismatch: $actual")
            }
            if (target.exists() && !target.delete()) {
                throw IOException("Could not replace existing WebView engine file")
            }
            if (!temp.renameTo(target)) {
                throw IOException("Could not publish WebView engine file")
            }
        } finally {
            temp.delete()
        }
    }

    private fun installProvider(context: Context, engineFile: File) {
        if (progress < 99) {
            progress = 99
            notifyListeners()
        }
        WebViewUpgrade.upgrade(EngineSource(context, engineFile))
    }

    private fun fail(throwable: Throwable) {
        if (state == State.READY) return
        error = throwable
        state = State.FAILED
        notifyListeners()
    }

    private fun notifyListeners() {
        val currentState = state
        val currentProgress = progress
        listeners.toList().forEach { listener ->
            listener.onEngineStateChanged(currentState, currentProgress)
        }
    }

    private fun cleanupOldEngineFiles(context: Context) {
        val current = BuildConfig.WEBVIEW_ENGINE_ASSET
        val currentLibs = "$current-libs"
        context.filesDir.listFiles()?.forEach { file ->
            if (file.name.startsWith("dsh-webview-") &&
                file.name != current &&
                file.name != currentLibs &&
                !file.name.startsWith("$current.")
            ) {
                file.deleteRecursively()
            }
        }
    }

    /**
     * WebViewUpgrade's cached path source re-extracts every native library on
     * each process start. Skip that work when the previous extraction already
     * finished; extraction still happens synchronously inside WebViewUpgrade
     * on the first run.
     */
    private class EngineSource(context: Context, engineFile: File) :
        UpgradeFileSource(context, engineFile) {

        private val upgradePrefs = context.applicationContext
            .getSharedPreferences(UPGRADE_PREFS_NAME, Context.MODE_PRIVATE)

        override fun onSuccess() {
            val abi = if (Process.is64Bit()) "arm64-v8a" else "armeabi-v7a"
            val extracted = File(getLibsPath(), abi)
                .listFiles()
                ?.any { it.isFile && it.length() > 0L } == true
            if (upgradePrefs.getBoolean(getApkPath(), false) && extracted) {
                return
            }
            super.onSuccess()
        }
    }
}
