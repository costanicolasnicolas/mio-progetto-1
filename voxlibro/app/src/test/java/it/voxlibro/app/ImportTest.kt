package it.voxlibro.app

import it.voxlibro.app.importer.*
import it.voxlibro.app.text.RawChapter
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class Collect : ImportSink { val c = ArrayList<RawChapter>(); override fun chapter(c: RawChapter) { this.c += c } }

object Samples {
    fun zip(ext: String, vararg files: Pair<String, String>): File = File.createTempFile("test", ext).apply { deleteOnExit(); ZipOutputStream(outputStream()).use { z -> files.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } } }
    private const val CONT = """<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>"""

    fun epub(chapters: Int = 3) = zip(".epub", "mimetype" to "application/epub+zip", "META-INF/container.xml" to CONT,
        "OEBPS/content.opf" to """<?xml version="1.0"?><!DOCTYPE package><package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/"><metadata><dc:title>Le avventure di Pinocchio</dc:title><dc:creator>Carlo Collodi</dc:creator></metadata><manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>${(1..chapters).joinToString("") { """<item id="c$it" href="testo/cap%20$it.xhtml" media-type="application/xhtml+xml"/>""" }}</manifest><spine><itemref idref="nav"/>${(1..chapters).joinToString("") { """<itemref idref="c$it"/>""" }}</spine></package>""",
        "OEBPS/nav.xhtml" to """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><body><nav epub:type="toc"><ol>${(1..chapters).joinToString("") { """<li><a href="testo/cap%20$it.xhtml">Capitolo $it</a></li>""" }}</ol></nav></body></html>""",
        *(1..chapters).map { "OEBPS/testo/cap $it.xhtml" to """<html><head><title>x</title><style>p{color:red}</style></head><body><h1>Capitolo $it</h1><p>C&rsquo;era una volta<sup><a href="#n">1</a></sup> un <i>re</i>!&nbsp;Paragrafo $it.<p>&laquo;Come and&ograve;?&raquo; chiese.<br/>Fine &#232; qui.</p></body></html>""" }.toTypedArray())

    private const val W = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\""
    fun docx() = zip(".docx", "word/styles.xml" to """<w:styles $W><w:style w:styleId="Titolo1"><w:name w:val="heading 1"/></w:style></w:styles>""",
        "docProps/core.xml" to """<cp:coreProperties xmlns:cp="a" xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Relazione</dc:title><dc:creator>M. Rossi</dc:creator></cp:coreProperties>""",
        "word/document.xml" to """<w:document $W><w:body><w:p><w:pPr><w:pStyle w:val="Titolo1"/></w:pPr><w:r><w:t>Premessa</w:t></w:r></w:p><w:p><w:r><w:t xml:space="preserve">Testo </w:t></w:r><w:r><w:t>unito &amp; pulito.</w:t></w:r><w:del><w:r><w:t>cancellato</w:t></w:r></w:del></w:p><w:p><w:pPr><w:pStyle w:val="Titolo1"/></w:pPr><w:r><w:t>Analisi</w:t></w:r></w:p><w:p><w:r><w:t>Seconda parte.</w:t></w:r></w:p></w:body></w:document>""")
}

class ImportTest {
    @Test fun epub() {
        val s = Collect(); val m = EpubParser().parse(Samples.epub(), s)
        assertEquals("Le avventure di Pinocchio", m.title); assertEquals("Carlo Collodi", m.author)
        assertEquals(listOf("Capitolo 1", "Capitolo 2", "Capitolo 3"), s.c.map { it.title })
        assertEquals("Capitolo 1\nC’era una volta un re! Paragrafo 1.\n«Come andò?» chiese.\nFine è qui.", s.c[0].text)
    }

    @Test fun docx() {
        val s = Collect(); val m = DocxParser().parse(Samples.docx(), s)
        assertEquals("Relazione", m.title); assertEquals(listOf("Premessa", "Analisi"), s.c.map { it.title })
        assertEquals("Premessa\nTesto unito & pulito.", s.c[0].text)
    }

    @Test fun txtWindows1252ERigheSpezzate() {
        val f = File.createTempFile("test", ".txt"); val riga = "Questa e una riga di testo abbastanza lunga da sembrare impaginata"
        f.writeBytes(("CAPITOLO I\n\n" + (1..30).joinToString("\n") { if (it % 6 == 0) "fine perché così.\n" else riga } + "\n\nCAPITOLO II\n\nAltro.").toByteArray(charset("windows-1252")))
        val s = Collect(); TxtParser().parse(f, s)
        assertEquals(listOf("CAPITOLO I", "CAPITOLO II"), s.c.map { it.title }); assertTrue(s.c[0].text.contains("fine perché così.")); assertEquals(6, s.c[0].text.lines().size)
    }

    @Test fun fileNonValidi() {
        val f = File.createTempFile("test", ".epub").apply { writeText("PK non valido") }
        assertThrows(ImportException::class.java) { EpubParser().parse(f, Collect()) }
        assertThrows(ImportException::class.java) { Parsers.forName("a.doc", byteArrayOf(1, 2, 3, 4, 5)) }
        assertThrows(ImportException::class.java) { EpubParser().parse(Samples.zip(".epub", "META-INF/rights.xml" to "x"), Collect()) }
    }

    /** Oltre 10 ore di lettura (circa 13,3 caratteri al secondo): il testo passa a capitoli, mai tutto insieme. */
    @Test fun libroDaDieciOre() {
        val f = File.createTempFile("lungo", ".txt")
        f.bufferedWriter().use { w -> repeat(60) { c -> w.write("Capitolo ${c + 1}\n"); repeat(110) { w.write("La mattina seguente il vecchio falegname si alzò presto, guardò il mare e pensò a tutto ciò che aveva perduto lungo la strada.\n") } } }
        val s = object : ImportSink { var n = 0; var tot = 0L; var max = 0; override fun chapter(c: RawChapter) { n++; tot += c.text.length; max = maxOf(max, c.text.length); val seg = it.voxlibro.app.text.Segmenter.segment(c.text); assertTrue(seg.all { x -> x.text.length <= 240 }) } }
        TxtParser().parse(f, s)
        println("Libro lungo: ${s.n} capitoli, ${s.tot} caratteri, ${"%.1f".format(s.tot / 13.3 / 3600)} ore stimate, capitolo massimo ${s.max}")
        assertEquals(60, s.n); assertTrue(s.tot / 13.3 / 3600 > 10)
    }
}
