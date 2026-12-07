package app.dettami

/**
 * Pulizia del testo, tutta locale e deterministica.
 * - [baseCleanup]: sempre attiva; toglie le "allucinazioni" tipiche di Whisper sul silenzio
 *   e le annotazioni tra parentesi quadre ([Musica], [Applausi]).
 * - [ruleFilter]: livello 1 della correzione AI; toglie esitazioni e parole ripetute.
 */
object TextCleaner {

    private val HALLUCINATIONS = listOf(
        Regex("""(?i)sottotitoli\s+(creati|a\s+cura)\s+(dalla|di)\b[^\n]*"""),
        Regex("""(?i)amara\.org"""),
        Regex("""(?i)\bQTSS\b"""),
    )
    private val BRACKETS = Regex("""\[[^\]]*]|\*[^*]*\*""")

    /** Esitazioni da togliere ovunque. */
    private val FILLERS = Regex(
        """(?i)(?:,\s*)?(?<![\p{L}'])(e+h+m+|u+h*m+|m+h+|e+h{2,}|h+m+)(?![\p{L}'])[,.…]*"""
    )

    /** Intercalari da togliere solo a inizio frase. */
    private val SENTENCE_START_FILLERS = Regex(
        """(?i)(^|[.!?…]\s+|\n\s*)(?:(?:cioè|cioe|allora)(?![\p{L}'])[,.…]*\s*)+"""
    )

    /** Parole ripetute volutamente per enfasi: non si toccano. */
    private val EMPHASIS = setOf(
        "molto", "piano", "pian", "via", "no", "sì", "si", "bene", "presto", "poco",
        "subito", "ciao", "pronto", "grazie", "forte", "tanto", "tanti", "tante", "quasi",
    )
    private val REPEATED = Regex("""(?i)(?<![\p{L}'])([\p{L}']+)(?:[\s,]+\1)+(?![\p{L}'])""")

    fun baseCleanup(input: String): String {
        var t = input
        for (r in HALLUCINATIONS) t = r.replace(t, "")
        t = BRACKETS.replace(t, "")
        return tidy(t)
    }

    fun ruleFilter(input: String): String {
        var t = FILLERS.replace(input, "")
        t = tidy(t)
        // ripete finché ci sono intercalari a inizio frase (es. "Allora, cioè, ...")
        var prev: String
        do {
            prev = t
            t = SENTENCE_START_FILLERS.replace(t) { it.groupValues[1] }
        } while (t != prev)
        t = REPEATED.replace(t) { m ->
            val w = m.groupValues[1]
            if (w.lowercase() in EMPHASIS) m.value else w
        }
        return capitalizeSentences(tidy(t))
    }

    /** Spazi multipli, spazi prima della punteggiatura, virgole orfane. */
    fun tidy(input: String): String {
        var t = input.replace(Regex("""[ \t ]+"""), " ")
        t = t.replace(Regex(""" +([,.;:!?…])"""), "$1")
        t = t.replace(Regex(""",(\s*[,.;:!?])"""), "$1")
        t = t.replace(Regex("""^[\s,;:]+"""), "")
        t = t.replace(Regex("""([.!?])\s*,+"""), "$1")
        t = t.replace(Regex(""" *\n *"""), "\n")
        return t.trim()
    }

    /** Maiuscola a inizio testo e dopo . ! ? (serve dopo aver tolto un intercalare iniziale). */
    fun capitalizeSentences(input: String): String {
        val sb = StringBuilder(input)
        var capNext = true
        for (i in sb.indices) {
            val c = sb[i]
            if (capNext && c.isLetter()) {
                sb.setCharAt(i, c.uppercaseChar()); capNext = false
            } else if (c == '.' || c == '!' || c == '?' || c == '\n') {
                capNext = true
            } else if (!c.isWhitespace() && c != '"' && c != '«' && c != '(') {
                capNext = false
            }
        }
        return sb.toString()
    }
}
