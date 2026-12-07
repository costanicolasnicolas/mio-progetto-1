package app.dettami

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.LinearInterpolator

/** Il pallino: viola a riposo, corallo pulsante mentre registra, ambra con arco rotante mentre trascrive. */
class BubbleView(context: Context) : View(context) {
    var state: DictationEngine.State = DictationEngine.State.IDLE
        set(v) { field = v; updateAnimation(); invalidate() }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val icon = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val iconStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }
    private var phase = 0f
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1200; repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }

    private fun updateAnimation() {
        if (state == DictationEngine.State.IDLE) anim.cancel()
        else if (!anim.isRunning) anim.start()
    }

    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val cx = w / 2; val cy = h / 2
        val r = minOf(w, h) / 2 * 0.78f
        when (state) {
            DictationEngine.State.IDLE -> fill.color = COLOR_IDLE
            DictationEngine.State.RECORDING -> {
                fill.color = COLOR_REC
                ring.color = COLOR_REC; ring.alpha = ((1 - phase) * 160).toInt()
                ring.strokeWidth = r * 0.12f
                c.drawCircle(cx, cy, r * (1f + 0.25f * phase), ring)
            }
            DictationEngine.State.TRANSCRIBING -> fill.color = COLOR_WORK
        }
        fill.setShadowLayer(r * 0.15f, 0f, r * 0.05f, 0x55000000)
        c.drawCircle(cx, cy, r, fill)

        if (state == DictationEngine.State.TRANSCRIBING) {
            iconStroke.strokeWidth = r * 0.12f
            val o = RectF(cx - r * 0.55f, cy - r * 0.55f, cx + r * 0.55f, cy + r * 0.55f)
            c.drawArc(o, phase * 360f, 270f, false, iconStroke)
            return
        }
        if (state == DictationEngine.State.RECORDING) {
            // quadrato "stop"
            val s = r * 0.32f
            c.drawRoundRect(RectF(cx - s, cy - s, cx + s, cy + s), s * 0.25f, s * 0.25f, icon)
            return
        }
        // microfono stilizzato
        val mw = r * 0.26f; val mh = r * 0.42f
        c.drawRoundRect(RectF(cx - mw, cy - mh - r * 0.12f, cx + mw, cy + mh * 0.6f - r * 0.12f), mw, mw, icon)
        iconStroke.strokeWidth = r * 0.08f
        val arc = RectF(cx - mw * 1.7f, cy - mh * 0.9f, cx + mw * 1.7f, cy + mh * 0.75f)
        c.drawArc(arc, 20f, 140f, false, iconStroke)
        c.drawLine(cx, cy + mh * 0.75f, cx, cy + mh * 1.1f, iconStroke)
    }

    companion object {
        const val COLOR_IDLE = 0xFF4B3FD4.toInt()   // indaco
        const val COLOR_REC = 0xFFF0533A.toInt()    // corallo
        const val COLOR_WORK = 0xFFE9A23B.toInt()   // ambra
    }
}
