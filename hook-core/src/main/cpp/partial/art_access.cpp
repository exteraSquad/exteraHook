/*
 * This is the source code of exteraHook.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright (c) exteraHook, 2026
 */

#include "partial/art_access.h"

#include <android/api-level.h>

#include "common/jni_util.h"
#include "common/log.h"

namespace exterahook::partial {

namespace {

constexpr size_t kAccessFlagsOffset = 4;
constexpr uint32_t kStableModifiers = 0x001e;

uint8_t *ArtMethodOf(JNIEnv *env, jobject executable) {
    if (executable == nullptr) {
        return nullptr;
    }
    jni::LocalRef<jclass> holder(env, env->FindClass(android_get_device_api_level() >= 26
                                                    ? "java/lang/reflect/Executable"
                                                    : "java/lang/reflect/AbstractMethod"));
    if (holder && !jni::ClearException(env)) {
        jfieldID field = env->GetFieldID(holder.get(), "artMethod", "J");
        if (field != nullptr && !jni::ClearException(env)) {
            auto pointer = static_cast<uintptr_t>(env->GetLongField(executable, field));
            if (pointer != 0) {
                return reinterpret_cast<uint8_t *>(pointer);
            }
        }
    }
    jni::ClearException(env);
    auto id = reinterpret_cast<uintptr_t>(env->FromReflectedMethod(executable));
    if (jni::ClearException(env) || id == 0 || (id & 1) != 0) {
        return nullptr;
    }
    return reinterpret_cast<uint8_t *>(id);
}

uint8_t *ArtFieldOf(JNIEnv *env, jobject field) {
    if (field == nullptr) {
        return nullptr;
    }
    jni::LocalRef<jclass> holder(env, env->FindClass("java/lang/reflect/Field"));
    if (holder && !jni::ClearException(env)) {
        jmethodID getter = env->GetMethodID(holder.get(), "getArtField", "()J");
        if (getter != nullptr && !jni::ClearException(env)) {
            auto pointer = static_cast<uintptr_t>(env->CallLongMethod(field, getter));
            if (!jni::ClearException(env) && pointer != 0) {
                return reinterpret_cast<uint8_t *>(pointer);
            }
        }
    }
    jni::ClearException(env);
    auto id = reinterpret_cast<uintptr_t>(env->FromReflectedField(field));
    if (jni::ClearException(env) || id == 0 || (id & 1) != 0) {
        return nullptr;
    }
    return reinterpret_cast<uint8_t *>(id);
}

bool OrFlags(uint8_t *base, uint32_t flags, uint32_t modifiers) {
    auto *slot = reinterpret_cast<uint32_t *>(base + kAccessFlagsOffset);
    const uint32_t current = __atomic_load_n(slot, __ATOMIC_SEQ_CST);
    if (((current ^ modifiers) & kStableModifiers) != 0) {
        LOGW("partial: access flags 0x%x do not match modifiers 0x%x, layout is not the expected one", current,
             modifiers);
        return false;
    }
    __atomic_fetch_or(slot, flags, __ATOMIC_SEQ_CST);
    return true;
}

}

bool AddMethodAccessFlags(JNIEnv *env, jobject executable, uint32_t flags, uint32_t modifiers) {
    uint8_t *method = ArtMethodOf(env, executable);
    if (method == nullptr) {
        LOGW("partial: no ArtMethod for access flags 0x%x", flags);
        return false;
    }
    return OrFlags(method, flags, modifiers);
}

bool AddFieldAccessFlags(JNIEnv *env, jobject field, uint32_t flags, uint32_t modifiers) {
    uint8_t *art_field = ArtFieldOf(env, field);
    if (art_field == nullptr) {
        LOGW("partial: no ArtField for access flags 0x%x", flags);
        return false;
    }
    return OrFlags(art_field, flags, modifiers);
}

bool AddClassAccessFlags(JNIEnv *env, jclass clazz, uint32_t flags) {
    if (clazz == nullptr) {
        return false;
    }
    jni::LocalRef<jclass> holder(env, env->FindClass("java/lang/Class"));
    if (!holder || jni::ClearException(env)) {
        return false;
    }
    jfieldID field = env->GetFieldID(holder.get(), "accessFlags", "I");
    if (field == nullptr || jni::ClearException(env)) {
        LOGW("partial: Class.accessFlags is not reachable");
        return false;
    }
    env->SetIntField(clazz, field, static_cast<jint>(static_cast<uint32_t>(env->GetIntField(clazz, field)) | flags));
    return true;
}

int64_t ReadMethodAccessFlags(JNIEnv *env, jobject executable) {
    uint8_t *method = ArtMethodOf(env, executable);
    if (method == nullptr) {
        return -1;
    }
    return __atomic_load_n(reinterpret_cast<uint32_t *>(method + kAccessFlagsOffset), __ATOMIC_SEQ_CST);
}

int64_t ReadEntryPoint(JNIEnv *env, jobject executable) {
    if (sizeof(void *) != 8 || android_get_device_api_level() < 31) {
        return 0;
    }
    uint8_t *method = ArtMethodOf(env, executable);
    if (method == nullptr) {
        return 0;
    }
    return static_cast<int64_t>(*reinterpret_cast<uintptr_t *>(method + 24));
}

}
