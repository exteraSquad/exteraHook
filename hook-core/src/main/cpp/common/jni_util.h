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

#pragma once

#include <jni.h>

#include <optional>
#include <string>
#include <utility>

namespace exterahook::jni {

template <typename T>
class LocalRef {
public:
    LocalRef(JNIEnv *env, T ref) noexcept : env_(env), ref_(ref) {}

    LocalRef(const LocalRef &) = delete;
    LocalRef &operator=(const LocalRef &) = delete;

    LocalRef(LocalRef &&other) noexcept : env_(other.env_), ref_(std::exchange(other.ref_, nullptr)) {}

    ~LocalRef() {
        if (ref_ != nullptr) {
            env_->DeleteLocalRef(ref_);
        }
    }

    T get() const noexcept { return ref_; }

    explicit operator bool() const noexcept { return ref_ != nullptr; }

private:
    JNIEnv *env_;
    T ref_;
};

template <typename T>
class GlobalRef {
public:
    GlobalRef() noexcept = default;

    GlobalRef(JNIEnv *env, T ref) : ref_(ref == nullptr ? nullptr : static_cast<T>(env->NewGlobalRef(ref))) {}

    GlobalRef(const GlobalRef &) = delete;
    GlobalRef &operator=(const GlobalRef &) = delete;

    GlobalRef(GlobalRef &&other) noexcept : ref_(std::exchange(other.ref_, nullptr)) {}

    GlobalRef &operator=(GlobalRef &&other) noexcept {
        std::swap(ref_, other.ref_);
        return *this;
    }

    void Reset(JNIEnv *env) {
        if (ref_ != nullptr) {
            env->DeleteGlobalRef(ref_);
            ref_ = nullptr;
        }
    }

    T get() const noexcept { return ref_; }

    explicit operator bool() const noexcept { return ref_ != nullptr; }

private:
    T ref_ = nullptr;
};

inline bool ClearException(JNIEnv *env) {
    if (!env->ExceptionCheck()) {
        return false;
    }
    env->ExceptionClear();
    return true;
}

void DescribeAndClearException(JNIEnv *env, const char *stage);

std::optional<std::string> ToString(JNIEnv *env, jstring value);

void ThrowIllegalArgument(JNIEnv *env, const char *message);

struct MemberIdentity {
    std::string class_name;
    std::string member_name;
};

std::optional<MemberIdentity> IdentifyMember(JNIEnv *env, jobject member);

}
