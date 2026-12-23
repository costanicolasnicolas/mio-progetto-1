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
import java.text.Normalizer
import java.util.Random

/**
 * Supertonic 3 (Supertone, OpenRAIL-M). Circa due volte più veloce di Pocket: è l'alternativa per telefoni lenti.
 * La pipeline ricalca l'esempio ufficiale con licenza MIT.
 */
class SupertonicEngine(private val dir: File, threads: Int, private val steps: Int = 8) : TtsEngine {
    override val sampleRate = 44_100
    private val env = OrtEnvironment.getEnvironment()
    private val duration = open("duration_predictor.onnx", threads)
    private val encoder = open("text_encoder.onnx", threads)
    private val estimator = open("vector_estimator.onnx", threads)
    private val vocoder = open("vocoder.onnx", threads)
    private val indexer = ByteBuffer.wrap(File(dir, "unicode_indexer.bin").readBytes()).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()

    private fun open(name: String, threads: Int): OrtSession = OrtSession.SessionOptions().use { o ->
        o.setIntraOpNumThreads(threads); o.setInterOpNumThreads(1); o.setCPUArenaAllocator(false); o.setMemoryPatternOptimization(false); o.addConfigEntry("session.intra_op.allow_spinning", "0")
        env.createSession(File(dir, name).path, o)
    }

    private fun f(a: FloatArray, vararg s: Long): OnnxTensor {
        val b = ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer(); b.put(a); b.rewind()
        return OnnxTensor.createTensor(env, b, s)
    }

    private val styles = HashMap<Int, Pair<FloatArray, FloatArray>>()

    /** voice.bin: intestazione di 6 int64 (forme) seguita dagli stili float32 di tutte le voci. */
    private fun style(sid: Int) = styles.getOrPut(sid) {
        val b = ByteBuffer.wrap(File(dir, "voice.bin").readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val h = LongArray(6) { b.getLong() }
        val nt = (h[1] * h[2]).toInt(); val nd = (h[4] * h[5]).toInt(); val n = h[0].toInt()
        val fb = b.slice().order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        FloatArray(nt).also { fb.position(sid * nt); fb.get(it) } to FloatArray(nd).also { fb.position(n * nt + sid * nd); fb.get(it) }
    }

    @Synchronized
    override fun synthesize(text: String, voice: Voice, seed: Int, cancelled: () -> Boolean): Pcm {
        val prepared = "<it>" + Normalizer.normalize(text, Normalizer.Form.NFKD).let { if (it.last() in ".!?;:,") it else "$it." } + "</it>"
        val ids = prepared.codePoints().toArray().map { if (it < indexer.limit()) maxOf(indexer.get(it), 0).toLong() else 0L }.toLongArray()
        val n = ids.size.toLong()
        val (ttl, dp) = style(voice.speaker)
        val open = ArrayList<AutoCloseable>()
        fun <T : AutoCloseable> T.keep() = also { open += it }
        try {
            val idt = OnnxTensor.createTensor(env, LongBuffer.wrap(ids), longArrayOf(1, n)).keep()
            val mask = f(FloatArray(ids.size) { 1f }, 1, 1, n).keep()
            val sTtl = f(ttl, 1, (ttl.size / 256).toLong(), 256).keep()
            val sDp = f(dp, 1, (dp.size / 16).toLong(), 16).keep()
            val dur = duration.run(mapOf("text_ids" to idt, "style_dp" to sDp, "text_mask" to mask)).use { (it.get(0) as OnnxTensor).floatBuffer.get(0) }
            val emb = encoder.run(mapOf("text_ids" to idt, "style_ttl" to sTtl, "text_mask" to mask)).keep().get(0) as OnnxTensor
            val len = ((dur * sampleRate).toLong() + CHUNK - 1) / CHUNK
            val rnd = Random(seed.toLong())
            var x = FloatArray((len * LATENT).toInt()) { rnd.nextGaussian().toFloat() }
            val lmask = f(FloatArray(len.toInt()) { 1f }, 1, 1, len).keep()
            val total = f(floatArrayOf(steps.toFloat()), 1).keep()
            for (k in 0 until steps) {
                if (cancelled()) throw SynthesisCancelled()
                f(x, 1, LATENT.toLong(), len).use { xt ->
                    f(floatArrayOf(k.toFloat()), 1).use { cs ->
                        estimator.run(mapOf("noisy_latent" to xt, "text_emb" to emb, "style_ttl" to sTtl, "latent_mask" to lmask, "text_mask" to mask, "current_step" to cs, "total_step" to total))
                            .use { r -> (r.get(0) as OnnxTensor).floatBuffer.get(x) }
                    }
                }
            }
            val wav = f(x, 1, LATENT.toLong(), len).use { xt -> vocoder.run(mapOf("latent" to xt)).use { r -> val b: FloatBuffer = (r.get(0) as OnnxTensor).floatBuffer; FloatArray(b.remaining()).also { b.get(it) } } }
            return Pcm(wav.copyOf(minOf(wav.size, (dur * sampleRate).toInt())), sampleRate)
        } finally {
            open.asReversed().forEach { it.close() }
        }
    }

    @Synchronized
    override fun close() { duration.close(); encoder.close(); estimator.close(); vocoder.close() }

    companion object {
        private const val CHUNK = 512 * 6
        private const val LATENT = 24 * 6
    }
}
