package app.dettami

import android.content.Context
import android.content.SharedPreferences

/** Impostazioni dell'app (solo locali, nessun backup). */
class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("dettami", Context.MODE_PRIVATE)

    var modelId: String
        get() = sp.getString(KEY_MODEL, null) ?: Models.defaultForDevice().id
        set(v) = sp.edit().putString(KEY_MODEL, v).apply()

    /** Motore: "google" (veloce, riconoscimento offline di Google) oppure "whisper" (modello scaricato). */
    var engine: String
        get() = sp.getString(KEY_ENGINE, ENGINE_GOOGLE) ?: ENGINE_GOOGLE
        set(v) = sp.edit().putString(KEY_ENGINE, v).apply()

    var aiCorrection: Boolean
        get() = sp.getBoolean(KEY_AI, true)
        set(v) = sp.edit().putBoolean(KEY_AI, v).apply()

    var persistentNotification: Boolean
        get() = sp.getBoolean(KEY_NOTIF, true)
        set(v) = sp.edit().putBoolean(KEY_NOTIF, v).apply()

    var bubbleEnabled: Boolean
        get() = sp.getBoolean(KEY_BUBBLE, true)
        set(v) = sp.edit().putBoolean(KEY_BUBBLE, v).apply()

    /** Posizione del pallino: x assoluta, y come distanza dal bordo superiore della tastiera. */
    var bubbleX: Int
        get() = sp.getInt(KEY_BX, -1)
        set(v) = sp.edit().putInt(KEY_BX, v).apply()

    var bubbleAboveKeyboard: Int
        get() = sp.getInt(KEY_BY, -1)
        set(v) = sp.edit().putInt(KEY_BY, v).apply()

    fun registerListener(l: SharedPreferences.OnSharedPreferenceChangeListener) =
        sp.registerOnSharedPreferenceChangeListener(l)

    fun unregisterListener(l: SharedPreferences.OnSharedPreferenceChangeListener) =
        sp.unregisterOnSharedPreferenceChangeListener(l)

    companion object {
        const val KEY_MODEL = "model"
        const val KEY_ENGINE = "engine"
        const val ENGINE_GOOGLE = "google"
        const val ENGINE_WHISPER = "whisper"
        const val KEY_AI = "ai_correction"
        const val KEY_NOTIF = "persistent_notification"
        const val KEY_BUBBLE = "bubble"
        const val KEY_BX = "bubble_x"
        const val KEY_BY = "bubble_above_kb"
    }
}
