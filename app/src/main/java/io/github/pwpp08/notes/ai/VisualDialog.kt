package io.github.pwpp08.notes.ai

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color as AndroidColor
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

/**
 * Generates and displays an SVG infographic restyle, interactive cutaway diagram,
 * or 3D Three.js visual from a circled sketch inside a sandboxed WebView.
 */
@Composable
fun VisualDialog(
    tutor: Tutor,
    doc: Doc,
    picture: ByteArray,
    initialStyle: VisualStyle,
    onStyleChange: (VisualStyle) -> Unit = {},
    onClose: () -> Unit,
) = NotesDialog(tr("Diagram studio"), onClose) {
    val context = LocalContext.current
    val quota = remember(context) { DailyQuota(context) }
    var remaining by remember { mutableIntStateOf(quota.remaining()) }
    var kind by remember { mutableStateOf(VisualKind.Infographic) }
    var style by remember { mutableStateOf(initialStyle) }
    var code by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<TutorProblem?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var copied by remember { mutableStateOf(false) }

    val paperHex = "#FFFFFF"
    val inkHex = "#171717"
    val accentHex = when (style) {
        VisualStyle.Biology -> "#1E7F4F"
        VisualStyle.Physics -> "#2563EB"
        VisualStyle.Chemistry -> "#B45309"
        VisualStyle.Technical -> "#334155"
        VisualStyle.Minimal -> "#171717"
    }

    LaunchedEffect(kind, style, attempt) {
        code = null
        problem = null
        copied = false
        val prompt = when (kind) {
            VisualKind.Infographic -> infographicPrompt(style, accentHex = accentHex, paperHex = paperHex, inkHex = inkHex)
            VisualKind.Diagram2D -> anatomyPrompt(style, mode3d = false)
            VisualKind.Visual3D -> anatomyPrompt(style, mode3d = true)
        }
        try {
            val raw = if (kind == VisualKind.Visual3D || kind == VisualKind.Diagram2D) {
                tutor.generateVisualWithFallback(picture, prompt, context = doc.name, quota = quota)
            } else {
                tutor.generateVisual(picture, prompt, context = doc.name)
            }
            remaining = quota.remaining()
            code = extractCodeBlock(raw, kind)
        } catch (e: TutorProblem) {
            problem = e
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Txt(
            tr("{0} / {1} high-reasoning credits left today (resets midnight PT)", remaining, quota.limit),
            style = NotesType.caption,
            color = colors.ink3,
        )
        // Kind selector: Restyle (SVG), Diagram (2D cutaway), 3D (Three.js OrbitControls)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (option in VisualKind.entries) {
                StyleChip(option.label, option == kind) { kind = option }
            }
        }
        // Per-notebook visual style selector
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (option in VisualStyle.entries) {
                StyleChip(option.label, option == style) {
                    style = option
                    onStyleChange(option)
                }
            }
        }

        // Sandboxed preview box
        val ready = code
        val failed = problem
        Box(
            Modifier.fillMaxWidth().height(320.dp).clip(NotesShapes.control)
                .background(colors.panel)
                .border(1.dp, colors.line, NotesShapes.control),
            contentAlignment = Alignment.Center,
        ) {
            when {
                failed != null -> Column(
                    Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Txt(failed.message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, maxLines = 5)
                }
                ready == null -> Txt(
                    when (kind) {
                        VisualKind.Infographic -> tr("Restyling diagram\u2026")
                        VisualKind.Diagram2D -> tr("Building interactive diagram\u2026")
                        VisualKind.Visual3D -> tr("Building 3D visual\u2026")
                    },
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = colors.ink3,
                )
                else -> {
                    val html = remember(ready, kind) {
                        if (kind == VisualKind.Infographic && !ready.trimStart().startsWith("<html", ignoreCase = true) && !ready.trimStart().startsWith("<!doctype", ignoreCase = true)) {
                            wrapSvgHtml(ready, backgroundHex = paperHex, inkHex = inkHex)
                        } else {
                            ready
                        }
                    }
                    SandboxedVisualWebView(
                        html = html,
                        allowThreeJsCdn = kind == VisualKind.Visual3D,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        AnimatedVisibility(visible = copied, enter = fadeIn(), exit = fadeOut()) {
            Txt(tr("Code copied to clipboard."), style = NotesType.caption, color = colors.ink3)
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (ready != null) {
                Box(
                    Modifier.weight(1f).heightIn(min = 44.dp).clip(NotesShapes.control)
                        .background(colors.surface)
                        .border(1.dp, colors.line, NotesShapes.control)
                        .clickable(role = Role.Button) {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("Notely diagram", ready))
                            copied = true
                        }.padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Txt(if (copied) tr("Copied") else tr("Copy code"), style = NotesType.caption, color = colors.ink)
                }
            }
            Box(Modifier.weight(1f)) {
                WideButton(if (failed != null) tr("Try again") else tr("Regenerate"), { attempt++ })
            }
        }
    }
}

@Composable
private fun StyleChip(label: String, on: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (on) colors.panel else colors.surface, label = "chipBg")
    val border by animateColorAsState(if (on) colors.ink2 else colors.line, label = "chipBorder")
    Box(
        Modifier.heightIn(min = 36.dp).clip(NotesShapes.button)
            .background(bg)
            .border(if (on) 1.5.dp else 1.dp, border, NotesShapes.button)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { selected = on }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Txt(label, style = NotesType.caption, color = if (on) colors.ink else colors.ink2)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun SandboxedVisualWebView(
    html: String,
    allowThreeJsCdn: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val webView = remember {
        WebView(context).apply {
            setBackgroundColor(AndroidColor.WHITE)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = false
                allowFileAccess = false
                allowContentAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                builtInZoomControls = true
                displayZoomControls = false
                useWideViewPort = true
                loadWithOverviewMode = true
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
            }
        }
    }
    DisposableEffect(webView) {
        onDispose { webView.destroy() }
    }
    AndroidView(
        factory = { webView },
        update = { view ->
            val baseUrl = if (allowThreeJsCdn) "https://unpkg.com/" else null
            val key = "$baseUrl\n$html"
            if (view.tag != key) {
                view.tag = key
                view.loadDataWithBaseURL(baseUrl, html, "text/html", "utf-8", null)
            }
        },
        modifier = modifier,
    )
}
