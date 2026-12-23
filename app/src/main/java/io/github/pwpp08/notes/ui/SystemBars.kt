package io.github.pwpp08.notes.ui

import android.app.Activity
import android.view.WindowInsetsController
import android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
import android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView

/** Keeps the clock and battery readable when the app's theme differs from the tablet's. */
@Composable
fun SystemBars(dark: Boolean) {
    val view = LocalView.current
    SideEffect {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@SideEffect
        val controller: WindowInsetsController? = (view.context as? Activity)?.window?.insetsController
        val bars = APPEARANCE_LIGHT_STATUS_BARS or APPEARANCE_LIGHT_NAVIGATION_BARS
        controller?.setSystemBarsAppearance(if (dark) 0 else bars, bars)
    }
}
