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

#include "common/jni_util.h"

#include "common/log.h"

namespace exterahook::jni {

void DescribeAndClearException(JNIEnv *env, const char *stage) {
    if (!env->ExceptionCheck()) {
        return;
    }
    LOGE("%s raised a Java exception", stage);
    env->ExceptionDescribe();
    env->ExceptionClear();
}

std::optional<std::string> ToString(JNIEnv *env, jstring value) {
    if (value == nullptr) {
        return std::nullopt;
    }
    const char *chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) {
        ClearException(env);
        return std::nullopt;
    }
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}

void ThrowIllegalArgument(JNIEnv *env, const char *message) {
    LocalRef<jclass> type(env, env->FindClass("java/lang/IllegalArgumentException"));
    if (type) {
        env->ThrowNew(type.get(), message);
    }
}

namespace {

std::optional<std::string> CallStringGetter(JNIEnv *env, jobject target, const char *name) {
    LocalRef<jclass> type(env, env->GetObjectClass(target));
    jmethodID getter = env->GetMethodID(type.get(), name, "()Ljava/lang/String;");
    if (getter == nullptr) {
        ClearException(env);
        return std::nullopt;
    }
    LocalRef<jstring> value(env, static_cast<jstring>(env->CallObjectMethod(target, getter)));
    if (ClearException(env)) {
        return std::nullopt;
    }
    return ToString(env, value.get());
}

}

std::optional<MemberIdentity> IdentifyMember(JNIEnv *env, jobject member) {
    LocalRef<jclass> member_type(env, env->GetObjectClass(member));
    jmethodID get_declaring_class = env->GetMethodID(member_type.get(), "getDeclaringClass", "()Ljava/lang/Class;");
    if (get_declaring_class == nullptr) {
        ClearException(env);
        return std::nullopt;
    }
    LocalRef<jobject> declaring_class(env, env->CallObjectMethod(member, get_declaring_class));
    if (ClearException(env) || !declaring_class) {
        return std::nullopt;
    }

    auto class_name = CallStringGetter(env, declaring_class.get(), "getName");
    auto member_name = CallStringGetter(env, member, "getName");
    if (!class_name || !member_name) {
        return std::nullopt;
    }
    return MemberIdentity{std::move(*class_name), std::move(*member_name)};
}

}
