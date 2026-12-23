package it.voxlibro.app

import android.content.ComponentName
import android.net.TrafficStats
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import android.provider.DocumentsContract
import android.util.Log
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import it.voxlibro.app.engine.*
import it.voxlibro.app.export.ExportWorker
import it.voxlibro.app.player.PlaybackService
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.TimeUnit

/** Prove sul dispositivo. I tempi dipendono dal telefono; su emulatore senza accelerazione sono molto più lunghi. */
@RunWith(AndroidJUnit4::class)
class DeviceTest {
    private val app = ApplicationProvider.getApplicationContext<App>()
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val pocket = Catalog.models.first()
    private fun log(s: String) { Log.i("VOXTEST", s) }
    private fun pss() = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss / 1024
    private fun <T> ui(f: () -> T): T { var r: T? = null; ins.runOnMainSync { r = f() }; @Suppress("UNCHECKED_CAST") return r as T }
    private fun waitFor(what: String, sec: Int, f: () -> Boolean) { val end = SystemClock.elapsedRealtime() + sec * 1000L; while (!f()) { if (SystemClock.elapsedRealtime() > end) fail("Tempo scaduto: $what"); Thread.sleep(300) } }
    private val libro = ins.context.assets.open("libro_prova.txt").reader().readText()
    private fun txt(name: String, s: String) = File(app.cacheDir, name).apply { writeText(s) }

    @Before fun model() { assertTrue(app.models.install(pocket)) }

    @Test fun t1_pdf500() = runBlocking {
        PDFBoxResourceLoader.init(app)
        val f = File(app.cacheDir, "libro500.pdf")
        f.delete(); PDDocument().use { d ->
            for (p in 1..500) { val pg = PDPage(); d.addPage(pg); PDPageContentStream(d, pg).use { c ->
                c.beginText(); c.setFont(PDType1Font.TIMES_ROMAN, 11f); c.newLineAtOffset(60f, 750f); c.showText("IL LIBRO DI PROVA"); c.newLineAtOffset(0f, -30f)
                if (p % 50 == 1) { c.showText("Capitolo ${p / 50 + 1}"); c.newLineAtOffset(0f, -20f) }
                repeat(28) { k -> c.showText("Riga $k della pagina ${it.voxlibro.app.text.ItalianNumbers.cardinal(p * 31L + k).replace("é", "e")}: il vento soffiava forte sul mare e nessuno osava uscire,"); c.newLineAtOffset(0f, -20f) }
                c.showText("$p"); c.endText() } }
            d.save(f)
        }
        val t = SystemClock.elapsedRealtime(); val id = app.library.importFile(f, "libro500.pdf") {}
        val b = app.library.dao.get(id)!!; val ch = app.library.dao.chapters(id)
        log("PDF 500 pagine: ${(SystemClock.elapsedRealtime() - t) / 1000} s, ${b.chapterCount} capitoli, ${b.totalChars} caratteri, PSS ${pss()} MB")
        assertTrue(ch.count { it.title.startsWith("Capitolo") } >= 10); assertTrue(b.totalChars > 1_000_000)
        assertFalse(app.library.chapterText(id, 1).contains("IL LIBRO DI PROVA"))
        assertTrue(app.library.search(id, "nessuno osava", 10).size == 10)
        app.library.delete(id); assertFalse(app.library.dir(id).exists())
    }

    /** Motore nativo sul dispositivo. Senza accelerazione hardware può richiedere molti minuti. */
    @Test fun t9_motore() {
        val v = Catalog.voices[0]; val t = SystemClock.elapsedRealtime()
        val p = app.speech.speak("Buonasera a tutti.", v, 0); val dt = (SystemClock.elapsedRealtime() - t) / 1000f
        log("Sintesi: ${p.seconds} s di audio in $dt s, PSS ${pss()} MB"); assertTrue(p.seconds in 0.6f..4f)
        Wav.write(File(app.filesDir, "prova.wav"), p)
    }

    /** Lettura, cambio voce, ripresa e assenza di traffico di rete. */
    @Test fun t3_lettura() = runBlocking {
        val uid = Process.myUid(); val net0 = TrafficStats.getUidRxBytes(uid) + TrafficStats.getUidTxBytes(uid)
        val id = app.library.importFile(txt("libro.txt", libro), "libro.txt") {}
        val n = ui { app.narrator }
        ui { n.setVoice(Catalog.voices[0]); n.openBook(id) }
        waitFor("avvio audio", 400) { n.now.value.playing && !n.now.value.preparing && n.now.value.positionMs > 300 }
        log("In lettura: ${n.now.value.chapters.size} capitoli, posizione ${n.now.value.positionMs} ms")
        ins.uiAutomation.executeShellCommand("input keyevent KEYCODE_SLEEP").close()
        val pm = app.getSystemService(android.os.PowerManager::class.java); waitFor("schermo spento", 60) { !pm.isInteractive }
        val p0 = n.now.value.let { it.chapter * 1_000_000L + it.positionMs }; Thread.sleep(8000); val p1 = n.now.value.let { it.chapter * 1_000_000L + it.positionMs }
        log("Schermo spento: avanzamento ${p1 - p0} ms in 8 s"); assertTrue(p1 > p0 + 2000)
        waitFor("secondo capitolo", 900) { n.now.value.chapter == 1 }
        ui { n.setVoice(Catalog.voices[1]) }
        waitFor("voce cambiata", 600) { n.now.value.audio?.voice?.id == Catalog.voices[1].id }
        waitFor("lettura con la nuova voce", 300) { n.now.value.playing && !n.now.value.preparing && n.now.value.positionMs > 500 }
        ui { n.pause() }; Thread.sleep(1500)
        ins.uiAutomation.executeShellCommand("input keyevent KEYCODE_WAKEUP").close()
        val b = app.library.dao.get(id)!!
        assertEquals("posizione salvata", 1, b.chapter); assertTrue(b.lastPlayedAt > 0)
        val net = TrafficStats.getUidRxBytes(uid) + TrafficStats.getUidTxBytes(uid) - net0
        log("Traffico di rete durante la lettura: $net byte"); assertEquals(0L, net)
        assertEquals(android.content.pm.PackageManager.PERMISSION_DENIED, app.checkSelfPermission(android.Manifest.permission.INTERNET))
        ui { n.closeIf(id) }; app.library.delete(id)
    }

    @Test fun t4_esportazione() = runBlocking {
        val id = app.library.importFile(txt("esporta.txt", libro), "esporta.txt") {}
        val tree = DocumentsContract.buildTreeDocumentUri("it.voxlibro.app.testdocs", "root"); val out = File(app.filesDir, "testdocs").apply { deleteRecursively() }
        for (mp3 in listOf(true, false)) {
            ExportWorker.start(app, id, if (mp3) null else 0, Catalog.voices[0], if (mp3) 1f else 1.5f, mp3, tree)
            waitFor("esportazione", 1200) { WorkManager.getInstance(app).getWorkInfosByTag(ExportWorker.TAG).get().all { it.state.isFinished } }
            assertTrue(WorkManager.getInstance(app).getWorkInfosByTag(ExportWorker.TAG).get().all { it.state == WorkInfo.State.SUCCEEDED })
        }
        val files = File(out, "esporta").listFiles()!!.sortedBy { it.name }
        files.forEach { log("Esportato ${it.name}: ${it.length()} byte") }
        assertEquals(3, files.size); assertTrue(files.all { it.length() > 5000 })
        assertEquals("ID3", files.first { it.extension == "mp3" }.inputStream().use { i -> ByteArray(3).also { i.read(it) } }.decodeToString())
        app.library.delete(id)
    }

    /** Stesso percorso di Android Auto e del blocco schermo: collegamento al servizio, libreria, comandi. */
    @Test fun t5_servizio() = runBlocking {
        val id = app.library.importFile(txt("faro.txt", libro), "Il faro.txt") {}
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val b = ui { MediaBrowser.Builder(app, token).buildAsync() }.get(240, TimeUnit.SECONDS)
        val root = ui { b.getLibraryRoot(null) }.get(60, TimeUnit.SECONDS).value!!
        val books = ui { b.getChildren(root.mediaId, 0, 50, null) }.get(60, TimeUnit.SECONDS).value!!
        val item = books.first { it.mediaId == "book:$id" }; log("Android Auto vede ${books.size} libri: ${item.mediaMetadata.title}")
        ui { b.setMediaItem(item); b.prepare(); b.play() }
        waitFor("riproduzione dal servizio", 200) { ui { b.isPlaying && b.currentPosition > 300 } }
        waitFor("servizio in primo piano", 60) { shell("dumpsys activity services it.voxlibro.app/.player.PlaybackService").contains("isForeground=true") }
        log("In primo piano; capitolo ${ui { b.mediaMetadata.title }} di ${ui { b.mediaMetadata.albumTitle }}, ${ui { b.mediaItemCount }} tracce, durata ${ui { b.duration }} ms")
        assertEquals("libro giusto", "Il faro", ui { b.mediaMetadata.albumTitle.toString() })
        ui { b.seekToNextMediaItem() }; waitFor("traccia successiva", 60) { ui { b.currentMediaItemIndex == 1 } }
        ui { b.seekBack() }; ui { b.setPlaybackSpeed(1.5f) }; waitFor("velocita", 30) { app.narrator.now.value.speed == 1.5f }
        ui { b.pause() }; waitFor("pausa", 30) { !app.narrator.now.value.playing }
        ui { app.narrator.setSpeed(1f); b.release(); app.narrator.closeIf(id) }; app.library.delete(id)
    }

    private fun shell(c: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(c)).bufferedReader().use { it.readText() }
}
