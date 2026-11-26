/*
 * This is the source code of exteraHook.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright (c) exteraHook, 2026
 *
 * Licensed under the GNU LGPL v. 3 or later, with the additional terms
 * in ADDITIONAL_TERMS.md at the root of the repository.
 */

#include "partial/art_access.h"

#include <android/api-level.h>

#include <cstring>
#include <mutex>
#include <unordered_set>
#include <vector>

#include "common/jni_util.h"
#include "common/log.h"

namespace exterahook::partial {

namespace {

constexpr uint32_t kStableModifiers = 0x001e;
constexpr uint32_t kProbeModifiers = 0x001f;
constexpr size_t kArtFieldSize = 16;
constexpr size_t kArtMethodScan = 32;
constexpr const char *kProbeClass = "com/exteragram/hook/partial/LayoutProbe";

std::mutex layout_lock;
bool layout_resolved = false;
int method_flags_offset = -1;
int field_flags_offset = -1;

std::mutex published_lock;
std::unordered_set<uintptr_t> published_members;
std::vector<jweak> published_classes;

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

struct Probe {
    uint8_t *base;
    uint32_t modifiers;
};

int UniqueOffset(const std::vector<Probe> &probes, size_t span) {
    std::unordered_set<uint32_t> distinct;
    for (const Probe &probe : probes) {
        distinct.insert(probe.modifiers & kProbeModifiers);
    }
    if (probes.size() < 4 || distinct.size() < 3) {
        return -1;
    }
    int found = -1;
    for (size_t offset = 0; offset + sizeof(uint32_t) <= span; offset += sizeof(uint32_t)) {
        bool matches = true;
        for (const Probe &probe : probes) {
            uint32_t word;
            memcpy(&word, probe.base + offset, sizeof(word));
            if (((word ^ probe.modifiers) & kProbeModifiers) != 0) {
                matches = false;
                break;
            }
        }
        if (matches) {
            if (found >= 0) {
                return -1;
            }
            found = static_cast<int>(offset);
        }
    }
    return found;
}

std::vector<Probe> CollectProbes(JNIEnv *env, jclass probe_class, const char *list_method, const char *list_signature,
                                 bool fields) {
    std::vector<Probe> probes;
    jni::LocalRef<jclass> class_class(env, env->FindClass("java/lang/Class"));
    jni::LocalRef<jclass> member_class(env, env->FindClass("java/lang/reflect/Member"));
    if (!class_class || !member_class || jni::ClearException(env)) {
        return probes;
    }
    jmethodID list = env->GetMethodID(class_class.get(), list_method, list_signature);
    jmethodID get_modifiers = env->GetMethodID(member_class.get(), "getModifiers", "()I");
    if (list == nullptr || get_modifiers == nullptr || jni::ClearException(env)) {
        return probes;
    }
    jni::LocalRef<jobjectArray> members(env, static_cast<jobjectArray>(env->CallObjectMethod(probe_class, list)));
    if (!members || jni::ClearException(env)) {
        return probes;
    }
    const jsize count = env->GetArrayLength(members.get());
    for (jsize i = 0; i < count; i++) {
        jni::LocalRef<jobject> member(env, env->GetObjectArrayElement(members.get(), i));
        if (!member) {
            continue;
        }
        const auto modifiers = static_cast<uint32_t>(env->CallIntMethod(member.get(), get_modifiers));
        if (jni::ClearException(env)) {
            continue;
        }
        uint8_t *base = fields ? ArtFieldOf(env, member.get()) : ArtMethodOf(env, member.get());
        if (base != nullptr) {
            probes.push_back({base, modifiers});
        }
    }
    return probes;
}

void ResolveLayout(JNIEnv *env) {
    std::lock_guard lock(layout_lock);
    if (layout_resolved) {
        return;
    }
    layout_resolved = true;
    jni::LocalRef<jclass> probe_class(env, env->FindClass(kProbeClass));
    if (!probe_class || jni::ClearException(env)) {
        LOGW("partial: the layout probe class is missing");
        return;
    }
    method_flags_offset = UniqueOffset(
            CollectProbes(env, probe_class.get(), "getDeclaredMethods", "()[Ljava/lang/reflect/Method;", false),
            kArtMethodScan);
    field_flags_offset = UniqueOffset(
            CollectProbes(env, probe_class.get(), "getDeclaredFields", "()[Ljava/lang/reflect/Field;", true),
            kArtFieldSize);
    if (method_flags_offset < 0 || field_flags_offset < 0) {
        LOGW("partial: access flags were not located (method %d, field %d)", method_flags_offset,
             field_flags_offset);
    }
}

uint32_t *FlagsSlot(JNIEnv *env, uint8_t *base, bool field) {
    ResolveLayout(env);
    const int offset = field ? field_flags_offset : method_flags_offset;
    if (base == nullptr || offset < 0) {
        return nullptr;
    }
    return reinterpret_cast<uint32_t *>(base + offset);
}

bool Matches(uint32_t current, uint32_t modifiers) {
    if (((current ^ modifiers) & kStableModifiers) != 0) {
        LOGW("partial: access flags 0x%x do not match modifiers 0x%x, layout is not the expected one", current,
             modifiers);
        return false;
    }
    return true;
}

bool OrFlags(JNIEnv *env, uint8_t *base, bool field, uint32_t flags, uint32_t modifiers) {
    uint32_t *slot = FlagsSlot(env, base, field);
    if (slot == nullptr) {
        return false;
    }
    std::lock_guard lock(published_lock);
    const uint32_t current = __atomic_load_n(slot, __ATOMIC_SEQ_CST);
    if (!Matches(current, modifiers)) {
        return false;
    }
    const auto key = reinterpret_cast<uintptr_t>(base);
    if ((flags & kAccPublic) != 0 && (current & kAccPublic) == 0) {
        published_members.insert(key);
    }
    __atomic_fetch_or(slot, flags, __ATOMIC_SEQ_CST);
    return true;
}

bool ClearPublic(JNIEnv *env, uint8_t *base, bool field, uint32_t modifiers) {
    uint32_t *slot = FlagsSlot(env, base, field);
    if (slot == nullptr) {
        return false;
    }
    std::lock_guard lock(published_lock);
    if (published_members.erase(reinterpret_cast<uintptr_t>(base)) == 0) {
        return false;
    }
    const uint32_t current = __atomic_load_n(slot, __ATOMIC_SEQ_CST);
    if (!Matches(current, modifiers)) {
        return false;
    }
    __atomic_fetch_and(slot, ~kAccPublic, __ATOMIC_SEQ_CST);
    return true;
}

jfieldID ClassFlagsField(JNIEnv *env) {
    jni::LocalRef<jclass> holder(env, env->FindClass("java/lang/Class"));
    if (!holder || jni::ClearException(env)) {
        return nullptr;
    }
    jfieldID field = env->GetFieldID(holder.get(), "accessFlags", "I");
    if (field == nullptr || jni::ClearException(env)) {
        LOGW("partial: Class.accessFlags is not reachable");
        return nullptr;
    }
    return field;
}

}

bool AddMethodAccessFlags(JNIEnv *env, jobject executable, uint32_t flags, uint32_t modifiers) {
    uint8_t *method = ArtMethodOf(env, executable);
    if (method == nullptr) {
        LOGW("partial: no ArtMethod for access flags 0x%x", flags);
        return false;
    }
    return OrFlags(env, method, false, flags, modifiers);
}

bool AddFieldAccessFlags(JNIEnv *env, jobject field, uint32_t flags, uint32_t modifiers) {
    uint8_t *art_field = ArtFieldOf(env, field);
    if (art_field == nullptr) {
        LOGW("partial: no ArtField for access flags 0x%x", flags);
        return false;
    }
    return OrFlags(env, art_field, true, flags, modifiers);
}

bool RemoveMethodPublicFlag(JNIEnv *env, jobject executable, uint32_t modifiers) {
    return ClearPublic(env, ArtMethodOf(env, executable), false, modifiers);
}

bool RemoveFieldPublicFlag(JNIEnv *env, jobject field, uint32_t modifiers) {
    return ClearPublic(env, ArtFieldOf(env, field), true, modifiers);
}

bool AddClassAccessFlags(JNIEnv *env, jclass clazz, uint32_t flags) {
    if (clazz == nullptr) {
        return false;
    }
    jfieldID field = ClassFlagsField(env);
    if (field == nullptr) {
        return false;
    }
    std::lock_guard lock(published_lock);
    const auto current = static_cast<uint32_t>(env->GetIntField(clazz, field));
    if ((flags & kAccPublic) != 0 && (current & kAccPublic) == 0) {
        jweak weak = env->NewWeakGlobalRef(clazz);
        if (weak == nullptr) {
            jni::ClearException(env);
            return false;
        }
        published_classes.push_back(weak);
    }
    env->SetIntField(clazz, field, static_cast<jint>(current | flags));
    return true;
}

bool RemoveClassPublicFlag(JNIEnv *env, jclass clazz) {
    if (clazz == nullptr) {
        return false;
    }
    jfieldID field = ClassFlagsField(env);
    if (field == nullptr) {
        return false;
    }
    std::lock_guard lock(published_lock);
    bool found = false;
    for (auto it = published_classes.begin(); it != published_classes.end();) {
        const bool cleared = env->IsSameObject(*it, nullptr);
        const bool same = !cleared && env->IsSameObject(*it, clazz);
        if (cleared || same) {
            env->DeleteWeakGlobalRef(*it);
            it = published_classes.erase(it);
            found = found || same;
        } else {
            ++it;
        }
    }
    if (!found) {
        return false;
    }
    const auto current = static_cast<uint32_t>(env->GetIntField(clazz, field));
    env->SetIntField(clazz, field, static_cast<jint>(current & ~kAccPublic));
    return true;
}

int AccessFlagsOffset(JNIEnv *env, bool field) {
    ResolveLayout(env);
    return field ? field_flags_offset : method_flags_offset;
}

int64_t ReadMethodAccessFlags(JNIEnv *env, jobject executable) {
    uint8_t *method = ArtMethodOf(env, executable);
    if (method == nullptr) {
        return -1;
    }
    uint32_t *slot = FlagsSlot(env, method, false);
    if (slot == nullptr) {
        return -1;
    }
    return __atomic_load_n(slot, __ATOMIC_SEQ_CST);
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
