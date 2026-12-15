package dev.slev.dshremote

import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.bottomsheet.BottomSheetDialog
import dev.slev.dshremote.databinding.ItemTabBinding
import dev.slev.dshremote.databinding.SheetTabsBinding

class TabSwitcherSheet(
    private val activity: AppCompatActivity,
    private val tabs: List<BrowserTab>,
    private val activeTab: BrowserTab,
    private val onSelect: (BrowserTab) -> Unit,
    private val onClose: (BrowserTab) -> Unit,
    private val onNewTab: () -> Unit,
) {
    private var dialog: BottomSheetDialog? = null

    fun show() {
        val sheet = BottomSheetDialog(activity)
        val binding = SheetTabsBinding.inflate(activity.layoutInflater)
        binding.sheetCloseButton.setOnClickListener { sheet.dismiss() }

        tabs.forEach { tab ->
            val row = ItemTabBinding.inflate(activity.layoutInflater, binding.tabContainer, false)
            row.tabTitle.text = tab.title.ifBlank { activity.getString(R.string.tab_home) }
            row.tabSubtitle.text = when (tab) {
                is WebTab -> UrlTools.displayHost(tab.baseUrl)
                is HomeTab -> activity.getString(R.string.tab_home_subtitle)
            }
            row.root.clipToOutline = true
            if (tab === activeTab) {
                row.root.setBackgroundResource(R.drawable.bg_tab_active)
            }
            row.root.setOnClickListener {
                sheet.dismiss()
                onSelect(tab)
            }
            row.tabClose.visibility = if (tab.closable) View.VISIBLE else View.GONE
            row.tabClose.setOnClickListener {
                sheet.dismiss()
                onClose(tab)
            }
            binding.tabContainer.addView(row.root)
        }

        binding.newTabButton.setOnClickListener {
            sheet.dismiss()
            onNewTab()
        }

        sheet.setContentView(binding.root)
        sheet.setOnDismissListener { if (dialog === sheet) dialog = null }
        dialog = sheet
        sheet.show()
    }

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
    }
}
