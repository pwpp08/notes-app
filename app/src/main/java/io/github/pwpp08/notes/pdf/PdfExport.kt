package io.github.pwpp08.notes.pdf

import android.graphics.Paint
import io.github.pwpp08.notes.style.prints
import io.github.pwpp08.notes.style.Print
import io.github.pwpp08.notes.style.Template
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.ink.geometry.MutableVec
import com.tom_roush.harmony.awt.AWTColor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.blend.BlendMode
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.Link
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.Sticky
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.Tape
import io.github.pwpp08.notes.data.Words
import io.github.pwpp08.notes.data.extra
import io.github.pwpp08.notes.data.layer
import io.github.pwpp08.notes.data.stacking
import io.github.pwpp08.notes.digital.Digital
import io.github.pwpp08.notes.digital.DigitalLook
import io.github.pwpp08.notes.digital.DigitalPainter
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.FOLD_SHADE
import io.github.pwpp08.notes.ui.page.Layers
import io.github.pwpp08.notes.ui.page.Leaf
import io.github.pwpp08.notes.ui.page.Mark
import io.github.pwpp08.notes.ui.page.TextPainter
import io.github.pwpp08.notes.ui.page.corner
import io.github.pwpp08.notes.ui.page.wholeOf
import java.io.File
import java.io.OutputStream
import kotlin.math.hypot

/**
 * From page units to the PDF's own measure. [crop] is what is shown of the page there, whose
 * origin is at the bottom and which may be shown turned by [turn] degrees; ours starts at the
 * top left of the page as it is seen. [width] and [height] are the page's size in page units.
 */
fun toPdf(crop: Bounds, turn: Int, width: Float, height: Float): Affine {
    val across = crop.right - crop.left
    val along = crop.bottom - crop.top
    // "top" of the crop is its lower edge, since the PDF counts upwards.
    return when (turn.mod(360)) {
        90 -> Affine(0f, across / height, crop.left, along / width, 0f, crop.top)
        180 -> Affine(-across / width, 0f, crop.right, 0f, along / height, crop.top)
        270 -> Affine(0f, -across / height, crop.right, -along / width, 0f, crop.bottom)
        else -> Affine(across / width, 0f, crop.left, 0f, -along / height, crop.bottom)
    }
}

/**
 * Writes a document as a PDF for other apps. PDF pages stay what they are, with their text and
 * links; ink is added as shapes, so it is sharp at any size. Always dark ink on white paper.
 */
class PdfExport(private val context: Context, private val images: File) {
    private val tables by lazy { DigitalPainter(context) }
    private val texts by lazy { TextPainter(ResourcesCompat.getFont(context, R.font.space_grotesk)) }

    /** How see-through ink is, written once for all strokes that share it. */
    private val looks = mutableMapOf<Pair<Int, Boolean>, PDExtendedGraphicsState>()

    /** Once for each export. [source] is the PDF the document was made from, if any. */
    fun write(contents: InkStore.Contents, source: File?, margins: Boolean, plain: Paper, to: OutputStream) {
        PDFBoxResourceLoader.init(context)
        val memory = MemoryUsageSetting.setupTempFileOnly().setTempDir(context.cacheDir)
        val strokes = contents.strokes.groupBy { it.pageId }
        val items = contents.items.groupBy { it.pageId }
        val pdf = if (source != null) PDDocument.load(source, memory) else PDDocument(memory)
        pdf.use {
            if (pdf.isEncrypted) pdf.isAllSecurityToBeRemoved = true
            val originals = pdf.pages.toList()
            val used = mutableSetOf<Int>()
            val pages = Leaf.laidOut(contents.pages).map { leaf ->
                val page = leaf.page
                val at = page.pdfPage?.takeIf { it in originals.indices }
                val sheet = when {
                    at == null -> PDPage(PDRectangle(leaf.width * POINTS, leaf.height * POINTS))
                    used.add(at) -> originals[at]
                    // The same page twice needs a page of its own to write on.
                    else -> PDPage(COSDictionary(originals[at].cosObject))
                }
                // Inherited values would be lost when the page moves within the file.
                if (at != null) {
                    sheet.resources = sheet.resources
                    sheet.mediaBox = sheet.mediaBox
                    sheet.cropBox = sheet.cropBox
                    sheet.rotation = sheet.rotation
                }
                draw(
                    pdf, sheet, leaf, if (at == null) page.paper ?: plain else null, if (margins) page.margin ?: 0f else 0f,
                    items[page.id].orEmpty(), strokes[page.id].orEmpty(),
                )
                sheet
            }
            for (page in originals) pdf.pages.remove(page)
            for (page in pages) pdf.addPage(page)
            pdf.save(to)
        }
    }

    private fun draw(
        pdf: PDDocument, sheet: PDPage, leaf: Leaf, paper: Paper?, margin: Float, items: List<PlacedItem>, strokes: List<StrokeRow>,
    ) {
        if (margin == 0f && paper == null && items.isEmpty() && strokes.isEmpty()) return
        val crop = sheet.cropBox.run { Bounds(lowerLeftX, lowerLeftY, upperRightX, upperRightY) }
        val place = toPdf(crop, sheet.rotation, leaf.width, leaf.height)
        val whole = Bounds(-margin, 0f, leaf.width + margin, leaf.height)
        if (margin > 0) {
            val box = whole.after(place).run { PDRectangle(left, top, right - left, bottom - top) }
            sheet.mediaBox = box
            sheet.cropBox = box
            // These may not be larger than the page, and describe the page as it was.
            for (name in listOf("TrimBox", "BleedBox", "ArtBox")) sheet.cosObject.removeItem(COSName.getPDFName(name))
        }
        PDPageContentStream(pdf, sheet, PDPageContentStream.AppendMode.APPEND, true, true).use { out ->
            out.transform(Matrix(place.a, place.d, place.b, place.e, place.c, place.f))
            out.addRect(whole.left, whole.top, whole.right - whole.left, whole.bottom - whole.top)
            out.clip()
            if (margin > 0) {
                // Printers' marks may lie outside what was shown of the page.
                out.setNonStrokingColor(AWTColor(255, 255, 255))
                out.addRect(-margin, 0f, margin, leaf.height)
                out.addRect(leaf.width, 0f, margin, leaf.height)
                out.fill()
            }
            val template = Template.of(leaf.page.template)
            if (paper != null && template != null) print(out, template, leaf.width, leaf.height)
            else if (paper != null) print(out, paper, whole)
            for (item in items) if (item.layer == 0) picture(pdf, out, item)
            val marks = strokes.map { Mark.of(it, Color.BLACK) }.sortedWith(compareBy({ it.row.kind == StrokeKind.Pen }, { it.row.z }))
            val layers = Layers(items.sortedWith(stacking), marks)
            for (mark in layers.page) ink(out, mark)
            // Tape is for studying in the app, so what it hides is in the PDF.
            for (item in layers.over) when (val extra = item.extra) {
                is Sticky -> {
                    note(out, item, extra)
                    for (mark in layers.on(item.id)) ink(out, mark)
                }
                is Link -> {
                    out.setNonStrokingColor(AWTColor(0x00, 0x88, 0xFF))
                    shape(out, item, listOf(0f to item.height - 2, item.width to item.height - 2, item.width to item.height, 0f to item.height))
                }
                is Words -> picture(pdf, out, item)
                is Tape, null -> Unit
            }
        }
    }

    /** The same print as on the screen. Words go in as shapes, which every language survives. */
    private fun print(out: PDPageContentStream, template: Template, width: Float, height: Float) {
        val font = ResourcesCompat.getFont(context, R.font.space_grotesk)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = font }
        out.setLineWidth(1f)
        for (p in prints(template, width, height)) when (p) {
            is Print.Line -> {
                out.setStrokingColor(if (p.strong || template != Template.Graph && template != Template.Fine) dots else squares)
                out.moveTo(p.x0, p.y0)
                out.lineTo(p.x1, p.y1)
                out.stroke()
            }
            is Print.Shade -> {
                out.setNonStrokingColor(squares)
                out.addRect(p.left, p.top, p.right - p.left, p.bottom - p.top)
                out.fill()
            }
            is Print.Words -> {
                text.textSize = p.size
                val shape = android.graphics.Path()
                text.getTextPath(p.text, 0, p.text.length, p.x, p.y, shape)
                // Triples of how far along, x and y. A contour ends where the pen jumps without getting further.
                val points = shape.approximate(0.05f)
                out.setNonStrokingColor(AWTColor(0x6E, 0x6E, 0x73))
                for (i in points.indices step 3) {
                    if (i == 0 || points[i] == points[i - 3]) out.moveTo(points[i + 1], points[i + 2]) else out.lineTo(points[i + 1], points[i + 2])
                }
                out.fillEvenOdd()
            }
        }
    }

    private fun print(out: PDPageContentStream, paper: Paper, on: Bounds) {
        fun lines(apart: Float, gray: AWTColor, upright: Boolean) {
            out.setStrokingColor(gray)
            out.setLineWidth(1f)
            // The print starts at the paper's own corner, as on the screen.
            var at = (if (upright) on.left else on.top) + apart
            while (at < if (upright) on.right else on.bottom) {
                out.moveTo(if (upright) at else on.left, if (upright) on.top else at)
                out.lineTo(if (upright) at else on.right, if (upright) on.bottom else at)
                at += apart
            }
            out.stroke()
        }
        when (paper) {
            Paper.Blank -> Unit
            Paper.Grid -> {
                lines(24f, squares, upright = false)
                lines(24f, squares, upright = true)
            }
            Paper.Lines -> lines(32f, dots, upright = false)
            Paper.Dots -> {
                out.setNonStrokingColor(dots)
                var y = on.top + 24
                while (y < on.bottom) {
                    var x = on.left + 24
                    while (x < on.right) {
                        out.addRect(x - 0.9f, y - 0.9f, 1.8f, 1.8f)
                        x += 24
                    }
                    y += 24
                }
                out.fill()
            }
        }
    }

    /** Fills a shape on an item, whose points are measured from its corner before it is turned. */
    private fun shape(out: PDPageContentStream, item: PlacedItem, points: List<Pair<Float, Float>>) {
        val turned = Affine.rotate(item.turn, item.x + item.width / 2, item.y + item.height / 2)
        points.forEachIndexed { i, (px, py) ->
            val x = turned.x(item.x + px, item.y + py)
            val y = turned.y(item.x + px, item.y + py)
            if (i == 0) out.moveTo(x, y) else out.lineTo(x, y)
        }
        out.closePath()
        out.fill()
    }

    private fun note(out: PDPageContentStream, item: PlacedItem, note: Sticky) {
        val corner = note.corner(item.width, item.height)
        fun color(argb: Int) = out.setNonStrokingColor(AWTColor(Color.red(argb), Color.green(argb), Color.blue(argb)))
        val (w, h) = item.width to item.height
        color(note.color.light)
        shape(out, item, listOf(0f to 0f, w - corner to 0f, w to corner, w to h, 0f to h))
        color(ColorUtils.blendARGB(note.color.light, Color.BLACK, FOLD_SHADE))
        shape(out, item, listOf(w - corner to 0f, w - corner to corner, w to corner))
    }

    private fun picture(pdf: PDDocument, out: PDPageContentStream, item: PlacedItem) {
        val words = item.extra as? Words
        val values = if (words == null) item.data?.let(Digital::of) else null
        if (values != null || words != null) {
            // As a picture, sharp enough for print: the PDF would need every letter's font otherwise.
            val by = 3f.coerceAtMost(3000 / maxOf(item.width, item.height))
            val drawn = Bitmap.createBitmap((item.width * by).toInt().coerceAtLeast(1), (item.height * by).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            val embedded = try {
                val box = Bounds(0f, 0f, drawn.width.toFloat(), drawn.height.toFloat())
                if (words != null) texts.draw(Canvas(drawn), words, box, item.width, if (words.color == StrokeRow.AUTO) Color.BLACK else words.color)
                if (values != null) tables.draw(Canvas(drawn), values, box, DigitalLook(night = false, Color.WHITE, 0xFFD9D9D9.toInt()))
                LosslessFactory.createFromImage(pdf, drawn)
            } finally {
                drawn.recycle()
            }
            val turned = Affine.rotate(item.turn, item.x + item.width / 2, item.y + item.height / 2)
            val at = Affine(item.width, 0f, item.x, 0f, -item.height, item.y + item.height).then(turned)
            out.drawImage(embedded, Matrix(at.a, at.d, at.b, at.e, at.c, at.f))
            return
        }
        val file = item.image?.takeIf { item.kind == ItemKind.Image }?.let { File(images, it) }?.takeIf { it.exists() } ?: return
        val start = file.inputStream().use { from -> List(2) { from.read() } }
        val image = if (start == listOf(0xFF, 0xD8)) file.inputStream().use { JPEGFactory.createFromStream(pdf, it) }
        else {
            val decoded = BitmapFactory.decodeFile(file.path) ?: return
            try { LosslessFactory.createFromImage(pdf, decoded) } finally { decoded.recycle() }
        }
        val turned = Affine.rotate(item.turn, item.x + item.width / 2, item.y + item.height / 2)
        val box = Bounds(item.x, item.y, item.x + item.width, item.y + item.height)
        val whole = item.wholeOf(box)
        // A PDF picture is one unit wide and high, with its bottom at 0.
        val at = Affine(whole.right - whole.left, 0f, whole.left, 0f, whole.top - whole.bottom, whole.bottom).then(turned)
        out.saveGraphicsState()
        if (item.crop != null) {
            val corners = box.run { listOf(left to top, right to top, right to bottom, left to bottom) }
            corners.forEachIndexed { i, (x, y) -> if (i == 0) out.moveTo(turned.x(x, y), turned.y(x, y)) else out.lineTo(turned.x(x, y), turned.y(x, y)) }
            out.closePath()
            out.clip()
        }
        out.drawImage(image, Matrix(at.a, at.d, at.b, at.e, at.c, at.f))
        out.restoreGraphicsState()
    }

    private fun ink(out: PDPageContentStream, mark: Mark) {
        val color = mark.stroke.brush.colorIntArgb
        out.saveGraphicsState()
        out.setNonStrokingColor(AWTColor(Color.red(color), Color.green(color), Color.blue(color)))
        val under = mark.row.kind == StrokeKind.Highlighter
        out.setGraphicsStateParameters(
            looks.getOrPut(Color.alpha(color) to under) {
                PDExtendedGraphicsState().apply {
                    nonStrokingAlphaConstant = Color.alpha(color) / 255f
                    if (under) blendMode = BlendMode.MULTIPLY
                }
            },
        )
        val shape = mark.stroke.shape
        val at = MutableVec()
        for (group in 0 until shape.getRenderGroupCount()) {
            var any = false
            for (outline in 0 until shape.getOutlineCount(group)) {
                val points = shape.getOutlineVertexCount(group, outline)
                if (points < 3) continue
                var lastX = 0f
                var lastY = 0f
                for (i in 0 until points) {
                    shape.populateOutlinePosition(group, outline, i, at)
                    val x = mark.at.x(at.x, at.y)
                    val y = mark.at.y(at.x, at.y)
                    if (i == 0) out.moveTo(x, y)
                    // Closer than anyone can see, and most of the file's size otherwise.
                    else if (i == points - 1 || hypot(x - lastX, y - lastY) > 0.12f) out.lineTo(x, y)
                    else continue
                    lastX = x
                    lastY = y
                }
                out.closePath()
                any = true
            }
            if (any) out.fill()
        }
        out.restoreGraphicsState()
    }

    private companion object {
        /** An ordinary sheet comes out as A4. */
        const val POINTS = 595.28f / 840f
        val squares = AWTColor(0xE9, 0xED, 0xF3)
        val dots = AWTColor(0xD9, 0xD9, 0xD9)
    }
}
