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

#ifndef EXTERAHOOK_EXTERAHOOK_H
#define EXTERAHOOK_EXTERAHOOK_H

#include <jni.h>

#ifdef __cplusplus
extern "C" {
#endif

jint ExteraHookJniOnLoad(JavaVM *vm);

void ExteraHookJniOnUnload(JavaVM *vm);

#ifdef __cplusplus
}
#endif

#endif
