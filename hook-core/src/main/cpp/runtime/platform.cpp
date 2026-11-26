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

#include "runtime/platform.h"

#include <android/api-level.h>

#include <atomic>

#include "common/log.h"

namespace exterahook::runtime {
namespace {

std::atomic<int> api_level{0};

}

int ApiLevel() {
    return api_level.load(std::memory_order_relaxed);
}

bool InitPlatform() {
    const int level = android_get_device_api_level();
    if (level <= 0) {
        LOGE("Invalid device API level %d", level);
        return false;
    }
    api_level.store(level, std::memory_order_relaxed);
    LOGI("Native runtime for API %d", level);
    return true;
}

}
