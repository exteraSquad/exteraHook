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

#include <link.h>

#include <cstddef>
#include <memory>
#include <string>
#include <string_view>
#include <vector>

namespace exterahook::runtime {

enum class SymbolMatch {
    kExact,
    kPrefix,
};

class ElfImage {
public:
    static std::unique_ptr<ElfImage> Load(std::string_view library, int api_level);

    ElfImage(const ElfImage &) = delete;
    ElfImage &operator=(const ElfImage &) = delete;
    ~ElfImage();

    void *FindSymbol(std::string_view name, SymbolMatch match = SymbolMatch::kExact, bool warn_if_missing = false) const;

    bool has_symtab() const noexcept { return has_symtab_; }

    const std::string &path() const noexcept { return path_; }

private:
    struct Symbol {
        std::string_view name;
        std::size_t order;
        ElfW(Addr) value;
    };

    explicit ElfImage(std::string path) : path_(std::move(path)) {}

    bool Map();
    void IndexSections();
    bool InflateDebugData(const std::uint8_t *data, std::size_t size);
    void IndexSymtab(const ElfW(Ehdr) *header, std::size_t size);
    void *FindModuleBase() const;

    std::string path_;
    void *mapping_ = nullptr;
    std::size_t mapping_size_ = 0;
    std::vector<std::uint8_t> debug_data_;
    std::vector<Symbol> symbols_;
    std::size_t next_order_ = 0;
    std::ptrdiff_t bias_ = 0;
    void *base_ = nullptr;
    bool has_symtab_ = false;
};

}
