package it.voxlibro.app

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import it.voxlibro.app.data.ThemeMode
import it.voxlibro.app.engine.AudioCache
import it.voxlibro.app.engine.Catalog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** L'app vera, con WorkManager avviato a mano perché nei test non parte da solo. */
class TestApp : App() {
    override fun onCreate() { androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(this); super.onCreate()
        org.robolectric.Shadows.shadowOf(this).declareComponentUnbindable(android.content.ComponentName(this, it.voxlibro.app.player.PlaybackService::class.java)) }   // il servizio si prova su Android
}

/** Percorre le schermate reali premendo i comandi e salva le immagini in build/schermate. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-420dpi", application = TestApp::class)
class UiTest {
    @get:Rule val c = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<App>()

    private fun shot(name: String) { c.waitForIdle(); val b = c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureToImage().asAndroidBitmap(); File("build/schermate").apply { mkdirs() }.let { d -> File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
    private fun wait(what: String, sec: Int = 20, f: () -> Boolean) = try { c.waitUntil(sec * 1000L) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); f() } } catch (e: Throwable) { shot("errore"); throw AssertionError("Attesa fallita: $what", e) }
    private fun text(t: String) = c.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty()

    /** Ferma subito la voce: mentre suona, l'orologio simulato non lascia mai l'interfaccia a riposo. */
    private fun openPlayer() {
        val end = System.currentTimeMillis() + 20_000
        while (app.narrator.now.value.audio == null) { check(System.currentTimeMillis() < end) { "il lettore non si apre" }; org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(20) }
        c.runOnUiThread { app.narrator.pause() }
        wait("lettore") { text("Capitolo 1 di 2") }
    }

    @Test fun percorsoCompleto() {
        wait("home") { text("Il tuo primo audiolibro") }; shot("01-home-vuota")
        assertTrue(app.models.install(Catalog.models.first()))

        // Audio vero generato da EngineTest, se presente.
        File("build/test-cache").listFiles()?.forEach { it.copyTo(File(app.cacheDir, "audio/${it.name}"), true) }
        val txt = File("src/test/resources/libro_prova.txt")
        val id = runBlocking {
            app.library.importFile(Samples.epub(12), "pinocchio.epub") {}
            app.library.importFile(txt, "Il faro.txt") {}
        }
        wait("libro in home") { text("Il faro") }; shot("02-home")
        c.onNodeWithText("Libreria").performClick(); wait("libreria") { text("Titolo o autore") }; shot("03-libreria")
        c.onNodeWithText("Titolo o autore").performTextInput("pinoc"); wait("filtro") { !text("Il faro") }
        c.onNodeWithText("Voci").performClick(); wait("voci") { text("Stefano") }; shot("04-voci")
        c.onNodeWithText("Femminile").performClick(); wait("filtro voci") { !text("Stefano") && text("Carola") }
        c.onAllNodesWithText("Usa")[0].performClick(); wait("voce scelta") { app.settings.now.voiceId == "pk-caro_davy" }
        c.onNodeWithText("Carola").performClick(); wait("anteprima") { text("Testo di prova") }; shot("05-anteprima")
        c.onNodeWithContentDescription("Indietro").performClick()
        c.onNodeWithText("Impostazioni").performClick(); wait("impostazioni") { text("Aspetto") }; shot("06-impostazioni")
        c.onNodeWithText("Verifica la privacy").performScrollTo().performClick(); wait("privacy") { text("Non può collegarsi a Internet") }; shot("07-privacy")
        c.onNodeWithContentDescription("Indietro").performClick(); wait("ritorno") { text("Aspetto") }
        c.onNodeWithText("Modelli vocali").performScrollTo().performClick(); wait("modelli") { text("Rimuovi") }; shot("08-modelli")
        c.onNodeWithContentDescription("Indietro").performClick(); wait("ritorno") { text("Aspetto") }

        // Lettore
        c.onNodeWithText("Home").performClick(); wait("home") { text("Il faro") }
        c.onAllNodesWithText("Il faro")[0].performClick()
        openPlayer(); shot("09-lettore")
        c.onNodeWithContentDescription("Capitolo successivo").performClick(); wait("capitolo 2") { app.narrator.now.value.chapter == 1 }
        c.onNodeWithContentDescription("Capitolo precedente").performClick(); wait("capitolo 1") { app.narrator.now.value.chapter == 0 }
        c.onNodeWithContentDescription("Avanti di 15 secondi").performClick(); wait("salto") { app.narrator.now.value.positionMs > 10_000 }
        c.onNodeWithContentDescription("Aggiungi segnalibro").performClick()
        wait("segnalibro salvato") { runBlocking { app.library.dao.bookmarks(id).first() }.size == 1 }
        c.onNodeWithContentDescription("Segnalibri").performClick(); wait("segnalibro") { c.onAllNodesWithContentDescription("Elimina segnalibro").fetchSemanticsNodes().isNotEmpty() }; shot("10-segnalibri")
        c.runOnUiThread { app.narrator.bookmark() }; wait("elenco aggiornato dal vivo") { c.onAllNodesWithContentDescription("Elimina segnalibro").fetchSemanticsNodes().size == 2 }
        c.runOnUiThread { c.activity.onBackPressedDispatcher.onBackPressed() }
    }

    @Test fun lettoreScuroRicercaEsportazione() {
        app.settings.update { it.copy(theme = ThemeMode.DARK) }
        assertTrue(app.models.install(Catalog.models.first()))
        val id = runBlocking { app.library.importFile(File("src/test/resources/libro_prova.txt"), "Il faro.txt") {} }
        wait("home") { text("Il faro") }; shot("11-home-scura")
        c.onAllNodesWithText("Il faro")[0].performClick(); openPlayer(); shot("12-lettore-scuro")
        c.onNodeWithText("Timer").performScrollTo().performClick(); wait("timer") { text("Alla fine del capitolo") }; c.onNodeWithText("Alla fine del capitolo").performClick(); wait("timer attivo") { app.narrator.now.value.sleepAtChapterEnd }
        c.onNodeWithText("1x").performScrollTo().performClick(); wait("velocita") { text("Volume della voce") }; shot("13-velocita"); c.onNodeWithText("1,5x").performClick(); wait("1,5x") { app.narrator.now.value.speed == 1.5f }
    }

    @Test fun fileInaccessibile() {
        ImportCenter.start(app, listOf(android.net.Uri.parse("file:///non/esiste.pdf")))
        wait("messaggio di errore") { text("Importazione non riuscita") }
        c.onNodeWithText("Chiudi").performClick(); wait("chiuso") { !text("Importazione non riuscita") }
    }

    @Test fun ricercaEdEsportazione() {
        assertTrue(app.models.install(Catalog.models.first()))
        runBlocking { app.library.importFile(File("src/test/resources/libro_prova.txt"), "Il faro.txt") {} }
        wait("home") { text("Il faro") }
        c.onAllNodesWithText("Il faro")[0].performClick(); openPlayer()
        c.onNodeWithContentDescription("Cerca nel testo").performClick(); wait("ricerca") { text("Cerca nel libro") }
        c.onNodeWithText("Cerca nel libro").performTextInput("torneremo"); wait("risultato") { text("1 risultati") || text("1 risultato") }; shot("14-ricerca")
        c.onAllNodesWithText("disse lui", substring = true)[0].performClick(); wait("salto al risultato") { app.narrator.now.value.chapter == 1 }
        c.runOnUiThread { app.narrator.pause() }
        c.onNodeWithText("Esporta").performScrollTo().performClick(); wait("esporta") { text("Esporta audiolibro") }; shot("15-esporta")
    }
}
