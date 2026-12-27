// SPDX-License-Identifier: MPL-2.0
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>

extern uint8_t *crest_android_commit(const uint8_t *, int, const uint8_t *, int);
extern uint8_t *crest_android_copy_link(const uint8_t *, int, const uint8_t *, int, int);
extern void crest_android_free(void *);

// Copy each input before crossing into Native AOT so no array is pinned
// across a managed collection. Both operations return a pair of buffers.
static jobjectArray result(JNIEnv *env, uint8_t *answer) {
    if (!answer) return NULL;
    jobjectArray pair = NULL;
    jclass type = (*env)->FindClass(env, "[B");
    if (!type) goto done;
    pair = (*env)->NewObjectArray(env, 2, type, NULL);
    if (!pair) goto done;
    uint8_t *cursor = answer + 2 * sizeof(int32_t);
    for (int i = 0; i < 2; ++i) {
        int length = ((int32_t *)answer)[i];
        jbyteArray part = (*env)->NewByteArray(env, length);
        if (!part) goto done;
        (*env)->SetByteArrayRegion(env, part, 0, length, (jbyte *)cursor);
        if ((*env)->ExceptionCheck(env)) goto done;
        (*env)->SetObjectArrayElement(env, pair, i, part);
        if ((*env)->ExceptionCheck(env)) goto done;
        cursor += length;
    }
done:
    crest_android_free(answer);
    return pair;
}

static uint8_t *copy(JNIEnv *env, jbyteArray input, jsize length) {
    uint8_t *bytes = malloc(length > 0 ? length : 1);
    if (!bytes) return NULL;
    (*env)->GetByteArrayRegion(env, input, 0, length, (jbyte *)bytes);
    if ((*env)->ExceptionCheck(env)) {
        free(bytes);
        return NULL;
    }
    return bytes;
}

JNIEXPORT jobjectArray JNICALL Java_com_pauldavis_crest_model_CrestCore_commit(
    JNIEnv *env, jobject receiver, jbyteArray state, jbyteArray edit) {
    (void)receiver;
    jsize a = (*env)->GetArrayLength(env, state), b = (*env)->GetArrayLength(env, edit);
    uint8_t *saved = copy(env, state, a);
    uint8_t *changes = saved ? copy(env, edit, b) : NULL;
    uint8_t *answer = changes ? crest_android_commit(saved, a, changes, b) : NULL;
    free(saved);
    free(changes);
    return result(env, answer);
}

JNIEXPORT jobjectArray JNICALL Java_com_pauldavis_crest_model_CrestCore_copyLink(
    JNIEnv *env, jobject receiver, jbyteArray address, jbyteArray title, jboolean clean) {
    (void)receiver;
    jsize a = (*env)->GetArrayLength(env, address), b = (*env)->GetArrayLength(env, title);
    uint8_t *url = copy(env, address, a);
    uint8_t *label = url ? copy(env, title, b) : NULL;
    uint8_t *answer = label ? crest_android_copy_link(url, a, label, b, clean) : NULL;
    free(url);
    free(label);
    return result(env, answer);
}
