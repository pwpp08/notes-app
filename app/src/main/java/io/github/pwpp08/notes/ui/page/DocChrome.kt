package io.github.pwpp08.notes.ui.page

import androidx.compose.runtime.compositionLocalOf

/**
 * What an open document needs from the app around it. A notebook or canvas hides the sidebar, tabs
 * and header so that only the toolbar is left, and the way out is under its More tools button.
 */
class DocChrome(
    val showHeader: Boolean,
    /** Null where the header is never there, as on a phone. */
    val onToggleHeader: (() -> Unit)?,
    val onBack: (() -> Unit)?,
    /** Names where Back leads, when it is a document that this one was opened from. */
    val backLabel: String?,
    val onHome: () -> Unit,
)

internal val LocalDocChrome = compositionLocalOf<DocChrome?> { null }
