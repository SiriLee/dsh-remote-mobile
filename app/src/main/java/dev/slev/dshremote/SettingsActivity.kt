package dev.slev.dshremote

import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dev.slev.dshremote.databinding.ActivitySettingsBinding

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var prefs: AppPrefs
    private lateinit var history: HistoryStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        prefs = AppPrefs(this)
        history = HistoryStore(this)

        ViewCompat.setOnApplyWindowInsetsListener(binding.settingsRoot) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )
            view.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = bars.bottom)
            insets
        }

        binding.experienceCard.clipToOutline = true
        binding.dataCard.clipToOutline = true

        binding.backButton.setOnClickListener { finish() }
        binding.versionText.text = getString(R.string.settings_version, BuildConfig.VERSION_NAME)

        binding.keepScreenOnSwitch.isChecked = prefs.keepScreenOn
        binding.keepScreenOnSwitch.setOnCheckedChangeListener { _, checked ->
            prefs.keepScreenOn = checked
            applyKeepScreenOn()
        }

        binding.clearHistoryRow.setOnClickListener { confirmClearHistory() }
        binding.clearLoginRow.setOnClickListener { confirmClearLogin() }
    }

    override fun onResume() {
        super.onResume()
        applyKeepScreenOn()
    }

    private fun applyKeepScreenOn() {
        window.decorView.keepScreenOn = prefs.keepScreenOn
    }

    private fun confirmClearHistory() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.confirm_clear_history_title)
            .setMessage(R.string.confirm_clear_history_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.clear) { _, _ ->
                history.clear()
                Toast.makeText(this, R.string.toast_history_cleared, Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun confirmClearLogin() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.confirm_clear_login_title)
            .setMessage(R.string.confirm_clear_login_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.clear) { _, _ -> clearLoginState() }
            .show()
    }

    private fun clearLoginState() {
        if (!DshEngine.isReady()) {
            Toast.makeText(this, R.string.engine_not_ready, Toast.LENGTH_SHORT).show()
            return
        }
        WebStorage.getInstance().deleteAllData()
        CookieManager.getInstance().removeAllCookies {
            CookieManager.getInstance().flush()
            setResult(RESULT_OK)
            Toast.makeText(this, R.string.toast_login_cleared, Toast.LENGTH_SHORT).show()
        }
    }
}
