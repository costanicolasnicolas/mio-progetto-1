package it.voxlibro.app.engine

import java.io.DataInputStream
import java.io.File

/**
 * Tokenizer SentencePiece "unigram" (Viterbi sui punteggi del vocabolario).
 * File: int32 numero di pezzi, poi per ciascuno UTF (modified) + float32 punteggio; l'indice è la posizione.
 */
class UnigramTokenizer(file: File) {
    private val ids = HashMap<String, Int>()
    private val scores: FloatArray
    private val maxLen: Int
    private val unkPenalty: Float

    init {
        DataInputStream(file.inputStream().buffered()).use { d ->
            val n = d.readInt()
            scores = FloatArray(n)
            var m = 1
            for (i in 0 until n) {
                val s = d.readUTF(); scores[i] = d.readFloat()
                if (i > 3 || s.length == 1) { ids.putIfAbsent(s, i); m = maxOf(m, s.length) }
            }
            maxLen = m
        }
        unkPenalty = scores.min() - 10f
    }

    fun encode(text: String): LongArray {
        val s = "▁" + text.trim().replace(Regex("\\s+"), "▁")
        val best = FloatArray(s.length + 1) { Float.NEGATIVE_INFINITY }
        val from = IntArray(s.length + 1)
        val tok = IntArray(s.length + 1)
        best[0] = 0f
        for (i in s.indices) {
            if (best[i] == Float.NEGATIVE_INFINITY) continue
            var single = false
            for (l in 1..minOf(maxLen, s.length - i)) {
                val id = ids[s.substring(i, i + l)] ?: continue
                if (l == 1) single = true
                val sc = best[i] + scores[id]
                if (sc > best[i + l]) { best[i + l] = sc; from[i + l] = i; tok[i + l] = id }
            }
            if (!single && best[i] + unkPenalty > best[i + 1]) { best[i + 1] = best[i] + unkPenalty; from[i + 1] = i; tok[i + 1] = UNK }
        }
        val out = ArrayList<Long>()
        var p = s.length
        while (p > 0) {
            // Carattere fuori vocabolario: i suoi byte UTF-8, che occupano le posizioni da 4 in poi.
            if (tok[p] == UNK) s.substring(from[p], p).toByteArray().reversed().forEach { b -> out += (b.toInt() and 0xFF) + FIRST_BYTE }
            else out += tok[p].toLong()
            p = from[p]
        }
        return out.asReversed().toLongArray()
    }

    companion object { const val UNK = 0; private const val FIRST_BYTE = 4L }
}
