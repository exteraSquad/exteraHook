/*
 * This is the source code of exteraHook.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright (c) exteraHook, 2026
 */

#pragma once

#include <jni.h>

namespace exterahook::services {

bool LoadConstructorInvoker(JNIEnv *env);

void UnloadConstructorInvoker(JNIEnv *env);

bool InvokeConstructor(JNIEnv *env, jobject instance, jobject constructor, jobjectArray args);

}
