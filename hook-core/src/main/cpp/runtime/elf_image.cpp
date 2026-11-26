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

#include "runtime/elf_image.h"

#include <fcntl.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>

#include <algorithm>
#include <cerrno>
#include <cinttypes>
#include <cstdio>
#include <cstring>

#include "common/log.h"

extern "C" {
#include "xz.h"
}

namespace exterahook::runtime {
namespace {

#if defined(__LP64__)
constexpr std::string_view kLibDirs[] = {
        "/apex/com.android.art/lib64/",
        "/apex/com.android.runtime/lib64/",
        "/system/lib64/",
};
#else
constexpr std::string_view kLibDirs[] = {
        "/apex/com.android.art/lib/",
        "/apex/com.android.runtime/lib/",
        "/system/lib/",
};
#endif

constexpr int kFirstApexApi = 29;
constexpr std::size_t kInflateChunk = 1u << 20;
constexpr std::uint32_t kInflateDictLimit = 1u << 26;

std::string ResolvePath(std::string_view library, int api_level) {
    if (library.starts_with('/')) {
        return std::string(library);
    }
    std::string candidate;
    for (std::size_t i = 0; i < std::size(kLibDirs); ++i) {
        const bool is_system = i + 1 == std::size(kLibDirs);
        if (!is_system && api_level < kFirstApexApi) {
            continue;
        }
        candidate.assign(kLibDirs[i]).append(library);
        if (is_system || access(candidate.c_str(), R_OK) == 0) {
            return candidate;
        }
    }
    return candidate;
}

template <typename T>
const T *At(const void *base, std::size_t offset) {
    return reinterpret_cast<const T *>(static_cast<const std::uint8_t *>(base) + offset);
}

bool SectionFits(const ElfW(Shdr) &section, std::size_t image_size) {
    return section.sh_offset <= image_size && section.sh_size <= image_size - section.sh_offset;
}

}

std::unique_ptr<ElfImage> ElfImage::Load(std::string_view library, int api_level) {
    std::unique_ptr<ElfImage> image(new ElfImage(ResolvePath(library, api_level)));
    if (!image->Map()) {
        return nullptr;
    }
    image->IndexSections();
    image->base_ = image->FindModuleBase();
    std::sort(image->symbols_.begin(), image->symbols_.end(), [](const Symbol &a, const Symbol &b) {
        return a.name < b.name || (a.name == b.name && a.order < b.order);
    });
    return image;
}

ElfImage::~ElfImage() {
    if (mapping_ != nullptr) {
        munmap(mapping_, mapping_size_);
    }
}

bool ElfImage::Map() {
    const int fd = open(path_.c_str(), O_RDONLY | O_CLOEXEC);
    if (fd < 0) {
        LOGE("Cannot open %s: %s", path_.c_str(), strerror(errno));
        return false;
    }
    struct stat info{};
    if (fstat(fd, &info) != 0 || info.st_size <= 0) {
        LOGE("Cannot stat %s: %s", path_.c_str(), strerror(errno));
        close(fd);
        return false;
    }
    mapping_size_ = static_cast<std::size_t>(info.st_size);
    void *mapping = mmap(nullptr, mapping_size_, PROT_READ, MAP_PRIVATE, fd, 0);
    close(fd);
    if (mapping == MAP_FAILED) {
        LOGE("Cannot map %s: %s", path_.c_str(), strerror(errno));
        mapping_size_ = 0;
        return false;
    }
    mapping_ = mapping;
    return true;
}

void ElfImage::IndexSections() {
    const auto *header = static_cast<const ElfW(Ehdr) *>(mapping_);
    const auto *sections = At<ElfW(Shdr)>(mapping_, header->e_shoff);
    const char *section_names = At<char>(mapping_, sections[header->e_shstrndx].sh_offset);

    const ElfW(Shdr) *dynsym = nullptr;
    bool seen_string_table = false;
    bool bias_known = false;
    const ElfW(Shdr) *debug_data = nullptr;

    for (std::size_t i = 0; i < header->e_shnum; ++i) {
        const auto &section = *At<ElfW(Shdr)>(sections, i * header->e_shentsize);
        const std::string_view name(section_names + section.sh_name);
        switch (section.sh_type) {
            case SHT_DYNSYM:
                if (!bias_known && dynsym == nullptr) {
                    dynsym = &section;
                }
                break;
            case SHT_STRTAB:
                seen_string_table = true;
                break;
            case SHT_PROGBITS:
                if (name == ".gnu_debugdata") {
                    debug_data = &section;
                }
                if (!bias_known && dynsym != nullptr && seen_string_table) {
                    bias_ = static_cast<std::ptrdiff_t>(section.sh_addr) - static_cast<std::ptrdiff_t>(section.sh_offset);
                    bias_known = true;
                }
                break;
            default:
                break;
        }
    }

    if (dynsym != nullptr && SectionFits(*dynsym, mapping_size_)) {
        const auto &names = sections[dynsym->sh_link];
        const auto *symbols = At<ElfW(Sym)>(mapping_, dynsym->sh_offset);
        const char *strings = At<char>(mapping_, names.sh_offset);
        const std::size_t count = dynsym->sh_size / sizeof(ElfW(Sym));
        for (std::size_t k = 0; k < count; ++k) {
            symbols_.push_back({strings + symbols[k].st_name, next_order_++, symbols[k].st_value});
        }
    }

    IndexSymtab(header, mapping_size_);
    if (!has_symtab_ && debug_data != nullptr && SectionFits(*debug_data, mapping_size_)) {
        if (InflateDebugData(At<std::uint8_t>(mapping_, debug_data->sh_offset), debug_data->sh_size)) {
            IndexSymtab(reinterpret_cast<const ElfW(Ehdr) *>(debug_data_.data()), debug_data_.size());
        }
    }
    if (has_symtab_) {
        LOGI("Found symtab for %s", path_.c_str());
    } else {
        LOGW("No symtab in %s", path_.c_str());
    }
}

void ElfImage::IndexSymtab(const ElfW(Ehdr) *header, std::size_t size) {
    if (header->e_shoff == 0 || header->e_shoff >= size) {
        return;
    }
    const auto *sections = At<ElfW(Shdr)>(header, header->e_shoff);
    const char *section_names = At<char>(header, sections[header->e_shstrndx].sh_offset);
    for (std::size_t i = 0; i < header->e_shnum; ++i) {
        const auto &section = *At<ElfW(Shdr)>(sections, i * header->e_shentsize);
        if (section.sh_type != SHT_SYMTAB || std::string_view(section_names + section.sh_name) != ".symtab") {
            continue;
        }
        if (!SectionFits(section, size)) {
            return;
        }
        const auto &names = sections[section.sh_link];
        const auto *symbols = At<ElfW(Sym)>(header, section.sh_offset);
        const char *strings = At<char>(header, names.sh_offset);
        const std::size_t count = section.sh_size / sizeof(ElfW(Sym));
        for (std::size_t k = 0; k < count; ++k) {
            const auto &symbol = symbols[k];
            if ((symbol.st_info & 0xFu) != STT_FUNC || symbol.st_size == 0) {
                ++next_order_;
                continue;
            }
            symbols_.push_back({strings + symbol.st_name, next_order_++, symbol.st_value});
        }
        has_symtab_ = true;
        return;
    }
}

bool ElfImage::InflateDebugData(const std::uint8_t *data, std::size_t size) {
    xz_crc32_init();
#ifdef XZ_USE_CRC64
    xz_crc64_init();
#endif
    xz_dec *decoder = xz_dec_init(XZ_DYNALLOC, kInflateDictLimit);
    if (decoder == nullptr) {
        LOGE("xz_dec_init failed");
        return false;
    }

    std::vector<std::uint8_t> output(kInflateChunk);
    xz_buf buffer{
            .in = data,
            .in_pos = 0,
            .in_size = size,
            .out = output.data(),
            .out_pos = 0,
            .out_size = output.size(),
    };

    xz_ret result;
    while (true) {
        result = xz_dec_run(decoder, &buffer);
        if (result == XZ_OK && buffer.out_pos == buffer.out_size) {
            const std::size_t written = buffer.out_pos;
            output.resize(output.size() + kInflateChunk);
            buffer.out = output.data();
            buffer.out_pos = written;
            buffer.out_size = output.size();
            continue;
        }
        if (result == XZ_OK) {
            continue;
        }
#ifdef XZ_DEC_ANY_CHECK
        if (result == XZ_UNSUPPORTED_CHECK) {
            continue;
        }
#endif
        break;
    }
    xz_dec_end(decoder);

    if (result != XZ_STREAM_END) {
        LOGE("Cannot inflate .gnu_debugdata of %s: xz error %d", path_.c_str(), static_cast<int>(result));
        return false;
    }
    output.resize(buffer.out_pos);
    if (output.size() < sizeof(ElfW(Ehdr)) || std::memcmp(output.data(), ELFMAG, SELFMAG) != 0) {
        LOGE(".gnu_debugdata of %s is not an ELF image", path_.c_str());
        return false;
    }
    debug_data_ = std::move(output);
    return true;
}

void *ElfImage::FindModuleBase() const {
    FILE *maps = fopen("/proc/self/maps", "re");
    if (maps == nullptr) {
        LOGE("Cannot read /proc/self/maps: %s", strerror(errno));
        return nullptr;
    }
    char line[512];
    void *base = nullptr;
    while (fgets(line, sizeof(line), maps) != nullptr) {
        if (std::strstr(line, path_.c_str()) == nullptr) {
            continue;
        }
        if (std::strstr(line, "r-xp") == nullptr && std::strstr(line, "r--p") == nullptr) {
            continue;
        }
        std::uintptr_t start = 0;
        if (std::sscanf(line, "%" SCNxPTR, &start) != 1 || start == reinterpret_cast<std::uintptr_t>(mapping_)) {
            continue;
        }
        base = reinterpret_cast<void *>(start);
        break;
    }
    fclose(maps);
    if (base == nullptr) {
        LOGE("Cannot find the load address of %s", path_.c_str());
    }
    return base;
}

void *ElfImage::FindSymbol(std::string_view name, SymbolMatch match, bool warn_if_missing) const {
    auto it = std::lower_bound(symbols_.begin(), symbols_.end(), name, [](const Symbol &symbol, std::string_view value) {
        return symbol.name < value;
    });
    const Symbol *best = nullptr;
    for (; it != symbols_.end(); ++it) {
        const bool matches = match == SymbolMatch::kPrefix ? it->name.starts_with(name) : it->name == name;
        if (!matches) {
            break;
        }
        if (best == nullptr || it->order < best->order) {
            best = &*it;
        }
    }
    if (best == nullptr || best->value == 0 || base_ == nullptr) {
        if (warn_if_missing) {
            LOGE("Symbol %.*s not found in %s", static_cast<int>(name.size()), name.data(), path_.c_str());
        }
        return nullptr;
    }
    return reinterpret_cast<void *>(reinterpret_cast<std::uintptr_t>(base_) + best->value - bias_);
}

}
