package it.voxlibro.app.text

/**
 * Trasforma il testo scritto in testo "da leggere ad alta voce".
 * Agisce solo su ciò che viene inviato al motore vocale: il testo del libro mostrato e salvato non cambia mai.
 */
object ItalianNormalizer {

    private val months = listOf(
        "gennaio", "febbraio", "marzo", "aprile", "maggio", "giugno",
        "luglio", "agosto", "settembre", "ottobre", "novembre", "dicembre",
    )
    private val monthAlt = months.joinToString("|")

    /** Abbreviazioni sicure: la forma puntata non è una parola italiana di senso compiuto. */
    private val abbreviations = listOf(
        "sig.ra" to "signora", "sig.na" to "signorina", "sigg." to "signori", "sig." to "signor",
        "dott.ssa" to "dottoressa", "dott." to "dottor", "dr.ssa" to "dottoressa", "dr." to "dottor",
        "prof.ssa" to "professoressa", "proff." to "professori", "prof." to "professor",
        "avv." to "avvocato", "ing." to "ingegner", "arch." to "architetto", "geom." to "geometra", "rag." to "ragionier",
        "on." to "onorevole", "gen." to "generale", "col." to "colonnello", "cap." to "capitolo", "ecc." to "eccetera", "etc." to "eccetera",
        "pagg." to "pagine", "pag." to "pagina", "pp." to "pagine", "p.es." to "per esempio", "p. es." to "per esempio",
        "ad es." to "ad esempio", "es." to "esempio", "artt." to "articoli", "art." to "articolo", "fig." to "figura",
        "n.d.r." to "nota del redattore", "n.d.t." to "nota del traduttore", "n.d.a." to "nota dell'autore",
        "a.c." to "avanti Cristo", "d.c." to "dopo Cristo", "vol." to "volume", "voll." to "volumi", "cfr." to "confronta",
        "s.p.a." to "esse pi a", "s.r.l." to "esse erre elle", "tel." to "telefono", "nn." to "numeri", "s.p.q.r." to "esse pi cu erre",
    ).sortedByDescending { it.first.length }
        .map { (k, v) -> Regex("(?<![\\p{L}\\p{N}.])" + Regex.escape(k), RegexOption.IGNORE_CASE) to v }

    /** Parole prima delle quali "S." significa santo. */
    private val saint = Regex("\\bS\\. (?=\\p{Lu}\\p{Ll}+)")
    private val saintF = setOf("Maria", "Lucia", "Chiara", "Rita", "Teresa", "Caterina", "Croce", "Rosalia", "Barbara", "Monica", "Cecilia", "Giulia")

    private val units = listOf(
        "km/h" to ("chilometro orario" to "chilometri orari"),
        "km" to ("chilometro" to "chilometri"), "cm" to ("centimetro" to "centimetri"), "mm" to ("millimetro" to "millimetri"),
        "kg" to ("chilo" to "chili"), "mq" to ("metro quadrato" to "metri quadrati"), "m²" to ("metro quadrato" to "metri quadrati"),
        "ml" to ("millilitro" to "millilitri"), "°C" to ("grado" to "gradi"), "°" to ("grado" to "gradi"),
        "m" to ("metro" to "metri"), "g" to ("grammo" to "grammi"), "l" to ("litro" to "litri"),
    )

    private const val NUM = "\\d{1,3}(?:\\.\\d{3})+(?:,\\d+)?|\\d+(?:,\\d+)?"

    fun normalize(input: String): String {
        var t = input
            .replace('\u00A0', ' ').replace("\u00AD", "").replace("\u200B", "").replace("\uFEFF", "")
            .replace("ﬁ", "fi").replace("ﬂ", "fl").replace("ﬀ", "ff").replace("ﬃ", "ffi").replace("ﬄ", "ffl")
            .replace('’', '\'').replace('‘', '\'').replace('`', '\'')
        // Con le virgolette singole l'apice finale non è un accento.
        val singleQuoted = Regex("(^|\\s)'\\p{L}").containsMatchIn(t)
        if (singleQuoted) t = t.replace(Regex("(?<=\\p{L})'(?=\\s|[,.;:!?]|$)"), "")
        t = t.replace(Regex("\\bE'(?=\\s|\\p{Punct}|$)"), "È")
            .replace(Regex("(\\p{L}{2,}[ctrpdns]h?)([aiou])'(?=\\s|[,;:.!?]|$)")) { m ->
                if (singleQuoted) return@replace m.value
                // citta' -> città; restano intatti i troncamenti (po', mo', di').
                m.groupValues[1] + mapOf("a" to "à", "i" to "ì", "o" to "ò", "u" to "ù").getValue(m.groupValues[2])
            }
            .replace(Regex("\\b([Pp]erch|[Pp]oich|[Aa]ffinch|[Bb]ench|[Nn]|[Ss])e'(?=\\s|[,;:.!?]|$)"), "$1é")
        t = t.replace(Regex("\\[\\d{1,3}]"), "")                       // richiami di nota
        t = t.replace(Regex("https?://\\S+|www\\.\\S+"), "indirizzo internet")
        for ((re, v) in abbreviations) t = re.replace(t) { m -> matchCase(m, t, v) }
        t = saint.replace(t) { m ->
            val next = t.substring(m.range.last + 1).takeWhile { it.isLetter() }
            when {
                next in saintF -> "Santa "
                next.first() in "AEIOU" -> "Sant'"
                next.startsWith("St") || next.startsWith("Z") -> "Santo "
                else -> "San "
            }
        }
        t = dates(t); t = times(t); t = romans(t); t = money(t); t = measures(t); t = ordinals(t); t = numbers(t)
        t = symbols(t)
        t = punctuation(t)
        return t.replace(Regex("\\s+"), " ").trim()
    }

    /** Un'abbreviazione a fine frase ("ecc.") conserva il punto finale. */
    private fun matchCase(m: MatchResult, src: String, v: String): String {
        val rest = src.substring(m.range.last + 1)
        val endsSentence = v == "eccetera" && (rest.isBlank() || Regex("^\\s+\\p{Lu}").containsMatchIn(rest))
        val w = if (m.value.first().isUpperCase() && m.range.first == 0) v.replaceFirstChar { it.uppercase() } else v
        return if (endsSentence) "$w." else w
    }

    private fun card(s: String) = ItalianNumbers.cardinal(s.replace(".", "").toLong())

    private fun day(d: Int) = if (d == 1) "primo" else ItalianNumbers.cardinal(d.toLong())

    private fun dates(s: String): String {
        var t = Regex("\\b(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4}|\\d{2})\\b").replace(s) { m ->
            val (d, mo, y) = m.destructured
            if (d.toInt() in 1..31 && mo.toInt() in 1..12) "${day(d.toInt())} ${months[mo.toInt() - 1]} ${card(y)}" else m.value
        }
        t = Regex("\\b(\\d{1,2})°? ($monthAlt)\\b", RegexOption.IGNORE_CASE).replace(t) { m ->
            if (m.groupValues[1].toInt() in 1..31) "${day(m.groupValues[1].toInt())} ${m.groupValues[2]}" else m.value
        }
        return Regex("(?<=\\s|^)['](\\d{2})\\b").replace(t) { card(it.groupValues[1]) }   // il '68
    }

    private fun times(s: String) = Regex("\\b([01]?\\d|2[0-3])[:.]([0-5]\\d)\\b(?!\\s*(?:%|€|euro|\\d))").replace(s) { m ->
        val before = s.substring(0, m.range.first).takeLast(12).lowercase()
        val isTime = m.value.contains(':') || Regex("\\b(ore|alle|dalle|le)\\s$").containsMatchIn(before)
        if (!isTime) return@replace m.value
        val h = m.groupValues[1].toLong(); val mi = m.groupValues[2].toLong()
        ItalianNumbers.cardinal(h) + if (mi == 0L) "" else " e " + ItalianNumbers.cardinal(mi)
    }

    private val centuryBefore = Regex("(?i)(secolo|sec\\.)\\s+([IVXLCDM]+)\\b")
    private val centuryAfter = Regex("\\b([IVXLCDM]+)\\s+(secolo|sec\\.)")
    private val chapterRoman = Regex("(?i)\\b(capitolo|capo|canto|libro|parte|atto|scena|volume|tomo|sezione)\\s+([IVXLCDM]+)\\b")
    private val kingRoman = Regex("\\b(\\p{Lu}\\p{Ll}{2,})\\s+([IVX]{1,6})\\b(?!\\.\\p{Lu})")
    private val feminineNames = setOf("Elisabetta", "Caterina", "Maria", "Margherita", "Giovanna", "Cristina", "Isabella", "Cleopatra")

    private fun romans(s: String): String {
        var t = centuryAfter.replace(s) { m -> ItalianNumbers.roman(m.groupValues[1])?.let { ItalianNumbers.ordinal(it) + " secolo" } ?: m.value }
        t = centuryBefore.replace(t) { m ->
            val r = m.groupValues[2]
            if (r == r.uppercase()) ItalianNumbers.roman(r)?.let { "secolo " + ItalianNumbers.ordinal(it) } ?: m.value else m.value
        }
        t = chapterRoman.replace(t) { m ->
            val r = m.groupValues[2]
            if (r != r.uppercase()) return@replace m.value
            ItalianNumbers.roman(r)?.let {
                val fem = m.groupValues[1].lowercase() in setOf("parte", "scena", "sezione")
                m.groupValues[1] + " " + ItalianNumbers.ordinal(it, fem)
            } ?: m.value
        }
        return kingRoman.replace(t) { m ->
            val n = ItalianNumbers.roman(m.groupValues[2]) ?: return@replace m.value
            m.groupValues[1] + " " + ItalianNumbers.ordinal(n, m.groupValues[1] in feminineNames)
        }
    }

    private fun decimal(s: String): String {
        val p = s.split(',')
        val int = card(p[0])
        if (p.size == 1) return int
        val dec = p[1]
        val zeros = dec.takeWhile { it == '0' }.length
        val tail = dec.drop(zeros)
        return int + " virgola " + (List(zeros) { "zero" } + (if (tail.isEmpty()) emptyList() else listOf(if (tail.length <= 3) card(tail) else tail.map { card(it.toString()) }.joinToString(" ")))).joinToString(" ")
    }

    private fun isOne(s: String) = s == "1"

    private fun money(s: String): String {
        val cur = mapOf("€" to ("euro" to "euro"), "$" to ("dollaro" to "dollari"), "£" to ("sterlina" to "sterline"))
        fun say(n: String, c: String): String {
            val (one, many) = cur.getValue(c)
            val p = n.split(',')
            val head = if (isOne(p[0])) (if (c == "£") "una" else "un") + " $one" else "${card(p[0])} $many"
            return if (p.size == 2 && p[1].length == 2 && p[1] != "00") "$head e ${card(p[1])}" else if (p.size == 2 && p[1] != "00") "${decimal(n)} $many" else head
        }
        val a = Regex("([€$£])\\s?($NUM)").replace(s) { say(it.groupValues[2], it.groupValues[1]) }
        return Regex("($NUM)\\s?([€$£])").replace(a) { say(it.groupValues[1], it.groupValues[2]) }
    }

    private fun measures(s: String): String {
        var t = Regex("($NUM)\\s?%").replace(s) { decimal(it.groupValues[1]) + " per cento" }
        for ((u, w) in units) {
            t = Regex("(?<![\\p{L}\\d.,])($NUM)${if (u == "°") "°(?=\\s+(?:gradi|all'ombra|sotto|sopra))" else "\\s?" + Regex.escape(u) + "(?![\\p{L}'])"}").replace(t) {
                val n = it.groupValues[1]
                if (isOne(n)) "un ${w.first}" else "${decimal(n)} ${w.second}"
            }
        }
        return t
    }

    private fun ordinals(s: String) = Regex("\\b(\\d{1,4})\\s?([°ºª])").replace(s) {
        ItalianNumbers.ordinal(it.groupValues[1].toInt(), it.groupValues[2] == "ª")
    }

    private fun numbers(s: String): String {
        var t = Regex("\\bn\\.\\s?(?=\\d)", RegexOption.IGNORE_CASE).replace(s, "numero ")
        t = Regex("(?<=\\d)\\s?[-–](?=\\s?\\d)").replace(t, " ")           // 1914-1918
        t = Regex("(?<![\\p{L}\\d])-(?=\\d)").replace(t, "meno ")
        return Regex("(?<![\\d])($NUM)").replace(t) { m ->
            val v = m.value
            val spoken = if (v.length > 1 && v[0] == '0' && !v.contains(',') || v.filter { it.isDigit() }.length > 12) {
                v.filter { it.isDigit() }.map { card(it.toString()) }.joinToString(" ")
            } else decimal(v)
            val prevLetter = m.range.first > 0 && t[m.range.first - 1].isLetter()
            val nextLetter = m.range.last + 1 < t.length && t[m.range.last + 1].isLetter()
            (if (prevLetter) " " else "") + spoken + (if (nextLetter) " " else "")
        }
    }

    private fun symbols(s: String) = s
        .replace("&", " e ").replace("+", " più ").replace("=", " uguale ").replace("@", " chiocciola ")
        .replace("§", " paragrafo ").replace(Regex("[*_#^~|<>{}\\\\]"), " ").replace("/", " ").replace("©", "").replace("®", "").replace("™", "")

    /** Il modello interpreta punti, virgole, ? e !. Virgolette e lineette diventano pause naturali. */
    private fun punctuation(s: String) = s
        .replace(Regex("\\.{3,}|…"), "… ")
        .replace(Regex("([.!?…])\\s*[»”\"]\\s*[,;]?"), "$1 ")
        .replace(Regex(",?\\s*[«“„]\\s*"), " ").replace(Regex("\\s*[»”]\\s*(?=[,.;:!?])"), "").replace(Regex("[»”\"]"), " ")
        .replace(Regex("^\\s*[—–-]\\s*"), "").replace(Regex("([.!?…,;:])\\s*[—–]\\s*"), "$1 ").replace(Regex("\\s+[—–-]+\\s+|[—–]"), ", ")
        .replace(Regex("\\s*[(\\[]\\s*"), ", ").replace(Regex("\\s*[)\\]]\\s*(?=[,.;:!?])"), "").replace(Regex("\\s*[)\\]]"), ",")
        .replace(Regex("(^|\\s)'(?=\\p{L})"), "$1").replace(Regex("(?<=[.!?,])'"), "")
        .replace(Regex("\\s+(?=[,.;:!?…])"), "").replace(Regex(",\\s*(?=[,.;:!?…])"), "").replace(Regex("([,;:])[,;:]+"), "$1")
        .replace(Regex("^[\\s,;:.]+"), "").replace(Regex("(!\\?|\\?!)[!?]*"), "?").replace(Regex("!{2,}"), "!").replace(Regex("\\?{2,}"), "?")
        .replace(Regex("([,;:!?])(?=\\p{L})"), "$1 ")
}
