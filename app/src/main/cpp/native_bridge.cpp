#include <jni.h>
#include "machine.h"
#include <exception>
#include <memory>
#include <stdexcept>

extern "C" JNIEXPORT jlong JNICALL
Java_com_alisimulator_android_NativeMachine_create(JNIEnv* env, jclass, jbyteArray data, jbyteArray flashData) {
    try {
        jsize n=env->GetArrayLength(data);
        if (n <= 0 || n > Machine::RAM_SIZE-0x200) throw std::runtime_error("Invalid flat firmware size");
        std::vector<uint8_t> image(n);
        env->GetByteArrayRegion(data, 0, n, reinterpret_cast<jbyte*>(image.data()));
        if (env->ExceptionCheck()) return 0;
        std::vector<uint8_t> flash;
        if (flashData) {
            jsize size=env->GetArrayLength(flashData);
            if (size > 0x1000000) throw std::runtime_error("Flash image exceeds 16 MiB");
            flash.resize(size);
            env->GetByteArrayRegion(flashData, 0, size, reinterpret_cast<jbyte*>(flash.data()));
            if (env->ExceptionCheck()) return 0;
        }
        return reinterpret_cast<jlong>(new Machine(image.data(), image.size(), flash.empty() ? nullptr : flash.data(), flash.size()));
    } catch (const std::exception& e) {
        jclass c=env->FindClass("java/lang/IllegalStateException");
        if (c) env->ThrowNew(c,e.what());
        return 0;
    }
}
extern "C" JNIEXPORT jint JNICALL Java_com_alisimulator_android_NativeMachine_run(JNIEnv*, jclass, jlong p, jint budget) {
    if (!p || budget <= 0) return -1;
    try { return reinterpret_cast<Machine*>(p)->run(static_cast<uint32_t>(budget)); } catch (...) { return -1; }
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_alisimulator_android_NativeMachine_bootRom(JNIEnv*, jclass, jlong p) {
    return p && reinterpret_cast<Machine*>(p)->using_boot_rom();
}
extern "C" JNIEXPORT jlong JNICALL Java_com_alisimulator_android_NativeMachine_pc(JNIEnv*, jclass, jlong p) {
    return p ? reinterpret_cast<Machine*>(p)->pc() : 0;
}
extern "C" JNIEXPORT jint JNICALL Java_com_alisimulator_android_NativeMachine_error(JNIEnv*, jclass, jlong p) {
    return p ? reinterpret_cast<Machine*>(p)->error() : 0;
}
extern "C" JNIEXPORT jlong JNICALL Java_com_alisimulator_android_NativeMachine_faultAddress(JNIEnv*, jclass, jlong p) {
    return p ? static_cast<jlong>(reinterpret_cast<Machine*>(p)->fault_address()) : 0;
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_com_alisimulator_android_NativeMachine_uart(JNIEnv* e, jclass, jlong p) {
    if (!p) return nullptr;
    auto s=reinterpret_cast<Machine*>(p)->take_uart();
    auto a=e->NewByteArray(s.size());
    if (a && !s.empty()) e->SetByteArrayRegion(a,0,s.size(),reinterpret_cast<const jbyte*>(s.data()));
    return a;
}
extern "C" JNIEXPORT jintArray JNICALL Java_com_alisimulator_android_NativeMachine_frame(JNIEnv* e, jclass, jlong p) {
    if (!p) return nullptr;
    try {
        auto pixels=reinterpret_cast<Machine*>(p)->capture();
        auto a=e->NewIntArray(pixels.size());
        if (a) e->SetIntArrayRegion(a,0,pixels.size(),reinterpret_cast<const jint*>(pixels.data()));
        return a;
    } catch (...) { return nullptr; }
}
extern "C" JNIEXPORT void JNICALL Java_com_alisimulator_android_NativeMachine_destroy(JNIEnv*, jclass, jlong p) {
    delete reinterpret_cast<Machine*>(p);
}
