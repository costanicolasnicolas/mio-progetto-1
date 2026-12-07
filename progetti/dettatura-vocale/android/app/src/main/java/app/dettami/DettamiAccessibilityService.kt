package app.dettami

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import kotlin.math.abs

/**
 * Servizio di accessibilità: mostra il pallino quando c'è una tastiera aperta (anche quella Samsung),
 * avvia/ferma la dettatura al tocco e inserisce il testo nel campo attivo.
 * Non legge il contenuto delle finestre: guarda solo se esiste una finestra tastiera
 * e, al momento dell'inserimento, il campo con il focus di scrittura.
 */
class DettamiAccessibilityService : AccessibilityService(),
    DictationEngine.Listener, SharedPreferences.OnSharedPreferenceChangeListener {

    private lateinit var wm: WindowManager
    private lateinit var prefs: Prefs
    private val main = Handler(Looper.getMainLooper())
    private var bubble: BubbleView? = null
    private var params: WindowManager.LayoutParams? = null
    private var keyboardTop = -1
    private var targetNode: AccessibilityNodeInfo? = null
    private val sizePx by lazy { (56 * resources.displayMetrics.density).toInt() }
    private val checkKeyboard = Runnable { refreshKeyboardState() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = Prefs(this)
        prefs.registerListener(this)
        DictationEngine.addListener(this)
        Notifications.update(this, DictationEngine.state)
        refreshKeyboardState()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        when (event?.eventType) {
            AccessibilityEvent.TYPE_WINDOWS_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_VIEW_FOCUSED -> {
                // le animazioni della tastiera generano raffiche di eventi: si controlla una volta sola
                main.removeCallbacks(checkKeyboard)
                main.postDelayed(checkKeyboard, 120)
            }
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        DictationEngine.removeListener(this)
        if (::prefs.isInitialized) prefs.unregisterListener(this)
        if (DictationEngine.state == DictationEngine.State.RECORDING) DictationEngine.cancel()
        removeBubble()
        Notifications.cancel(this)
        super.onDestroy()
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        when (key) {
            Prefs.KEY_NOTIF -> Notifications.update(this, DictationEngine.state)
            Prefs.KEY_BUBBLE -> refreshKeyboardState()
        }
    }

    override fun onStateChanged(state: DictationEngine.State) {
        bubble?.state = state
        Notifications.update(this, state)
        if (state == DictationEngine.State.IDLE) refreshKeyboardState()
    }

    // ---------- tastiera e pallino ----------

    private fun findKeyboardBounds(): Rect? {
        val ws = try { windows } catch (e: Exception) { return null }
        for (w in ws) {
            if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                val r = Rect(); w.getBoundsInScreen(r)
                if (r.height() > 0) return r
            }
        }
        return null
    }

    private fun refreshKeyboardState() {
        val kb = findKeyboardBounds()
        val busy = DictationEngine.state != DictationEngine.State.IDLE
        if (kb != null && prefs.bubbleEnabled) {
            keyboardTop = kb.top
            showBubble()
        } else if (!busy) {
            removeBubble()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showBubble() {
        val screenW = resources.displayMetrics.widthPixels
        val margin = (12 * resources.displayMetrics.density).toInt()
        val above = prefs.bubbleAboveKeyboard.takeIf { it >= 0 } ?: margin
        val x = prefs.bubbleX.takeIf { it >= 0 }?.coerceAtMost(screenW - sizePx) ?: (screenW - sizePx - margin)
        val y = (keyboardTop - sizePx - above).coerceAtLeast(0)

        val existing = bubble
        val p = params
        if (existing != null && p != null) {
            if (p.x != x || p.y != y) { p.x = x; p.y = y; wm.updateViewLayout(existing, p) }
            return
        }
        val lp = WindowManager.LayoutParams(
            sizePx, sizePx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; this.x = x; this.y = y }
        val v = BubbleView(this).apply {
            state = DictationEngine.state
            contentDescription = "Dettami: tocca per dettare"
        }
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var dragging = false
        val slop = 10 * resources.displayMetrics.density
        v.setOnTouchListener { view, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX; downY = ev.rawY; startX = lp.x; startY = lp.y; dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX; val dy = ev.rawY - downY
                    if (!dragging && (abs(dx) > slop || abs(dy) > slop)) dragging = true
                    if (dragging) {
                        lp.x = (startX + dx).toInt().coerceIn(0, screenW - sizePx)
                        lp.y = (startY + dy).toInt().coerceAtLeast(0)
                        wm.updateViewLayout(view, lp)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        prefs.bubbleX = lp.x
                        if (keyboardTop > 0) prefs.bubbleAboveKeyboard =
                            (keyboardTop - sizePx - lp.y).coerceAtLeast(0)
                    } else {
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        toggleDictation()
                    }
                }
            }
            true
        }
        try {
            wm.addView(v, lp)
            bubble = v; params = lp
        } catch (e: Exception) {
            bubble = null; params = null
        }
    }

    private fun removeBubble() {
        bubble?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        bubble = null; params = null
    }

    // ---------- dettatura ----------

    fun toggleDictation() {
        when (DictationEngine.state) {
            DictationEngine.State.IDLE -> {
                targetNode = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                DictationEngine.start(this) { deliver(it) }
            }
            DictationEngine.State.RECORDING -> DictationEngine.stop()
            DictationEngine.State.TRANSCRIBING -> toast("Sto ancora trascrivendo…")
        }
    }

    private fun deliver(outcome: DictationEngine.Outcome) {
        when (outcome) {
            is DictationEngine.Outcome.Text -> {
                val node = targetNode?.takeIf { it.refresh() && it.isEditable }
                    ?: findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                if (!TextInserter.insert(node, outcome.text)) {
                    TextInserter.copyToClipboard(this, outcome.text)
                    toast("Testo copiato: tieni premuto nel campo e scegli Incolla")
                }
            }
            is DictationEngine.Outcome.Error -> toast(outcome.message)
            DictationEngine.Outcome.Empty -> toast("Non ho sentito parole · microfono in primo piano: ${RecordingService.micForeground} · ${DictationEngine.lastMicLevel}")
        }
        targetNode = null
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    companion object {
        @Volatile var instance: DettamiAccessibilityService? = null
            private set
    }
}
