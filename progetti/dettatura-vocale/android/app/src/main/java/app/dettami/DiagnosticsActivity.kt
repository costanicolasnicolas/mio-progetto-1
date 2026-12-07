package app.dettami

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.widget.Button
import android.widget.TextView
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Schermata diagnostica: permessi, modello, Gemini Nano, batteria, assenza di Internet. */
class DiagnosticsActivity : Activity() {
    private val scope = MainScope()
    private lateinit var report: TextView
    private lateinit var geminiButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ui = Ui(this)
        ui.title("Diagnostica")
        report = ui.text("", 15f)
        geminiButton = ui.button("Scarica Gemini Nano") {
            geminiButton.isEnabled = false
            scope.launch {
                GeminiProofreader.download(this@DiagnosticsActivity) { okDone ->
                    runOnUiThread { geminiButton.isEnabled = true; if (okDone) render() }
                }
            }
        }
        geminiButton.visibility = android.view.View.GONE
        ui.button("Aggiorna") { render() }
        setContentView(ui.scroll)
    }

    override fun onResume() { super.onResume(); render() }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    private fun render() {
        val prefs = Prefs(this)
        val m = Models.byId(prefs.modelId)
        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val notif = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val pm = getSystemService(PowerManager::class.java)
        val battery = pm.isIgnoringBatteryOptimizations(packageName)
        val requested = packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions?.toList().orEmpty()
        val internet = "android.permission.INTERNET" in requested
        val mi = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }

        val base = buildString {
            appendLine("Permesso microfono: ${ok(mic)}")
            appendLine("Permesso notifiche: ${ok(notif)}")
            appendLine("Accessibilità attiva: ${ok(DettamiAccessibilityService.instance != null)}")
            appendLine("Batteria senza restrizioni: ${ok(battery)}")
            appendLine("Permesso Internet: ${ok(internet)} (serve solo al download del modello)")
            appendLine()
            appendLine("Motore: ${prefs.engine}")
            appendLine("Riconoscimento Google presente: ${ok(android.speech.SpeechRecognizer.isRecognitionAvailable(this@DiagnosticsActivity))}")
            if (Build.VERSION.SDK_INT >= 31) appendLine("Riconoscimento Google offline: ${ok(android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(this@DiagnosticsActivity))}")
            appendLine("Modello scelto: ${m.id}")
            appendLine("Modello scaricato e verificato: ${ok(Models.isInstalled(this@DiagnosticsActivity, m))}")
            appendLine("Modello in memoria: ${ok(DictationEngine.isModelLoaded())}")
            appendLine("Ultima dettatura: ${DictationEngine.lastTimings}")
            appendLine("Correzione AI: ${if (prefs.aiCorrection) "accesa" else "spenta"}")
            appendLine()
            appendLine("Dispositivo: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
            appendLine("RAM: ${mi.totalMem / 1_000_000_000.0} GB, core: ${Runtime.getRuntime().availableProcessors()}")
            appendLine("Motore: ${WhisperNative.systemInfo().trim()}")
        }
        report.text = base + "\nGemini Nano: controllo…"
        scope.launch {
            val st = GeminiProofreader.status(this@DiagnosticsActivity)
            val label = when (st) {
                GeminiProofreader.Status.AVAILABLE -> "disponibile (correzione completa)"
                GeminiProofreader.Status.DOWNLOADABLE -> "scaricabile: tocca il pulsante"
                GeminiProofreader.Status.DOWNLOADING -> "in scaricamento"
                GeminiProofreader.Status.UNAVAILABLE -> "non supportato su questo dispositivo (si usa solo il filtro)"
                GeminiProofreader.Status.ERROR -> "errore di AICore (si usa solo il filtro)"
            }
            report.text = base + "\nGemini Nano: $label"
            geminiButton.visibility = if (st == GeminiProofreader.Status.DOWNLOADABLE)
                android.view.View.VISIBLE else android.view.View.GONE
        }
    }
}
