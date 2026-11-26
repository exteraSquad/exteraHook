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
#include <cstdint>
#include <string>

#include "slicer/dex_ir.h"

namespace exterahook::partial {

std::string ValidateStructure(const uint8_t *image, size_t size);

std::string ValidateImage(const uint8_t *image, size_t size);

std::string ValidateCode(const uint8_t *image, const ir::Code *code);

}
