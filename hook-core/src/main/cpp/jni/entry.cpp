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

#include "exterahook.h"

#include "common/log.h"
#include "jni/natives.h"
#include "runtime/platform.h"
#include "services/constructor_invoker.h"

extern "C" jint ExteraHookJniOnLoad(JavaVM *vm) {
    JNIEnv *env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) != JNI_OK) {
        LOGE("GetEnv failed in JNI_OnLoad");
        return JNI_ERR;
    }
    if (!exterahook::runtime::InitPlatform()) {
        return JNI_ERR;
    }
    if (!exterahook::natives::Register(env)) {
        LOGE("Cannot register bridge natives");
        return JNI_ERR;
    }
    return JNI_VERSION_1_6;
}

extern "C" void ExteraHookJniOnUnload(JavaVM *vm) {
    JNIEnv *env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) != JNI_OK) {
        return;
    }
    exterahook::services::UnloadConstructorInvoker(env);
    exterahook::natives::Unregister(env);
}
