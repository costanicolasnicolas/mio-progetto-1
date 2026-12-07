package app.dettami

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Button
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : Activity(), DictationEngine.Listener {
    companion object { private const val REQ_IMPORT = 7 }
    private lateinit var prefs: Prefs
    private val scope: CoroutineScope = MainScope()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var permStatus: TextView
    private lateinit var modelStatus: TextView
    private lateinit var modelButton: Button
    private lateinit var accStatus: TextView
    private lateinit var testButton: Button
    private lateinit var testResult: TextView
    private var verifying = false
    private var importing = false
    private var engineGroupRef: RadioGroup? = null

    private val poll = object : Runnable {
        override fun run() { safe { refresh() }; handler.postDelayed(this, 1000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Trace.step(this, "App aperta")
        prefs = Prefs(this)
        val sp = getSharedPreferences("dettami", MODE_PRIVATE)
        if (sp.getString(Prefs.KEY_MODEL, null) == null || !sp.getBoolean("migr_small", false)) {
            // dalla 1.2.4 il modello predefinito è Small (veloce); il Turbo resta usabile finché Small non è scaricato
            prefs.modelId = Models.SMALL.id
            sp.edit().putBoolean("migr_small", true).apply()
        }
        val ui = Ui(this)
        ui.title("Dettami " + BuildConfig.VERSION_NAME)
        ui.text("Dettatura in italiano sul dispositivo. L'audio non lascia mai il telefono.")

        val exits = ExitReasons.report(this)
        val crash = CrashLog.read(this)
        if (exits != null || crash != null) {
            val full = buildString {
                append("Dettami ${BuildConfig.VERSION_NAME}, ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE}\n")
                exits?.let { append("CHIUSURE:\n").append(it).append("\n") }
                Trace.read(this@MainActivity)?.let { append("ULTIMI PASSI:\n").append(it).append("\n") }
                crash?.let { append("ERRORE:\n").append(it) }
            }
            ui.section("Ultimo errore").setTextColor(0xFFD32F2F.toInt())
            ui.text(full.take(2500), 12f).apply { setBackgroundColor(0x22D32F2F); setTextIsSelectable(true) }
            ui.button("Copia errore (incollalo in chat a Claude)") {
                TextInserter.copyToClipboard(this, full)
                android.widget.Toast.makeText(this, "Errore copiato", android.widget.Toast.LENGTH_SHORT).show()
            }
            ui.button("Cancella errore") {
                CrashLog.clear(this); Trace.clear(this); ExitReasons.markSeen(this); recreate()
            }
        }

        ui.section("1. Permessi")
        permStatus = ui.text("")
        ui.button("Concedi microfono e notifiche") { askPermissions() }

        ui.section("2. Motore di trascrizione")
        val engineGroup = RadioGroup(this)
        listOf(
            Prefs.ENGINE_GOOGLE to "Google sul telefono – veloce (1-2 s), offline, nessun download",
            Prefs.ENGINE_WHISPER to "Whisper – usa il modello qui sotto, più lento",
        ).forEach { (id, label) ->
            engineGroup.addView(RadioButton(this).apply {
                this.id = id.hashCode(); text = label; isChecked = prefs.engine == id
            })
        }
        engineGroup.setOnCheckedChangeListener { _, checkedId ->
            prefs.engine = if (checkedId == Prefs.ENGINE_WHISPER.hashCode()) Prefs.ENGINE_WHISPER else Prefs.ENGINE_GOOGLE
        }
        engineGroupRef = engineGroup
        ui.add(engineGroup)
        ui.text("Con Google, se compare \"lingua non installata\": Impostazioni > Gestione generale > " +
            "Lingua > Riconoscimento vocale (o app Google) e scarica l'italiano offline.", 13f)

        ui.section("Modello Whisper (solo se usi Whisper)")
        val group = RadioGroup(this)
        Models.ALL.forEach { m ->
            group.addView(RadioButton(this).apply {
                id = m.id.hashCode(); text = "${m.label} – ${m.sizeBytes / 1_000_000} MB"
                isChecked = prefs.modelId == m.id
            })
        }
        group.setOnCheckedChangeListener { _, checkedId ->
            Models.ALL.firstOrNull { it.id.hashCode() == checkedId }?.let { prefs.modelId = it.id; refresh() }
        }
        ui.add(group)
        modelStatus = ui.text("")
        modelButton = ui.button("Scarica") { safe { onModelButton() } }
        ui.text("In alternativa: scarica il file del modello con Chrome (pulsante qui sotto), poi tocca Importa e sceglilo da Download.", 13f)
        ui.button("1) Scarica il modello con Chrome") {
            safe {
                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(Models.byId(prefs.modelId).url)))
            }
        }
        ui.button("2) Importa il modello da file") {
            safe {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
                }, REQ_IMPORT)
            }
        }
        ui.text("Tieni Dettami aperta durante il download (lo schermo resta acceso da solo). " +
            "Internet si usa solo per questo. Se si interrompe, ritocca Scarica: riprende da dove era arrivato.", 13f)

        ui.section("3. Accessibilità")
        accStatus = ui.text("")
        ui.button("Apri impostazioni accessibilità") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        ui.text("Cerca \"Dettami\" tra le app installate e attivalo. Se è grigio: " +
            "Impostazioni > App > Dettami > menu ⋮ > Consenti impostazioni con restrizioni.", 13f)

        ui.section("Opzioni")
        ui.switch("Correzione AI (filtro + Gemini Nano se disponibile)", prefs.aiCorrection) { prefs.aiCorrection = it }
        ui.switch("Pallino sopra la tastiera", prefs.bubbleEnabled) { prefs.bubbleEnabled = it }
        ui.switch("Notifica fissa con pulsante Registra", prefs.persistentNotification) {
            prefs.persistentNotification = it
            Notifications.update(this, DictationEngine.state)
        }

        ui.section("Prova")
        testButton = ui.button("Inizia a dettare") { safe { onTest() } }
        testResult = ui.text("", 16f)
        ui.text("Massimo ${DictationEngine.MAX_SECONDS / 60} minuti per registrazione.", 13f)

        ui.section("Altro")
        ui.button("Diagnostica") { startActivity(Intent(this, DiagnosticsActivity::class.java)) }
        ui.button("Ottimizzazione batteria (consigliato: Senza restrizioni)") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.fromParts("package", packageName, null)))
        }
        ui.text("Motore: whisper.cpp (licenza MIT, © The ggml authors). Correzione: ML Kit GenAI.", 12f)

        setContentView(ui.scroll)
    }

    override fun onResume() {
        super.onResume()
        DictationEngine.addListener(this)
        handler.post(poll)
    }

    override fun onPause() {
        super.onPause()
        DictationEngine.removeListener(this)
        handler.removeCallbacks(poll)
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    override fun onStateChanged(state: DictationEngine.State) {
        testButton.text = when (state) {
            DictationEngine.State.IDLE -> "Inizia a dettare"
            DictationEngine.State.RECORDING -> "Ferma"
            DictationEngine.State.TRANSCRIBING -> "Trascrivo…"
        }
        testButton.isEnabled = state != DictationEngine.State.TRANSCRIBING
    }

    /** Qualsiasi errore viene salvato e mostrato, invece di chiudere l'app. */
    private fun safe(block: () -> Unit) {
        try { block() } catch (t: Throwable) {
            CrashLog.save(this, t)
            android.widget.Toast.makeText(this, "Errore: ${t.javaClass.simpleName}. Riapri Dettami e tocca Copia errore.", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun hasMic() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    private fun hasNotif() = Build.VERSION.SDK_INT < 33 ||
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun askPermissions() {
        val list = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) list.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(list.toTypedArray(), 1)
    }

    @Deprecated("API semplice e sufficiente qui")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != REQ_IMPORT || resultCode != RESULT_OK || uri == null) return
        val m = Models.byId(prefs.modelId)
        importing = true
        Trace.step(this, "Importazione avviata")
        modelStatus.text = "Importo il modello…"
        scope.launch {
            val msg = withContext(Dispatchers.IO) {
                try {
                    val target = Models.file(this@MainActivity, m)
                    val tmp = java.io.File(target.parentFile, target.name + ".import")
                    contentResolver.openInputStream(uri)!!.use { ins ->
                        tmp.outputStream().use { out -> ins.copyTo(out, 1 shl 20) }
                    }
                    if (tmp.length() != m.sizeBytes) {
                        tmp.delete(); "File sbagliato: deve essere ${m.fileName} (${m.sizeBytes / 1_000_000} MB)"
                    } else {
                        if (target.exists()) target.delete()
                        tmp.renameTo(target)
                        if (Models.verify(this@MainActivity, m)) "Scaricato e verificato."
                        else "File corrotto: riscaricalo con Chrome."
                    }
                } catch (t: Throwable) {
                    CrashLog.save(this@MainActivity, t); "Importazione non riuscita: ${t.javaClass.simpleName}"
                }
            }
            importing = false
            refresh()
            modelStatus.text = msg
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        Notifications.update(this, DictationEngine.state)
        refresh()
    }

    private fun refresh() {
        engineGroupRef?.let { g ->
            val want = prefs.engine.hashCode()
            if (g.checkedRadioButtonId != want) g.check(want)
        }
        permStatus.text = "Microfono: ${ok(hasMic())}   Notifiche: ${ok(hasNotif())}"
        accStatus.text = "Servizio attivo: ${ok(DettamiAccessibilityService.instance != null)}"

        val m = Models.byId(prefs.modelId)
        val progress = Models.downloadProgress(this, m)
        if (progress?.running != true) clearKeepScreenOn()
        if (importing) { modelButton.isEnabled = false; return }
        when {
            Models.isInstalled(this, m) -> {
                modelStatus.text = "Scaricato e verificato."
                modelButton.text = "Elimina modello"; modelButton.isEnabled = true
            }
            verifying -> {
                modelStatus.text = "Controllo integrità del file…"
                modelButton.isEnabled = false
            }
            progress != null && progress.running -> {
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                val pct = if (progress.total > 0) progress.done * 100 / progress.total else 0
                modelStatus.text = "Scaricamento: $pct% (${progress.done / 1_000_000} MB)"
                modelButton.text = "In corso…"; modelButton.isEnabled = false
            }
            Models.file(this, m).length() == m.sizeBytes -> verify(m)
            else -> {
                val fallback = Models.active(this)
                if (fallback != null && fallback != m && progress?.failed != true) {
                    modelStatus.text = "Non scaricato: intanto uso ${fallback.id}. Scaricalo per più velocità."
                    modelButton.text = "Scarica (${m.sizeBytes / 1_000_000} MB, meglio con Wi-Fi)"
                    modelButton.isEnabled = true
                    return
                }
                modelStatus.text = if (progress?.failed == true) "Download non riuscito: ${progress.error}. Tocca Scarica per riprendere." else "Non scaricato."
                modelButton.text = "Scarica (${m.sizeBytes / 1_000_000} MB, meglio con Wi-Fi)"
                modelButton.isEnabled = true
            }
        }
    }

    private fun clearKeepScreenOn() =
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

    private fun verify(m: WhisperModel) {
        if (verifying) return
        verifying = true
        scope.launch {
            val good = withContext(Dispatchers.IO) { Models.verify(this@MainActivity, m) }
            verifying = false
            modelStatus.text = if (good) "Scaricato e verificato." else "File corrotto, eliminato: riscarica."
            refresh()
        }
    }

    private fun onModelButton() {
        val m = Models.byId(prefs.modelId)
        Trace.step(this, "Scarica premuto (${m.id})")
        if (Models.isInstalled(this, m)) Models.delete(this, m)
        else if (Models.startDownload(this, m) < 0) {
            refresh()
            modelStatus.text = "Il sistema ha rifiutato il download: vedi Diagnostica."
            return
        }
        refresh()
    }

    private fun onTest() {
        if (!hasMic()) { askPermissions(); return }
        if (DictationEngine.state == DictationEngine.State.IDLE) testResult.text = "Parla ora…"
        DictationEngine.toggle(this) { outcome ->
            testResult.text = when (outcome) {
                is DictationEngine.Outcome.Text -> outcome.text + "\n\n(" + DictationEngine.lastTimings + ")"
                is DictationEngine.Outcome.Error -> outcome.message
                DictationEngine.Outcome.Empty -> "Non ho sentito parole. (microfono in primo piano: ${RecordingService.micForeground} · ${DictationEngine.lastMicLevel})"
            }
        }
    }
}
