package io.github.pwpp08.notes.ai

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.pwpp08.notes.words.tr

/** What kind of generated visual to ask the tutor for. */
enum class VisualKind {
    Infographic,
    Diagram2D,
    Visual3D,
    ;

    val label: String
        get() = when (this) {
            Infographic -> tr("Restyle")
            Diagram2D -> tr("Diagram")
            Visual3D -> tr("3D")
        }
}

/** Per-notebook visual style preset for restyled sketches and diagrams. */
enum class VisualStyle(val promptHint: String) {
    Biology(
        "clean textbook biology diagram, soft muted organic colors, crisp dark outlines, clear anatomical leader lines and labels",
    ),
    Physics(
        "clean physics schematic, vector force arrows, dashed reference axes, geometric precision, minimal palette",
    ),
    Chemistry(
        "clean chemistry diagram, crisp molecular bonds, orbital or reaction flow arrows, uniform label typography",
    ),
    Technical(
        "clean engineering blueprint or CAD cutaway, fine hairline strokes, orthographic clarity, technical callouts",
    ),
    Minimal(
        "minimal monochrome editorial diagram, black and gray strokes on a clean background, maximum readability, zero clutter",
    ),
    ;

    val label: String
        get() = when (this) {
            Biology -> tr("Biology")
            Physics -> tr("Physics")
            Chemistry -> tr("Chemistry")
            Technical -> tr("Technical")
            Minimal -> tr("Minimal")
        }

    companion object {
        fun of(name: String?): VisualStyle = entries.firstOrNull { it.name == name } ?: Minimal
    }
}

/** Saves the chosen [VisualStyle] for each notebook without needing a database migration. */
class VisualStyleStore(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("visual_styles", Context.MODE_PRIVATE))

    fun get(docId: String): VisualStyle = VisualStyle.of(prefs.getString(docId, null))

    fun set(docId: String, style: VisualStyle) {
        prefs.edit { putString(docId, style.name) }
    }
}

/** Prompt asking for a single clean self-contained SVG restyle of a hand-drawn sketch. */
fun infographicPrompt(
    style: VisualStyle,
    accentHex: String = "#2563EB",
    paperHex: String = "#FFFFFF",
    inkHex: String = "#171717",
): String = buildString {
    append("Redraw the hand-drawn sketch in this image as a single crisp, self-contained inline <svg> diagram. ")
    append("Style: ${style.promptHint}. ")
    append("Palette: background $paperHex, primary strokes/text $inkHex, subtle accent $accentHex (use muted tints derived from these). ")
    append("Use clean vector shapes, smooth Bezier curves, balanced spacing, a responsive viewBox, and legible sans-serif labels matching any labels visible in the sketch. ")
    append("Include a subtle title if clear from the sketch. ")
    append("Return ONLY the <svg>...</svg> markup with no extra explanation.")
}

/**
 * Prompt for anatomy-style interactive cutaway diagrams (2D SVG/HTML) or 3D models (Three.js + OrbitControls).
 * Outputs a single self-contained HTML document safe to display in a sandboxed WebView.
 */
fun anatomyPrompt(style: VisualStyle, mode3d: Boolean): String = buildString {
    if (mode3d) {
        append("Build a single self-contained HTML document showing an interactive 3D model of the subject sketched in this image. ")
        append("Use Three.js and OrbitControls from https://unpkg.com/three@0.160.0/build/three.min.js and https://unpkg.com/three@0.160.0/examples/js/controls/OrbitControls.js (or simple ES module importmap from unpkg). ")
        append("Style: ${style.promptHint}. ")
        append("Requirements: clean light neutral background, soft ambient + directional lighting, smooth drag-to-orbit and pinch/scroll zoom, anatomically or structurally accurate layered geometry, and clickable or hoverable HTML callout labels with a compact legend toggle. ")
        append("Return ONLY the complete <!doctype html>...</html> document with no surrounding prose.")
    } else {
        append("Build a single self-contained HTML document featuring an interactive layered cutaway SVG diagram of the subject sketched in this image. ")
        append("Style: ${style.promptHint}. ")
        append("Requirements: crisp vector SVG with explicit viewBox, distinct labeled layers or parts with leader lines, interactive hover/tap highlight that displays a short plain-language tooltip for each part, and a subtle layer-reset control. ")
        append("Keep CSS and JS inline with no external dependencies. ")
        append("Return ONLY the complete <!doctype html>...</html> document with no surrounding prose.")
    }
}

private val FENCED_BLOCK = Regex("```(?:svg|html|xml)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
private val SVG_BLOCK = Regex("<svg\\b[\\s\\S]*?</svg>", RegexOption.IGNORE_CASE)
private val HTML_BLOCK = Regex("(?:<!doctype html[^>]*>[\\s\\S]*?)?<html\\b[\\s\\S]*?</html>", RegexOption.IGNORE_CASE)

/** Extracts clean SVG or HTML markup from an LLM reply, stripping markdown code fences if present. */
fun extractCodeBlock(response: String, kind: VisualKind): String {
    val trimmed = response.trim()
    val candidate = FENCED_BLOCK.find(trimmed)?.groupValues?.get(1)?.trim() ?: trimmed
    return when (kind) {
        VisualKind.Infographic -> SVG_BLOCK.find(candidate)?.value?.trim()
            ?: SVG_BLOCK.find(trimmed)?.value?.trim()
            ?: candidate
        VisualKind.Diagram2D, VisualKind.Visual3D -> HTML_BLOCK.find(candidate)?.value?.trim()
            ?: HTML_BLOCK.find(trimmed)?.value?.trim()
            ?: SVG_BLOCK.find(candidate)?.value?.trim()?.let { wrapSvgHtml(it) }
            ?: candidate
    }
}

/** Wraps a raw SVG string inside a responsive, centered HTML document suitable for a sandboxed WebView. */
fun wrapSvgHtml(
    svg: String,
    backgroundHex: String = "#FFFFFF",
    inkHex: String = "#171717",
): String = """
<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=4.0, user-scalable=yes" />
<style>
  html, body {
    margin: 0;
    padding: 0;
    width: 100%;
    height: 100%;
    background: $backgroundHex;
    color: $inkHex;
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    display: flex;
    align-items: center;
    justify-content: center;
    overflow: hidden;
  }
  svg {
    max-width: 100%;
    max-height: 100%;
    width: auto;
    height: auto;
    display: block;
    padding: 12px;
    box-sizing: border-box;
  }
</style>
</head>
<body>
$svg
</body>
</html>
""".trimIndent()
