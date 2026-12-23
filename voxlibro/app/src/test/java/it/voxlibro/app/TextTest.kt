package it.voxlibro.app

import it.voxlibro.app.text.*
import org.junit.Assert.*
import org.junit.Test

class TextTest {
    private fun n(i: String, o: String) = assertEquals(o, ItalianNormalizer.normalize(i))

    @Test fun cardinali() {
        val m = mapOf(0L to "zero", 3L to "tre", 21L to "ventuno", 23L to "ventitré", 28L to "ventotto", 101L to "centouno", 180L to "centottanta",
            1000L to "mille", 1861L to "milleottocentosessantuno", 2000L to "duemila", 21000L to "ventunomila", 1_000_000L to "un milione", 2_500_003L to "due milioni cinquecentomilatré")
        m.forEach { (k, v) -> assertEquals(v, ItalianNumbers.cardinal(k)) }
    }

    @Test fun ordinaliERomani() {
        assertEquals("ventitreesimo", ItalianNumbers.ordinal(23)); assertEquals("undicesimo", ItalianNumbers.ordinal(11))
        assertEquals("sedicesimo", ItalianNumbers.ordinal(16)); assertEquals("ventunesimo", ItalianNumbers.ordinal(21)); assertEquals("terza", ItalianNumbers.ordinal(3, true))
        assertEquals("quattordicesimo", ItalianNumbers.ordinal(14))
        assertEquals(1999, ItalianNumbers.roman("MCMXCIX")); assertNull(ItalianNumbers.roman("IIII"))
    }

    @Test fun date() {
        n("Nacque il 25/12/1996 a Roma.", "Nacque il venticinque dicembre millenovecentonovantasei a Roma.")
        n("Il 1 maggio 1920", "Il primo maggio millenovecentoventi")
        n("Il 1° maggio", "Il primo maggio")
        n("La guerra del 1914-1918.", "La guerra del millenovecentoquattordici millenovecentodiciotto.")
    }

    @Test fun oreENumeri() {
        n("Arrivò alle 8:30.", "Arrivò alle otto e trenta.")
        n("Arrivò alle 21.05.", "Arrivò alle ventuno e cinque.")
        n("Erano 1.250 uomini.", "Erano milleduecentocinquanta uomini.")
        n("Costa 12,50 €.", "Costa dodici euro e cinquanta.")
        n("Un aumento del 3,5%.", "Un aumento del tre virgola cinque per cento.")
        n("Pesava 80 kg e correva 5 km.", "Pesava ottanta chili e correva cinque chilometri.")
    }

    @Test fun romaniNelTesto() {
        n("Nel XIX secolo", "Nel diciannovesimo secolo"); n("nel secolo XVI", "nel secolo sedicesimo")
        n("Papa Giovanni XXIII parlò", "Papa Giovanni ventitreesimo parlò"); n("Capitolo IV", "Capitolo quarto")
        n("Vittorio Emanuele II", "Vittorio Emanuele secondo")
    }

    @Test fun abbreviazioni() {
        n("Il sig. Rossi e la sig.ra Bianchi", "Il signor Rossi e la signora Bianchi")
        n("Pane, olio, ecc. Poi uscì.", "Pane, olio, eccetera. Poi uscì.")
        n("La chiesa di S. Lucia e S. Antonio", "La chiesa di Santa Lucia e Sant'Antonio")
        n("la citta' e la verita'", "la città e la verità"); n("un po' di pane", "un po' di pane"); n("E' tardi, perche' piove", "È tardi, perché piove")
        n("'La vita' disse", "La vita disse")
    }

    @Test fun dialoghi() {
        n("«Chi è?» domandò.", "Chi è? domandò."); n("— Vieni, — disse lei — ti aspetto.", "Vieni, disse lei, ti aspetto.")
        n("“Sì”, rispose.", "Sì, rispose."); n("Era lui (lo sapeva) e rise.", "Era lui, lo sapeva, e rise.")
        n("Che?! Mai!!", "Che? Mai!")
    }

    @Test fun nonRestanoCifre() {
        val x = ItalianNormalizer.normalize("Tel. 095 123456, n. 5, 3x2, A4, il '68, 1/2, 007, 1.000.000, 10°C, -3 gradi")
        assertFalse(x, x.any { it.isDigit() })
    }

    @Test fun segmentiNonPerdonoTesto() {
        val t = "Capitolo I\nIl dott. Rossi arrivò. «Chi è?» disse. Sì. " + "Parola lunga, ".repeat(80) + "fine.\n\n" + "Senza punteggiatura ".repeat(60)
        val s = Segmenter.segment(t)
        fun norm(x: String) = x.filter { !it.isWhitespace() }
        assertEquals(norm(t), norm(s.joinToString("") { it.text }))
        s.forEach { assertTrue(it.text.length <= Segmenter.MAX); assertEquals(it.text, t.substring(it.start, it.start + it.text.length)) }
        s.zipWithNext().forEach { (a, b) -> assertTrue("parola spezzata", t[a.start + a.text.length].isWhitespace() && b.start > a.start) }
    }

    @Test fun abbreviazioniNonChiudonoLaFrase() {
        val t = "Il sig. Rossi, nato a S. Agata, incontrò il prof. Verdi davanti alla chiesa grande. Poi ripartì subito verso casa, senza mai voltarsi indietro."
        assertEquals(2, Segmenter.sentences(t, 0, t.length).size)
    }

    @Test fun pagineRipulite() {
        val pages = (1..20).map { "ALESSANDRO MANZONI\nRiga normale numero $it che prosegue nella riga succes-\nsiva senza interruzioni di sorta e finisce.\nI promessi sposi  $it" }
        val c = PageCleaner(pages)
        val body = PageCleaner.reflow(pages.flatMap { c.clean(it) })
        assertFalse(body.contains("MANZONI")); assertFalse(body.contains("promessi sposi")); assertTrue(body.contains("riga successiva"))
        assertEquals(20, Regex("Riga normale").findAll(body).count())
    }

    @Test fun capitoli() {
        val out = ArrayList<RawChapter>()
        ChapterDetector.split(sequenceOf("Prologo", "Testo.", "Capitolo I", "Uno.", "CAPITOLO 2 – Il viaggio", "Due.", "Capitolo per capitolo la storia avanzava, lenta e inesorabile, verso la sua fine.")) { out += it }
        assertEquals(listOf("Prologo", "Capitolo I", "CAPITOLO 2 – Il viaggio"), out.map { it.title })
        out.clear(); ChapterDetector.split(generateSequence { "x".repeat(999) + "." }.take(100)) { out += it }
        assertTrue(out.size in 3..4 && out.all { it.text.length <= ChapterDetector.MAX_PART + 1100 })
    }
}
