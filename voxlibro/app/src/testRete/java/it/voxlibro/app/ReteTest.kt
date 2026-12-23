package it.voxlibro.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import it.voxlibro.app.engine.*
import it.voxlibro.app.net.ModelSource
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

/** Scarica davvero Supertonic (145 MB), lo verifica e lo fa parlare. Si attiva con RETE=1. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ReteTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val pack = Catalog.models.first { it.engine == EngineKind.SUPERTONIC }

    @Test fun modalitaOfflineBloccaIlDownload() {
        ctx.getSharedPreferences("settings", 0).edit().putBoolean("offline", true).commit()
        val e = assertThrows(IOException::class.java) { ModelSource.fetch(ctx, pack, pack.files.first(), File.createTempFile("test", null), { false }) {} }
        assertTrue(e.message!!.contains("offline"))
    }

    @Test fun scaricaVerificaEParla() {
        assumeTrue(System.getenv("RETE") == "1")
        val store = ModelStore(ctx)
        // Download interrotto a metà: deve riprendere.
        var n = 0; assertFalse(store.install(pack) { ++n > 200 }); assertTrue(store.dir(pack).listFiles()!!.any { it.length() > 1_000_000 })
        assertTrue((store.state(pack).value as? ModelStore.State.Failed)?.reason ?: "", store.install(pack))
        val speech = Speech(store); val out = File("build/test-supertonic").apply { mkdirs() }
        for (v in Catalog.voices.filter { it.modelId == pack.id }) {
            val p = speech.speak("Era quasi mezzanotte quando Giulia sentì bussare alla porta.", v, 0); Wav.write(File(out, "${v.id}.wav"), p)
            println("${v.name}: ${p.seconds} s"); assertTrue(p.seconds in 2.5f..7f)
        }
        speech.release(); store.remove(pack); assertFalse(store.ready(pack))
    }
}
