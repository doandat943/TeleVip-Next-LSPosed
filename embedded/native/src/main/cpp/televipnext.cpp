#include <android/log.h>
#include <dobby.h>
#include <jni.h>
#include <lsplant.hpp>
#include <sys/mman.h>
#include <unistd.h>

#include <cstdint>
#include <memory>
#include <mutex>
#include <string>
#include <string_view>
#include <vector>

#include "xdl_prefix.h"

#define LOG_TAG "TeleVipNext"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

std::once_flag g_init_once;
bool g_init_ok = false;

void MakeRegionRwx(void *addr, size_t len) {
    const auto page_size = static_cast<uintptr_t>(sysconf(_SC_PAGESIZE));
    const auto start = reinterpret_cast<uintptr_t>(addr) & ~(page_size - 1);
    const auto end = (reinterpret_cast<uintptr_t>(addr) + len + page_size - 1) & ~(page_size - 1);
    ::mprotect(reinterpret_cast<void *>(start), static_cast<size_t>(end - start),
               PROT_READ | PROT_WRITE | PROT_EXEC);
}

void *InlineHooker(void *target, void *hooker) {
    if (!target || !hooker) return nullptr;
    const auto page_size = static_cast<size_t>(sysconf(_SC_PAGESIZE));
    MakeRegionRwx(target, page_size);
    void *origin_call = nullptr;
    // Do NOT call dobby_enable_near_branch_trampoline(): it crashes on Android 15 arm64-v8a.
    if (DobbyHook(target, hooker, &origin_call) == RS_SUCCESS) {
        return origin_call;
    }
    return nullptr;
}

bool InlineUnhooker(void *func) {
    if (!func) return false;
    return DobbyDestroy(func) == RT_SUCCESS;
}

bool InitLsplant(JNIEnv *env) {
    static void *art_handle = nullptr;
    art_handle = xdl_open("libart.so", XDL_DEFAULT);
    if (!art_handle) {
        LOGE("xdl_open(libart.so) failed");
        return false;
    }

    lsplant::InitInfo info{
        .inline_hooker = InlineHooker,
        .inline_unhooker = InlineUnhooker,
        .art_symbol_resolver = [](std::string_view symbol) -> void * {
            std::string name(symbol);
            void *addr = xdl_sym(art_handle, name.c_str(), nullptr);
            if (!addr) {
                addr = xdl_dsym(art_handle, name.c_str(), nullptr);
            }
            return addr;
        },
        .art_symbol_prefix_resolver = [](std::string_view prefix) -> void * {
            std::string name(prefix);
            void *addr = xdl_sym(art_handle, name.c_str(), nullptr);
            if (!addr) {
                addr = xdl_dsym_prefix(art_handle, name.c_str(), nullptr);
            }
            return addr;
        },
        .generated_class_name = "TVHooker_",
        .generated_source_name = "TV",
        .generated_field_name = "hooker",
        .generated_method_name = "{target}",
    };

    bool ok = lsplant::Init(env, info);
    LOGI("lsplant::Init returned %s", ok ? "true" : "false");
    return ok;
}

bool UnboxArg(JNIEnv *env, jclass param_type, jobject value, jvalue *out) {
    static jclass cls_boolean = nullptr;
    static jclass cls_byte = nullptr;
    static jclass cls_char = nullptr;
    static jclass cls_short = nullptr;
    static jclass cls_int = nullptr;
    static jclass cls_long = nullptr;
    static jclass cls_float = nullptr;
    static jclass cls_double = nullptr;
    static jmethodID mid_class_is_primitive = nullptr;
    static jmethodID mid_class_get_name = nullptr;
    static jmethodID mid_boolean = nullptr;
    static jmethodID mid_byte = nullptr;
    static jmethodID mid_char = nullptr;
    static jmethodID mid_short = nullptr;
    static jmethodID mid_int = nullptr;
    static jmethodID mid_long = nullptr;
    static jmethodID mid_float = nullptr;
    static jmethodID mid_double = nullptr;

    static std::once_flag cache_once;
    std::call_once(cache_once, [&]() {
        jclass cls_class = env->FindClass("java/lang/Class");
        mid_class_is_primitive = env->GetMethodID(cls_class, "isPrimitive", "()Z");
        mid_class_get_name = env->GetMethodID(cls_class, "getName", "()Ljava/lang/String;");
        env->DeleteLocalRef(cls_class);

        auto init_box = [&](const char *box_name, const char *method_name, const char *sig,
                            jclass *out_cls, jmethodID *out_mid) {
            jclass local = env->FindClass(box_name);
            *out_cls = static_cast<jclass>(env->NewGlobalRef(local));
            *out_mid = env->GetMethodID(*out_cls, method_name, sig);
            env->DeleteLocalRef(local);
        };
        init_box("java/lang/Boolean", "booleanValue", "()Z", &cls_boolean, &mid_boolean);
        init_box("java/lang/Byte", "byteValue", "()B", &cls_byte, &mid_byte);
        init_box("java/lang/Character", "charValue", "()C", &cls_char, &mid_char);
        init_box("java/lang/Short", "shortValue", "()S", &cls_short, &mid_short);
        init_box("java/lang/Integer", "intValue", "()I", &cls_int, &mid_int);
        init_box("java/lang/Long", "longValue", "()J", &cls_long, &mid_long);
        init_box("java/lang/Float", "floatValue", "()F", &cls_float, &mid_float);
        init_box("java/lang/Double", "doubleValue", "()D", &cls_double, &mid_double);
    });

    if (!env->CallBooleanMethod(param_type, mid_class_is_primitive)) {
        out->l = value;
        return true;
    }

    auto jname = static_cast<jstring>(env->CallObjectMethod(param_type, mid_class_get_name));
    if (!jname || !value) {
        if (jname) env->DeleteLocalRef(jname);
        return false;
    }
    const char *name = env->GetStringUTFChars(jname, nullptr);
    char first = name ? name[0] : '\0';
    char second = (name && first != '\0') ? name[1] : '\0';
    env->ReleaseStringUTFChars(jname, name);
    env->DeleteLocalRef(jname);

    switch (first) {
        case 'z':
        case 'b':
            if (second == 'o') {
                out->z = env->CallBooleanMethod(value, mid_boolean);
            } else {
                out->b = env->CallByteMethod(value, mid_byte);
            }
            return !env->ExceptionCheck();
        case 'c':
            out->c = env->CallCharMethod(value, mid_char);
            return !env->ExceptionCheck();
        case 's':
            out->s = env->CallShortMethod(value, mid_short);
            return !env->ExceptionCheck();
        case 'i':
            out->i = env->CallIntMethod(value, mid_int);
            return !env->ExceptionCheck();
        case 'l':
            out->j = env->CallLongMethod(value, mid_long);
            return !env->ExceptionCheck();
        case 'f':
            out->f = env->CallFloatMethod(value, mid_float);
            return !env->ExceptionCheck();
        case 'd':
            out->d = env->CallDoubleMethod(value, mid_double);
            return !env->ExceptionCheck();
        default:
            return false;
    }
}

}  // namespace

extern "C" JNIEXPORT jboolean JNICALL
Java_com_magiii_televipnext_embedded_bootstrap_EmbeddedNativeBridge_nativeInit(
        JNIEnv *env, jclass) {
    std::call_once(g_init_once, [&]() { g_init_ok = InitLsplant(env); });
    return g_init_ok ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jobject JNICALL
Java_com_magiii_televipnext_embedded_bootstrap_EmbeddedNativeBridge_nativeHook(
        JNIEnv *env, jclass, jobject target, jobject hooker, jobject callback) {
    if (!g_init_ok || !target || !hooker || !callback) return nullptr;
    return lsplant::Hook(env, target, hooker, callback);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_magiii_televipnext_embedded_bootstrap_EmbeddedNativeBridge_nativeUnhook(
        JNIEnv *env, jclass, jobject target) {
    if (!g_init_ok || !target) return JNI_FALSE;
    return lsplant::UnHook(env, target) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_magiii_televipnext_embedded_bootstrap_EmbeddedNativeBridge_nativeDeoptimize(
        JNIEnv *env, jclass, jobject target) {
    if (!g_init_ok || !target) return JNI_FALSE;
    return lsplant::Deoptimize(env, target) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jobject JNICALL
Java_com_magiii_televipnext_embedded_bootstrap_EmbeddedNativeBridge_nativeNewInstanceSpecial(
        JNIEnv *env, jclass, jobject super_ctor, jclass sub_class, jobjectArray args) {
    if (!super_ctor || !sub_class) return nullptr;

    jobject instance = env->AllocObject(sub_class);
    if (!instance || env->ExceptionCheck()) {
        return nullptr;
    }

    jclass ctor_class = env->FindClass("java/lang/reflect/Constructor");
    jmethodID mid_get_declaring = env->GetMethodID(ctor_class, "getDeclaringClass", "()Ljava/lang/Class;");
    jmethodID mid_get_params = env->GetMethodID(ctor_class, "getParameterTypes", "()[Ljava/lang/Class;");
    env->DeleteLocalRef(ctor_class);

    auto super_class = static_cast<jclass>(env->CallObjectMethod(super_ctor, mid_get_declaring));
    auto param_types = static_cast<jobjectArray>(env->CallObjectMethod(super_ctor, mid_get_params));
    if (!super_class || !param_types || env->ExceptionCheck()) {
        if (super_class) env->DeleteLocalRef(super_class);
        if (param_types) env->DeleteLocalRef(param_types);
        env->DeleteLocalRef(instance);
        return nullptr;
    }

    jsize param_count = env->GetArrayLength(param_types);
    jsize arg_count = args ? env->GetArrayLength(args) : 0;
    if (arg_count != param_count) {
        jclass iae = env->FindClass("java/lang/IllegalArgumentException");
        env->ThrowNew(iae, "Argument count does not match constructor signature");
        env->DeleteLocalRef(iae);
        env->DeleteLocalRef(super_class);
        env->DeleteLocalRef(param_types);
        env->DeleteLocalRef(instance);
        return nullptr;
    }

    std::vector<jvalue> jargs(static_cast<size_t>(param_count));
    std::vector<jobject> local_refs;
    local_refs.reserve(static_cast<size_t>(param_count) * 2);

    bool ok = true;
    for (jsize i = 0; i < param_count; i++) {
        auto ptype = static_cast<jclass>(env->GetObjectArrayElement(param_types, i));
        jobject val = env->GetObjectArrayElement(args, i);
        local_refs.push_back(ptype);
        if (val) local_refs.push_back(val);
        if (!UnboxArg(env, ptype, val, &jargs[static_cast<size_t>(i)])) {
            ok = false;
            break;
        }
    }

    if (ok) {
        jmethodID mid = env->FromReflectedMethod(super_ctor);
        env->CallNonvirtualVoidMethodA(instance, super_class, mid,
                                       jargs.empty() ? nullptr : jargs.data());
    }

    for (jobject ref : local_refs) {
        env->DeleteLocalRef(ref);
    }
    env->DeleteLocalRef(super_class);
    env->DeleteLocalRef(param_types);

    if (!ok || env->ExceptionCheck()) {
        env->DeleteLocalRef(instance);
        return nullptr;
    }
    return instance;
}
