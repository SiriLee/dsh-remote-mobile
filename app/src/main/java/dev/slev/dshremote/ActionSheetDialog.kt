package dev.slev.dshremote

import android.view.View
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import com.google.android.material.bottomsheet.BottomSheetDialog
import dev.slev.dshremote.databinding.ItemSheetActionBinding
import dev.slev.dshremote.databinding.SheetActionBinding

/** Small modal bottom sheet presenting a list of icon + label actions. */
class ActionSheetDialog(
    private val activity: AppCompatActivity,
    private val title: String?,
    private val items: List<ActionItem>,
    private val onDismiss: (() -> Unit)? = null,
) {
    data class ActionItem(
        @param:DrawableRes val iconRes: Int,
        val label: String,
        val trailing: String? = null,
        val onClick: () -> Unit,
    )

    private var dialog: BottomSheetDialog? = null
    private var finishedByAction = false

    fun show() {
        val sheet = BottomSheetDialog(activity)
        val binding = SheetActionBinding.inflate(activity.layoutInflater)
        binding.sheetTitle.text = title
        binding.sheetTitle.isVisible = !title.isNullOrEmpty()

        items.forEach { item ->
            val row = ItemSheetActionBinding.inflate(activity.layoutInflater, binding.sheetContainer, false)
            row.actionIcon.setImageResource(item.iconRes)
            row.actionLabel.text = item.label
            if (item.trailing != null) {
                row.actionTrailing.text = item.trailing
                row.actionTrailing.isVisible = true
            }
            row.root.setOnClickListener {
                finishedByAction = true
                sheet.dismiss()
                item.onClick()
            }
            binding.sheetContainer.addView(row.root)
        }

        sheet.setContentView(binding.root)
        sheet.setOnDismissListener {
            if (dialog === sheet) dialog = null
            if (!finishedByAction) onDismiss?.invoke()
        }
        dialog = sheet
        sheet.show()
    }

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
    }
}
