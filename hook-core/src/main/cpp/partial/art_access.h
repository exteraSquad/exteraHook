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

#include <cstdint>

namespace exterahook::partial {

constexpr uint32_t kAccPublic = 0x0001;
constexpr uint32_t kAccSkipAccessChecks = 0x00080000;

bool AddMethodAccessFlags(JNIEnv *env, jobject executable, uint32_t flags, uint32_t modifiers);

bool AddFieldAccessFlags(JNIEnv *env, jobject field, uint32_t flags, uint32_t modifiers);

bool AddClassAccessFlags(JNIEnv *env, jclass clazz, uint32_t flags);

bool RemoveMethodPublicFlag(JNIEnv *env, jobject executable, uint32_t modifiers);

bool RemoveFieldPublicFlag(JNIEnv *env, jobject field, uint32_t modifiers);

bool RemoveClassPublicFlag(JNIEnv *env, jclass clazz);

int AccessFlagsOffset(JNIEnv *env, bool field);

int64_t ReadMethodAccessFlags(JNIEnv *env, jobject executable);

int64_t ReadEntryPoint(JNIEnv *env, jobject executable);

}
