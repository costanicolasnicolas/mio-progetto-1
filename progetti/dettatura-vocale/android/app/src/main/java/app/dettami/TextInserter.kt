package app.dettami

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Inserisce il testo nel campo attivo tramite accessibilità. Legge solo il campo in cui si scrive
 * (testo e posizione del cursore), niente altro. Se l'app rifiuta, il testo va negli appunti.
 */
object TextInserter {

    /** Testo da inserire, adattato a ciò che c'è prima del cursore (spazio e minuscola a metà frase). */
    fun adapt(before: String, text: String): String {
        var t = text.trim()
        if (t.isEmpty()) return t
        val prev = before.trimEnd()
        if (prev.isNotEmpty()) {
            val last = prev.last()
            val midSentence = last.isLetterOrDigit() || last == ',' || last == ';' || last == ':'
            if (midSentence && t[0].isUpperCase() && firstWordIsCommon(t)) {
                t = t[0].lowercaseChar() + t.substring(1)
            }
        }
        val needsSpace = before.isNotEmpty() && !before.last().isWhitespace() &&
            t.first() !in ".,;:!?)…"
        return (if (needsSpace) " " else "") + t
    }

    /**
     * A metà frase si abbassa la maiuscola solo per parole comuni (articoli, preposizioni, ecc.):
     * i nomi propri ("Marco", "Catania") restano maiuscoli.
     */
    private val COMMON = setOf(
        "il", "lo", "la", "i", "gli", "le", "un", "uno", "una", "e", "ed", "o", "ma", "però", "che",
        "di", "a", "da", "in", "con", "su", "per", "tra", "fra", "del", "della", "dei", "delle",
        "al", "alla", "ai", "alle", "nel", "nella", "nei", "sul", "sulla", "non", "se", "anche",
        "poi", "quindi", "perché", "quando", "come", "dove", "cosa", "questo", "questa", "quello",
        "quella", "ci", "si", "mi", "ti", "vi", "ne", "è", "sono", "ho", "ha", "abbiamo", "hanno",
        "era", "sarà", "va", "vado", "fa", "faccio", "domani", "oggi", "ieri", "adesso", "ora",
        "dopo", "prima", "tutto", "tutti", "molto", "più", "meno", "già", "ancora", "sempre", "mai",
        "allora", "invece", "inoltre", "comunque", "magari", "forse", "sì", "no", "grazie",
    )

    private fun firstWordIsCommon(t: String): Boolean =
        t.takeWhile { it.isLetter() || it == '\'' }.trimEnd('\'').lowercase() in COMMON

    fun insert(node: AccessibilityNodeInfo?, text: String): Boolean {
        if (node == null || !node.isEditable) return false
        node.refresh()
        val current = if (node.isShowingHintText) "" else node.text?.toString().orEmpty()
        var s = node.textSelectionStart
        var e = node.textSelectionEnd
        if (s < 0 || e < 0 || s > current.length || e > current.length) { s = current.length; e = s }
        if (s > e) { val x = s; s = e; e = x }
        val before = current.substring(0, s)
        val after = current.substring(e)
        val ins = adapt(before, text)
        val newText = before + ins + after
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
        }
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return false
        val cursor = before.length + ins.length
        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, cursor)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, cursor)
        })
        // alcune app rispondono "ok" ma ignorano il testo; altre (es. WhatsApp) lo aggiornano con un
        // piccolo ritardo: si ricontrolla un paio di volte prima di ripiegare sugli appunti
        val expected = ins.trim()
        repeat(3) { attempt ->
            if (attempt > 0) Thread.sleep(150)
            node.refresh()
            if (node.text?.toString().orEmpty().contains(expected)) return true
        }
        return false
    }

    fun copyToClipboard(context: Context, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Dettami", text))
    }
}
