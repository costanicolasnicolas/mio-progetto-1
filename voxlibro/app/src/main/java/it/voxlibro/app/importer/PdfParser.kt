package it.voxlibro.app.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import it.voxlibro.app.text.ChapterDetector
import it.voxlibro.app.text.PageCleaner
import java.io.ByteArrayOutputStream
import java.io.File

/** Estrae il PDF a blocchi di pagine; pdfbox lavora su file temporanei, non in RAM. */
class PdfParser(private val context: Context) : BookParser {
    override fun parse(file: File, sink: ImportSink): BookMeta {
        PDFBoxResourceLoader.init(context)
        val doc = try {
            PDDocument.load(file, MemoryUsageSetting.setupMixed(16L shl 20).setTempDir(context.cacheDir))
        } catch (e: InvalidPasswordException) { throw ImportException("Il PDF è protetto da password.") }
        catch (e: java.io.IOException) { throw ImportException("Il PDF è danneggiato o illeggibile.") }
        doc.use { d ->
            val n = d.numberOfPages
            val stripper = FastStripper().apply { sortByPosition = false; lineSeparator = "\n"; paragraphEnd = ""; pageEnd = FF }
            // pdfbox riscorre tutto il documento a ogni chiamata: si leggono blocchi di pagine, separati da un form feed.
            fun block(from: Int, to: Int): List<String> {
                stripper.startPage = from + 1; stripper.endPage = to
                val t = runCatching { stripper.getText(d).split(FF).dropLast(1) }.getOrDefault(emptyList())
                if (t.size == to - from) return t
                // Una pagina difettosa farebbe perdere il blocco: si riprova una alla volta.
                return (from until to).map { i -> stripper.startPage = i + 1; stripper.endPage = i + 1; runCatching { stripper.getText(d).replace(FF, "") }.getOrDefault("") }
            }

            val sample = if (n <= 60) block(0, n) else (0 until 5).flatMap { k -> (k * (n - BLOCK) / 4).let { block(it, it + BLOCK) } }
            if (sample.sumOf { t -> t.count { it.isLetter() } } < sample.size * 15)
                throw ImportException("Questo PDF contiene solo immagini (scansione): il testo non è estraibile senza OCR.")
            val cleaner = PageCleaner(sample)

            val outline = outline(d)
            if (outline.size >= 2) {
                val marks = (if (outline.first().second > 0) listOf("Inizio" to 0) else emptyList()) + outline
                marks.forEachIndexed { k, (title, from) ->
                    val to = marks.getOrNull(k + 1)?.second ?: n
                    val lines = ArrayList<String>()
                    for (p in from until to step BLOCK) { val end = minOf(to, p + BLOCK); block(p, end).forEach { lines += cleaner.clean(it) }; sink.progress(end.toFloat() / n) }
                    val text = PageCleaner.reflow(lines)
                    if (text.any { it.isLetterOrDigit() }) sink.chapterSplit(title, text)
                }
            } else {
                val paragraphs = sequence {
                    var carry = ""
                    var p = 0
                    while (p < n) {
                        val end = minOf(n, p + BLOCK)
                        val lines = ArrayList<String>()
                        if (carry.isNotEmpty()) lines += carry
                        block(p, end).forEach { lines += cleaner.clean(it) }; sink.progress(end.toFloat() / n)
                        val ps = PageCleaner.reflow(lines).split('\n')
                        // L'ultimo paragrafo può continuare nel blocco successivo.
                        yieldAll(ps.dropLast(1)); carry = ps.lastOrNull().orEmpty()
                        p = end
                    }
                    if (carry.isNotEmpty()) yield(carry)
                }
                ChapterDetector.split(paragraphs) { sink.chapter(it) }
            }
            val info = d.documentInformation
            return BookMeta(info?.title?.trim()?.takeIf { it.length > 2 && !it.contains(".doc") && !it.startsWith("Microsoft Word") && !it.equals("untitled", true) }, info?.author?.trim()?.ifBlank { null }, cover(file))
        }
    }

    private fun outline(d: PDDocument): List<Pair<String, Int>> = runCatching {
        val out = ArrayList<Pair<String, Int>>()
        fun walk(first: PDOutlineItem?, depth: Int) {
            var o = first
            while (o != null && out.size < 400) {
                val idx = runCatching { o!!.findDestinationPage(d)?.let { d.pages.indexOf(it) } }.getOrNull()
                if (idx != null && idx >= 0 && !o.title.isNullOrBlank()) out += o.title.trim() to idx
                if (depth < 1) walk(o.firstChild, depth + 1)
                o = o.nextSibling
            }
        }
        walk(d.documentCatalog.documentOutline?.firstChild, 0)
        out.sortedBy { it.second }.distinctBy { it.second }
    }.getOrDefault(emptyList())

    private fun cover(f: File): ByteArray? = runCatching {
        PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)).use { r -> r.openPage(0).use { p ->
            val w = 480; val h = (w.toFloat() * p.height / p.width).toInt().coerceIn(200, 1000)
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); b.eraseColor(Color.WHITE)
            p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 85, it); b.recycle() }.toByteArray()
        } }
    }.getOrNull()

    private companion object { const val BLOCK = 12; const val FF = "\u000C" }
}

/**
 * pdfbox chiede le dimensioni della pagina a ogni carattere e ogni volta le riconverte da BigDecimal, operazione molto
 * lenta su Android. Qui i valori si calcolano una volta per pagina.
 */
private class FastStripper : PDFTextStripper() {
    override fun processPage(page: PDPage) = super.processPage(object : PDPage(page.cosObject) {
        private val box = FastRect(page.cropBox)
        override fun getCropBox(): PDRectangle = box
        override fun getResources() = page.resources      // conserva la cache dei caratteri del documento
    })
}

private class FastRect(r: PDRectangle) : PDRectangle(r.lowerLeftX, r.lowerLeftY, r.width, r.height) {
    private val x0 = r.lowerLeftX; private val y0 = r.lowerLeftY; private val x1 = r.upperRightX; private val y1 = r.upperRightY
    override fun getLowerLeftX() = x0
    override fun getLowerLeftY() = y0
    override fun getUpperRightX() = x1
    override fun getUpperRightY() = y1
    override fun getWidth() = x1 - x0
    override fun getHeight() = y1 - y0
}
