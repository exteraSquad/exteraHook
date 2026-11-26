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

namespace exterahook::services {

bool LoadConstructorInvoker(JNIEnv *env);

void UnloadConstructorInvoker(JNIEnv *env);

bool InvokeConstructor(JNIEnv *env, jobject instance, jobject constructor, jobjectArray args);

}
