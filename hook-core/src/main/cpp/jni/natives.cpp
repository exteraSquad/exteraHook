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

#include "jni/natives.h"

#include <lsplant.hpp>

#include <iterator>
#include <utility>

#include "common/jni_util.h"
#include "common/log.h"
#include "partial/partial_jni.h"
#include "policy/target_blacklist.h"
#include "runtime/runtime.h"
#include "services/constructor_invoker.h"
#include "services/runtime_services.h"

namespace exterahook::natives {
namespace {

constexpr char kBindingsClass[] = "com/exteragram/hook/runtime/NativeBindings";

constexpr jint kTargetAllowed = 0;
constexpr jint kTargetRefused = 1;
constexpr jint kTargetUnavailable = 2;

jni::GlobalRef<jclass> bindings_class;

template <typename Result, typename Body>
Result Guarded(JNIEnv *env, Result refused, Body &&body) {
    if (!runtime::EnsureInitialized(env)) {
        return refused;
    }
    return std::forward<Body>(body)();
}

jboolean ToJni(bool value) {
    return value ? JNI_TRUE : JNI_FALSE;
}

jboolean Initialize(JNIEnv *env, jclass) {
    return Guarded(env, JNI_FALSE, [] { return JNI_TRUE; });
}

jboolean IsHooked(JNIEnv *env, jclass, jobject target) {
    return Guarded(env, JNI_FALSE, [&] { return ToJni(lsplant::IsHooked(env, target)); });
}

jint CheckTarget(JNIEnv *env, jclass, jobject target) {
    return Guarded(env, kTargetUnavailable, [&] {
        const auto identity = jni::IdentifyMember(env, target);
        if (!identity) {
            return kTargetUnavailable;
        }
        return policy::IsTargetBlacklisted(identity->class_name, identity->member_name) ? kTargetRefused : kTargetAllowed;
    });
}

jobject Hook(JNIEnv *env, jclass, jobject context, jobject target, jobject callback) {
    return Guarded(env, static_cast<jobject>(nullptr), [&]() -> jobject {
        const auto identity = jni::IdentifyMember(env, target);
        if (!identity || policy::IsTargetBlacklisted(identity->class_name, identity->member_name)) {
            return nullptr;
        }
        return lsplant::Hook(env, target, context, callback);
    });
}

jboolean Unhook(JNIEnv *env, jclass, jobject target) {
    return Guarded(env, JNI_FALSE, [&] { return ToJni(lsplant::UnHook(env, target)); });
}

jboolean Deoptimize(JNIEnv *env, jclass, jobject target) {
    return Guarded(env, JNI_FALSE, [&] { return ToJni(lsplant::Deoptimize(env, target)); });
}

jboolean MakeClassInheritable(JNIEnv *env, jclass, jclass type) {
    return Guarded(env, JNI_FALSE, [&] { return ToJni(lsplant::MakeClassInheritable(env, type)); });
}

jboolean DisableProfileSaver(JNIEnv *env, jclass) {
    return Guarded(env, JNI_FALSE, [] { return ToJni(services::DisableProfileSaver()); });
}

jboolean DisableHiddenApiRestrictions(JNIEnv *env, jclass) {
    return Guarded(env, JNI_FALSE, [&] { return ToJni(services::DisableHiddenApiRestrictions(env)); });
}

jobject AllocateInstance(JNIEnv *env, jclass, jclass type) {
    return Guarded(env, static_cast<jobject>(nullptr), [&] { return env->AllocObject(type); });
}

jboolean InvokeConstructor(JNIEnv *env, jclass, jobject instance, jobject constructor, jobjectArray args) {
    return Guarded(env, JNI_FALSE, [&] {
        return ToJni(services::InvokeConstructor(env, instance, constructor, args));
    });
}

template <typename Function>
void *Native(Function function) {
    return reinterpret_cast<void *>(function);
}

bool RegisterOn(JNIEnv *env, const char *class_name, const JNINativeMethod *methods, jint count, jni::GlobalRef<jclass> *anchor) {
    jni::LocalRef<jclass> type(env, env->FindClass(class_name));
    if (!type) {
        jni::DescribeAndClearException(env, "FindClass(bindings)");
        return false;
    }
    if (env->RegisterNatives(type.get(), methods, count) != JNI_OK) {
        jni::DescribeAndClearException(env, "RegisterNatives(bindings)");
        return false;
    }
    if (anchor != nullptr) {
        *anchor = jni::GlobalRef<jclass>(env, type.get());
    }
    return true;
}

}

bool Register(JNIEnv *env) {
    const JNINativeMethod common[] = {
            {"initialize0", "()Z", Native(Initialize)},
            {"isHooked0", "(Ljava/lang/reflect/Member;)Z", Native(IsHooked)},
            {"hook0", "(Ljava/lang/Object;Ljava/lang/reflect/Member;Ljava/lang/reflect/Method;)Ljava/lang/reflect/Method;",
                    Native(Hook)},
            {"unhook0", "(Ljava/lang/reflect/Member;)Z", Native(Unhook)},
            {"deoptimize0", "(Ljava/lang/reflect/Member;)Z", Native(Deoptimize)},
            {"makeClassInheritable0", "(Ljava/lang/Class;)Z", Native(MakeClassInheritable)},
            {"disableProfileSaver0", "()Z", Native(DisableProfileSaver)},
            {"disableHiddenApiRestrictions0", "()Z", Native(DisableHiddenApiRestrictions)},
            {"allocateInstance0", "(Ljava/lang/Class;)Ljava/lang/Object;", Native(AllocateInstance)},
            {"invokeConstructor0", "(Ljava/lang/Object;Ljava/lang/reflect/Constructor;[Ljava/lang/Object;)Z",
                    Native(InvokeConstructor)},
    };
    const JNINativeMethod extra[] = {
            {"checkTarget0", "(Ljava/lang/reflect/Member;)I", Native(CheckTarget)},
    };

    return RegisterOn(env, kBindingsClass, common, static_cast<jint>(std::size(common)), &bindings_class) &&
           RegisterOn(env, kBindingsClass, extra, static_cast<jint>(std::size(extra)), nullptr) &&
           partial::RegisterNatives(env);
}

bool EnsureAllowed(JNIEnv *env) {
    return runtime::EnsureInitialized(env);
}

void Unregister(JNIEnv *env) {
    bindings_class.Reset(env);
}

}
