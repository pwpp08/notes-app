package io.github.pwpp08.notes.ui.widgets

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.DocWidgets
import io.github.pwpp08.notes.data.WidgetKind
import io.github.pwpp08.notes.data.WidgetRow
import io.github.pwpp08.notes.settings.LocalSettings
import io.github.pwpp08.notes.settings.Videos
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

/**
 * A small browser. The sites are shown as they are, ads and all: YouTube's terms and those of
 * most others allow looking at them, not changing them.
 */
@Composable
fun WebWidget(widgets: DocWidgets, row: WidgetRow) {
    val youTube = row.kind == WidgetKind.YouTube
    val web = remember { WebState(row.url ?: if (youTube) Address.YOUTUBE else Address.BROWSER) { url -> widgets.change(row.id) { it.copy(url = url) } } }
    val context = LocalContext.current
    val settings = LocalSettings.current
    val app = Videos.appFor(context, settings)
    web.onVideo = { Videos.open(context, settings, it) }
    BackHandler(web.full) { web.leaveFull() }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { web.view?.onPause() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (row.shown) web.view?.onResume() }
    // Put away, a video stops and a page waits where it was.
    LaunchedEffect(row.shown) { if (row.shown) web.view?.onResume() else web.view?.onPause() }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(R.drawable.ic_arrow_left, tr("Back"), { web.goBack() }, tint = if (web.back) colors.ink else colors.disabled, iconSize = 18.dp)
            IconButton(R.drawable.ic_arrow_right, tr("Forward"), { web.goForward() }, tint = if (web.forward) colors.ink else colors.disabled, iconSize = 18.dp)
            AddressField(web, row, youTube, Modifier.weight(1f))
            if (app != null && Videos.isYouTube(web.url)) {
                IconButton(R.drawable.ic_square_arrow_out_up_right, tr("Open in {0}", Videos.nameOf(app)), { web.onVideo(web.url) }, iconSize = 18.dp)
            }
            IconButton(R.drawable.ic_rotate_cw, tr("Load again"), { web.retry() }, iconSize = 18.dp)
        }
        Box(Modifier.fillMaxWidth().height(2.dp)) {
            if (web.progress < 1) Box(Modifier.fillMaxWidth(web.progress).fillMaxHeight().background(row.color.color()))
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AndroidView({ web.make(it) }, Modifier.fillMaxSize(), onRelease = { web.release() })
            if (web.failed) Column(
                Modifier.fillMaxSize().background(colors.surface),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Txt(tr("This page did not load."), style = NotesType.bodyStrong)
                Txt(tr("Check the connection and try again."), style = NotesType.caption, color = colors.ink3)
                Button(tr("Try again"), { web.retry() })
            }
        }
    }
}

@Composable
private fun AddressField(web: WebState, row: WidgetRow, youTube: Boolean, modifier: Modifier) {
    val focus = LocalFocusManager.current
    var typed by remember { mutableStateOf<TextFieldValue?>(null) }
    val hint = if (youTube) tr("Search YouTube") else tr("Search or type an address")
    BasicTextField(
        typed ?: TextFieldValue(if (youTube) "" else Address.site(web.url)), { if (typed != null) typed = it },
        modifier.semantics { contentDescription = hint }.onFocusChanged {
            typed = when {
                !it.isFocused -> null
                typed != null -> typed
                youTube -> TextFieldValue("")
                else -> TextFieldValue(web.url, TextRange(0, web.url.length))
            }
        },
        singleLine = true,
        textStyle = NotesType.caption.copy(color = colors.ink),
        cursorBrush = SolidColor(colors.blue),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = {
            typed?.text?.takeIf { it.isNotBlank() }?.let { web.go(Address.of(it, youTube)) }
            focus.clearFocus()
        }),
        decorationBox = { input ->
            Box(
                Modifier.height(48.dp).padding(vertical = 8.dp).background(row.color.soft(), NotesShapes.button).padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (typed?.text.isNullOrEmpty() && (youTube || typed != null)) Txt(hint, style = NotesType.caption, color = colors.ink3)
                input()
            }
        },
    )
}

/** The web view and what its toolbar needs to know. */
private class WebState(start: String, private val onUrl: (String) -> Unit) {
    var view: WebView? = null
        private set
    var url by mutableStateOf(start)
        private set
    var back by mutableStateOf(false)
        private set
    var forward by mutableStateOf(false)
        private set
    var progress by mutableFloatStateOf(1f)
        private set
    var failed by mutableStateOf(false)
        private set
    var full by mutableStateOf(false)
        private set

    /** Offers a video to another app. True when it was taken. */
    var onVideo: (String) -> Boolean = { false }

    /** The page a widget opens with stays here, or opening a document would start another app. */
    private var begun = false

    /** Back and forward show what was here before, without handing it over again. */
    private var stepping = false

    fun goBack() {
        val view = view?.takeIf { it.canGoBack() } ?: return
        stepping = true
        view.goBack()
    }

    fun goForward() {
        val view = view?.takeIf { it.canGoForward() } ?: return
        stepping = true
        view.goForward()
    }

    private var leaving: WebChromeClient.CustomViewCallback? = null

    fun go(to: String) {
        failed = false
        view?.loadUrl(to)
    }

    fun retry() = go(url)

    fun leaveFull() {
        leaving?.onCustomViewHidden()
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun make(context: Context): FrameLayout {
        val frame = FrameLayout(context)
        val web = WebView(context)
        view = web
        frame.addView(web, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            builtInZoomControls = true
            displayZoomControls = false
            // Web pages get no way to the files on the tablet.
            allowFileAccess = false
            allowContentAccess = false
            // A widget is about as wide as a phone, so it asks for the sites made for phones.
            if ("Mobile" !in userAgentString) userAgentString = userAgentString.replace(" Safari/", " Mobile Safari/")
        }
        web.webViewClient = object : WebViewClient() {
            // Links into other apps stay closed; everything else opens here.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (request.url.scheme != "https" && request.url.scheme != "http") return true
                val to = request.url.toString()
                return begun && request.isForMainFrame && Videos.isVideo(to) && onVideo(to)
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                failed = false
            }

            override fun doUpdateVisitedHistory(view: WebView, now: String, isReload: Boolean) {
                back = view.canGoBack()
                forward = view.canGoForward()
                // YouTube changes its pages itself, so a tapped video shows up only here.
                val tapped = begun && !stepping && !isReload && now != url && Videos.isVideo(now)
                begun = true
                stepping = false
                if (tapped && onVideo(now)) {
                    // The web view is still busy with this change, and would not go back yet.
                    view.post(::goBack)
                    return
                }
                if (now.startsWith("http")) {
                    url = now
                    onUrl(now)
                }
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) failed = true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            private var shown: View? = null

            override fun onProgressChanged(view: WebView, now: Int) {
                progress = now / 100f
            }

            /** A video's full screen fills the widget, not the tablet, so there is still a page to write on. */
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                shown = view
                leaving = callback
                full = true
                web.visibility = View.INVISIBLE
                frame.addView(view, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            }

            override fun onHideCustomView() {
                shown?.let(frame::removeView)
                shown = null
                leaving = null
                full = false
                web.visibility = View.VISIBLE
            }
        }
        web.loadUrl(url)
        return frame
    }

    fun release() {
        view?.apply {
            stopLoading()
            (parent as? FrameLayout)?.removeView(this)
            destroy()
        }
        view = null
    }
}
