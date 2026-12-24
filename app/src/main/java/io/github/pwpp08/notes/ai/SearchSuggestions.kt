package io.github.pwpp08.notes.ai

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Google asks for its search suggestions to be shown exactly as sent, so this is a small web
 * view. It runs no scripts and loads nothing; links open in the browser.
 */
@Composable
fun SearchSuggestions(html: String) = AndroidView(
    modifier = Modifier.fillMaxWidth().height(56.dp),
    factory = { context ->
        WebView(context).apply {
            setBackgroundColor(Color.TRANSPARENT)
            settings.javaScriptEnabled = false
            settings.blockNetworkLoads = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (request.url.scheme == "https") try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, request.url))
                    } catch (_: ActivityNotFoundException) {
                        // No browser on this tablet.
                    }
                    return true
                }
            }
        }
    },
    update = { it.loadDataWithBaseURL(null, html, "text/html", "utf-8", null) },
)
