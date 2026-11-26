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

#include <string_view>

#include "runtime/elf_image.h"

namespace exterahook::runtime {

const ElfImage *ArtImage();

void *ResolveArtSymbol(std::string_view symbol, bool prefer_prefix);

}
