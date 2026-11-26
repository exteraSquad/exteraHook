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

#include <android/log.h>

#define EXTERAHOOK_LOG_TAG "exteraHook"

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, EXTERAHOOK_LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, EXTERAHOOK_LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, EXTERAHOOK_LOG_TAG, __VA_ARGS__)

#ifdef NDEBUG
#define LOGD(...) ((void) 0)
#else
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, EXTERAHOOK_LOG_TAG, __VA_ARGS__)
#endif
