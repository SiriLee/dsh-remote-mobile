package dev.slev.dshremote

sealed interface BrowserTab {
    val id: Long
    var title: String
    val closable: Boolean
}

class HomeTab(
    override val id: Long,
    override var title: String,
    override val closable: Boolean,
    var draft: String = "",
) : BrowserTab
