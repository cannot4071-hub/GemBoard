#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

/* Fisher-Yates shuffle driven by the system CSPRNG.
 * arc4random_uniform() has no modulo bias and cannot be seeded or replayed. */
JNIEXPORT void JNICALL
Java_app_mrgemstar_keys_Shuffler_shuffle(JNIEnv *env, jclass cls, jcharArray keys) {
    jchar buf[64];
    jsize n = (*env)->GetArrayLength(env, keys);
    if (n < 2 || n > 64) return;
    (*env)->GetCharArrayRegion(env, keys, 0, n, buf);
    for (jsize i = n - 1; i > 0; i--) {
        jsize j = (jsize) arc4random_uniform((uint32_t) i + 1);
        jchar t = buf[i];
        buf[i] = buf[j];
        buf[j] = t;
    }
    (*env)->SetCharArrayRegion(env, keys, 0, n, buf);
    memset(buf, 0, sizeof buf);
}
