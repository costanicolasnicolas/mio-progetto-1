package app.dettami

import org.junit.Assert.assertEquals
import org.junit.Test

class TextCleanerTest {
    @Test fun togliEsitazioni() {
        assertEquals("Domani vado a Catania.", TextCleaner.ruleFilter("Ehm, domani vado, uhm, a Catania."))
    }

    @Test fun togliIntercalareInizioFrase() {
        assertEquals("Ci vediamo alle otto. Porta i documenti.",
            TextCleaner.ruleFilter("Allora, ci vediamo alle otto. Cioè, porta i documenti."))
    }

    @Test fun lasciaIntercalareInMezzo() {
        assertEquals("Vengo, cioè, forse vengo.", TextCleaner.ruleFilter("Vengo, cioè, forse vengo."))
        assertEquals("E allora andiamo.", TextCleaner.ruleFilter("E allora andiamo."))
    }

    @Test fun togliRipetizioni() {
        assertEquals("Il contratto è pronto.", TextCleaner.ruleFilter("Il il contratto è è pronto."))
    }

    @Test fun lasciaEnfasi() {
        assertEquals("È molto molto bello.", TextCleaner.ruleFilter("È molto molto bello."))
    }

    @Test fun noFalsiPositiviSuParole() {
        assertEquals("Hemingway e umami.", TextCleaner.ruleFilter("Hemingway e umami."))
        assertEquals("Mamma mia, che caldo.", TextCleaner.ruleFilter("Mamma mia, che caldo."))
    }

    @Test fun pulisceAllucinazioni() {
        assertEquals("Ciao a tutti.",
            TextCleaner.baseCleanup(" Ciao a tutti. Sottotitoli creati dalla comunità Amara.org"))
        assertEquals("", TextCleaner.baseCleanup(" [Musica]"))
    }
}
