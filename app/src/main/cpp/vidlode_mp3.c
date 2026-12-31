#include <jni.h>
#include <stdint.h>
#include <lame.h>

static void fail(JNIEnv *env, const char *msg) {
    jclass cls = (*env)->FindClass(env, "java/io/IOException");
    if (cls != NULL) (*env)->ThrowNew(env, cls, msg);
}

JNIEXPORT jlong JNICALL Java_ru_home_video_Mp3Encoder_openNative(JNIEnv *env, jclass cls, jint rate, jint channels, jint kbps) {
    (void)cls;
    if (rate < 8000 || rate > 48000 || (channels != 1 && channels != 2) ||
        kbps < 96 || kbps > 320 || (rate < 32000 && kbps > 128)) {
        fail(env, "Неподдерживаемые параметры MP3");
        return 0;
    }
    lame_t g = lame_init();
    if (g == NULL) {fail(env, "Не удалось создать MP3 энкодер"); return 0;}
    if (lame_set_in_samplerate(g, rate) < 0 ||
        lame_set_num_channels(g, channels) < 0 ||
        lame_set_brate(g, kbps) < 0 ||
        lame_set_VBR(g, vbr_off) < 0 ||
        lame_set_quality(g, 3) < 0 ||
        lame_set_bWriteVbrTag(g, 0) < 0 ||
        lame_init_params(g) < 0) {
        lame_close(g); fail(env, "Неподдерживаемые параметры MP3"); return 0;
    }
    return (jlong)(intptr_t)g;
}

JNIEXPORT jint JNICALL Java_ru_home_video_Mp3Encoder_encodeNative(JNIEnv *env, jclass cls, jlong handle, jshortArray pcm, jint frames, jint channels, jbyteArray output) {
    (void)cls;
    if (!handle || !pcm || !output || frames <= 0 || frames > 8192 || (channels != 1 && channels != 2) ||
        (*env)->GetArrayLength(env, pcm) < frames * channels ||
        (*env)->GetArrayLength(env, output) < 7200 + (frames * 5 + 3) / 4) {
        fail(env, "Некорректный буфер MP3"); return 0;
    }
    jshort *samples = (*env)->GetShortArrayElements(env, pcm, NULL);
    if (!samples) return 0;
    jbyte *encoded = (*env)->GetByteArrayElements(env, output, NULL);
    if (!encoded) {(*env)->ReleaseShortArrayElements(env, pcm, samples, JNI_ABORT);return 0;}
    lame_t g = (lame_t)(intptr_t)handle;
    int capacity = (*env)->GetArrayLength(env, output);
    int n = channels == 2 ? lame_encode_buffer_interleaved(g, samples, frames, (unsigned char *)encoded, capacity)
        : lame_encode_buffer(g, samples, samples, frames, (unsigned char *)encoded, capacity);
    (*env)->ReleaseShortArrayElements(env, pcm, samples, JNI_ABORT);
    (*env)->ReleaseByteArrayElements(env, output, encoded, n >= 0 ? 0 : JNI_ABORT);
    if (n < 0) {fail(env, "Ошибка кодирования MP3"); return 0;}
    return n;
}

JNIEXPORT jint JNICALL Java_ru_home_video_Mp3Encoder_flushNative(JNIEnv *env, jclass cls, jlong handle, jbyteArray output) {
    (void)cls;
    if (!handle || !output || (*env)->GetArrayLength(env, output) < 7200) {fail(env, "Некорректный буфер завершения MP3");return 0;}
    jbyte *encoded = (*env)->GetByteArrayElements(env, output, NULL);
    if (!encoded) return 0;
    int n = lame_encode_flush((lame_t)(intptr_t)handle, (unsigned char *)encoded, (*env)->GetArrayLength(env, output));
    (*env)->ReleaseByteArrayElements(env, output, encoded, n >= 0 ? 0 : JNI_ABORT);
    if (n < 0) {fail(env, "Ошибка завершения MP3");return 0;}
    return n;
}

JNIEXPORT void JNICALL Java_ru_home_video_Mp3Encoder_closeNative(JNIEnv *env, jclass cls, jlong handle) {
    (void)env; (void)cls;
    if (handle) lame_close((lame_t)(intptr_t)handle);
}
