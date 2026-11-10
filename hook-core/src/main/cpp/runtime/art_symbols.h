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

#include "runtime/elf_image.h"

namespace exterahook::runtime {

const ElfImage *ArtImage();

void *ResolveArtSymbol(std::string_view symbol, bool prefer_prefix);

}
