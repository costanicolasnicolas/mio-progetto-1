package it.voxlibro.app.text

/** Pulisce il testo estratto pagina per pagina: numeri di pagina, intestazioni ripetute, a capo e sillabazione. */
class PageCleaner(samplePages: List<String>) {
    private val repeated: Set<String>

    init {
        val count = HashMap<String, Int>()
        for (p in samplePages) edges(lines(p)).map(::key).filter { it.isNotEmpty() }.toSet().forEach { count.merge(it, 1, Int::plus) }
        val threshold = maxOf(3, samplePages.size / 8)
        repeated = count.filter { it.value >= threshold }.keys
    }

    private fun lines(p: String) = p.lines().map { it.trim() }.filter { it.isNotEmpty() }
    private fun edges(l: List<String>) = if (l.size <= 5) l.take(1) + l.takeLast(1) else l.take(2) + l.takeLast(2)
    private fun key(s: String) = s.lowercase().replace(Regex("[\\d\\W_]+"), " ").trim()

    private fun isPageNumber(s: String) = PAGE_NO.matches(s)

    /** Restituisce le righe utili della pagina. */
    fun clean(page: String): List<String> {
        val l = lines(page).toMutableList()
        repeat(2) {
            if (l.isNotEmpty() && drop(l.first())) l.removeAt(0)
            if (l.isNotEmpty() && drop(l.last())) l.removeAt(l.lastIndex)
        }
        return l
    }

    private fun drop(s: String) = isPageNumber(s) || (s.length < 120 && key(s).let { it.isNotEmpty() && it in repeated })

    companion object {
        private val PAGE_NO = Regex("(?i)[-–—\\s]*(pag(ina|\\.)?\\s*)?(\\d{1,4}|[ivxl]{1,7})(\\s*(/|di)\\s*\\d{1,4})?[-–—\\s]*")

        /**
         * Ricompone i paragrafi da righe impaginate. Una riga chiude il paragrafo se termina con punteggiatura forte
         * ed è più corta della giustezza, oppure se la successiva è un titolo.
         */
        fun reflow(lines: List<String>): String {
            if (lines.isEmpty()) return ""
            val lens = lines.map { it.length }.sorted()
            val width = lens[(lens.size * 8 / 10).coerceAtMost(lens.lastIndex)]
            val sb = StringBuilder()
            lines.forEachIndexed { i, line ->
                sb.append(line)
                val next = lines.getOrNull(i + 1) ?: return@forEachIndexed
                val heading = ChapterDetector.isHeading(line) || ChapterDetector.isHeading(next)
                val strong = line.last() in ".!?…»”\"" && (line.length < width * 0.85 || next.first() in "«“—–\"")
                when {
                    heading -> sb.append('\n')
                    strong -> sb.append('\n')
                    line.endsWith("-") && line.length > 1 && line[line.length - 2].isLetter() && next.first().isLowerCase() -> sb.setLength(sb.length - 1)
                    line.endsWith("\u00AD") -> sb.setLength(sb.length - 1)
                    else -> sb.append(' ')
                }
            }
            return sb.toString()
        }
    }
}
