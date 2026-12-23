package it.voxlibro.app.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.DataInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.Random
import kotlin.math.sqrt

/**
 * Pocket TTS (Kyutai, CC-BY 4.0), modello italiano a 6 livelli compresso int8.
 *
 * Il modello linguistico genera un latente ogni 80 ms partendo dallo stato della voce già calcolato;
 * il decoder trasforma i latenti in audio a 24 kHz. Gli stati passano da un passo al successivo come
 * tensori nativi, senza copie nella memoria Java.
 */
class PocketEngine(private val dir: File, private val voiceFile: (Voice) -> File, threads: Int) : TtsEngine {
    override val sampleRate = 24_000
    private val env = OrtEnvironment.getEnvironment()
    private val main = open("lm_main.onnx", threads)
    private val flow = open("lm_flow.onnx", 1)
    private val decoder = open("decoder.onnx", threads)
    private val textEncoder = open("text_conditioner.onnx", 1)
    private val tokenizer = UnigramTokenizer(File(dir, "tokenizer.bin"))
    private var voice: VoiceData? = null
    private var stateCap = 0
    private var voiceState: List<OnnxTensor> = emptyList()

    private fun open(name: String, threads: Int): OrtSession = OrtSession.SessionOptions().use { o ->
        o.setIntraOpNumThreads(threads)
        o.setInterOpNumThreads(1)
        o.setCPUArenaAllocator(false)               // lo stato cambia a ogni passo: l'arena gonfierebbe la RAM
        o.setMemoryPatternOptimization(false)
        o.addConfigEntry("session.intra_op.allow_spinning", "0")   // niente attese attive: meno batteria
        o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        env.createSession(File(dir, name).path, o)
    }

    private fun floats(n: Int): FloatBuffer = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private fun tensor(b: FloatBuffer, vararg shape: Long) = OnnxTensor.createTensor(env, b, shape)

    /** File .vox: int32 livelli, int32 fotogrammi, poi per livello chiavi e valori in float16. */
    private class VoiceData(val id: String, val frames: Int, val layers: List<FloatArray>)

    private fun loadVoice(voice: Voice): VoiceData {
        this.voice?.let { if (it.id == voice.id) return it }
        freeState()
        return DataInputStream(voiceFile(voice).inputStream().buffered(1 shl 16)).use { d ->
            val layers = d.readInt(); val frames = d.readInt()
            require(layers == LAYERS && frames in 1..MAX_CACHE - 250) { "File voce non valido: ${voice.id}" }
            val block = ByteArray(2 * frames * HEAD * 2)
            VoiceData(voice.id, frames, List(layers) {
                d.readFully(block)
                val s = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                FloatArray(2 * frames * HEAD) { halfToFloat(s.get(it)) }
            })
        }.also { this.voice = it }
    }

    /** Stato iniziale con la memoria lunga quanto basta alla frase: il modello la ricopia a ogni passo, quindi meno è meglio. */
    private fun initialState(v: VoiceData, cap: Int): List<OnnxTensor> {
        if (stateCap == cap && voiceState.isNotEmpty()) return voiceState
        freeState()
        voiceState = v.layers.flatMap { data ->
            val b = floats(2 * cap * HEAD); val n = v.frames * HEAD
            for (kv in 0 until 2) {
                b.position(kv * cap * HEAD); b.put(data, kv * n, n)
                while (b.position() < (kv + 1) * cap * HEAD) b.put(Float.NaN)
            }
            b.rewind()
            listOf(tensor(b, 2, 1, cap.toLong(), 16, 64), tensor(floats(0), 0), OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(v.frames.toLong())), longArrayOf(1)))
        }
        stateCap = cap
        return voiceState
    }

    private fun freeState() { voiceState.forEach { it.close() }; voiceState = emptyList(); stateCap = 0 }

    @Synchronized
    override fun synthesize(text: String, voice: Voice, seed: Int, cancelled: () -> Boolean): Pcm {
        val prompt = prepare(text)
        val ids = tokenizer.encode(prompt)
        val v = loadVoice(voice)
        val words = prompt.split(' ').size
        val tail = (if (words <= 4) 3 else 1) + 2
        val maxFrames = minOf(prompt.length * 13 / 10 + 30, MAX_CACHE - v.frames - ids.size - 2)
        val state = initialState(v, minOf((v.frames + ids.size + maxFrames + 2 + 31) / 32 * 32, MAX_CACHE))
        var complete = false
        val rnd = Random(seed.toLong())
        val std = sqrt(TEMPERATURE)
        val latents = ArrayList<FloatArray>(maxFrames)

        val emptySeq = tensor(floats(0), 1, 0, 32)
        val emptyText = tensor(floats(0), 1, 0, DIM.toLong())
        val s0 = OnnxTensor.createTensor(env, floats(1).also { it.put(0, 0f) }, longArrayOf(1, 1))
        val t1 = OnnxTensor.createTensor(env, floats(1).also { it.put(0, 1f) }, longArrayOf(1, 1))
        var prev: OrtSession.Result? = null
        try {
            OnnxTensor.createTensor(env, LongBuffer.wrap(ids), longArrayOf(1, ids.size.toLong())).use { idt ->
                textEncoder.run(mapOf("token_ids" to idt)).use { r -> prev = step(emptySeq, r.get(0) as OnnxTensor, state) }
            }
            val cur = floats(32)
            for (i in 0 until 32) cur.put(i, Float.NaN)
            var eos = -1
            for (frame in 0 until maxFrames) {
                if (cancelled()) throw SynthesisCancelled()
                val old = prev!!
                prev = tensor(cur, 1, 1, 32).use { step(it, emptyText, states(old)) }
                old.close()
                val r = prev!!
                if (eos < 0 && (r.get(1) as OnnxTensor).floatBuffer.get(0) > EOS) eos = frame
                if (eos >= 0 && frame >= eos + tail) { complete = true; break }
                val noise = floats(32)
                for (i in 0 until 32) noise.put(i, (rnd.nextGaussian() * std).toFloat())
                tensor(noise, 1, 32).use { x ->
                    flow.run(mapOf("c" to r.get(0) as OnnxTensor, "s" to s0, "t" to t1, "x" to x)).use { f ->
                        val d = (f.get(0) as OnnxTensor).floatBuffer
                        val z = FloatArray(32) { noise.get(it) + d.get(it) }
                        latents += z
                        for (i in 0 until 32) cur.put(i, z[i])
                    }
                }
            }
        } finally {
            prev?.close(); emptySeq.close(); emptyText.close(); s0.close(); t1.close()
        }
        return Pcm(decode(latents, cancelled), sampleRate, complete)
    }

    private val mainInputs = main.inputNames.toList()
    private fun step(seq: OnnxTensor, text: OnnxTensor, state: List<OnnxTensor>): OrtSession.Result {
        val m = HashMap<String, OnnxTensor>(mainInputs.size * 2)
        m["sequence"] = seq; m["text_embeddings"] = text
        state.forEachIndexed { i, t -> m["state_$i"] = t }
        return main.run(m)
    }

    private fun states(r: OrtSession.Result, skip: Int = 2) = (skip until r.size()).map { r.get(it) as OnnxTensor }

    private fun decode(latents: List<FloatArray>, cancelled: () -> Boolean): FloatArray {
        val chunks = ArrayList<FloatArray>()
        val initial = decoderState()
        var prev: OrtSession.Result? = null
        try {
            var i = 0
            while (i < latents.size) {
                if (cancelled()) throw SynthesisCancelled()
                val n = minOf(CHUNK, latents.size - i)
                val b = floats(n * 32)
                for (k in 0 until n) b.put(latents[i + k])
                b.rewind()
                val old = prev
                tensor(b, 1, n.toLong(), 32).use { l ->
                    val m = HashMap<String, OnnxTensor>()
                    m["latent"] = l
                    (old?.let { states(it, 1) } ?: initial).forEachIndexed { k, t -> m["state_$k"] = t }
                    prev = decoder.run(m)
                }
                old?.close()
                val a = (prev!!.get(0) as OnnxTensor).floatBuffer
                chunks += FloatArray(a.remaining()).also { a.get(it) }
                i += n
            }
        } finally {
            prev?.close(); initial.forEach { it.close() }
        }
        val out = FloatArray(chunks.sumOf { it.size })
        var p = 0
        for (c in chunks) { c.copyInto(out, p); p += c.size }
        return out
    }

    /** Stato iniziale del decoder: file di testo prodotto da tools/, una riga per ingresso "tipo riempimento forma". */
    private val decoderSpec = File(dir, "decoder_state.txt").readLines().filter { it.isNotBlank() }.map { it.split(' ') }
    private fun decoderState(): List<OnnxTensor> = decoderSpec.map { (type, fill, dims) ->
        val shape = if (dims == "-") longArrayOf() else dims.split('x').map { it.toLong() }.toLongArray()
        val n = shape.fold(1L) { a, b -> a * b }.toInt()
        when (type) {
            "float32" -> OnnxTensor.createTensor(env, floats(n).also { b -> val v = when (fill) { "nan" -> Float.NaN; "ones" -> 1f; else -> 0f }; for (i in 0 until n) b.put(i, v) }, shape)
            "int64" -> OnnxTensor.createTensor(env, LongBuffer.wrap(LongArray(n) { if (fill == "ones") 1 else 0 }), shape)
            else -> OnnxTensor.createTensor(env, ByteBuffer.allocateDirect(n).also { b -> for (i in 0 until n) b.put(i, if (fill == "ones") 1 else 0) }, shape, ai.onnxruntime.OnnxJavaType.BOOL)
        }
    }

    private fun prepare(t: String): String {
        var s = t.replace("…", "...").replace(';', ',').replace(Regex("[\"“”„«»()\\[\\]]"), "").replace('’', '\'').replace("–", ",").trim()
        s = s.replace(Regex("([.!?…])\\s*[,;:]"), "$1").trimEnd(',', ':', '-', '—', ' ')
        if (s.isNotEmpty() && s.last() !in ".!?…") s += "."
        return s.replaceFirstChar { it.uppercase() }
    }

    @Synchronized
    override fun close() {
        freeState(); voice = null
        main.close(); flow.close(); decoder.close(); textEncoder.close()
    }

    companion object {
        private const val MAX_CACHE = 512
        private const val LAYERS = 6
        private const val HEAD = 16 * 64
        private const val DIM = 1024
        private const val CHUNK = 15
        private const val EOS = -4f
        private const val TEMPERATURE = 0.3

        fun halfToFloat(h: Short): Float {
            val v = h.toInt() and 0xFFFF
            val sign = v ushr 15 shl 31
            val exp = v ushr 10 and 0x1F
            val man = v and 0x3FF
            return when {
                exp == 0 -> (if (sign != 0) -1f else 1f) * man * 5.9604645e-8f
                exp == 31 -> Float.fromBits(sign or 0x7F800000 or (man shl 13))
                else -> Float.fromBits(sign or ((exp + 112) shl 23) or (man shl 13))
            }
        }
    }
}
