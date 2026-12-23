#include <jni.h>
#include <stdlib.h>
#include "lame.h"

#define FN(n) Java_it_voxlibro_app_export_Mp3Encoder_##n

JNIEXPORT jlong JNICALL FN(open)(JNIEnv *e, jobject t, jint rate, jint kbps) {
    lame_t l = lame_init();
    if (!l) return 0;
    lame_set_in_samplerate(l, rate); lame_set_num_channels(l, 1); lame_set_mode(l, MONO);
    lame_set_out_samplerate(l, rate); lame_set_brate(l, kbps); lame_set_quality(l, 3);
    lame_set_bWriteVbrTag(l, 0);
    if (lame_init_params(l) < 0) { lame_close(l); return 0; }
    return (jlong)(intptr_t)l;
}

static jbyteArray give(JNIEnv *e, unsigned char *b, int n) {
    if (n < 0) { free(b); (*e)->ThrowNew(e, (*e)->FindClass(e, "java/lang/IllegalStateException"), "Errore LAME"); return NULL; }
    jbyteArray r = (*e)->NewByteArray(e, n);
    if (r) (*e)->SetByteArrayRegion(e, r, 0, n, (jbyte *)b);
    free(b);
    return r;
}

JNIEXPORT jbyteArray JNICALL FN(encode)(JNIEnv *e, jobject t, jlong h, jshortArray pcm, jint n) {
    int cap = n * 5 / 4 + 7200;
    unsigned char *b = malloc(cap);
    if (!b) return give(e, NULL, -1);
    jshort *p = (*e)->GetShortArrayElements(e, pcm, NULL);
    int r = lame_encode_buffer((lame_t)(intptr_t)h, p, p, n, b, cap);
    (*e)->ReleaseShortArrayElements(e, pcm, p, JNI_ABORT);
    return give(e, b, r);
}

JNIEXPORT jbyteArray JNICALL FN(flush)(JNIEnv *e, jobject t, jlong h) {
    unsigned char *b = malloc(7200);
    if (!b) return give(e, NULL, -1);
    return give(e, b, lame_encode_flush((lame_t)(intptr_t)h, b, 7200));
}

JNIEXPORT void JNICALL FN(close)(JNIEnv *e, jobject t, jlong h) { lame_close((lame_t)(intptr_t)h); }
