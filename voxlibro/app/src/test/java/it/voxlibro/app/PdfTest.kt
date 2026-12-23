package it.voxlibro.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import it.voxlibro.app.importer.ImportException
import it.voxlibro.app.importer.PdfParser
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PdfTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    private fun pdf(pages: Int, protect: Boolean = false, text: Boolean = true): File {
        PDFBoxResourceLoader.init(ctx)
        val f = File.createTempFile("libro", ".pdf")
        PDDocument().use { d ->
            for (p in 1..pages) { val pg = PDPage(); d.addPage(pg); if (text) PDPageContentStream(d, pg).use { c ->
                c.beginText(); c.setFont(PDType1Font.TIMES_ROMAN, 11f); c.newLineAtOffset(60f, 750f); c.showText("IL LIBRO DI PROVA"); c.newLineAtOffset(0f, -30f)
                if (p % 50 == 1) { c.showText("Capitolo ${p / 50 + 1}"); c.newLineAtOffset(0f, -20f) }
                repeat(28) { k -> c.showText("Riga $k della pagina ${it.voxlibro.app.text.ItalianNumbers.cardinal(p * 31L + k).replace("é", "e")}: il vento soffiava e nessuno osava uscire,"); c.newLineAtOffset(0f, -20f) }
                c.showText("$p"); c.endText() } }
            if (protect) d.protect(StandardProtectionPolicy("a", "b", AccessPermission()))
            d.save(f)
        }
        return f
    }

    @Test fun cinquecentoPagine() {
        val f = pdf(500); val s = Collect(); val t = System.nanoTime()
        PdfParser(ctx).parse(f, s)
        println("PDF 500 pagine: ${s.c.size} capitoli, ${s.c.sumOf { it.text.length }} caratteri in ${(System.nanoTime() - t) / 1_000_000} ms")
        assertEquals((1..10).map { "Capitolo $it" }, s.c.map { it.title.substringBefore(" ·") }.distinct())
        val all = s.c.joinToString("\n") { it.text }
        assertFalse(all.contains("IL LIBRO DI PROVA")); assertEquals(14_000, Regex(": il vento soffiava").findAll(all).count())
        assertFalse("numeri di pagina rimasti", Regex("uscire, \\d+ Riga").containsMatchIn(all))
    }

    @Test fun protettoEScansionato() {
        assertTrue(assertThrows(ImportException::class.java) { PdfParser(ctx).parse(pdf(2, protect = true), Collect()) }.message!!.contains("password"))
        assertTrue(assertThrows(ImportException::class.java) { PdfParser(ctx).parse(pdf(3, text = false), Collect()) }.message!!.contains("OCR"))
    }
}
