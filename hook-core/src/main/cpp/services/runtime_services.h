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

bool DisableHiddenApiRestrictions(JNIEnv *env);

bool DisableProfileSaver();

}
