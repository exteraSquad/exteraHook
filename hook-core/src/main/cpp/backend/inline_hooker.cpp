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

#include "backend/inline_hooker.h"

#include <shadowhook.h>

#include <algorithm>
#include <mutex>
#include <unordered_map>

#include "common/log.h"

#ifdef EXTERAHOOK_FAULT_INJECTION
#include <sys/system_properties.h>
#include <unistd.h>

#include <atomic>
#include <cstdlib>
#endif

namespace exterahook::backend {
namespace {

std::mutex stubs_mutex;
std::unordered_map<void *, void *> stubs;

#ifdef EXTERAHOOK_FAULT_INJECTION
long ReadProperty(const char *name, long fallback) {
    char value[PROP_VALUE_MAX] = {};
    if (__system_property_get(name, value) <= 0) {
        return fallback;
    }
    return std::strtol(value, nullptr, 10);
}

void DelayAfterPatch() {
    static const long delay_ms = ReadProperty("debug.exterahook.patch_delay_ms", 0);
    if (delay_ms > 0) {
        usleep(static_cast<useconds_t>(delay_ms) * 1000);
    }
}

bool ShouldFailHook() {
    static const long allowed = ReadProperty("debug.exterahook.fail_after", -1);
    static std::atomic<long> installed{0};
    return allowed >= 0 && installed.fetch_add(1, std::memory_order_relaxed) >= allowed;
}
#else
void DelayAfterPatch() {}

bool ShouldFailHook() { return false; }
#endif

void LogShadowhookError(const char *operation, void *target) {
    const int error = shadowhook_get_errno();
    LOGE("%s failed for %p: %d - %s", operation, target, error, shadowhook_to_errmsg(error));
}

}

bool InitInlineHooker() {
    const int error = shadowhook_init(SHADOWHOOK_MODE_UNIQUE, false);
    if (error != SHADOWHOOK_ERRNO_OK) {
        LOGE("shadowhook_init failed: %d - %s", error, shadowhook_to_errmsg(error));
        return false;
    }
    return true;
}

bool InlineHook(void *target, void *replacement, void **backup) {
    if (ShouldFailHook()) {
        LOGW("Fault injection: failing inline hook for %p", target);
        __atomic_store_n(backup, nullptr, __ATOMIC_RELEASE);
        return false;
    }
    void *stub = shadowhook_hook_func_addr(target, replacement, backup);
    if (stub == nullptr) {
        LogShadowhookError("shadowhook_hook_func_addr", target);
        __atomic_store_n(backup, nullptr, __ATOMIC_RELEASE);
        return false;
    }
    {
        std::lock_guard<std::mutex> lock(stubs_mutex);
        stubs[target] = stub;
    }
    DelayAfterPatch();
    return true;
}

bool InlineUnhook(void *target) {
    void *stub;
    {
        std::lock_guard<std::mutex> lock(stubs_mutex);
        auto it = stubs.find(target);
        if (it == stubs.end()) {
            LOGW("No inline hook registered for %p", target);
            return false;
        }
        stub = it->second;
    }
    if (shadowhook_unhook(stub) != 0) {
        LogShadowhookError("shadowhook_unhook", target);
        return false;
    }
    std::lock_guard<std::mutex> lock(stubs_mutex);
    stubs.erase(target);
    return true;
}

std::vector<void *> InlineHookTargets() {
    std::lock_guard<std::mutex> lock(stubs_mutex);
    std::vector<void *> targets;
    targets.reserve(stubs.size());
    for (const auto &[target, stub] : stubs) {
        targets.push_back(target);
    }
    return targets;
}

std::size_t RollBackInlineHooksSince(const std::vector<void *> &before) {
    std::size_t rolled_back = 0;
    for (void *target : InlineHookTargets()) {
        if (std::find(before.begin(), before.end(), target) == before.end() && InlineUnhook(target)) {
            ++rolled_back;
        }
    }
    return rolled_back;
}

}
