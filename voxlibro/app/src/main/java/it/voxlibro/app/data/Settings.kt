package it.voxlibro.app.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode(val label: String) { SYSTEM("Come il telefono"), LIGHT("Chiaro"), DARK("Scuro") }

data class Prefs(
    val voiceId: String? = null, val speed: Float = 1f, val volume: Float = 1f, val theme: ThemeMode = ThemeMode.SYSTEM,
    val cacheMb: Int = 600, val offline: Boolean = false, val textSize: Int = 19, val onboarded: Boolean = false,
)

class Settings(context: Context) {
    private val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(Prefs(
        sp.getString("voice", null), sp.getFloat("speed", 1f), sp.getFloat("volume", 1f),
        ThemeMode.entries.getOrElse(sp.getInt("theme", 0)) { ThemeMode.SYSTEM }, sp.getInt("cacheMb", 600), sp.getBoolean("offline", false), sp.getInt("textSize", 19), sp.getBoolean("onboarded", false),
    ))
    val flow = state.asStateFlow()
    val now get() = state.value

    fun update(f: (Prefs) -> Prefs) {
        val p = f(state.value); state.value = p
        sp.edit { putString("voice", p.voiceId); putFloat("speed", p.speed); putFloat("volume", p.volume); putInt("theme", p.theme.ordinal); putInt("cacheMb", p.cacheMb); putBoolean("offline", p.offline); putInt("textSize", p.textSize); putBoolean("onboarded", p.onboarded) }
    }
}
