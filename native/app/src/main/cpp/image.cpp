#include <jni.h>
#include <cstdint>
extern "C" JNIEXPORT jint JNICALL
Java_com_yuro_nativeapp_NativeImage_contrast(JNIEnv* env, jobject, jintArray pixels) {
    if (!pixels) return 0;
    const jsize n = env->GetArrayLength(pixels);
    if (n <= 0) return 0;
    jint* p = env->GetIntArrayElements(pixels, nullptr);
    if (!p) return 0;
    uint64_t sum = 0;
    for (jsize i = 0; i < n; ++i) {
        uint32_t c = static_cast<uint32_t>(p[i]);
        sum += 2126u*((c>>16)&255u) + 7152u*((c>>8)&255u) + 722u*(c&255u);
    }
    env->ReleaseIntArrayElements(pixels, p, JNI_ABORT);
    return sum / static_cast<uint64_t>(n) >= 1450000u ? 1 : 0;
}
