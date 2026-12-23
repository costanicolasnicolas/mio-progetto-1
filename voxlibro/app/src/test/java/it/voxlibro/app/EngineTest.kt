package it.voxlibro.app

import it.voxlibro.app.engine.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Genera voce vera con i modelli veri, sullo stesso codice Kotlin che gira sul telefono. */
class EngineTest {
    private val dir = File("src/main/assets/models/pocket-it")

    @Test fun impronteDelCatalogo() {
        assumeTrue(dir.exists())
        val p = Catalog.models.first()
        p.files.forEach { assertEquals(it.name, it.sha256, ModelStore.sha(File(dir, it.name))) }
        Catalog.voices.filter { it.modelId == p.id }.forEach { v -> assertTrue(p.files.any { it.name == v.file + ".vox" }); assertTrue(File("src/main/assets", v.sample).exists()) }
    }

    @Test fun tokenizer() {
        assumeTrue(dir.exists())
        // Riferimento ottenuto con la libreria ufficiale "tokenizers" di Hugging Face.
        val ref = File("src/test/resources/tokenizer_ref.tsv").readLines()
        val t = UnigramTokenizer(File(dir, "tokenizer.bin"))
        ref.forEach { l -> val (x, ids) = l.split('\t'); assertEquals(x, ids, t.encode(x).joinToString(" ")) }
        println("Tokenizer: ${ref.size} frasi identiche al riferimento")
    }

    @Test fun vociReali() {
        assumeTrue(dir.exists())
        val out = File("build/test-audio").apply { mkdirs() }
        PocketEngine(dir, { File(dir, it.file + ".vox") }, 2).use { e ->
            val text = "Era quasi mezzanotte quando Giulia sentì bussare alla porta."
            for (v in Catalog.voices.filter { it.modelId == "pocket-it" }.take(4)) {
                val t = System.nanoTime(); val p = e.synthesize(text, v, 1); val dt = (System.nanoTime() - t) / 1e9
                Wav.write(File(out, "${v.id}.wav"), p)
                println("${v.name}: ${"%.1f".format(p.seconds)} s di audio in ${"%.1f".format(dt)} s")
                assertTrue("durata ${p.seconds}", p.seconds in 2.5f..8f); assertTrue(p.samples.maxOf { kotlin.math.abs(it) } > 0.05f); assertTrue(p.samples.none { it.isNaN() })
            }
            // Ripetibile e interrompibile
            val v = Catalog.voices.first()
            assertArrayEquals(e.synthesize("Ciao.", v, 3).samples, e.synthesize("Ciao.", v, 3).samples, 0f)
            assertThrows(SynthesisCancelled::class.java) { e.synthesize(text, v, 1) { true } }
        }
    }

    @Test fun wavEHalfFloat() {
        assertEquals(1f, PocketEngine.halfToFloat(0x3C00), 0f); assertEquals(-2f, PocketEngine.halfToFloat(0xC000.toShort()), 0f); assertEquals(5.9604645e-8f, PocketEngine.halfToFloat(1), 0f)
        val f = File.createTempFile("test", ".wav"); Wav.write(f, Pcm(FloatArray(24000) { 0.5f }, 24000)); assertEquals(1000L, Wav.durationMs(f)); assertEquals(48044L, f.length())
    }

    /**
     * Catena completa (normalizzazione, generazione, controllo durata, pause) sul libro di prova.
     * I file prodotti hanno i nomi della cache dell'app: si possono copiare su un dispositivo per i test di riproduzione.
     */
    @Test fun libroDiProva() {
        assumeTrue(dir.exists())
        val out = File("build/test-cache").apply { deleteRecursively(); mkdirs() }
        val speech = Speech { PocketEngine(dir, { File(dir, it.file + ".vox") }, 2) }
        val chapters = ArrayList<it.voxlibro.app.text.RawChapter>()
        it.voxlibro.app.text.ChapterDetector.split(File("src/test/resources/libro_prova.txt").readLines().asSequence()) { chapters += it }
        assertEquals(2, chapters.size)
        var audio = 0.0; var err = 0.0; var n = 0; val t = System.nanoTime()
        for (v in listOf(Catalog.voices[0], Catalog.voices[1])) for (c in chapters) for (s in it.voxlibro.app.text.Segmenter.segment(c.text + "\n".repeat(0))) {
            val p = speech.speak(s.text, v, s.pauseMs); Wav.write(File(out, AudioCache.key(s.text, v, s.pauseMs)), p)
            val est = s.text.length / v.charsPerSecond + s.pauseMs / 1000.0; audio += p.seconds; err += kotlin.math.abs(p.seconds - est) / est; n++
        }
        speech.release()
        println("Libro di prova: $n segmenti, ${"%.0f".format(audio)} s di audio in ${"%.0f".format((System.nanoTime() - t) / 1e9)} s, errore medio della durata stimata ${"%.0f".format(err / n * 100)}%")
        assertTrue(err / n < 0.35)
    }
}
