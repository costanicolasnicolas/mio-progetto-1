package it.voxlibro.app.importer

import it.voxlibro.app.text.ChapterDetector
import it.voxlibro.app.text.RawChapter
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.Reader
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.InputSource

class ImportException(message: String) : Exception(message)

data class BookMeta(val title: String?, val author: String?, val cover: ByteArray? = null)

/** Riceve i capitoli uno alla volta: il libro non sta mai tutto in memoria. */
interface ImportSink {
    fun chapter(c: RawChapter)
    fun progress(fraction: Float) {}
}

interface BookParser { fun parse(file: File, sink: ImportSink): BookMeta }

object Parsers {
    fun forName(name: String, head: ByteArray): String = when {
        head.startsWith("%PDF") -> "pdf"
        head.startsWith("PK") && name.endsWith(".docx", true) -> "docx"
        head.startsWith("PK") -> "epub"
        name.endsWith(".doc", true) || head.size > 3 && head[0] == 0xD0.toByte() && head[1] == 0xCF.toByte() -> throw ImportException("I file .doc non sono supportati: salva il documento come .docx.")
        else -> "txt"
    }

    private fun ByteArray.startsWith(s: String) = size >= s.length && s.indices.all { this[it] == s[it].code.toByte() }
}

/** Emette un capitolo dividendolo se supera la lunghezza massima, così un segmento di lettura resta gestibile. */
internal fun ImportSink.chapterSplit(title: String, text: String) {
    if (text.length <= ChapterDetector.MAX_PART * 3 / 2) { chapter(RawChapter(title, text)); return }
    var part = 1
    val sb = StringBuilder()
    fun flush() { if (sb.isNotBlank()) chapter(RawChapter("$title · parte ${part++}", sb.toString().trim())); sb.setLength(0) }
    for (p in text.lineSequence()) {
        if (sb.length + p.length > ChapterDetector.MAX_PART && sb.isNotEmpty()) flush()
        sb.append(p).append('\n')
    }
    flush()
}

class TxtParser : BookParser {
    override fun parse(file: File, sink: ImportSink): BookMeta {
        val cs = detect(file)
        // Righe corte e di giustezza costante = testo impaginato a mano: i paragrafi sono separati da righe vuote.
        val wrapped = file.reader(cs).buffered().useLines { l ->
            val s = l.filter { it.isNotBlank() }.take(400).map { it.length }.toList()
            s.size > 20 && s.max() <= 100 && s.count { it > s.max() * 0.7 } > s.size / 2
        }
        file.reader(cs).buffered().use { r ->
            val lines = if (wrapped) unwrap(r) else r.lineSequence()
            ChapterDetector.split(lines) { sink.chapter(it) }
        }
        return BookMeta(null, null)
    }

    private fun unwrap(r: Reader) = sequence {
        val sb = StringBuilder()
        for (raw in r.buffered().lineSequence()) {
            val l = raw.trim()
            if (l.isEmpty() || ChapterDetector.isHeading(l)) {
                if (sb.isNotEmpty()) yield(sb.toString())
                sb.setLength(0)
                if (l.isNotEmpty()) yield(l)
            } else {
                if (sb.endsWith("-") && sb.length > 1 && sb[sb.length - 2].isLetter() && l[0].isLowerCase()) sb.setLength(sb.length - 1)
                else if (sb.isNotEmpty()) sb.append(' ')
                sb.append(l)
            }
        }
        if (sb.isNotEmpty()) yield(sb.toString())
    }

    private fun detect(f: File): java.nio.charset.Charset {
        val head = f.inputStream().use { i -> ByteArray(65536).let { b -> b.copyOf(maxOf(0, i.read(b))) } }
        if (head.size >= 2 && head[0] == 0xFF.toByte() && head[1] == 0xFE.toByte()) return Charsets.UTF_16LE
        if (head.size >= 2 && head[0] == 0xFE.toByte() && head[1] == 0xFF.toByte()) return Charsets.UTF_16BE
        for (cut in 0..3) try {   // il blocco può finire a metà di un carattere
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(head, 0, maxOf(0, head.size - cut)))
            return Charsets.UTF_8
        } catch (_: CharacterCodingException) {}
        return charset("windows-1252")
    }
}

internal object Xml {
    fun parse(i: InputStream): Document {
        val f = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        runCatching { f.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        val b = f.newDocumentBuilder()
        b.setEntityResolver { _, _ -> InputSource(java.io.StringReader("")) }   // nessuna risorsa esterna
        b.setErrorHandler(null)
        return b.parse(i)
    }

    fun Document.all(local: String) = getElementsByTagNameNS("*", local).let { l -> (0 until l.length).map { l.item(it) as Element } }
    fun Element.all(local: String) = getElementsByTagNameNS("*", local).let { l -> (0 until l.length).map { l.item(it) as Element } }
}

/** Converte (X)HTML anche malformato in paragrafi separati da '\n'. */
object HtmlText {
    private val block = setOf("p", "div", "br", "h1", "h2", "h3", "h4", "h5", "h6", "li", "tr", "blockquote", "section", "article", "hr", "dt", "dd", "pre", "figcaption", "td")
    private val skip = setOf("script", "style", "head", "svg", "math", "rt")
    private val entities = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "laquo" to "«", "raquo" to "»", "ldquo" to "“", "rdquo" to "”",
        "lsquo" to "‘", "rsquo" to "’", "hellip" to "…", "mdash" to "—", "ndash" to "–", "agrave" to "à", "egrave" to "è", "eacute" to "é", "igrave" to "ì", "ograve" to "ò", "ugrave" to "ù",
        "Agrave" to "À", "Egrave" to "È", "Eacute" to "É", "Igrave" to "Ì", "Ograve" to "Ò", "Ugrave" to "Ù", "shy" to "", "deg" to "°", "euro" to "€", "ccedil" to "ç", "ouml" to "ö", "uuml" to "ü", "auml" to "ä")

    class Result(val text: String, val heading: String?, val anchors: Map<String, Int>)

    fun extract(html: String): Result {
        val out = StringBuilder()
        val anchors = HashMap<String, Int>()
        var heading: String? = null
        var headStart = -1
        var skipTag: String? = null
        var i = 0
        fun newline() { while (out.isNotEmpty() && out.last() == ' ') out.setLength(out.length - 1); if (out.isNotEmpty() && out.last() != '\n') out.append('\n') }
        while (i < html.length) {
            val c = html[i]
            if (c == '<') {
                if (html.startsWith("<!--", i)) { i = html.indexOf("-->", i).let { if (it < 0) html.length else it + 3 }; continue }
                val e = html.indexOf('>', i).let { if (it < 0) html.length - 1 else it }
                val tag = html.substring(i + 1, e)
                val close = tag.startsWith("/")
                val name = tag.trimStart('/').takeWhile { it.isLetterOrDigit() || it == ':' }.substringAfter(':').lowercase()
                i = e + 1
                if (skipTag != null) { if (close && name == skipTag) skipTag = null; continue }
                if (name in skip && !close && !tag.endsWith("/")) { skipTag = name; continue }
                if (!close) ID.find(tag)?.let { anchors.putIfAbsent(it.groupValues[1], out.length) }
                // I richiami di nota (<sup><a>1</a></sup>) interromperebbero la lettura.
                if (name == "sup" && !close) { val end = html.indexOf("</sup", i, true); if (end > 0 && end - i < 200 && html.substring(i, end).replace(TAGS, "").trim().matches(NOTE)) i = end; continue }
                if (name in block) newline()
                if (name.length == 2 && name[0] == 'h' && name[1] in '1'..'3') {
                    if (!close) headStart = out.length
                    else if (heading == null && headStart in 0..out.length) heading = out.substring(headStart).replace('\n', ' ').trim().ifEmpty { null }
                }
                continue
            }
            if (skipTag != null) { i++; continue }
            if (c == '&') {
                val s = html.indexOf(';', i)
                if (s in i + 2..i + 10) {
                    val n = html.substring(i + 1, s)
                    val v = entities[n] ?: if (n[0] == '#') (if (n[1] in "xX") n.drop(2).toIntOrNull(16) else n.drop(1).toIntOrNull())?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) } else null
                    if (v != null) { out.append(v); i = s + 1; continue }
                }
            }
            if (c.isWhitespace()) { if (out.isNotEmpty() && out.last() != ' ' && out.last() != '\n') out.append(' ') } else out.append(c)
            i++
        }
        return Result(out.toString(), heading, anchors)
    }

    private val ID = Regex("\\bid\\s*=\\s*[\"']([^\"']+)[\"']")
    private val TAGS = Regex("<[^>]+>")
    private val NOTE = Regex("[\\[(]?(\\d{1,4}|\\*+|[a-z])[])]?")
}

class EpubParser : BookParser {
    override fun parse(file: File, sink: ImportSink): BookMeta = try { ZipFile(file).use { read(it, sink) } } catch (e: java.util.zip.ZipException) {
        throw ImportException("Il file EPUB è danneggiato o non è un EPUB.")
    }

    private fun ZipFile.find(path: String): ZipEntry? = getEntry(path) ?: entries().asSequence().firstOrNull { it.name.equals(path, true) }
    private fun resolve(base: String, href: String): String {
        val p = java.net.URLDecoder.decode(href.substringBefore('#').replace("+", "%2B"), "UTF-8")
        val out = ArrayList<String>()
        for (s in (if (p.startsWith("/")) p.drop(1) else base + p).split('/')) when (s) { "", "." -> {}; ".." -> out.removeLastOrNull(); else -> out += s }
        return out.joinToString("/")
    }

    private fun read(z: ZipFile, sink: ImportSink): BookMeta = with(Xml) {
        if (z.find("META-INF/encryption.xml")?.let { e -> z.getInputStream(e).use { it.readBytes().decodeToString() }.let { s -> s.contains("EncryptedData") && !s.contains("obfuscation") && !s.contains("font", true) } } == true ||
            z.find("META-INF/rights.xml") != null) throw ImportException("Questo EPUB è protetto da DRM: non può essere aperto.")
        val cont = z.find("META-INF/container.xml") ?: throw ImportException("EPUB non valido: manca container.xml.")
        val opfPath = z.getInputStream(cont).use { parse(it) }.all("rootfile").first().getAttribute("full-path")
        val base = opfPath.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
        val opf = z.getInputStream(z.find(opfPath) ?: throw ImportException("EPUB non valido: manca l'indice.")).use { parse(it) }
        class Item(val path: String, val type: String, val props: String)
        val items = opf.all("item").associate { it.getAttribute("id") to Item(resolve(base, it.getAttribute("href")), it.getAttribute("media-type"), it.getAttribute("properties")) }
        val spine = opf.all("itemref").filter { it.getAttribute("linear") != "no" }.mapNotNull { items[it.getAttribute("idref")] }
        if (spine.isEmpty()) throw ImportException("L'EPUB non contiene testo leggibile.")

        // Titoli e confini di capitolo dall'indice (EPUB 3 nav, altrimenti NCX).
        class Mark(val path: String, val anchor: String?, val title: String)
        val marks = ArrayList<Mark>()
        fun mark(b: String, href: String, t: String) { if (href.isNotBlank() && t.isNotBlank()) marks += Mark(resolve(b, href), href.substringAfter('#', "").ifEmpty { null }, t.replace(Regex("\\s+"), " ").trim()) }
        runCatching {
            items.values.firstOrNull { "nav" in it.props.split(' ') }?.let { n ->
                val b = n.path.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
                val d = z.getInputStream(z.find(n.path)!!).use { parse(it) }
                val nav = d.all("nav").firstOrNull { it.getAttributeNS("http://www.idpf.org/2007/ops", "type") == "toc" } ?: d.all("nav").first()
                nav.all("a").forEach { mark(b, it.getAttribute("href"), it.textContent) }
            }
        }
        if (marks.isEmpty()) runCatching {
            items.values.first { it.type == "application/x-dtbncx+xml" }.let { n ->
                val b = n.path.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
                z.getInputStream(z.find(n.path)!!).use { parse(it) }.all("navPoint").forEach { mark(b, it.all("content").first().getAttribute("src"), it.all("text").first().textContent) }
            }
        }
        val byPath = marks.groupBy { it.path }
        var pendingTitle: String? = null
        val pending = StringBuilder()
        fun flush() { val t = pending.toString().trim(); pending.setLength(0); if (t.any { it.isLetterOrDigit() }) sink.chapterSplit(pendingTitle ?: t.lineSequence().first().take(60), t); pendingTitle = null }
        spine.forEachIndexed { n, item ->
            val e = z.find(item.path)
            if (e != null && "nav" !in item.props.split(' ')) {
                val r = HtmlText.extract(z.getInputStream(e).use { it.readBytes() }.let { decode(it) })
                val cuts = byPath[item.path].orEmpty().map { (it.anchor?.let { a -> r.anchors[a] } ?: 0) to it.title }.distinctBy { it.first }.sortedBy { it.first }
                when {
                    cuts.isNotEmpty() -> cuts.forEachIndexed { k, (pos, t) ->
                        if (k == 0 && pos > 0) pending.append(r.text, 0, pos)
                        flush(); pendingTitle = t
                        pending.append(r.text, pos, cuts.getOrNull(k + 1)?.first ?: r.text.length)
                    }
                    marks.isEmpty() || r.heading != null && ChapterDetector.isHeading(r.heading) -> { flush(); pendingTitle = r.heading; pending.append(r.text) }
                    else -> { if (pending.isNotEmpty() && pending.last() != '\n') pending.append('\n'); pending.append(r.text) }   // capitolo spezzato su più file
                }
            }
            sink.progress((n + 1f) / spine.size)
        }
        flush()
        val coverItem = items.values.firstOrNull { "cover-image" in it.props.split(' ') }
            ?: opf.all("meta").firstOrNull { it.getAttribute("name") == "cover" }?.let { items[it.getAttribute("content")] }
            ?: items.values.firstOrNull { it.type.startsWith("image/") && "cover" in it.path.lowercase() }
        val cover = coverItem?.takeIf { it.type.startsWith("image/") && "svg" !in it.type }?.let { c -> z.find(c.path)?.takeIf { it.size < 15_000_000 }?.let { z.getInputStream(it).use { s -> s.readBytes() } } }
        BookMeta(opf.all("title").firstOrNull()?.textContent?.trim(), opf.all("creator").joinToString(", ") { it.textContent.trim() }.ifBlank { null }, cover)
    }

    private fun decode(b: ByteArray): String {
        val head = String(b, 0, minOf(200, b.size), Charsets.ISO_8859_1)
        val cs = Regex("encoding=[\"']([\\w-]+)").find(head)?.groupValues?.get(1)
        return String(b, runCatching { charset(cs ?: "UTF-8") }.getOrDefault(Charsets.UTF_8)).removePrefix("\uFEFF")
    }
}

/** DOCX letto in streaming: i titoli arrivano dagli stili Heading/Titolo. */
class DocxParser : BookParser {
    override fun parse(file: File, sink: ImportSink): BookMeta = try { ZipFile(file).use { z ->
        val doc = z.getEntry("word/document.xml") ?: throw ImportException("Il file non è un documento Word valido.")
        val headingIds = HashSet<String>()
        z.getEntry("word/styles.xml")?.let { e -> with(Xml) {
            z.getInputStream(e).use { parse(it) }.all("style").forEach { s ->
                val name = s.all("name").firstOrNull()?.getAttributeNS(W, "val").orEmpty().lowercase()
                if (name in setOf("heading 1", "heading 2", "titolo 1", "titolo 2", "title")) headingIds += s.getAttributeNS(W, "styleId")
            }
        } }
        var title: String? = null
        val body = StringBuilder()
        var headings = false
        fun flush() { if (body.any { it.isLetterOrDigit() }) sink.chapterSplit(title ?: "Inizio", body.toString().trim()); body.setLength(0) }
        // Documento senza stili di titolo: i paragrafi passano al riconoscitore testuale.
        val styled = headingIds.isNotEmpty() && z.getInputStream(doc).use { paragraphs(it).any { p -> p.first in headingIds } }
        z.getInputStream(doc).use { i ->
            if (!styled) ChapterDetector.split(paragraphs(i).map { it.second }) { sink.chapter(it) }
            else {
                for ((style, text) in paragraphs(i)) {
                    if (text.isBlank()) continue
                    if (style in headingIds && text.length < 200) { flush(); title = text.trim(); headings = true }
                    body.append(text.trim()).append('\n')
                }
                flush()
            }
        }
        val core = z.getEntry("docProps/core.xml")?.let { e -> with(Xml) { z.getInputStream(e).use { parse(it) }.let { d -> d.all("title").firstOrNull()?.textContent to d.all("creator").firstOrNull()?.textContent } } }
        BookMeta(core?.first?.ifBlank { null }, core?.second?.ifBlank { null })
    } } catch (e: java.util.zip.ZipException) { throw ImportException("Il file DOCX è danneggiato.") }

    /** Estrae (stile, testo) dei paragrafi senza costruire l'albero XML in memoria. */
    private fun paragraphs(input: InputStream): Sequence<Pair<String, String>> = sequence {
        val r = input.reader(Charsets.UTF_8).buffered()
        var style = ""; val text = StringBuilder(); var inText = false; var deleted = 0
        val buf = StringBuilder(); var inTag = false
        while (true) {
            val ci = r.read(); if (ci < 0) break
            val c = ci.toChar()
            if (c == '<') { if (inText) text.append(unescape(buf)); buf.setLength(0); inTag = true; continue }
            if (c == '>' && inTag) {
                inTag = false
                val t = buf.toString(); buf.setLength(0)
                val n = t.takeWhile { !it.isWhitespace() && it != '/' || it == '/' && t[0] == '/' && t.indexOf(it) == 0 }
                when (n) {
                    "w:p" -> { style = ""; text.setLength(0) }
                    "/w:p" -> { yield(style to text.toString()); text.setLength(0) }
                    "w:pStyle" -> style = Regex("w:val=\"([^\"]*)").find(t)?.groupValues?.get(1).orEmpty()
                    "w:t" -> inText = !t.endsWith("/") && deleted == 0
                    "/w:t" -> inText = false
                    "w:del", "w:footnoteReference" -> if (!t.endsWith("/")) deleted++
                    "/w:del", "/w:footnoteReference" -> deleted--
                    "w:tab" -> text.append(' ')
                    "w:br", "w:cr" -> text.append(' ')
                    "w:softHyphen" -> {}
                    "w:noBreakHyphen" -> text.append('-')
                }
                continue
            }
            buf.append(c)
        }
    }

    private fun unescape(s: CharSequence) = s.toString().replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")
        .replace(Regex("&#(\\d+);")) { String(Character.toChars(it.groupValues[1].toInt())) }.replace("&amp;", "&")

    private companion object { const val W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main" }
}
