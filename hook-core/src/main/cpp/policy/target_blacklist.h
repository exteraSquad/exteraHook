/*
 * This is the source code of exteraHook.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright (c) exteraHook, 2026
 */

#pragma once

#include <string_view>

namespace exterahook::policy {

bool IsTargetBlacklisted(std::string_view class_name, std::string_view member_name);

}
