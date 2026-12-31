// What the app needs of libopus and TinyASR, for Kotlin (Native.kt).
#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "opus.h"
#include "tinyasr.h"
#include "tinylid.h"
#define FN(name) JNIEXPORT JNICALL Java_dev_watchvoice_assistant_Native_##name

typedef struct { tinyasr_models *asr; TinylidModel *lid; } Models;

static void fail(JNIEnv *e, const char *why) { (*e)->ThrowNew(e, (*e)->FindClass(e, "java/io/IOException"), why); }

jlong FN(load)(JNIEnv *e, jclass c, jstring asr, jstring vad, jbyteArray lid, jbyteArray vadData, jint threads) {
    char err[512] = "";
    const char *a = (*e)->GetStringUTFChars(e, asr, NULL), *v = (*e)->GetStringUTFChars(e, vad, NULL);
    Models *m = calloc(1, sizeof *m);
    m->asr = tinyasr_load_file(a, v, err, sizeof err);
    (*e)->ReleaseStringUTFChars(e, asr, a); (*e)->ReleaseStringUTFChars(e, vad, v);
    if (!m->asr) { free(m); fail(e, err); return 0; }
    tinyasr_set_threads(m->asr, threads);
    jbyte *l = (*e)->GetByteArrayElements(e, lid, NULL), *d = (*e)->GetByteArrayElements(e, vadData, NULL);
    m->lid = tinylid_load((const uint8_t *)l, (*e)->GetArrayLength(e, lid));
    int bad = !m->lid || tinylid_set_vad(m->lid, (const uint8_t *)d, (*e)->GetArrayLength(e, vadData)) != 0;
    (*e)->ReleaseByteArrayElements(e, lid, l, JNI_ABORT); (*e)->ReleaseByteArrayElements(e, vadData, d, JNI_ABORT);
    if (bad) { if (m->lid) tinylid_free(m->lid); tinyasr_free(m->asr); free(m); fail(e, "language model"); return 0; }
    return (jlong)(intptr_t)m;
}

void FN(free)(JNIEnv *e, jclass c, jlong h) { Models *m = (Models *)(intptr_t)h; if (m) { tinylid_free(m->lid); tinyasr_free(m->asr); free(m); } }

/** How many of the samples are speech. */
jint FN(speech)(JNIEnv *e, jclass c, jlong h, jfloatArray pcm) {
    Models *m = (Models *)(intptr_t)h;
    jsize n = (*e)->GetArrayLength(e, pcm);
    float *p = (*e)->GetFloatArrayElements(e, pcm, NULL), *out = malloc((n + 1) * sizeof(float));
    int64_t got = tinylid_speech(m->lid, p, n, out);
    free(out); (*e)->ReleaseFloatArrayElements(e, pcm, p, JNI_ABORT);
    return (jint)got;
}

/** The likeliest of the languages ("uk,ru,en"), or null without speech. */
jstring FN(language)(JNIEnv *e, jclass c, jlong h, jfloatArray pcm, jstring among) {
    Models *m = (Models *)(intptr_t)h;
    char lang[32] = ""; float sure = 0;
    float *p = (*e)->GetFloatArrayElements(e, pcm, NULL);
    const char *a = (*e)->GetStringUTFChars(e, among, NULL);
    int ok = tinylid_detect(m->lid, p, (*e)->GetArrayLength(e, pcm), a, lang, sizeof lang, &sure);
    (*e)->ReleaseStringUTFChars(e, among, a); (*e)->ReleaseFloatArrayElements(e, pcm, p, JNI_ABORT);
    return ok == 1 ? (*e)->NewStringUTF(e, lang) : NULL;
}

/** JSON arrays of words, one a line, as UTF-8 bytes: JNI's own strings are not real UTF-8. */
jbyteArray FN(words)(JNIEnv *e, jclass c, jlong h, jfloatArray pcm, jstring language) {
    Models *m = (Models *)(intptr_t)h;
    char err[512] = "";
    const char *l = (*e)->GetStringUTFChars(e, language, NULL);
    tinyasr_file *f = tinyasr_file_new(m->asr, l, 0, err, sizeof err);
    (*e)->ReleaseStringUTFChars(e, language, l);
    if (!f) { fail(e, err); return NULL; }
    float *p = (*e)->GetFloatArrayElements(e, pcm, NULL);
    tinyasr_file_push(f, p, (*e)->GetArrayLength(e, pcm));
    (*e)->ReleaseFloatArrayElements(e, pcm, p, JNI_ABORT);
    tinyasr_file_finish(f);
    char *all = calloc(1, 1); size_t size = 0; const char *s;
    while ((s = tinyasr_file_next(f))) { size_t n = strlen(s); all = realloc(all, size + n + 2); memcpy(all + size, s, n); size += n; all[size++] = '\n'; }
    tinyasr_file_free(f);
    jbyteArray r = (*e)->NewByteArray(e, (jsize)size);
    if (r) (*e)->SetByteArrayRegion(e, r, 0, (jsize)size, (const jbyte *)all);
    free(all);
    return r;
}

jlong FN(decoder)(JNIEnv *e, jclass c) { int err; OpusDecoder *d = opus_decoder_create(16000, 1, &err); if (err != OPUS_OK) { fail(e, opus_strerror(err)); return 0; } return (jlong)(intptr_t)d; }
void FN(freeDecoder)(JNIEnv *e, jclass c, jlong h) { if (h) opus_decoder_destroy((OpusDecoder *)(intptr_t)h); }

/** One packet; a damaged one gives silence of 20 ms. */
jfloatArray FN(decode)(JNIEnv *e, jclass c, jlong h, jbyteArray packet) {
    float out[1920]; // 120 ms, the longest there is
    jbyte *p = (*e)->GetByteArrayElements(e, packet, NULL);
    int n = opus_decode_float((OpusDecoder *)(intptr_t)h, (const unsigned char *)p, (*e)->GetArrayLength(e, packet), out, 1920, 0);
    (*e)->ReleaseByteArrayElements(e, packet, p, JNI_ABORT);
    if (n < 0) { n = 320; memset(out, 0, sizeof out); }
    jfloatArray r = (*e)->NewFloatArray(e, n);
    if (r) (*e)->SetFloatArrayRegion(e, r, 0, n, out);
    return r;
}
