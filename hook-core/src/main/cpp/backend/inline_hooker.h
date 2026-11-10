/*
 * This is the source code of exteraHook.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright (c) exteraHook, 2026
 */

#pragma once

#include <cstddef>
#include <vector>

namespace exterahook::backend {

bool InitInlineHooker();

bool InlineHook(void *target, void *replacement, void **backup);

bool InlineUnhook(void *target);

std::vector<void *> InlineHookTargets();

std::size_t RollBackInlineHooksSince(const std::vector<void *> &before);

}
