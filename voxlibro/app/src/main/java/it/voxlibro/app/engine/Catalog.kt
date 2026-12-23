package it.voxlibro.app.engine

enum class EngineKind { POCKET, SUPERTONIC }

data class ModelFile(val name: String, val size: Long, val sha256: String, val url: String? = null)

data class ModelPack(
    val id: String, val name: String, val engine: EngineKind, val summary: String,
    val license: String, val licenseUrl: String, val credit: String, val files: List<ModelFile>,
) {
    val bytes = files.sumOf { it.size }
    /** Impronta dell'insieme dei file: se un modello cambia, installazione e cache audio vecchie decadono da sole. */
    val stamp = files.joinToString("") { it.sha256 }.hashCode().toUInt().toString(16)
}

data class Voice(
    val id: String, val name: String, val female: Boolean, val tags: List<String>, val description: String,
    val modelId: String, val license: String, val file: String = id, val speaker: Int = 0,
    /** Ritmo medio misurato, in caratteri al secondo: serve a stimare durate e a riconoscere le generazioni difettose. */
    val charsPerSecond: Double = 14.5,
) {
    val language get() = "Italiano"
    val sample get() = "samples/$id.mp3"
}

object Catalog {
    val models: List<ModelPack> = ModelData.packs
    val voices: List<Voice> = ModelData.voices
    fun model(v: Voice) = models.first { it.id == v.modelId }
    fun voice(id: String?) = voices.firstOrNull { it.id == id } ?: voices.first()
    /** Si mostrano solo le categorie che hanno davvero almeno una voce. */
    val tags get() = voices.flatMap { it.tags }.distinct()
}
