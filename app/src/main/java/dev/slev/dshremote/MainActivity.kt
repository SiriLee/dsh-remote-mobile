package dev.slev.dshremote

import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.text.format.DateUtils
import android.util.Log
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import dev.slev.dshremote.databinding.ActivityMainBinding
import dev.slev.dshremote.databinding.ItemHistoryBinding
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity(), WebTabCallbacks {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: AppPrefs
    private lateinit var historyStore: HistoryStore
    private val attachmentPicker = AttachmentPicker(this)
    private val probeExecutor = Executors.newSingleThreadExecutor()

    private val tabs = mutableListOf<BrowserTab>()
    private var activeTab: BrowserTab? = null
    private lateinit var defaultHome: HomeTab
    private var nextTabId = 1L
    private var isConnecting = false
    private var imeVisible = false
    private var externalDialogShowing = false
    private var lastExternalUrl: String? = null
    private var lastExternalPromptAt = 0L
    private var pendingState: Bundle? = null
    private var engineReady = false

    private val engineListener = DshEngine.Listener { state, progress ->
        renderEngineState(state, progress)
    }

    private val scanLauncher =
        registerForActivityResult(ScanContract()) { result ->
            val text = result.contents
            if (text.isNullOrBlank()) {
                return@registerForActivityResult
            }
            val target = UrlTools.parseScannedUrl(text)
            if (target == null) {
                showConnectionError(getString(R.string.error_scan_invalid))
                return@registerForActivityResult
            }
            setAddressError(null)
            startConnection(target, activeTab as? HomeTab)
        }

    private val settingsLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                tabs.filterIsInstance<WebTab>().forEach { it.resetAfterLogout() }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        prefs = AppPrefs(this)
        historyStore = HistoryStore(this)

        ViewCompat.setOnApplyWindowInsetsListener(binding.contentRoot) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.updatePadding(
                left = bars.left,
                top = bars.top,
                right = bars.right,
                bottom = maxOf(bars.bottom, ime.bottom),
            )
            imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime())
            updateBallVisibility()
            binding.floatingBall.post { binding.floatingBall.reapplyPosition() }
            insets
        }

        binding.historyCard.clipToOutline = true

        setupListeners()

        binding.floatingBall.onPositionChanged = { side, y ->
            prefs.handleSide = side
            prefs.handleY = y
        }
        binding.floatingBall.applyPosition(prefs.handleSide, prefs.handleY)

        pendingState = savedInstanceState
        DshEngine.addListener(engineListener)
        refreshHistory()
    }

    override fun onResume() {
        super.onResume()
        window.decorView.keepScreenOn = prefs.keepScreenOn
        (activeTab as? WebTab)?.onResume()
        updateBallVisibility()
        refreshHistory()
    }

    override fun onPause() {
        (activeTab as? WebTab)?.onPause()
        if (DshEngine.isReady()) {
            CookieManager.getInstance().flush()
        }
        super.onPause()
    }

    override fun onDestroy() {
        DshEngine.removeListener(engineListener)
        attachmentPicker.cancelAll()
        probeExecutor.shutdownNow()
        tabs.filterIsInstance<WebTab>().forEach { tab ->
            binding.webContainer.removeView(tab.root)
            tab.destroy()
        }
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (!engineReady) {
            copyPendingTabState(outState)
            return
        }
        val types = ArrayList<String>(tabs.size)
        val titles = ArrayList<String>(tabs.size)
        val urls = ArrayList<String>(tabs.size)
        val closable = BooleanArray(tabs.size)
        tabs.forEachIndexed { index, tab ->
            when (tab) {
                is HomeTab -> {
                    types.add(TAB_TYPE_HOME)
                    titles.add(tab.title)
                    urls.add("")
                }

                is WebTab -> {
                    types.add(TAB_TYPE_WEB)
                    titles.add(tab.title)
                    // Only base URLs are persisted; tokens never enter saved state.
                    urls.add(tab.baseUrl)
                }
            }
            closable[index] = tab.closable
        }
        outState.putStringArrayList(KEY_TAB_TYPES, types)
        outState.putStringArrayList(KEY_TAB_TITLES, titles)
        outState.putStringArrayList(KEY_TAB_URLS, urls)
        outState.putBooleanArray(KEY_TAB_CLOSABLE, closable)
        outState.putInt(KEY_ACTIVE_INDEX, activeTab?.let { tabs.indexOf(it) }?.takeIf { it >= 0 } ?: 0)
    }

    private fun setupListeners() {
        binding.connectButton.setOnClickListener { connectFromInput() }
        binding.engineStatus.setOnClickListener { DshEngine.retry() }
        binding.scanButton.setOnClickListener {
            if (!isConnecting) {
                scanLauncher.launch(
                    ScanOptions()
                        .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                        .setPrompt(getString(R.string.scan_hint))
                        .setBeepEnabled(false)
                        .setOrientationLocked(false)
                        .setBarcodeImageEnabled(false),
                )
            }
        }
        binding.addressInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                connectFromInput()
                true
            } else {
                false
            }
        }
        binding.addressInput.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    setAddressError(null)
                }
            },
        )
        binding.addressLayout.setEndIconOnClickListener { pasteFromClipboard() }
        binding.tabsButton.setOnClickListener { showTabSwitcher() }
        binding.settingsButton.setOnClickListener { openSettings() }
        binding.floatingBall.setOnClickListener { showActionSheet() }
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    handleBack()
                }
            },
        )
    }

    private fun restoreOrCreateTabs(state: Bundle?) {
        var restored = false
        var restoredActiveIndex = 0
        if (state != null) {
            val types = state.getStringArrayList(KEY_TAB_TYPES)
            val titles = state.getStringArrayList(KEY_TAB_TITLES)
            val urls = state.getStringArrayList(KEY_TAB_URLS)
            val closable = state.getBooleanArray(KEY_TAB_CLOSABLE)
            if (types != null && titles != null && urls != null &&
                types.size == titles.size && types.size == urls.size
            ) {
                for (index in types.indices) {
                    val title = titles.getOrElse(index) { "" }
                    when (types[index]) {
                        TAB_TYPE_HOME -> {
                            val isClosable = closable?.getOrNull(index) ?: true
                            tabs.add(
                                HomeTab(
                                    id = nextTabId++,
                                    title = title.ifBlank { getString(R.string.tab_home) },
                                    closable = isClosable,
                                ),
                            )
                        }

                        TAB_TYPE_WEB -> {
                            val baseUrl = urls.getOrNull(index).orEmpty()
                            if (!UrlTools.isHttpUrl(baseUrl)) continue
                            val web = createWebTab(baseUrl)
                            web.title = title.ifBlank { UrlTools.displayHost(baseUrl) }
                            tabs.add(web)
                            web.loadInitial(baseUrl)
                        }
                    }
                }
                restoredActiveIndex = state.getInt(KEY_ACTIVE_INDEX, 0)
                restored = tabs.isNotEmpty() && tabs.first() is HomeTab && !tabs.first().closable
            }
        }

        if (!restored) {
            tabs.filterIsInstance<WebTab>().forEach { tab ->
                binding.webContainer.removeView(tab.root)
                tab.destroy()
            }
            tabs.clear()
            defaultHome = HomeTab(
                id = nextTabId++,
                title = getString(R.string.tab_home),
                closable = false,
            )
            tabs.add(defaultHome)
            switchTab(defaultHome)
        } else {
            defaultHome = tabs.first() as HomeTab
            val targetIndex = restoredActiveIndex.coerceIn(0, tabs.lastIndex)
            switchTab(tabs[targetIndex])
        }
    }

    private fun createWebTab(baseUrl: String): WebTab {
        val tab = WebTab(
            id = nextTabId++,
            baseUrl = baseUrl,
            context = this,
            inflater = layoutInflater,
            callbacks = this,
        )
        binding.webContainer.addView(tab.root)
        return tab
    }

    private fun switchTab(target: BrowserTab) {
        val current = activeTab
        if (current === target) return

        if (current is HomeTab) {
            current.draft = binding.addressInput.text?.toString().orEmpty()
            hideKeyboard()
        }
        activeTab = target
        updateBallVisibility()

        if (target is HomeTab) {
            binding.homeScroll.isVisible = true
            binding.webContainer.isVisible = false
            tabs.filterIsInstance<WebTab>().forEach { tab ->
                tab.setVisible(false)
                tab.onPause()
            }
            binding.addressInput.setText(target.draft)
            binding.addressInput.setSelection(binding.addressInput.text?.length ?: 0)
            clearInputErrors()
        } else if (target is WebTab) {
            binding.homeScroll.isVisible = false
            binding.webContainer.isVisible = true
            tabs.filterIsInstance<WebTab>().forEach { tab ->
                val selected = tab === target
                tab.setVisible(selected)
                if (selected) tab.onResume() else tab.onPause()
            }
        }
    }

    private fun newTab() {
        val tab = HomeTab(
            id = nextTabId++,
            title = getString(R.string.tab_new),
            closable = true,
        )
        val insertAt = activeTab?.let { tabs.indexOf(it) }?.takeIf { it >= 0 }?.plus(1) ?: tabs.size
        tabs.add(insertAt, tab)
        switchTab(tab)
    }

    private fun goToDefaultHome() {
        if (activeTab !== defaultHome) {
            switchTab(defaultHome)
        }
    }

    private fun closeTab(tab: BrowserTab) {
        if (!tab.closable) return
        val index = tabs.indexOf(tab)
        if (index < 0) return
        if (tab is WebTab) {
            attachmentPicker.cancelForTab(tab.id)
        }
        if (tab === activeTab) {
            val next = tabs.getOrNull(index - 1)
                ?: tabs.getOrNull(index + 1)
                ?: defaultHome
            switchTab(next)
        }
        tabs.remove(tab)
        if (tab is WebTab) {
            binding.webContainer.removeView(tab.root)
            tab.destroy()
        }
    }

    private fun handleBack() {
        when (val active = activeTab) {
            is WebTab -> {
                if (active.webView.canGoBack()) {
                    active.webView.goBack()
                } else {
                    goToDefaultHome()
                }
            }

            is HomeTab -> {
                if (active === defaultHome) finish() else closeTab(active)
            }

            null -> finish()
        }
    }

    private fun showActionSheet() {
        val active = activeTab ?: return
        val items = mutableListOf<ActionSheetDialog.ActionItem>()
        if (active !== defaultHome) {
            items.add(
                ActionSheetDialog.ActionItem(
                    iconRes = R.drawable.ic_home,
                    label = getString(R.string.action_home),
                    onClick = { goToDefaultHome() },
                ),
            )
        }
        items.add(
            ActionSheetDialog.ActionItem(
                iconRes = R.drawable.ic_add,
                label = getString(R.string.action_new_tab),
                onClick = { newTab() },
            ),
        )
        items.add(
            ActionSheetDialog.ActionItem(
                iconRes = R.drawable.ic_tabs,
                label = getString(R.string.action_tabs),
                trailing = tabs.size.toString(),
                onClick = { showTabSwitcher() },
            ),
        )
        if (active is WebTab) {
            items.add(
                ActionSheetDialog.ActionItem(
                    iconRes = R.drawable.ic_refresh,
                    label = getString(R.string.action_refresh),
                    onClick = { active.reload() },
                ),
            )
        }
        if (active.closable) {
            items.add(
                ActionSheetDialog.ActionItem(
                    iconRes = R.drawable.ic_close,
                    label = getString(R.string.action_close_tab),
                    onClick = { closeTab(active) },
                ),
            )
        }
        items.add(
            ActionSheetDialog.ActionItem(
                iconRes = R.drawable.ic_settings,
                label = getString(R.string.action_settings),
                onClick = { openSettings() },
            ),
        )
        ActionSheetDialog(this, title = null, items = items).show()
    }

    private fun showTabSwitcher() {
        val active = activeTab ?: return
        TabSwitcherSheet(
            activity = this,
            tabs = tabs.toList(),
            activeTab = active,
            onSelect = { tab -> switchTab(tab) },
            onClose = { tab -> closeTab(tab) },
            onNewTab = { newTab() },
        ).show()
    }

    private fun openSettings() {
        settingsLauncher.launch(Intent(this, SettingsActivity::class.java))
    }

    private fun connectFromInput() {
        if (isConnecting) return
        val raw = binding.addressInput.text?.toString().orEmpty().trim()
        if (raw.isEmpty()) {
            setAddressError(getString(R.string.error_empty_address))
            return
        }
        val target = UrlTools.parseInput(raw)
        if (target == null) {
            setAddressError(getString(R.string.error_invalid_address))
            return
        }
        setAddressError(null)
        hideKeyboard()
        startConnection(target, activeTab as? HomeTab)
    }

    private fun pasteFromClipboard() {
        val clipboard = getSystemService(ClipboardManager::class.java)
        val clip = clipboard?.primaryClip
        val text = if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0).coerceToText(this)?.toString()
        } else {
            null
        }
        if (text.isNullOrBlank()) {
            Toast.makeText(this, R.string.toast_clipboard_empty, Toast.LENGTH_SHORT).show()
            return
        }
        binding.addressInput.setText(text.trim())
        binding.addressInput.setSelection(binding.addressInput.text?.length ?: 0)
    }

    private fun startConnection(target: UrlTools.Target, origin: HomeTab?) {
        if (isConnecting || !DshEngine.isReady()) return
        isConnecting = true
        updateConnectionControls()
        probeExecutor.execute {
            val result = DshProbe.probe(target.baseUrl)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                isConnecting = false
                updateConnectionControls()
                when (result) {
                    DshProbe.Result.Dsh -> onServerVerified(target, origin)
                    is DshProbe.Result.NotDsh -> showConnectionError(errorMessageFor(result.httpStatus))
                    is DshProbe.Result.Unreachable -> {
                        Log.w(TAG, "DSH probe failed: ${result.detail}")
                        showConnectionError(getString(R.string.error_unreachable))
                    }
                }
            }
        }
    }

    private fun updateConnectionControls() {
        binding.addressInput.isEnabled = engineReady
        binding.connectButton.isEnabled = engineReady && !isConnecting
        binding.scanButton.isEnabled = engineReady && !isConnecting
        binding.connectButton.setText(
            if (isConnecting) R.string.connect_checking else R.string.connect,
        )
    }

    private fun renderEngineState(state: DshEngine.State, progress: Int) {
        when (state) {
            DshEngine.State.PREPARING -> {
                binding.engineStatus.isVisible = true
                binding.engineStatus.isClickable = false
                binding.engineStatus.text = getString(R.string.engine_preparing, progress)
                binding.engineStatus.setTextColor(
                    ContextCompat.getColor(this, R.color.on_surface_variant),
                )
            }

            DshEngine.State.READY -> {
                binding.engineStatus.isVisible = false
                binding.engineStatus.isClickable = false
                if (!engineReady) {
                    engineReady = true
                    restoreOrCreateTabs(pendingState)
                    pendingState = null
                }
            }

            DshEngine.State.FAILED -> {
                binding.engineStatus.isVisible = true
                binding.engineStatus.isClickable = true
                binding.engineStatus.text = getString(R.string.engine_failed)
                binding.engineStatus.setTextColor(ContextCompat.getColor(this, R.color.error))
            }
        }
        updateConnectionControls()
    }

    private fun copyPendingTabState(outState: Bundle) {
        val state = pendingState ?: return
        state.getStringArrayList(KEY_TAB_TYPES)?.let {
            outState.putStringArrayList(KEY_TAB_TYPES, it)
        }
        state.getStringArrayList(KEY_TAB_TITLES)?.let {
            outState.putStringArrayList(KEY_TAB_TITLES, it)
        }
        state.getStringArrayList(KEY_TAB_URLS)?.let {
            outState.putStringArrayList(KEY_TAB_URLS, it)
        }
        state.getBooleanArray(KEY_TAB_CLOSABLE)?.let {
            outState.putBooleanArray(KEY_TAB_CLOSABLE, it)
        }
        outState.putInt(KEY_ACTIVE_INDEX, state.getInt(KEY_ACTIVE_INDEX, 0))
    }

    private fun errorMessageFor(httpStatus: Int): String = when {
        httpStatus == 403 -> getString(R.string.error_forbidden)
        httpStatus in 200..299 -> getString(R.string.error_not_dsh)
        else -> getString(R.string.error_http, httpStatus)
    }

    private fun showConnectionError(message: String) {
        if (activeTab is HomeTab) {
            setAddressError(message)
        } else {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        }
    }

    private fun onServerVerified(target: UrlTools.Target, origin: HomeTab?) {
        historyStore.touch(target.baseUrl)
        refreshHistory()
        setAddressError(null)
        // Do not retain login links (which may contain a token) in the input.
        binding.addressInput.setText("")
        origin?.draft = ""
        openWebTab(target, origin)
    }

    private fun openWebTab(target: UrlTools.Target, origin: HomeTab?) {
        val web = createWebTab(target.baseUrl)
        web.loadInitial(target.openUrl)
        val originIndex = origin?.let { tabs.indexOf(it) } ?: -1
        if (originIndex >= 0 && origin != null) {
            if (origin.closable) {
                tabs[originIndex] = web
            } else {
                tabs.add(originIndex + 1, web)
            }
        } else {
            val activeIndex = activeTab?.let { tabs.indexOf(it) } ?: -1
            val insertAt = if (activeIndex >= 0) activeIndex + 1 else tabs.size
            tabs.add(insertAt, web)
        }
        switchTab(web)
    }

    private fun refreshHistory() {
        val entries = historyStore.all()
        binding.historyContainer.removeAllViews()
        entries.forEachIndexed { index, entry ->
            if (index > 0) {
                val divider = View(this)
                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    resources.displayMetrics.density.toInt().coerceAtLeast(1),
                )
                params.marginStart = (16 * resources.displayMetrics.density).toInt()
                divider.layoutParams = params
                divider.setBackgroundColor(
                    MaterialColors.getColor(
                        binding.contentRoot,
                        com.google.android.material.R.attr.colorOutlineVariant,
                    ),
                )
                binding.historyContainer.addView(divider)
            }
            val row = ItemHistoryBinding.inflate(layoutInflater, binding.historyContainer, false)
            row.historyHost.text = UrlTools.displayHost(entry.url)
            row.historyTime.text = DateUtils.getRelativeTimeSpanString(
                entry.lastUsed,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS,
            )
            row.root.setOnClickListener {
                if (isConnecting) return@setOnClickListener
                setAddressError(null)
                hideKeyboard()
                startConnection(UrlTools.Target(entry.url, entry.url), activeTab as? HomeTab)
            }
            row.historyDelete.setOnClickListener {
                val removed = historyStore.remove(entry.url) ?: return@setOnClickListener
                refreshHistory()
                Snackbar.make(binding.contentRoot, R.string.history_removed, Snackbar.LENGTH_LONG)
                    .setAction(R.string.undo) {
                        historyStore.put(removed)
                        refreshHistory()
                    }
                    .show()
            }
            binding.historyContainer.addView(row.root)
        }
        binding.historyCard.isVisible = entries.isNotEmpty()
        binding.historyEmpty.isVisible = entries.isEmpty()
    }

    private fun clearInputErrors() {
        setAddressError(null)
    }

    private fun setAddressError(message: CharSequence?) {
        binding.addressLayout.error = message
        if (message.isNullOrEmpty()) {
            binding.addressLayout.isErrorEnabled = false
        }
    }

    private fun hideKeyboard() {
        val inputMethodManager = getSystemService(InputMethodManager::class.java)
        inputMethodManager?.hideSoftInputFromWindow(binding.contentRoot.windowToken, 0)
        binding.addressInput.clearFocus()
    }

    private fun updateBallVisibility() {
        binding.floatingBall.isVisible = activeTab is WebTab && !imeVisible
    }

    private fun openExternalUrl(url: String) {
        if (!UrlTools.isHttpUrl(url)) return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.toast_external_browser_missing, Toast.LENGTH_SHORT).show()
        }
    }

    private fun promptExternalLink(url: String) {
        if (!UrlTools.isHttpUrl(url)) return
        if (externalDialogShowing) return
        val now = SystemClock.elapsedRealtime()
        if (lastExternalUrl == url && now - lastExternalPromptAt < 1_000L) return
        externalDialogShowing = true
        lastExternalUrl = url
        lastExternalPromptAt = now
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.external_link_title)
            .setMessage(getString(R.string.external_link_message, url))
            .setNegativeButton(R.string.external_link_negative) { _, _ ->
                externalDialogShowing = false
            }
            .setPositiveButton(R.string.external_link_positive) { _, _ ->
                externalDialogShowing = false
                openExternalUrl(url)
            }
            .setOnCancelListener { externalDialogShowing = false }
            .show()
    }

    private fun recreateTabAfterRendererGone(tab: WebTab) {
        val index = tabs.indexOf(tab)
        if (index < 0) return
        val wasActive = tab === activeTab
        attachmentPicker.cancelForTab(tab.id)
        if (wasActive) {
            val next = tabs.getOrNull(index - 1)
                ?: tabs.getOrNull(index + 1)
                ?: defaultHome
            switchTab(next)
        }
        tabs.removeAt(index)
        binding.webContainer.removeView(tab.root)
        tab.destroy()
        val replacement = createWebTab(tab.baseUrl)
        replacement.title = tab.title
        tabs.add(index.coerceIn(0, tabs.size), replacement)
        replacement.loadInitial(tab.baseUrl)
        if (wasActive) {
            switchTab(replacement)
        } else {
            replacement.setVisible(false)
            replacement.onPause()
        }
    }

    override fun onExternalLink(tab: WebTab, url: String) {
        promptExternalLink(url)
    }

    override fun onBlockedLink(tab: WebTab, url: String) {
        Toast.makeText(this, R.string.toast_blocked_link, Toast.LENGTH_SHORT).show()
    }

    override fun onDownloadRequested(tab: WebTab, url: String) {
        Toast.makeText(this, R.string.toast_download_unsupported, Toast.LENGTH_SHORT).show()
    }

    override fun onFileChooser(
        tab: WebTab,
        callback: android.webkit.ValueCallback<Array<Uri>>,
        params: android.webkit.WebChromeClient.FileChooserParams,
    ) {
        attachmentPicker.open(tab.id, callback, params)
    }

    override fun onRendererGone(tab: WebTab) {
        binding.contentRoot.post { recreateTabAfterRendererGone(tab) }
    }

    companion object {
        private const val TAG = "MainActivity"
        private const val KEY_TAB_TYPES = "tab_types"
        private const val KEY_TAB_TITLES = "tab_titles"
        private const val KEY_TAB_URLS = "tab_urls"
        private const val KEY_TAB_CLOSABLE = "tab_closable"
        private const val KEY_ACTIVE_INDEX = "active_tab_index"
        private const val TAB_TYPE_HOME = "home"
        private const val TAB_TYPE_WEB = "web"
    }
}
