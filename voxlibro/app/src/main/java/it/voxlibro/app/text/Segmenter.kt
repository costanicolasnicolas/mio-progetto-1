package it.voxlibro.app.text

/** Porzione di testo letta in un'unica emissione. [start] è la posizione nel testo del capitolo. */
data class Segment(val index: Int, val start: Int, val text: String, val pauseMs: Int, val paragraphEnd: Boolean)

/**
 * Divide un capitolo in segmenti senza mai spezzare una parola e spezzando una frase solo se supera [MAX]:
 * in quel caso il taglio cade sul segno di punteggiatura interno più vicino alla metà.
 */
object Segmenter {
    const val MAX = 240
    private const val MIN = 40
    const val PAUSE_SENTENCE = 260
    const val PAUSE_CLAUSE = 60
    const val PAUSE_PARAGRAPH = 620
    const val PAUSE_TITLE = 1100

    private val noBreak = setOf(
        "sig", "sigg", "dott", "dr", "prof", "avv", "ing", "arch", "geom", "rag", "on", "gen", "col", "cap", "pag", "pagg", "pp",
        "es", "art", "artt", "fig", "n", "nn", "vol", "voll", "cfr", "s", "ss", "tel", "sec", "a", "d", "p", "ca",
    )

    fun segment(chapter: String): List<Segment> {
        val out = ArrayList<Segment>()
        var pos = 0
        while (pos < chapter.length) {
            val nl = chapter.indexOf('\n', pos).let { if (it < 0) chapter.length else it }
            paragraph(chapter, pos, nl, out)
            pos = nl + 1
        }
        return out
    }

    private fun paragraph(src: String, from: Int, to: Int, out: MutableList<Segment>) {
        var a = from
        while (a < to && src[a].isWhitespace()) a++
        var b = to
        while (b > a && src[b - 1].isWhitespace()) b--
        if (a >= b || (a until b).none { src[it].isLetterOrDigit() }) return
        val pieces = ArrayList<IntArray>()
        for (s in merge(src, sentences(src, a, b))) split(src, s[0], s[1], pieces)
        val title = b - a < 90 && src[b - 1] !in ".!?…»”\",;:"
        pieces.forEachIndexed { i, p ->
            val last = i == pieces.lastIndex
            val endsSentence = src.substring(p[0], p[1]).trimEnd('»', '”', '"', ')', ' ').lastOrNull()?.let { it in ".!?…" } ?: false
            val pause = when {
                last && title -> PAUSE_TITLE
                last -> PAUSE_PARAGRAPH
                endsSentence -> PAUSE_SENTENCE
                else -> PAUSE_CLAUSE
            }
            out += Segment(out.size, p[0], src.substring(p[0], p[1]), pause, last)
        }
    }

    fun sentences(src: String, from: Int, to: Int): List<IntArray> {
        val res = ArrayList<IntArray>()
        var start = from
        var i = from
        while (i < to) {
            if (src[i] in ".!?…") {
                var j = i + 1
                while (j < to && src[j] in ".!?…") j++
                while (j < to && src[j] in "»”\"')") j++
                val next = (j until to).firstOrNull { !src[it].isWhitespace() }
                val boundary = next == null || (j < to && src[j].isWhitespace() && startsSentence(src, next) && !isAbbreviation(src, start, i))
                if (boundary) {
                    res += intArrayOf(start, j)
                    start = next ?: to
                    i = start
                    continue
                }
                i = j
            } else i++
        }
        if (start < to) res += intArrayOf(start, to)
        return res
    }

    private fun startsSentence(s: String, i: Int) = s[i].isUpperCase() || s[i].isDigit() || s[i] in "«“\"'‘—–-("

    private fun isAbbreviation(s: String, from: Int, dot: Int): Boolean {
        if (s[dot] != '.') return false
        var k = dot
        while (k > from && (s[k - 1].isLetter())) k--
        val w = s.substring(k, dot)
        return w.lowercase() in noBreak || (w.length == 1 && w[0].isUpperCase())
    }

    /** Le frasi brevissime ("Sì.") rese da sole suonano mozze: si uniscono alla vicina dello stesso paragrafo. */
    private fun merge(src: String, l: List<IntArray>): List<IntArray> {
        val out = ArrayList<IntArray>()
        for (s in l) {
            val p = out.lastOrNull()
            if (p != null && (p[1] - p[0] < MIN || s[1] - s[0] < MIN) && s[1] - p[0] <= MAX * 2 / 3) p[1] = s[1] else out += s.copyOf()
        }
        return out
    }

    private fun split(src: String, a: Int, b: Int, out: MutableList<IntArray>) {
        if (b - a <= MAX) { out += intArrayOf(a, b); return }
        val mid = (a + b) / 2
        fun best(p: (Int) -> Boolean) = (a + 30 until b - 30).filter { src[it].isWhitespace() && p(it) }.minByOrNull { kotlin.math.abs(it - mid) }
        val cut = best { src[it - 1] in ";:" } ?.takeIf { it - a > (b - a) / 5 && b - it > (b - a) / 5 }
            ?: best { src[it - 1] in ",—–)" } ?: best { true } ?: mid
        var r = cut
        while (r < b && src[r].isWhitespace()) r++
        split(src, a, cut, out); split(src, r, b, out)
    }
}
