package it.voxlibro.app.text

/** Numeri in lettere secondo l'ortografia italiana (elisioni e accento su "tré" compresi). */
object ItalianNumbers {
    private val units = arrayOf(
        "zero", "uno", "due", "tre", "quattro", "cinque", "sei", "sette", "otto", "nove", "dieci",
        "undici", "dodici", "tredici", "quattordici", "quindici", "sedici", "diciassette", "diciotto", "diciannove",
    )
    private val tens = arrayOf("", "", "venti", "trenta", "quaranta", "cinquanta", "sessanta", "settanta", "ottanta", "novanta")

    fun cardinal(n: Long): String {
        if (n < 0) return "meno " + cardinal(-n)
        if (n < 20) return units[n.toInt()]
        val word = build(n)
        // I composti che finiscono in "tre" vogliono l'accento: ventitré, centotré.
        return if (word.endsWith("tre")) word.dropLast(1) + "é" else word
    }

    private fun build(n: Long): String = when {
        n == 0L -> ""
        n < 20 -> units[n.toInt()]
        n < 100 -> {
            val t = tens[(n / 10).toInt()]
            val u = n % 10
            when (u) {
                0L -> t
                1L, 8L -> t.dropLast(1) + units[u.toInt()]
                else -> t + units[u.toInt()]
            }
        }
        n < 1_000 -> {
            val h = if (n / 100 == 1L) "cento" else units[(n / 100).toInt()] + "cento"
            val r = build(n % 100)
            if (r.startsWith("ott")) h.dropLast(1) + r else h + r   // centottanta
        }
        n < 1_000_000 -> (if (n / 1000 == 1L) "mille" else build(n / 1000).let { if (it == "uno") "un" else it } + "mila") + build(n % 1000)
        n < 1_000_000_000 -> scale(n, 1_000_000, "un milione", "milioni")
        n < 1_000_000_000_000 -> scale(n, 1_000_000_000, "un miliardo", "miliardi")
        else -> n.toString().map { units[it - '0'] }.joinToString(" ")
    }

    private fun scale(n: Long, size: Long, one: String, many: String): String {
        val head = n / size
        val rest = n % size
        val h = if (head == 1L) one else "${build(head)} $many"
        return if (rest == 0L) h else "$h ${build(rest)}"
    }

    private val ordinals = arrayOf("", "primo", "secondo", "terzo", "quarto", "quinto", "sesto", "settimo", "ottavo", "nono", "decimo")

    fun ordinal(n: Int, feminine: Boolean = false): String {
        val m = when {
            n <= 0 -> return cardinal(n.toLong())
            n <= 10 -> ordinals[n]
            else -> {
                val c = build(n.toLong())
                val last = n % 10
                val teen = n % 100 in 11..19
                when {
                    !teen && last == 3 -> c + "esimo"           // ventitreesimo
                    !teen && last == 6 -> c + "esimo"           // ventiseiesimo
                    c.endsWith("mila") -> c.dropLast(4) + "millesimo"
                    c.endsWith("mille") -> c.dropLast(1) + "simo"
                    else -> c.dropLast(1) + "esimo"
                }
            }
        }
        return if (feminine) m.dropLast(1) + "a" else m
    }

    /** Valore di un numero romano ben formato, altrimenti null. */
    fun roman(s: String): Int? {
        if (!ROMAN.matches(s) || s.isEmpty()) return null
        val v = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50, 'C' to 100, 'D' to 500, 'M' to 1000)
        var tot = 0
        for (i in s.indices) {
            val a = v.getValue(s[i])
            val b = if (i + 1 < s.length) v.getValue(s[i + 1]) else 0
            tot += if (a < b) -a else a
        }
        return tot
    }

    private val ROMAN = Regex("M{0,3}(CM|CD|D?C{0,3})(XC|XL|L?X{0,3})(IX|IV|V?I{0,3})")
}
