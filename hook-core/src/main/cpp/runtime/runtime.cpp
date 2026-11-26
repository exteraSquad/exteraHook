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

#include "runtime/runtime.h"

#include <lsplant.hpp>

#include <atomic>
#include <cstdint>
#include <mutex>

#include "backend/inline_hooker.h"
#include "common/jni_util.h"
#include "common/log.h"
#include "runtime/art_symbols.h"
#include "services/constructor_invoker.h"

namespace exterahook::runtime {
namespace {

enum class InitState : std::uint8_t {
    kUninitialized,
    kInitialized,
    kFailed,
};

std::atomic<InitState> init_state{InitState::kUninitialized};
std::mutex init_mutex;

bool Fail() {
    init_state.store(InitState::kFailed, std::memory_order_release);
    return false;
}

bool InitializeLocked(JNIEnv *env) {
    if (!backend::InitInlineHooker()) {
        return Fail();
    }

    const lsplant::InitInfo info{
            .inline_hooker = nullptr,
            .inline_unhooker = backend::InlineUnhook,
            .art_symbol_resolver = [](std::string_view symbol) { return ResolveArtSymbol(symbol, false); },
            .art_symbol_prefix_resolver = [](std::string_view symbol) { return ResolveArtSymbol(symbol, true); },
            .inline_hooker_with_backup = backend::InlineHook,
    };

    const auto hooks_before = backend::InlineHookTargets();
    if (!lsplant::Init(env, info)) {
        jni::DescribeAndClearException(env, "lsplant::Init");
        LOGE("lsplant::Init failed");
        LOGW("Rolled back %zu inline hooks of the failed lsplant init", backend::RollBackInlineHooksSince(hooks_before));
        return Fail();
    }
    LOGI("lsplant init finished");

    if (!services::LoadConstructorInvoker(env)) {
        jni::DescribeAndClearException(env, "LoadConstructorInvoker");
        LOGE("Constructor invoker init failed");
        return Fail();
    }

    init_state.store(InitState::kInitialized, std::memory_order_release);
    return true;
}

bool IsSettled(InitState state, bool &result) {
    switch (state) {
        case InitState::kInitialized:
            result = true;
            return true;
        case InitState::kFailed:
            result = false;
            return true;
        case InitState::kUninitialized:
            return false;
    }
    return false;
}

}

bool EnsureInitialized(JNIEnv *env) {
    bool result;
    if (IsSettled(init_state.load(std::memory_order_acquire), result)) {
        return result;
    }
    std::lock_guard<std::mutex> lock(init_mutex);
    if (IsSettled(init_state.load(std::memory_order_relaxed), result)) {
        return result;
    }
    return InitializeLocked(env);
}

}
