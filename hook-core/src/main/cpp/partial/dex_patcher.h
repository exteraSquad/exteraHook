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
#include <vector>

namespace exterahook::partial {

struct MethodSpec {
    std::string owner;
    std::string name;
    std::string signature;
};

struct MemberRef {
    char kind = 0;
    std::string op;
    std::string owner;
    std::string name;
    std::string signature;
};

struct ScanResult {
    std::string error;
    bool is_static = false;
    std::vector<MemberRef> refs;
};

struct CallSiteSpec {
    int id = 0;
    std::vector<std::string> owners;
    std::string name;
    std::string signature;
    int occurrence = -1;
    int hits = 0;
    std::string kind;
    char target = 'M';
};

struct AccessorSpec {
    int id = 0;
    MemberRef ref;
    int hits = 0;
};

struct PatchRequest {
    MethodSpec target;
    std::string generated_class;
    std::vector<CallSiteSpec> sites;
    std::vector<AccessorSpec> accessors;
};

struct PatchResult {
    std::string error;
    std::vector<uint8_t> image;
};

struct OriginalRequest {
    std::string generated_class;
    std::string shorty;
    bool is_static = false;
    int id = 0;
};

struct OriginalResult {
    std::string error;
    std::vector<uint8_t> image;
};

OriginalResult BuildOriginal(const OriginalRequest &request);

bool ContainsClass(const uint8_t *image, size_t size, const std::string &descriptor);

ScanResult Scan(const uint8_t *image, size_t size, const MethodSpec &target);

PatchResult Patch(const uint8_t *image, size_t size, PatchRequest &request);

}
