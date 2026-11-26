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

#include <cstddef>
#include <vector>

namespace exterahook::backend {

bool InitInlineHooker();

bool InlineHook(void *target, void *replacement, void **backup);

bool InlineUnhook(void *target);

std::vector<void *> InlineHookTargets();

std::size_t RollBackInlineHooksSince(const std::vector<void *> &before);

}
