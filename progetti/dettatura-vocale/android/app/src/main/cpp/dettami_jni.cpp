// Ponte JNI minimo verso whisper.cpp. Nessun accesso a rete o file oltre al modello indicato.
#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <string>
#include "whisper.h"

#define TAG "DettamiNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)

static std::atomic<bool> g_abort(false);

static bool abort_cb(void *) { return g_abort.load(); }

extern "C" JNIEXPORT jlong JNICALL
Java_app_dettami_WhisperNative_initContext(JNIEnv *env, jobject, jstring path) {
    const char *p = env->GetStringUTFChars(path, nullptr);
    whisper_context_params cp = whisper_context_default_params();
    cp.use_gpu = false;
    cp.flash_attn = true;   // attenzione più veloce sulla CPU
    whisper_context *ctx = whisper_init_from_file_with_params(p, cp);
    LOGI("init %s -> %p", p, (void *) ctx);
    env->ReleaseStringUTFChars(path, p);
    return reinterpret_cast<jlong>(ctx);
}

extern "C" JNIEXPORT void JNICALL
Java_app_dettami_WhisperNative_freeContext(JNIEnv *, jobject, jlong ptr) {
    if (ptr != 0) whisper_free(reinterpret_cast<whisper_context *>(ptr));
}

extern "C" JNIEXPORT void JNICALL
Java_app_dettami_WhisperNative_abort(JNIEnv *, jobject) { g_abort.store(true); }

extern "C" JNIEXPORT jstring JNICALL
Java_app_dettami_WhisperNative_systemInfo(JNIEnv *env, jobject) {
    return env->NewStringUTF(whisper_print_system_info());
}

// Restituisce il testo in byte UTF-8 (decodificati lato Kotlin) oppure null in caso di errore.
extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_dettami_WhisperNative_transcribe(JNIEnv *env, jobject, jlong ptr, jfloatArray audio,
                                          jstring lang, jint threads) {
    auto *ctx = reinterpret_cast<whisper_context *>(ptr);
    if (ctx == nullptr) return nullptr;
    g_abort.store(false);

    const char *language = env->GetStringUTFChars(lang, nullptr);
    jsize n = env->GetArrayLength(audio);
    jfloat *samples = env->GetFloatArrayElements(audio, nullptr);

    whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.print_realtime = false;
    params.print_progress = false;
    params.print_timestamps = false;
    params.print_special = false;
    params.translate = false;
    params.language = language;
    params.n_threads = threads;
    params.no_context = true;
    params.no_timestamps = true;   // niente marcatori di tempo: meno token da generare
    // Whisper elabora sempre finestre da 30 s: per registrazioni brevi si riduce il contesto
    // dell'encoder in proporzione alla durata (50 posizioni al secondo + margine).
    if (n < 30 * 16000) {
        int ctx_len = (int) ((int64_t) n * 50 / 16000) + 128;
        ctx_len = ((ctx_len + 63) / 64) * 64;
        (void) ctx_len;  // riduzione del contesto disattivata: peggiorava la precisione sul parlato reale
    }
    params.single_segment = false;
    params.suppress_blank = true;
    params.suppress_nst = true;
    params.abort_callback = abort_cb;
    params.abort_callback_user_data = nullptr;

    int rc = whisper_full(ctx, params, samples, n);
    env->ReleaseFloatArrayElements(audio, samples, JNI_ABORT);
    env->ReleaseStringUTFChars(lang, language);
    if (rc != 0) return nullptr;

    std::string out;
    const int segs = whisper_full_n_segments(ctx);
    for (int i = 0; i < segs; ++i) out += whisper_full_get_segment_text(ctx, i);

    jbyteArray arr = env->NewByteArray((jsize) out.size());
    env->SetByteArrayRegion(arr, 0, (jsize) out.size(), reinterpret_cast<const jbyte *>(out.data()));
    return arr;
}
