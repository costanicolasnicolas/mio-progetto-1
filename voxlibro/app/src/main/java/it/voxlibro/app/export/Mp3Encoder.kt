package it.voxlibro.app.export

/** Codifica MP3 locale con LAME 3.100 (LGPL), compilato come libreria separata libvoxmp3.so. */
class Mp3Encoder(sampleRate: Int, kbps: Int) : AutoCloseable {
    private var h = open(sampleRate, kbps).also { require(it != 0L) { "Codificatore MP3 non disponibile" } }
    fun encode(pcm: ShortArray, n: Int): ByteArray = encode(h, pcm, n)
    fun flush(): ByteArray = flush(h)
    override fun close() { if (h != 0L) close(h); h = 0 }

    private external fun open(rate: Int, kbps: Int): Long
    private external fun encode(h: Long, pcm: ShortArray, n: Int): ByteArray
    private external fun flush(h: Long): ByteArray
    private external fun close(h: Long)
    companion object { init { System.loadLibrary("voxmp3") } }
}
