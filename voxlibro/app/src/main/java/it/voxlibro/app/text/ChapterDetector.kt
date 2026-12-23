package it.voxlibro.app.text

data class RawChapter(val title: String, val text: String)

object ChapterDetector {
    private const val NUMW = "primo|secondo|terzo|quarto|quinto|sesto|settimo|ottavo|nono|decimo|undicesimo|dodicesimo|prima|seconda|terza|quarta|quinta|uno|due|tre|quattro|cinque|sei|sette|otto|nove|dieci"
    private val heading = Regex(
        "(?i)^(capitolo|capo|canto|parte|libro|atto|sezione)\\s+(\\d{1,3}|[ivxlc]{1,8}|$NUMW)\\b[\\s.:–—-]*.{0,70}$|" +
            "^(prologo|epilogo|introduzione|prefazione|premessa|postfazione|conclusione|conclusioni|ringraziamenti)\\s*$",
    )
    private val bareRoman = Regex("^[IVXLC]{1,7}\\.?$")

    fun isHeading(line: String): Boolean {
        val s = line.trim()
        if (s.length > 90 || s.isEmpty()) return false
        if (bareRoman.matches(s)) return ItalianNumbers.roman(s.trimEnd('.')) != null
        return heading.matches(s) && s.last() !in ",;"
    }

    /** Testi senza struttura: riconosce i titoli; dove mancano, parti di lunghezza regolare su confini di paragrafo. */
    fun split(paragraphs: Sequence<String>, maxChars: Int = MAX_PART, sink: (RawChapter) -> Unit) {
        var title: String? = null
        val sb = StringBuilder()
        var part = 1
        fun flush(final: Boolean) {
            val body = sb.toString().trim()
            sb.setLength(0)
            if (body.isEmpty() || (title != null && body == title)) return
            val base = title ?: "Inizio"
            sink(RawChapter(if (part > 1 || !final) "$base · parte $part" else base, body))
        }
        for (p0 in paragraphs) {
            val p = p0.trim()
            if (p.isEmpty()) continue
            if (isHeading(p)) {
                flush(true); title = p; part = 1
                sb.append(p).append('\n')
                continue
            }
            if (sb.length + p.length > maxChars && sb.isNotEmpty()) { flush(false); part++ }
            sb.append(p).append('\n')
        }
        flush(true)
    }

    const val MAX_PART = 40_000
}
