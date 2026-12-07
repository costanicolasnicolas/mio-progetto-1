package app.dettami

/** Collegamento JNI a whisper.cpp (libdettami.so). */
object WhisperNative {
    init { System.loadLibrary("dettami") }

    external fun initContext(modelPath: String): Long
    external fun freeContext(ptr: Long)
    external fun transcribe(ptr: Long, audio: FloatArray, language: String, threads: Int): ByteArray?
    external fun abort()
    external fun systemInfo(): String
}
