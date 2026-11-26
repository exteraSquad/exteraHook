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

#include <jni.h>
#include <exterahook.h>

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *) {
    return ExteraHookJniOnLoad(vm);
}

JNIEXPORT void JNICALL JNI_OnUnload(JavaVM *vm, void *) {
    ExteraHookJniOnUnload(vm);
}
